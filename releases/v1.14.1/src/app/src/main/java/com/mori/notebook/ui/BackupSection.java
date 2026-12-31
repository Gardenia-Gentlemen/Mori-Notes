package com.mori.notebook.ui;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.TextView;
import androidx.core.content.FileProvider;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.mori.notebook.R;
import com.mori.notebook.data.BackupSnapshot;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
/**
 * 设置页「备份与还原」区块：本地快照列表、立即备份、导出备份包、从 zip 导入还原。
 * 从 SettingsFragment 抽出，页面只负责把控件和一个 Host 丢进来。
 */
final class BackupSection {
    /** 页面侧需要提供的四件事：上下文、存活判断、主线程回调、提示与选文件 */
    interface Host {
        Context ctx();
        boolean alive();
        void ui(Runnable r);
        void tip(String msg);
        void pickRestoreZip();
    }
    private final Host host;
    private final TextView state;

    BackupSection(Host host, TextView state) {
        this.host = host;
        this.state = state;
    }
    /** 绑定按钮并刷新一次状态文案。 */
    void bind(View v) {
        MaterialButton btnList = v.findViewById(R.id.btn_backup_list);
        if (btnList != null) btnList.setOnClickListener(x -> showList());
        MaterialButton btnNow = v.findViewById(R.id.btn_backup_now);
        if (btnNow != null) btnNow.setOnClickListener(x -> backupNow());
        MaterialButton btnExport = v.findViewById(R.id.btn_backup_export);
        if (btnExport != null) btnExport.setOnClickListener(x -> exportPackage());
        MaterialButton btnRestore = v.findViewById(R.id.btn_backup_restore);
        if (btnRestore != null) btnRestore.setOnClickListener(x -> host.pickRestoreZip());
        refresh();
    }
    void refresh() {
        if (state == null || !host.alive()) return;
        List<BackupSnapshot.Entry> list = BackupSnapshot.list(host.ctx());
        if (list.isEmpty()) {
            state.setText("还没有快照。每天首次打开时会自动留一份，也可以点下面「立即备份」。");
            return;
        }
        BackupSnapshot.Entry e = list.get(0);
        state.setText("已保留 " + list.size() + " 份，最近一份 "
                + e.title() + "（" + e.detail() + "）。含图片与字体。");
    }
    private void backupNow() {
        final Context c = host.ctx();
        host.tip("正在备份…");
        new Thread(() -> {
            String msg;
            try {
                BackupSnapshot.Entry e = BackupSnapshot.snapshot(c, "manual-");
                msg = "已备份：" + e.detail();
            } catch (Exception ex) {
                msg = "备份失败：" + ex.getMessage();
            }
            final String m = msg;
            if (host.alive()) {
                host.ui(() -> {
                    host.tip(m);
                    refresh();
                });
            }
        }, "mori-backup-now").start();
    }
    private void showList() {
        final List<BackupSnapshot.Entry> list = BackupSnapshot.list(host.ctx());
        if (list.isEmpty()) {
            host.tip("暂无快照，先点「立即备份」");
            return;
        }
        final String[] items = new String[list.size() + 1];
        for (int i = 0; i < list.size(); i++) {
            items[i] = list.get(i).title() + "　" + list.get(i).detail();
        }
        items[list.size()] = "保留份数：" + BackupSnapshot.keepCount(host.ctx())
                + " 份（点按修改）";
        new MaterialAlertDialogBuilder(host.ctx())
                .setTitle("本地快照（点按可还原）")
                .setItems(items, (d, w) -> {
                    if (w == list.size()) {
                        pickKeep();
                        return;
                    }
                    confirmRestore(list.get(w));
                })
                .setNeutralButton("立即备份", (d, w) -> backupNow())
                .setNegativeButton("关闭", null)
                .show();
    }
    /** 选择保留几份快照（超出立刻清掉最旧的）。 */
    private void pickKeep() {
        final int[] opts = {3, 5, 7, 10, 14, 30};
        String[] labels = new String[opts.length];
        int cur = 0;
        int now = BackupSnapshot.keepCount(host.ctx());
        for (int i = 0; i < opts.length; i++) {
            labels[i] = "保留 " + opts[i] + " 份";
            if (opts[i] == now) cur = i;
        }
        new MaterialAlertDialogBuilder(host.ctx())
                .setTitle("快照保留份数")
                .setSingleChoiceItems(labels, cur, (d, which) -> {
                    BackupSnapshot.setKeepCount(host.ctx(), opts[which]);
                    d.dismiss();
                    refresh();
                    host.tip("已设为保留 " + opts[which] + " 份");
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void confirmRestore(final BackupSnapshot.Entry e) {
        new MaterialAlertDialogBuilder(host.ctx())
                .setTitle("还原到 " + e.title())
                .setMessage(e.detail()
                        + "\n\n同 id 的笔记、待办、倒数日会写回快照里的内容；快照之后新增的条目保留。"
                        + "\n还原前会自动把当前状态另存一份，可再退回。")
                .setPositiveButton("还原", (d, w) -> restoreFile(e.file))
                .setNeutralButton("删除此快照", (d, w) -> {
                    BackupSnapshot.delete(e);
                    refresh();
                    host.tip("已删除该快照");
                })
                .setNegativeButton("取消", null)
                .show();
    }
    private void restoreFile(final File f) {
        final Context c = host.ctx();
        host.tip("正在还原…");
        new Thread(() -> {
            String msg;
            try {
                msg = BackupSnapshot.restore(c, f);
            } catch (Exception ex) {
                msg = "还原失败：" + ex.getMessage();
            }
            final String m = msg;
            if (host.alive()) {
                host.ui(() -> {
                    host.tip(m);
                    refresh();
                });
            }
        }, "mori-backup-restore").start();
    }
    private void exportPackage() {
        final Context c = host.ctx();
        host.tip("正在生成备份包…");
        new Thread(() -> {
            try {
                BackupSnapshot.Entry e = BackupSnapshot.snapshot(c, "export-");
                final File share = BackupSnapshot.plainCopy(c, e.file);
                final Uri uri = FileProvider.getUriForFile(
                        c, c.getPackageName() + ".fileprovider", share);
                if (!host.alive()) return;
                host.ui(() -> {
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType("application/zip");
                    i.putExtra(Intent.EXTRA_STREAM, uri);
                    i.putExtra(Intent.EXTRA_SUBJECT, "Mori Notes 备份 " + e.title());
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    try {
                        c.startActivity(Intent.createChooser(i, "导出备份包")
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } catch (Exception ex) {
                        host.tip("没有可用的分享应用");
                    }
                    refresh();
                });
            } catch (Exception ex) {
                final String m = "生成失败：" + ex.getMessage();
                if (host.alive()) host.ui(() -> host.tip(m));
            }
        }, "mori-backup-export").start();
    }
    /** 从用户选中的 zip 备份包还原 */
    void restoreFromZip(final Uri uri) {
        final Context c = host.ctx();
        host.tip("正在还原…");
        new Thread(() -> {
            File tmp = new File(c.getCacheDir(), "restore-import.zip");
            String msg;
            try {
                try (InputStream in = c.getContentResolver().openInputStream(uri);
                     FileOutputStream out = new FileOutputStream(tmp)) {
                    if (in == null) throw new IOException("无法读取所选文件");
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
                msg = BackupSnapshot.restore(c, tmp);
            } catch (Exception ex) {
                msg = "还原失败：" + ex.getMessage();
            } finally {
                tmp.delete();
            }
            final String m = msg;
            if (host.alive()) {
                host.ui(() -> {
                    host.tip(m);
                    refresh();
                });
            }
        }, "mori-backup-import").start();
    }
}

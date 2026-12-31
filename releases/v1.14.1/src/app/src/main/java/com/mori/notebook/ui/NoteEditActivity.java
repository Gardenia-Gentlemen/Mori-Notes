package com.mori.notebook.ui;

import com.mori.notebook.R;
import com.mori.notebook.data.DraftStore;
import com.mori.notebook.data.Note;
import com.mori.notebook.data.NoteMeta;
import com.mori.notebook.data.NoteStore;
import com.mori.notebook.util.ExportUtils;
import com.mori.notebook.util.MarkdownRenderer;
import com.mori.notebook.util.NoteTemplates;
import com.mori.notebook.util.PdfExport;
import com.mori.notebook.util.ShareUtils;
import com.mori.notebook.util.UiPrefs;
import com.mori.notebook.util.UndoStack;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

public class NoteEditActivity extends BaseActivity {
    private Note note;
    private NoteStore store;
    private android.widget.EditText et;
    private android.widget.EditText etTitle;
    private TextView tvCount;
    private ActivityResultLauncher<Intent> exportLauncher;
    private ActivityResultLauncher<String> imagePicker;
    private String pendingText;
    private Bitmap pendingBitmap;
    /** 撤销 / 重做：快照 = 正文 + 分隔符 + 标题 */
    private final UndoStack undoStack = new UndoStack();
    private static final char SNAP_SEP = '\u0001';
    /** 程序化 setText 时屏蔽监听，避免污染撤销栈 */
    private boolean suppress;
    /** 放弃修改退出：onPause 不再自动保存 */
    private boolean discarding;
    /** v1.14：底部编辑工具栏 */
    private View editBar;
    private android.widget.ImageButton btnOl;
    private boolean listAutoOn;
    private android.widget.ImageButton btnList;
    private boolean listBulletOn;
    /** 列表回车自动续写（编号 / 勾选框 / 项目符号） */
    private boolean autoList;
    private int autoListAt = -1;
    private String autoListText = "";

    @Override
    protected boolean useImeInsets() {
        return true;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_edit);
        store = NoteStore.get(this);
        String id = getIntent().getStringExtra("note_id");
        note = id == null ? null : store.find(id);
        if (note == null) {
            finish();
            return;
        }
        if (note.inTrash()) {
            com.mori.notebook.util.Tips.show(this, "该笔记已在回收站，不可编辑", Toast.LENGTH_SHORT);
            finish();
            return;
        }
        imagePicker = registerForActivityResult(
                new ActivityResultContracts.GetContent(), uri -> {
                    if (uri != null) insertImage(uri);
                });

        et = findViewById(R.id.et_content);
        tvCount = findViewById(R.id.tv_count);
        et.setText(note.content == null ? "" : note.content);
        etTitle = findViewById(R.id.et_title);
        etTitle.setText(note.title == null ? "" : note.title);
        attachUndo();
        attachListAuto();
        MarkdownRenderer.styleInto(et.getText());
        bindEditBar();
        updateCount();
        restoreDraftIfAny();
        locateHighlight();
        getOnBackPressedDispatcher().addCallback(this,
                new androidx.activity.OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        confirmExit();
                    }
                });

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.inflateMenu(R.menu.menu_edit);
        toolbar.setNavigationOnClickListener(v -> confirmExit());
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_undo) {
                doUndo();
                return true;
            }
            if (item.getItemId() == R.id.action_redo) {
                doRedo();
                return true;
            }
            if (item.getItemId() == R.id.action_share) {
                showShareDialog();
                return true;
            }
            if (item.getItemId() == R.id.action_export) {
                showExportDialog();
                return true;
            }
            if (item.getItemId() == R.id.action_preview) {
                openPreviewPage();
                return true;
            }
            if (item.getItemId() == R.id.action_outline) {
                showOutline();
                return true;
            }
            if (item.getItemId() == R.id.action_link) {
                showBacklinkDialog();
                return true;
            }
            if (item.getItemId() == R.id.action_image) {
                try {
                    imagePicker.launch("image/*");
                } catch (Exception e) {
                    com.mori.notebook.util.Tips.show(this, "无法打开图片选择器", Toast.LENGTH_SHORT);
                }
                return true;
            }
            return false;
        });
    }

    /** 字数 / 行数 / 段落统计 */
    private void updateCount() {
        if (tvCount == null || et == null) return;
        String s = et.getText().toString();
        int chars = 0;
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isWhitespace(s.charAt(i))) chars++;
        }
        int lines = s.isEmpty() ? 0 : s.split("\n", -1).length;
        tvCount.setText(chars + " 字 · " + lines + " 行");
    }

    /** v1.12：从搜索结果进入时，选中首个命中并滚动到可见位置 */
    private void locateHighlight() {
        final String key = getIntent().getStringExtra("highlight");
        if (TextUtils.isEmpty(key) || et == null) return;
        final String body = et.getText().toString();
        if (body.isEmpty()) return;
        int idx = body.toLowerCase().indexOf(key.toLowerCase());
        if (idx < 0) return;
        final int start = idx;
        final int end = Math.min(body.length(), idx + key.length());
        et.post(() -> {
            try {
                et.requestFocus();
                et.setSelection(start, end);
                android.text.Layout layout = et.getLayout();
                if (layout != null) {
                    int line = layout.getLineForOffset(start);
                    int y = layout.getLineTop(line);
                    int h = et.getHeight();
                    if (h > 0) et.scrollTo(0, Math.max(0, y - h / 3));
                }
            } catch (Exception ignored) {
            }
        });
    }

    /** v1.12 双链：查看反向链接 / 插入 [[笔记标题]] */
    private void showBacklinkDialog() {
        String title = etTitle == null ? "" : etTitle.getText().toString().trim();
        List<Note> bl = TextUtils.isEmpty(title) ? new ArrayList<>() : store.backlinks(title);
        final List<String> ids = new ArrayList<>();
        final List<String> names = new ArrayList<>();
        for (Note n : bl) {
            ids.add(n.id);
            names.add(TextUtils.isEmpty(n.title) ? "（无标题）" : n.title);
        }
        MaterialAlertDialogBuilder b = new MaterialAlertDialogBuilder(this)
                .setTitle(TextUtils.isEmpty(title) ? "双向链接"
                        : "反向链接（" + names.size() + "）")
                .setNegativeButton("关闭", null);
        if (names.isEmpty()) {
            b.setMessage("还没有其他笔记链接到这篇。\n在正文里写 [[标题]] 即可链接到别的笔记。");
        } else {
            b.setItems(names.toArray(new String[0]), (d, which) -> {
                Intent it = new Intent(this, NoteEditActivity.class);
                it.putExtra("note_id", ids.get(which));
                startActivity(it);
            });
        }
        b.setPositiveButton("插入链接", (d, w) -> pickNoteToLink());
        b.show();
    }

    /** 选一篇笔记，把 [[标题]] 插到光标处 */
    private void pickNoteToLink() {
        List<Note> list = new ArrayList<>();
        for (Note n : store.getNotes()) {
            if (note != null && n.id.equals(note.id)) continue;
            if (TextUtils.isEmpty(n.title)) continue;
            list.add(n);
        }
        if (list.isEmpty()) {
            com.mori.notebook.util.Tips.show(this, "没有可链接的笔记", Toast.LENGTH_SHORT);
            return;
        }
        String[] items = new String[list.size()];
        for (int i = 0; i < list.size(); i++) items[i] = list.get(i).title;
        new MaterialAlertDialogBuilder(this)
                .setTitle("插入双向链接")
                .setItems(items, (d, which) -> {
                    String ins = "[[" + list.get(which).title + "]]";
                    int s = Math.max(0, et.getSelectionStart());
                    int e = Math.max(s, et.getSelectionEnd());
                    et.getText().replace(s, e, ins);
                    updateCount();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 启动时若有未保存草稿则询问恢复 */
    private void restoreDraftIfAny() {
        if (!UiPrefs.isDraftEnabled(this) || note == null) return;
        String[] d = DraftStore.get(this, note.id);
        if (d == null) return;
        final String dTitle = d[0], dContent = d[1];
        String curC = et.getText().toString();
        String curT = etTitle.getText().toString();
        if (TextUtils.equals(dContent, curC) && TextUtils.equals(dTitle, curT)) {
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("发现未保存的草稿")
                .setMessage("上次退出时有一段未保存的内容，是否恢复？")
                .setPositiveButton("恢复", (dialog, w) -> {
                    suppress = true;
                    try {
                        et.setText(dContent);
                        if (!TextUtils.isEmpty(dTitle)) etTitle.setText(dTitle);
                    } finally {
                        suppress = false;
                    }
                    updateCount();
                })
                .setNegativeButton("丢弃", (dialog, w) -> DraftStore.clear(this, note.id))
                .show();
    }

    /** 大纲：解析 Markdown 标题行，点击跳转 */
    /** v1.14：顶栏预览，打开整页只读预览界面 */
    private void openPreviewPage() {
        String md = et.getText().toString();
        if (md.trim().isEmpty()) {
            com.mori.notebook.util.Tips.show(this, "还没有可预览的内容", Toast.LENGTH_SHORT);
            return;
        }
        String title = etTitle.getText().toString().trim();
        Intent i = new Intent(this, PreviewActivity.class);
        i.putExtra(PreviewActivity.EXTRA_TITLE, title);
        i.putExtra(PreviewActivity.EXTRA_CONTENT, md);
        startActivity(i);
    }
    private void showOutline() {
        if (!UiPrefs.isOutlineEnabled(this)) {
            com.mori.notebook.util.Tips.show(this, "大纲已在设置中关闭", Toast.LENGTH_SHORT);
            return;
        }
        final String content = et.getText().toString();
        final List<String> titles = new ArrayList<>();
        final List<Integer> offsets = new ArrayList<>();
        int pos = 0;
        for (String line : content.split("\n", -1)) {
            String t = line.trim();
            if (t.startsWith("#")) {
                int level = 0;
                while (level < t.length() && t.charAt(level) == '#') level++;
                String name = t.substring(level).trim();
                if (level >= 1 && level <= 6 && !name.isEmpty()) {
                    titles.add(indent(level) + name);
                    offsets.add(pos);
                }
            }
            pos += line.length() + 1;
        }
        if (titles.isEmpty()) {
            com.mori.notebook.util.Tips.show(this, "正文中没有标题（用 # 开头）", Toast.LENGTH_SHORT);
            return;
        }
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        android.widget.LinearLayout box = new android.widget.LinearLayout(this);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);
        TextView head = new TextView(this);
        head.setText("大纲（" + titles.size() + "）");
        head.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleMedium);
        head.setPadding(pad / 2, pad / 2, pad / 2, pad);
        box.addView(head);
        for (int i = 0; i < titles.size(); i++) {
            final int off = offsets.get(i);
            TextView tv = new TextView(this);
            tv.setText(titles.get(i));
            tv.setPadding(pad / 2, pad / 2, pad / 2, pad / 2);
            tv.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
            tv.setOnClickListener(v -> {
                et.requestFocus();
                int at = Math.min(off, et.getText().length());
                et.setSelection(at);
                int line = et.getLayout() == null ? 0 : et.getLayout().getLineForOffset(at);
                if (et.getLayout() != null) {
                    int y = et.getLayout().getLineTop(line) - et.getPaddingTop();
                    et.scrollTo(0, Math.max(0, y - 8));
                }
                sheet.dismiss();
            });
            box.addView(tv);
        }
        android.widget.ScrollView sc = new android.widget.ScrollView(this);
        sc.addView(box);
        sheet.setContentView(sc);
        sheet.show();
    }

    private static String indent(int level) {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i < level; i++) sb.append("    ");
        return sb.toString();
    }

    /** 分享笔记：图片 / Markdown 文本 / 纯文本 */
    private void showShareDialog() {
        saveNote();
        new MaterialAlertDialogBuilder(this)
                .setTitle("分享笔记")
                .setItems(new String[]{"分享图片", "分享 Markdown 文本", "分享纯文本"}, (d, which) -> {
                    if (which == 0) {
                        ShareBgActivity.launch(this, note.id);
                    } else if (which == 1) {
                        ShareUtils.shareAsMarkdown(this, note);
                    } else {
                        ShareUtils.shareAsText(this, note);
                    }
                })
                .show();
    }

    private void showExportDialog() {
        new MaterialAlertDialogBuilder(this)
                .setTitle("导出笔记")
                .setItems(new String[]{"导出为 TXT（保留 Markdown 标记）", "导出为 TXT（纯文本）",
                        "导出为图片（PNG）", "导出为 PDF（系统打印）"}, (d, which) -> {
                    if (which == 0) exportTxt(true);
                    else if (which == 1) exportTxt(false);
                    else if (which == 2) exportImage();
                    else exportPdf();
                })
                .show();
    }

    private void insertImage(Uri uri) {
        try {
            File dir = new File(getFilesDir(), "images");
            if (!dir.exists()) dir.mkdirs();
            String name = "img_" + System.currentTimeMillis() + ".jpg";
            File out = new File(dir, name);
            InputStream in = getContentResolver().openInputStream(uri);
            if (in == null) throw new Exception("无法读取图片");
            FileOutputStream fos = new FileOutputStream(out);
            try {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) fos.write(buf, 0, n);
                fos.flush();
            } finally {
                fos.close();
                in.close();
            }
            int start = Math.max(0, et.getSelectionStart());
            String md = "\n![" + name + "](file://" + out.getAbsolutePath() + ")\n";
            et.getText().insert(start, md);
            com.mori.notebook.util.Tips.show(this, "已插入图片", Toast.LENGTH_SHORT);
        } catch (Exception e) {
            com.mori.notebook.util.Tips.show(this, "插入失败：" + e.getMessage(), Toast.LENGTH_SHORT);
        }
    }

    private void exportTxt(boolean keepMarkdown) {
        String src = et.getText().toString();
        String text = keepMarkdown ? src : MarkdownRenderer.toPlainText(src);
        if (keepMarkdown && note != null) {
            String fm = NoteMeta.frontmatter(note);
            if (!fm.isEmpty()) text = fm + "\n\n" + text;
        }
        try {
            String path = ExportUtils.saveText(this, defaultName(), text);
            com.mori.notebook.util.Tips.show(this, "已导出到 " + path, Toast.LENGTH_LONG);
        } catch (Exception e) {
            com.mori.notebook.util.Tips.show(this, "导出失败：" + e.getMessage(), Toast.LENGTH_SHORT);
        }
    }

    private void exportImage() {
        try {
            Bitmap bmp = ExportUtils.renderMarkdown(this, et.getText().toString(), 1080);
            String path = ExportUtils.saveBitmap(this, defaultName(), bmp);
            com.mori.notebook.util.Tips.show(this, "已导出到 " + path, Toast.LENGTH_LONG);
        } catch (Exception e) {
            com.mori.notebook.util.Tips.show(this, "生成图片失败：" + e.getMessage(), Toast.LENGTH_SHORT);
        }
    }

    private String defaultName() {
        String t = note.title == null ? "" : note.title.trim();
        if (t.isEmpty()) t = "笔记";
        t = t.replaceAll("[\\/:*?\"<>|]", "_");
        if (t.length() > 30) t = t.substring(0, 30);
        return t;
    }

    /** 正文与标题的快照（用于撤销 / 重做） */
    private String snapshot() {
        return et.getText().toString() + SNAP_SEP + etTitle.getText().toString();
    }

    /** 列表续写：回车后自动补上同类型的下一个序号 / 勾选框 / 项目符号 */
    private void attachListAuto() {
        et.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                autoListAt = -1;
            }
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                autoListAt = -1;
                if (suppress || autoList) return;
                if (before != 0 || count != 1) return;
                if (start <= 0 || s.charAt(start) != '\n') return;
                int lineStart = 0;
                for (int i = start - 1; i >= 0; i--) {
                    if (s.charAt(i) == '\n') {
                        lineStart = i + 1;
                        break;
                    }
                }
                String line = s.subSequence(lineStart, start).toString();
                String next = nextListPrefix(line);
                if (next == null) return;
                boolean ordered = isOrderedListLine(line);
                boolean on = ordered
                        ? com.mori.notebook.util.UiPrefs.isListAutoEnabled(NoteEditActivity.this)
                        : com.mori.notebook.util.UiPrefs.isListBulletAutoEnabled(NoteEditActivity.this);
                if (!on) return;
                autoListText = next;
                autoListAt = start + 1;
            }
            @Override
            public void afterTextChanged(android.text.Editable s) {
                if (autoListAt < 0) return;
                int at = autoListAt;
                autoListAt = -1;
                if (at > s.length()) return;
                String ins = autoListText;
                autoList = true;
                try {
                    s.insert(at, ins);
                    et.setSelection(Math.min(s.length(), at + ins.length()));
                } catch (Exception ignored) {
                } finally {
                    autoList = false;
                }
            }
        });
    }
    /** 根据当前行算出下一行要补的前缀；不是列表行返回 null */
    private static String nextListPrefix(String line) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^([ \t]*)(\\d+)([.)])(?:[ \t]|$)").matcher(line);
        if (m.find()) {
            try {
                return m.group(1) + (Integer.parseInt(m.group(2)) + 1) + m.group(3) + " ";
            } catch (Exception e) {
                return null;
            }
        }
        m = java.util.regex.Pattern
                .compile("^([ \t]*)([-*+])\\s+\\[[ xX]\\](?:\\s|$)").matcher(line);
        if (m.find()) return m.group(1) + m.group(2) + " [ ] ";
        m = java.util.regex.Pattern
                .compile("^([ \t]*)([-*+])(?:\\s|$)").matcher(line);
        if (m.find()) return m.group(1) + m.group(2) + " ";
        return null;
    }
    private void attachUndo() {
        android.text.TextWatcher w = new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                if (suppress) return;
                undoStack.record(snapshot());
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                if (et != null && s == et.getText()) MarkdownRenderer.styleInto(s);
                updateCount();
            }
        };
        et.addTextChangedListener(w);
        etTitle.addTextChangedListener(w);
    }

    /** 把快照写回两个输入框（不污染撤销栈） */
    private void applySnapshot(String snap) {
        if (snap == null) return;
        int i = snap.indexOf(SNAP_SEP);
        String c = i < 0 ? snap : snap.substring(0, i);
        String t = i < 0 ? "" : snap.substring(i + 1);
        suppress = true;
        try {
            et.setTextKeepState(c);
            et.setSelection(et.getText().length());
            etTitle.setText(t);
            etTitle.setSelection(etTitle.getText().length());
        } catch (Exception ignored) {
        } finally {
            suppress = false;
            updateCount();
        }
    }

    private void doUndo() {
        String s = undoStack.undo(snapshot());
        if (s == null) {
            com.mori.notebook.util.Tips.show(this, "没有可撤销的操作", Toast.LENGTH_SHORT);
            return;
        }
        applySnapshot(s);
    }

    private void doRedo() {
        String s = undoStack.redo(snapshot());
        if (s == null) {
            com.mori.notebook.util.Tips.show(this, "没有可重做的操作", Toast.LENGTH_SHORT);
            return;
        }
        applySnapshot(s);
    }

    /** 当前标题：为空则从正文提炼，仍为空用「无标题」 */
    private String currentTitle(String content) {
        String t = etTitle == null ? "" : etTitle.getText().toString().trim();
        if (t.isEmpty()) t = deriveTitle(content);
        if (t.isEmpty()) t = "无标题";
        return t;
    }

    /** 返回：有改动时提示保存 / 放弃 / 取消 */
    private void confirmExit() {
        if (isFinishing()) return;
        String content = et.getText().toString();
        String title = currentTitle(content);
        String oldContent = note.content == null ? "" : note.content;
        String oldTitle = note.title == null ? "" : note.title;
        boolean dirty = !content.equals(oldContent) || !title.equals(oldTitle);
        if (!dirty) {
            DraftStore.clear(this, note.id);
            finish();
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("保存修改？")
                .setPositiveButton("保存", (d, w) -> {
                    saveNote();
                    finish();
                })
                .setNegativeButton("放弃", (d, w) -> {
                    discarding = true;
                    DraftStore.clear(this, note.id);
                    finish();
                })
                .setNeutralButton("取消", null)
                .show();
    }

    private void saveNote() {
        if (note == null) return;
        String content = et.getText().toString();
        String title = etTitle == null ? "" : etTitle.getText().toString().trim();
        if (title.isEmpty()) {
            title = deriveTitle(content);
            if (etTitle != null && !title.isEmpty()) etTitle.setText(title);
        }
        if (title.isEmpty()) title = "无标题";
        String oldTitle = note.title == null ? "" : note.title;
        if (content.equals(note.content) && title.equals(oldTitle)) {
            DraftStore.clear(this, note.id);
            return;
        }
        note.content = content;
        note.title = title;
        note.updatedAt = System.currentTimeMillis();
        store.put(note);
        DraftStore.clear(this, note.id);
    }

    /** 标题为空时：取正文第一句（到句末标点或换行）作为标题 */
    private String deriveTitle(String content) {
        if (content == null) return "";
        String[] lines = content.split("\n");
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            String t = line.trim();
            if (t.startsWith(String.valueOf((char) 33) + String.valueOf((char) 91)) && t.contains(String.valueOf((char) 93) + String.valueOf((char) 40)))
                continue;
            t = t.replaceAll("^#{1,6}\s*", "").replaceAll("[*_`~>]", "").trim();
            if (TextUtils.isEmpty(t)) {
                if (sb.length() > 0) break;
                continue;
            }
            sb.append(t);
            int end = firstSentenceEnd(sb.toString());
            if (end > 0) return sb.substring(0, end);
            if (sb.length() > 40) break;
            sb.append(' ');
        }
        String t = sb.toString().trim();
        if (TextUtils.isEmpty(t)) return "";
        return t.length() > 40 ? t.substring(0, 40) : t;
    }

    /** 第一个句末标点之后的长度，没有则 -1 */
    private static int firstSentenceEnd(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '。' || c == '！' || c == '？' || c == '；' || c == '!' || c == '?' || c == ';' || c == '.')
                return i + 1;
        }
        return -1;
    }

    /** v1.14：导出 PDF（走系统打印框架，界面里选「保存为 PDF」） */
    private void exportPdf() {
        boolean ok = PdfExport.print(this, defaultName(), et.getText().toString());
        if (!ok) {
            com.mori.notebook.util.Tips.show(this, "无法打开系统打印界面", Toast.LENGTH_SHORT);
        }
    }

    /** v1.14：底部编辑工具栏（格式 / 列表 / 引用 / 链接 / 图片 / 时间日期） */
    private void bindEditBar() {
        editBar = findViewById(R.id.edit_bar);
        btnOl = findViewById(R.id.btn_fmt_ol);
        btnList = findViewById(R.id.btn_fmt_list);
        // 每次打开笔记编辑都从关闭开始，本次编辑内可点按钮临时打开
        listAutoOn = false;
        listBulletOn = false;
        UiPrefs.setListAutoEnabled(this, false);
        UiPrefs.setListBulletAuto(this, false);
        applyListAutoUi();
        View.OnClickListener h = v -> {
            int id = v.getId();
            if (id == R.id.btn_fmt_bold) {
                wrapSelection("**", "**");
            } else if (id == R.id.btn_fmt_italic) {
                wrapSelection("*", "*");
            } else if (id == R.id.btn_fmt_strike) {
                wrapSelection("~~", "~~");
            } else if (id == R.id.btn_fmt_code) {
                wrapSelection("`", "`");
            } else if (id == R.id.btn_fmt_codeblock) {
                insertText("\n```\n\n```\n");
            } else if (id == R.id.btn_fmt_heading) {
                toggleHeading();
            } else if (id == R.id.btn_fmt_list) {
                toggleBulletAuto();
            } else if (id == R.id.btn_fmt_ol) {
                toggleListAuto();
            } else if (id == R.id.btn_fmt_quote) {
                toggleLinePrefix("> ");
            } else if (id == R.id.btn_fmt_hr) {
                insertText("\n---\n");
            } else if (id == R.id.btn_fmt_link) {
                insertLink();
            } else if (id == R.id.btn_fmt_image) {
                pickImage();
            } else if (id == R.id.btn_fmt_time) {
                insertText(nowStamp());
            } else if (id == R.id.btn_fmt_date) {
                insertText(nowDate());
            }
        };
        int[] ids = {R.id.btn_fmt_bold, R.id.btn_fmt_italic, R.id.btn_fmt_strike,
                R.id.btn_fmt_code, R.id.btn_fmt_codeblock, R.id.btn_fmt_heading,
                R.id.btn_fmt_list, R.id.btn_fmt_ol, R.id.btn_fmt_quote,
                R.id.btn_fmt_hr, R.id.btn_fmt_link,
                R.id.btn_fmt_image, R.id.btn_fmt_time, R.id.btn_fmt_date};
        for (int id : ids) {
            View b = findViewById(id);
            if (b != null) b.setOnClickListener(h);
        }
    }

    /** 第八个按钮（有序列表）：开关「回车自动加列表前缀」 */
    private void toggleListAuto() {
        listAutoOn = !listAutoOn;
        UiPrefs.setListAutoEnabled(this, listAutoOn);
        if (listAutoOn) {
            String body = et.getText().toString();
            int s = Math.max(0, Math.min(et.getSelectionStart(), body.length()));
            int lineStart = body.lastIndexOf('\n', s - 1) + 1;
            int lineEnd = body.indexOf('\n', s);
            if (lineEnd < 0) lineEnd = body.length();
            String line = body.substring(lineStart, lineEnd);
            if (nextListPrefix(line) == null && !line.trim().startsWith("- ")) {
                toggleLinePrefix("1. ");
            }
        }
        applyListAutoUi();
        com.mori.notebook.util.Tips.show(this,
                listAutoOn ? "回车续写列表：开" : "回车续写列表：关", Toast.LENGTH_SHORT);
    }
    /** 第七个按钮（无序列表）：开关「- / - [ ] 回车续写」 */
    private void toggleBulletAuto() {
        listBulletOn = !listBulletOn;
        UiPrefs.setListBulletAuto(this, listBulletOn);
        if (listBulletOn) {
            String body = et.getText().toString();
            int s = Math.max(0, Math.min(et.getSelectionStart(), body.length()));
            int lineStart = body.lastIndexOf('\n', s - 1) + 1;
            int lineEnd = body.indexOf('\n', s);
            if (lineEnd < 0) lineEnd = body.length();
            String line = body.substring(lineStart, lineEnd);
            if (nextListPrefix(line) == null) toggleLinePrefix("- ");
        }
        applyListAutoUi();
        com.mori.notebook.util.Tips.show(this,
                listBulletOn ? "回车续写无序列表：开" : "回车续写无序列表：关", Toast.LENGTH_SHORT);
    }
    private static boolean isOrderedListLine(String line) {
        return java.util.regex.Pattern.compile("^([ \t]*)(\\d+)([.)])(?:[ \t]|$)")
                .matcher(line).find();
    }
    private void applyListAutoUi() {
        int onColor = androidx.core.content.ContextCompat.getColor(this, R.color.md_primary);
        int offColor = androidx.core.content.ContextCompat.getColor(this, R.color.md_on_surface);
        if (btnOl != null) {
            btnOl.setImageResource(listAutoOn ? R.drawable.ic_fmt_ol_on : R.drawable.ic_fmt_ol);
            btnOl.setImageTintList(android.content.res.ColorStateList.valueOf(
                    listAutoOn ? onColor : offColor));
            btnOl.setContentDescription(listAutoOn
                    ? "有序列表，回车自动续写已开启" : "有序列表，回车自动续写已关闭");
        }
        if (btnList != null) {
            btnList.setImageResource(listBulletOn ? R.drawable.ic_fmt_list_on : R.drawable.ic_fmt_list);
            btnList.setImageTintList(android.content.res.ColorStateList.valueOf(
                    listBulletOn ? onColor : offColor));
            btnList.setContentDescription(listBulletOn
                    ? "无序列表，回车自动续写已开启" : "无序列表，回车自动续写已关闭");
        }
    }
    private static String nowStamp() {
        return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.CHINA)
                .format(new java.util.Date());
    }
    private static String nowDate() {
        return new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA)
                .format(new java.util.Date());
    }
    /** 选图插入（底部工具栏的图片按钮） */
    private void pickImage() {
        try {
            imagePicker.launch("image/*");
        } catch (Exception e) {
            com.mori.notebook.util.Tips.show(this, "无法打开图片选择器", Toast.LENGTH_SHORT);
        }
    }
    /** 把选区包成 [文本](url)；没有选区则插入空链接并把光标放到网址处 */
    private void insertLink() {
        android.text.Editable ed = et.getText();
        int s = Math.min(Math.max(0, et.getSelectionStart()), ed.length());
        int e = Math.min(Math.max(0, et.getSelectionEnd()), ed.length());
        if (s > e) {
            int t = s;
            s = e;
            e = t;
        }
        String sel = ed.subSequence(s, e).toString();
        String link = "[" + sel + "](https://)";
        ed.replace(s, e, link);
        int at = s + 1 + sel.length() + 2;
        et.setSelection(Math.min(ed.length(), at + 8), Math.min(ed.length(), at + 8));
        et.requestFocus();
        updateCount();
    }
    /** 用 left / right 包住选区；无选区则插入空标记并把光标放到中间 */
    private void wrapSelection(String left, String right) {
        android.text.Editable ed = et.getText();
        int s = Math.max(0, et.getSelectionStart());
        int e = Math.max(0, et.getSelectionEnd());
        if (s > e) {
            int t = s;
            s = e;
            e = t;
        }
        s = Math.min(s, ed.length());
        e = Math.min(e, ed.length());
        if (s == e) {
            ed.insert(s, left + right);
            et.setSelection(s + left.length());
        } else {
            String sel = ed.subSequence(s, e).toString();
            ed.replace(s, e, left + sel + right);
            et.setSelection(s + left.length() + sel.length());
        }
        et.requestFocus();
        updateCount();
    }

    /** 替换选区为固定文本 */
    private void insertText(String text) {
        android.text.Editable ed = et.getText();
        int s = Math.max(0, et.getSelectionStart());
        int e = Math.max(0, et.getSelectionEnd());
        if (s > e) {
            int t = s;
            s = e;
            e = t;
        }
        s = Math.min(s, ed.length());
        e = Math.min(e, ed.length());
        ed.replace(s, e, text);
        et.setSelection(Math.min(ed.length(), s + text.length()));
        et.requestFocus();
        updateCount();
        scrollToOffset(s);
    }

    /** 行首加 / 去前缀（列表、待办框、引用） */
    private void toggleLinePrefix(String prefix) {
        android.text.Editable ed = et.getText();
        String body = ed.toString();
        int s = Math.max(0, Math.min(et.getSelectionStart(), body.length()));
        int lineStart = body.lastIndexOf('\n', s - 1) + 1;
        int lineEnd = body.indexOf('\n', s);
        if (lineEnd < 0) lineEnd = body.length();
        String line = body.substring(lineStart, lineEnd);
        if (line.startsWith(prefix)) {
            ed.delete(lineStart, lineStart + prefix.length());
            et.setSelection(Math.max(lineStart, s - prefix.length()));
        } else {
            ed.insert(lineStart, prefix);
            et.setSelection(s + prefix.length());
        }
        et.requestFocus();
        updateCount();
    }

    /** 标题标记：已有 # 则去掉，否则加 ## */
    private void toggleHeading() {
        android.text.Editable ed = et.getText();
        String body = ed.toString();
        int s = Math.max(0, Math.min(et.getSelectionStart(), body.length()));
        int lineStart = body.lastIndexOf('\n', s - 1) + 1;
        int lineEnd = body.indexOf('\n', s);
        if (lineEnd < 0) lineEnd = body.length();
        String line = body.substring(lineStart, lineEnd);
        int lvl = 0;
        while (lvl < line.length() && line.charAt(lvl) == '#') lvl++;
        boolean isHeading = lvl >= 1 && lvl <= 6
                && (lvl == line.length() || line.charAt(lvl) == ' ');
        int cut = 0;
        if (isHeading) {
            cut = lvl;
            while (cut < line.length() && line.charAt(cut) == ' ') cut++;
        }
        int next = isHeading ? (lvl >= 4 ? 0 : lvl + 1) : 2;
        if (isHeading) ed.delete(lineStart, lineStart + cut);
        if (next == 0) {
            et.setSelection(Math.max(lineStart, s - cut));
        } else {
            StringBuilder h = new StringBuilder();
            for (int i = 0; i < next; i++) h.append('#');
            h.append(' ');
            ed.insert(lineStart, h.toString());
            et.setSelection(s - cut + h.length());
        }
        et.requestFocus();
        updateCount();
    }

    private void scrollToOffset(final int offset) {
        if (et == null) return;
        et.post(() -> {
            try {
                android.text.Layout layout = et.getLayout();
                if (layout == null) return;
                int line = layout.getLineForOffset(Math.min(offset, et.getText().length()));
                int y = layout.getLineTop(line);
                int h = et.getHeight();
                if (h > 0) et.scrollTo(0, Math.max(0, y - h / 3));
            } catch (Exception ignored) {
            }
        });
    }

    @Override
    protected void onPause() {
        if (!discarding && note != null) {
            boolean dirty = !TextUtils.equals(et.getText().toString(), note.content == null ? "" : note.content)
                    || !TextUtils.equals(etTitle.getText().toString().trim(), note.title == null ? "" : note.title);
            if (dirty && UiPrefs.isDraftEnabled(this)) {
                // 自动保存草稿（独立 SP 文件，不影响正式数据）
                DraftStore.save(this, note.id, etTitle.getText().toString(), et.getText().toString());
            } else if (!dirty) {
                DraftStore.clear(this, note.id);
            }
        }
        super.onPause();
    }
}
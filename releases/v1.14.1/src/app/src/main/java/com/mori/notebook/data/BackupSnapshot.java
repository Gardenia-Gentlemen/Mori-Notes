package com.mori.notebook.data;

import com.mori.notebook.util.Widgets;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * v1.12 本地快照：把笔记、待办、倒数日的 JSON 连同图片与字体打成一个 zip，
 * 存在应用私有目录 backups/ 下，自动保留最近若干份。
 *
 * 与 .mori 的区别：.mori 是给用户拿去转存的加密导出包；
 * 快照是本机自动留底，明文、无需交互，恢复时按快照内容覆盖同 id 条目、
 * 其余新增条目保留。
 */
public final class BackupSnapshot {

    /** 自动 + 手动快照一共保留的份数（默认值，实际取 keepCount） */
    public static final int KEEP = 7;

    private static final String META = "meta.json";
    private static final String PREF = "backup_prefs";
    private static final String K_LAST = "last_auto_at";
    private static final String K_KEEP = "keep_count";
    /** 用户设置的快照保留份数（3~30，默认 KEEP） */
    public static int keepCount(Context c) {
        int v = c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt(K_KEEP, KEEP);
        if (v < 3) v = 3;
        if (v > 30) v = 30;
        return v;
    }
    /** 设置快照保留份数并立即清掉多余的旧快照 */
    public static void setKeepCount(Context c, int n) {
        if (n < 3) n = 3;
        if (n > 30) n = 30;
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putInt(K_KEEP, n).apply();
        prune(c);
    }
    /** 两次自动快照的最小间隔：约一天一次 */
    private static final long AUTO_INTERVAL_MS = 20L * 60 * 60 * 1000L;
    /** 单个附件上限，避免一次快照把存储撑爆 */
    private static final long MAX_FILE = 8L * 1024 * 1024;
    private static final long MAX_TOTAL = 80L * 1024 * 1024;
    private static final long MAX_JSON = 32L * 1024 * 1024;

    public static final class Entry {
        public File file;
        public long createdAt;
        public int notes;
        public int todos;
        public int countdowns;
        public int images;
        public int fonts;
        public long size;

        public String title() {
            return new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
                    .format(new Date(createdAt));
        }

        public String detail() {
            return "笔记 " + notes + " · 待办 " + todos + " · 倒数日 " + countdowns
                    + (images > 0 ? " · 图 " + images : "")
                    + (fonts > 0 ? " · 字体 " + fonts : "")
                    + " · " + sizeLabel(size);
        }

        public String fileName() {
            return file == null ? "" : file.getName();
        }
    }

    private BackupSnapshot() {
    }

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), "backups");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static String sizeLabel(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.0f KB", bytes / 1024f);
        return String.format(Locale.US, "%.1f MB", bytes / 1048576f);
    }

    // ================= 生成快照 =================

    public static Entry snapshot(Context c, String prefix) throws Exception {
        File target = new File(dir(c), prefix + stamp() + ".zip");
        Entry e = new Entry();
        e.file = target;
        e.createdAt = System.currentTimeMillis();

        NoteStore ns = NoteStore.get(c);
        TodoStore ts = TodoStore.get(c);
        CountdownStore cs = CountdownStore.get(c);
        ts.reload();
        cs.reloadSync();

        JSONArray notes = new JSONArray();
        for (Note n : ns.notesForScope(MoriFile.SCOPE_ALL)) {
            if (n != null) notes.put(n.toJson());
        }
        JSONArray todos = new JSONArray();
        for (Todo t : ts.getActive()) todos.put(t.toJson());
        for (Todo t : ts.getDone()) todos.put(t.toJson());
        JSONArray cds = new JSONArray();
        for (Countdown cd : cs.getAll()) cds.put(cd.toJson());

        e.notes = notes.length();
        e.todos = todos.length();
        e.countdowns = cds.length();

        long total = 0;
        String metaJson = null;
        File tmpZip = new File(target.getAbsolutePath() + ".tmp");
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(tmpZip))) {
            writeText(zos, "notes.json", notes.toString());
            writeText(zos, "todos.json", todos.toString());
            writeText(zos, "countdowns.json", cds.toString());

            File imgDir = new File(c.getFilesDir(), "images");
            File[] imgs = imgDir.listFiles();
            if (imgs != null) {
                Arrays.sort(imgs);
                for (File f : imgs) {
                    long before = total;
                    total = addFile(zos, "images/", f, total);
                    if (total > before) e.images++;
                }
            }
            File fDir = FontImporter.fontDir(c);
            File[] fonts = fDir == null ? null : fDir.listFiles();
            if (fonts != null) {
                Arrays.sort(fonts);
                for (File f : fonts) {
                    long before = total;
                    total = addFile(zos, "fonts/", f, total);
                    if (total > before) e.fonts++;
                }
            }

            JSONObject meta = new JSONObject();
            meta.put("version", 1);
            meta.put("createdAt", e.createdAt);
            meta.put("notes", e.notes);
            meta.put("todos", e.todos);
            meta.put("countdowns", e.countdowns);
            meta.put("images", e.images);
            meta.put("fonts", e.fonts);
            metaJson = meta.toString();
            writeText(zos, META, metaJson);
        }
        // 快照在私有目录里同样加密存放，避免加密了数据却留下明文备份
        try {
            CryptoStore.encryptFile(tmpZip, target);
            //noinspection ResultOfMethodCallIgnored
            tmpZip.delete();
        } catch (Exception enc) {
            // 加密不可用时退回明文 zip，保证备份本身不失败
            //noinspection ResultOfMethodCallIgnored
            tmpZip.renameTo(target);
        }
        // 旁挂元数据：只有条数与时间，列表显示不必解密整包
        try (FileOutputStream mo = new FileOutputStream(sidecar(target))) {
            mo.write(metaJson.getBytes("UTF-8"));
        } catch (Exception ignored) {
        }
        e.size = target.length();
        prune(c);
        return e;
    }

    /** 后台自动快照：不足一天或库里什么都没有时直接跳过 */
    public static boolean maybeAuto(Context c) {
        try {
            SharedPreferences p = c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            long last = p.getLong(K_LAST, 0L);
            if (System.currentTimeMillis() - last < AUTO_INTERVAL_MS) return false;
            CountdownStore cc = CountdownStore.get(c);
            cc.ensureLoaded();
            boolean empty = NoteStore.get(c).notesForScope(MoriFile.SCOPE_ALL).isEmpty()
                    && TodoStore.get(c).getActive().isEmpty()
                    && cc.getAll().isEmpty();
            if (empty) return false;
            snapshot(c, "auto-");
            p.edit().putLong(K_LAST, System.currentTimeMillis()).apply();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** 快照列表，按时间倒序 */
    public static List<Entry> list(Context c) {
        List<Entry> out = new ArrayList<>();
        File[] all = dir(c).listFiles();
        if (all == null) return out;
        Arrays.sort(all, Comparator.comparing(File::getName).reversed());
        for (File f : all) {
            if (!f.isFile() || !f.getName().endsWith(".zip")) continue;
            Entry e = readMeta(c, f);
            if (e != null) out.add(e);
        }
        return out;
    }

    /** 快照文件是加密存储的，读元数据前先解密到缓存 */
    private static File readable(Context c, File f) {
        try {
            File tmp = new File(c.getCacheDir(), "snap-" + f.getName() + "-" + f.lastModified() + ".zip");
            if (tmp.exists() && tmp.length() > 0) return tmp;
            CryptoStore.decryptFile(f, tmp);
            cleanOldSnaps(c, tmp);
            return tmp;
        } catch (Exception e) {
            return f;
        }
    }

    /** 缓存里只留当前这一个解密副本，别把整个备份目录搬到 cache */
    private static void cleanOldSnaps(Context c, File keep) {
        File[] fs = c.getCacheDir().listFiles();
        if (fs == null) return;
        for (File x : fs) {
            if (x.getName().startsWith("snap-") && !x.equals(keep)) {
                //noinspection ResultOfMethodCallIgnored
                x.delete();
            }
        }
    }

    /** 导出用：拿到可分享的明文 zip（解密到 cache/share） */
    public static File plainCopy(Context c, File f) throws Exception {
        File dir = new File(c.getCacheDir(), "share");
        if (!dir.exists()) dir.mkdirs();
        File out = new File(dir, "mori-backup-" + stamp() + ".zip");
        CryptoStore.decryptFile(f, out);
        return out;
    }

    private static Entry readMeta(Context c, File f) {
        File side = sidecar(f);
        String text = side.exists() ? readSmall(side) : null;
        if (text == null) {
            File zip = readable(c, f);
            try (ZipFile zf = new ZipFile(zip)) {
                ZipEntry ze = zf.getEntry(META);
                if (ze == null) return null;
                text = readText(zf, ze, 64 * 1024);
            } catch (Exception ignored) {
                return null;
            }
        }
        if (text == null) return null;
        try {
            JSONObject o = new JSONObject(text);
            Entry e = new Entry();
            e.file = f;
            e.createdAt = o.optLong("createdAt", f.lastModified());
            e.notes = o.optInt("notes", 0);
            e.todos = o.optInt("todos", 0);
            e.countdowns = o.optInt("countdowns", 0);
            e.images = o.optInt("images", 0);
            e.fonts = o.optInt("fonts", 0);
            e.size = f.length();
            return e;
        } catch (Exception e) {
            return null;
        }
    }

    /** 元数据旁挂文件：只存条数与时间，不含正文，列表无需解密整包 */
    private static File sidecar(File zip) {
        return new File(zip.getParentFile(), zip.getName() + ".meta");
    }

    private static String readSmall(File f) {
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[(int) Math.min(f.length(), 64 * 1024)];
            int n = in.read(buf);
            return n <= 0 ? null : new String(buf, 0, n, "UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    /** 只保留最近的 keepCount 份 */
    public static void prune(Context c) {
        List<Entry> all = list(c);
        final int keep = keepCount(c);
        for (int i = keep; i < all.size(); i++) {
            Entry e = all.get(i);
            if (e.file != null) {
                //noinspection ResultOfMethodCallIgnored
                sidecar(e.file).delete();
                //noinspection ResultOfMethodCallIgnored
                e.file.delete();
            }
        }
    }

    public static boolean delete(Entry e) {
        if (e == null || e.file == null) return false;
        //noinspection ResultOfMethodCallIgnored
        sidecar(e.file).delete();
        return e.file.delete();
    }

    // ================= 还原 =================

    /**
     * 从快照还原。还原前会先自动留一份当前状态（pre-restore-*）以便反悔。
     *
     * @return 可展示的结果文案
     */
    public static String restore(Context c, File zip) throws Exception {
        try {
            snapshot(c, "pre-restore-");
        } catch (Exception ignored) {
        }

        String notesJson = null;
        String todosJson = null;
        String cdsJson = null;
        File imgDir = new File(c.getFilesDir(), "images");
        if (!imgDir.exists()) imgDir.mkdirs();
        File fDir = FontImporter.fontDir(c);

        File zipFile = readable(c, zip);
        // 第一阶段：先解到临时目录，全部校验通过后再整体换入，避免半还原状态
        File tmp = new File(c.getCacheDir(), "restore-" + System.currentTimeMillis());
        File tmpImg = new File(tmp, "images");
        File tmpFont = new File(tmp, "fonts");
        //noinspection ResultOfMethodCallIgnored
        tmpImg.mkdirs();
        //noinspection ResultOfMethodCallIgnored
        tmpFont.mkdirs();
        try {
        try (ZipFile zf = new ZipFile(zipFile)) {
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry ze = en.nextElement();
                if (ze.isDirectory()) continue;
                String name = ze.getName();
                if ("notes.json".equals(name)) {
                    notesJson = readText(zf, ze, MAX_JSON);
                } else if ("todos.json".equals(name)) {
                    todosJson = readText(zf, ze, MAX_JSON);
                } else if ("countdowns.json".equals(name)) {
                    cdsJson = readText(zf, ze, MAX_JSON);
                } else if (name.startsWith("images/")) {
                    copyEntry(zf, ze, new File(tmpImg, safeName(name)));
                } else if (name.startsWith("fonts/") && fDir != null) {
                    copyEntry(zf, ze, new File(tmpFont, safeName(name)));
                }
            }
        }

        // 校验 JSON：任一份解析失败就在动现有数据之前抛出
        JSONArray notesArr = notesJson == null ? null : new JSONArray(notesJson);
        JSONArray todosArr = todosJson == null ? null : new JSONArray(todosJson);
        JSONArray cdsArr = cdsJson == null ? null : new JSONArray(cdsJson);
        // 第二阶段：校验通过，整体换入图片与字体
        copyDir(tmpImg, imgDir);
        if (fDir != null) {
            copyDir(tmpFont, fDir);
        }
        int nNotes = 0;
        int nTodos = 0;
        int nCds = 0;

        if (notesArr != null) {
            List<Note> list = new ArrayList<>();
            for (int i = 0; i < notesArr.length(); i++) {
                list.add(Note.fromJson(notesArr.getJSONObject(i)));
            }
            nNotes = NoteStore.get(c).importNotes(list, true);
        }
        if (todosArr != null) {
            TodoStore ts = TodoStore.get(c);
            ts.reload();
            for (int i = 0; i < todosArr.length(); i++) {
                ts.put(Todo.fromJson(todosArr.getJSONObject(i)));
                nTodos++;
            }
        }
        if (cdsArr != null) {
            CountdownStore cs = CountdownStore.get(c);
            cs.reloadSync();
            for (int i = 0; i < cdsArr.length(); i++) {
                cs.put(Countdown.fromJson(cdsArr.getJSONObject(i)));
                nCds++;
            }
        }
        Widgets.updateAll(c);
        prune(c);
        return "已还原：笔记 " + nNotes + " · 待办 " + nTodos + " · 倒数日 " + nCds;
        } finally {
            deleteTree(tmp);
        }
    }

    // ================= 工具 =================

    private static String stamp() {
        return new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
    }

    private static String safeName(String entryName) {
        String n = entryName;
        int i = n.lastIndexOf('/');
        if (i >= 0) n = n.substring(i + 1);
        return n.replace("..", "_");
    }

    private static long addFile(ZipOutputStream zos, String prefix, File f, long total)
            throws Exception {
        if (f == null || !f.isFile()) return total;
        long len = f.length();
        if (len <= 0 || len > MAX_FILE || total + len > MAX_TOTAL) return total;
        ZipEntry ze = new ZipEntry(prefix + f.getName());
        ze.setTime(f.lastModified());
        zos.putNextEntry(ze);
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) zos.write(buf, 0, n);
        }
        zos.closeEntry();
        return total + len;
    }

    private static void writeText(ZipOutputStream zos, String name, String text) throws Exception {
        ZipEntry ze = new ZipEntry(name);
        ze.setTime(System.currentTimeMillis());
        zos.putNextEntry(ze);
        zos.write(text.getBytes("UTF-8"));
        zos.closeEntry();
    }

    private static String readText(ZipFile zf, ZipEntry ze, long limit) {
        if (ze.getSize() > limit) return null;
        try (InputStream in = zf.getInputStream(ze)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            long read = 0;
            while ((n = in.read(buf)) > 0) {
                read += n;
                if (read > limit) return null;
                bos.write(buf, 0, n);
            }
            return new String(bos.toByteArray(), "UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    private static void copyEntry(ZipFile zf, ZipEntry ze, File target) {
        if (target == null) return;
        try {
            if (target.exists() && target.length() == ze.getSize()) return;
            File parent = target.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            try (InputStream in = zf.getInputStream(ze);
                 FileOutputStream out = new FileOutputStream(target)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            target.setLastModified(ze.getTime());
        } catch (Exception ignored) {
        }
    }

    /** 把 src 目录下的文件逐个拷到 dst，同名覆盖。 */
    private static void copyDir(File src, File dst) {
        if (src == null || dst == null) return;
        File[] list = src.listFiles();
        if (list == null) return;
        if (!dst.exists()) dst.mkdirs();
        for (File f : list) {
            if (!f.isFile()) continue;
            File fout = new File(dst, f.getName());
            try (FileInputStream in = new FileInputStream(f);
                 FileOutputStream os = new FileOutputStream(fout)) {
                byte[] buf = new byte[16384];
                int r;
                while ((r = in.read(buf)) > 0) os.write(buf, 0, r);
            } catch (Exception ignored) {
            }
        }
    }

    /** 递归删除临时目录。 */
    private static void deleteTree(File f) {
        if (f == null || !f.exists()) return;
        File[] list = f.listFiles();
        if (list != null) {
            for (File cc : list) deleteTree(cc);
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}

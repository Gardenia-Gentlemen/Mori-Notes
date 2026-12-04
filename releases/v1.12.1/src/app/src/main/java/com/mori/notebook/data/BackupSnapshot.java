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

    /** 自动 + 手动快照一共保留的份数 */
    public static final int KEEP = 7;

    private static final String META = "meta.json";
    private static final String PREF = "backup_prefs";
    private static final String K_LAST = "last_auto_at";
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
        cs.reload();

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
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(target))) {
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
            writeText(zos, META, meta.toString());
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
            boolean empty = NoteStore.get(c).notesForScope(MoriFile.SCOPE_ALL).isEmpty()
                    && TodoStore.get(c).getActive().isEmpty()
                    && CountdownStore.get(c).getAll().isEmpty();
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
            Entry e = readMeta(f);
            if (e != null) out.add(e);
        }
        return out;
    }

    private static Entry readMeta(File f) {
        try (ZipFile zf = new ZipFile(f)) {
            ZipEntry ze = zf.getEntry(META);
            if (ze == null) return null;
            String text = readText(zf, ze, 64 * 1024);
            if (text == null) return null;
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

    /** 只保留最近的 KEEP 份 */
    private static void prune(Context c) {
        List<Entry> all = list(c);
        for (int i = KEEP; i < all.size(); i++) {
            Entry e = all.get(i);
            if (e.file != null) e.file.delete();
        }
    }

    public static boolean delete(Entry e) {
        return e != null && e.file != null && e.file.delete();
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

        try (ZipFile zf = new ZipFile(zip)) {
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
                    copyEntry(zf, ze, new File(imgDir, safeName(name)));
                } else if (name.startsWith("fonts/") && fDir != null) {
                    copyEntry(zf, ze, new File(fDir, safeName(name)));
                }
            }
        }

        int nNotes = 0;
        int nTodos = 0;
        int nCds = 0;

        if (notesJson != null) {
            List<Note> list = new ArrayList<>();
            JSONArray arr = new JSONArray(notesJson);
            for (int i = 0; i < arr.length(); i++) {
                list.add(Note.fromJson(arr.getJSONObject(i)));
            }
            nNotes = NoteStore.get(c).importNotes(list, true);
        }
        if (todosJson != null) {
            TodoStore ts = TodoStore.get(c);
            ts.reload();
            JSONArray arr = new JSONArray(todosJson);
            for (int i = 0; i < arr.length(); i++) {
                ts.put(Todo.fromJson(arr.getJSONObject(i)));
                nTodos++;
            }
        }
        if (cdsJson != null) {
            CountdownStore cs = CountdownStore.get(c);
            cs.reload();
            JSONArray arr = new JSONArray(cdsJson);
            for (int i = 0; i < arr.length(); i++) {
                cs.put(Countdown.fromJson(arr.getJSONObject(i)));
                nCds++;
            }
        }
        Widgets.updateAll(c);
        prune(c);
        return "已还原：笔记 " + nNotes + " · 待办 " + nTodos + " · 倒数日 " + nCds;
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
}

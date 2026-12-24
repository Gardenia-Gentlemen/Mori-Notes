/*
 * 倒数日存储。
 *
 * 参考自 TimeTrace (https://github.com/KIPPUDESU/KIPPU_Trace)
 * Copyright (c) 2026 切符
 * 依据 MIT License 使用，许可全文见项目根目录 LICENSE-KIPPU_Trace。
 */
package com.mori.notebook.data;

import com.mori.notebook.util.CountdownAlarm;
import com.mori.notebook.util.UiPrefs;

import android.content.Context;
import android.net.Uri;

import org.json.JSONArray;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 倒数日存储：独立 countdowns.json，跟随「设置」里选择的存储目录。
 */
public class CountdownStore {

    private static CountdownStore instance;

    private final Context app;
    private final File defaultFile;
    private final List<Countdown> items = new CopyOnWriteArrayList<>();
    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    /** 单线程写盘队列：所有落盘串行执行，不占用主线程 */
    private final java.util.concurrent.ExecutorService io =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "countdown-write");
                t.setDaemon(true);
                return t;
            });
    private final Runnable writer = new Runnable() {
        @Override
        public void run() {
            pending = false;
            writeNow();
        }
    };
    /** 防抖计时器到点后，把写任务丢给 io 线程 */
    private final Runnable enqueue = new Runnable() {
        @Override
        public void run() {
            io.execute(writer);
        }
    };
    /** 保护 items 的加载与合并：后台加载不能把刚保存的条目清掉 */
    private final Object lock = new Object();
    /** 内存里是否有磁盘尚未落盘的改动（决定加载时是否合并） */
    private volatile boolean mutated;
    /** 变更版本号：只有写盘成功且期间没有新变更，才允许清掉 mutated */
    private final java.util.concurrent.atomic.AtomicLong version = new java.util.concurrent.atomic.AtomicLong();
    /** 写入防抖：短时间内多次变更只落盘一次 */
    private volatile boolean pending;
    private volatile boolean loaded;
    private final List<Runnable> afters = new java.util.ArrayList<>();
    /** 重新加载完成后的回调（列表页据此刷新） */
    private final List<Runnable> reloadListeners = new CopyOnWriteArrayList<>();
    public void addReloadListener(Runnable r) {
        if (r != null && !reloadListeners.contains(r)) reloadListeners.add(r);
    }
    public void removeReloadListener(Runnable r) {
        if (r != null) reloadListeners.remove(r);
    }
    private CountdownStore(Context context) {
        app = context;
        defaultFile = new File(context.getFilesDir(), StoreFile.NAME_COUNTDOWN);
        // 读盘 + AES 解密 + JSON 解析放后台，避免首帧白屏
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    loadSync();
                } finally {
                    loaded = true;
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            fireLoaded();
                        }
                    });
                }
            }
        }, "countdown-load").start();
    }
    /** 数据是否已从磁盘读入 */
    public boolean isLoaded() {
        return loaded;
    }
    /** 已加载则立刻在主线程执行，否则加载完后执行 */
    public void postLoaded(Runnable r) {
        if (r == null) return;
        boolean go;
        synchronized (afters) {
            go = loaded;
            if (!go) afters.add(r);
        }
        if (go) ui.post(r);
    }
    private void fireLoaded() {
        List<Runnable> list;
        synchronized (afters) {
            list = new java.util.ArrayList<>(afters);
            afters.clear();
        }
        for (Runnable r : list) {
            try {
                r.run();
            } catch (Exception ignored) {
            }
        }
        for (Runnable r : reloadListeners) {
            try {
                r.run();
            } catch (Exception ignored) {
            }
        }
    }

    public static synchronized CountdownStore get(Context context) {
        if (instance == null) {
            instance = new CountdownStore(context.getApplicationContext());
        }
        return instance;
    }

    private Uri tree() {
        return UiPrefs.getTreeUri(app);
    }

    /** 同步重新加载（数据层/后台线程使用） */
    public void reloadSync() {
        loaded = false;
        loadSync();
        loaded = true;
        ui.post(new Runnable() {
            @Override
            public void run() {
                fireLoaded();
            }
        });
    }

    /** 若尚未加载完成则同步阻塞加载一次（详情页/一次性读取用） */
    public void ensureLoaded() {
        if (!loaded) reloadSync();
    }

    /** 后台重新加载（切换存储目录后） */
    public void reload() {
        mutated = false;
        loaded = false;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    loadSync();
                } finally {
                    loaded = true;
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            fireLoaded();
                        }
                    });
                }
            }
        }, "countdown-reload").start();
    }

    private void loadSync() {
        java.util.List<Countdown> disk = new ArrayList<>();
        Uri tree = tree();
        String text = null;
        try {
            if (tree != null) {
                text = StoreFile.read(app, tree, StoreFile.NAME_COUNTDOWN);
            } else {
                text = LocalStore.readText(defaultFile);
            }
        } catch (Exception ignored) {
        }
        boolean changed = false;
        long today = CountdownTime.today();
        if (text != null && !text.trim().isEmpty()) {
            try {
                JSONArray arr = new JSONArray(text);
                for (int i = 0; i < arr.length(); i++) {
                    Countdown c = Countdown.fromJson(arr.getJSONObject(i));
                    if (CountdownTime.advance(c, today)) changed = true;
                    disk.add(c);
                }
            } catch (Exception ignored) {
            }
        }
        synchronized (lock) {
            if (mergeLoaded(items, disk, mutated)) changed = true;
        }
        if (changed) io.execute(writer);
        purgeExpired();
    }
    /**
     * 把磁盘数据合并进内存列表。
     *
     * @param mutated 内存里是否有尚未落盘的改动（刚新建/编辑过）
     * @return 是否给条目补了排序号（需要回写磁盘）
     */
    static boolean mergeLoaded(List<Countdown> items, List<Countdown> disk, boolean mutated) {
        if (mutated) {
            // 内存更新更可信：只补磁盘独有的条目，不覆盖内存里尚未落盘的改动
            for (Countdown c : disk) {
                boolean exists = false;
                for (Countdown e : items) {
                    if (e.id.equals(c.id)) {
                        exists = true;
                        break;
                    }
                }
                if (!exists) items.add(c);
            }
        } else {
            items.clear();
            items.addAll(disk);
        }
        boolean changed = false;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).sortIndex < 0) {
                items.get(i).sortIndex = i;
                changed = true;
            }
        }
        return changed;
    }

    /** 防抖保存：300ms 内的多次变更只落盘一次 */
    public void save() {
        version.incrementAndGet();
        mutated = true;
        pending = true;
        ui.removeCallbacks(enqueue);
        ui.postDelayed(enqueue, 300L);
    }

    /** 立即落盘（页面 onPause/onStop 时调用，防丢数据） */
    public void flush() {
        if (!pending) return;
        pending = false;
        ui.removeCallbacks(enqueue);
        io.execute(writer);
    }

    private void writeNow() {
        long snapshot = version.get();
        JSONArray arr = new JSONArray();
        for (Countdown c : items) arr.put(c.toJson());
        String data = arr.toString();
        try {
            Uri tree = tree();
            if (tree != null) {
                StoreFile.write(app, tree, StoreFile.NAME_COUNTDOWN, data);
            } else {
                LocalStore.writeText(defaultFile, data);
            }
            // 落盘成功且这份数据已包含全部内存改动：之后的加载可以正常覆盖内存
            synchronized (lock) {
                if (version.get() == snapshot) mutated = false;
            }
        } catch (Exception ignored) {
        }
    }

    /** 排序：置顶优先；其后按手动序号；序号相同再按日期规则。 */
    public List<Countdown> getAll() {
        long today = CountdownTime.today();
        List<Countdown> copy = new ArrayList<>();
        for (Countdown c : items) {
            if (!c.inTrash()) copy.add(c);
        }
        Collections.sort(copy, (a, b) -> {
            if (a.pinned != b.pinned) return a.pinned ? -1 : 1;
            if (a.sortIndex != b.sortIndex) return Integer.compare(a.sortIndex, b.sortIndex);
            boolean pa = CountdownTime.dayDiff(a.date, today) < 0;
            boolean pb = CountdownTime.dayDiff(b.date, today) < 0;
            if (pa != pb) return pa ? 1 : -1;
            if (pa) return Long.compare(b.date, a.date);
            if (a.date != b.date) return Long.compare(a.date, b.date);
            return Long.compare(a.createdAt, b.createdAt);
        });
        return copy;
    }

    public int size() {
        return items.size();
    }

    public Countdown find(String id) {
        for (Countdown c : items) if (c.id.equals(id)) return c;
        return null;
    }

    public void put(Countdown c) {
        if (c == null) return;
        Countdown existing = find(c.id);
        if (existing != null) {
            existing.title = c.title;
            existing.note = c.note;
            existing.date = c.date;
            existing.mode = c.mode;
            existing.pinned = c.pinned;
            existing.annivType = c.annivType;
            existing.customDays = c.customDays;
            existing.annivMessage = c.annivMessage;
            existing.showYear = c.showYear;
            existing.showMonth = c.showMonth;
            existing.showWeek = c.showWeek;
            existing.repeatType = c.repeatType;
            existing.repeatAnchorDate = c.repeatAnchorDate;
            existing.repeatInterval = c.repeatInterval;
            existing.bgUri = c.bgUri;
            existing.sortIndex = c.sortIndex;
            existing.dayStartHour = c.dayStartHour;
            existing.cardMask = c.cardMask;
            existing.remindDays = c.remindDays;
            existing.remindDaysList = c.remindDaysList == null
                    ? new int[0] : c.remindDaysList.clone();
            existing.remindHour = c.remindHour;
            existing.remindMinute = c.remindMinute;
        } else {
            if (c.sortIndex < 0) c.sortIndex = maxIndex() + 1;
            items.add(c);
        }
        save();
        CountdownAlarm.schedule(app, existing != null ? existing : c);
    }
    private int maxIndex() {
        int max = -1;
        for (Countdown c : items) if (c.sortIndex > max) max = c.sortIndex;
        return max;
    }

    /** 按给定顺序写回手动序号并保存。 */
    public void saveOrder(List<Countdown> ordered) {
        if (ordered == null) return;
        int i = 0;
        for (Countdown c : ordered) {
            if (c == null) continue;
            Countdown e = find(c.id);
            if (e != null) e.sortIndex = i;
            i++;
        }
        save();
    }

    public void setPinned(String id, boolean pinned) {
        Countdown c = find(id);
        if (c == null) return;
        c.pinned = pinned;
        save();
    }

    /** 软删除：移入回收站。 */
    public void delete(String id) {
        Countdown c = find(id);
        if (c != null && !c.inTrash()) c.deletedAt = System.currentTimeMillis();
        if (c != null) CountdownAlarm.cancel(app, id);
        save();
        purgeExpired();
    }

    /** 批量软删除：移入回收站。 */
    public int deleteBatch(List<String> ids) {
        if (ids == null || ids.isEmpty()) return 0;
        long now = System.currentTimeMillis();
        int n = 0;
        for (Countdown c : items) {
            if (c.inTrash()) continue;
            if (ids.contains(c.id)) {
                c.deletedAt = now;
                CountdownAlarm.cancel(app, c.id);
                n++;
            }
        }
        save();
        purgeExpired();
        return n;
    }

    // ================= 回收站（与笔记回收站完全独立） =================

    /** 回收站保留天数。 */
    public static final long TRASH_KEEP_MS = 10L * 24 * 60 * 60 * 1000;

    public Countdown findIncludingTrash(String id) {
        return find(id);
    }

    /** 回收站列表，按删除时间倒序。 */
    public List<Countdown> getTrash() {
        List<Countdown> copy = new ArrayList<>();
        for (Countdown c : items) {
            if (c.inTrash()) copy.add(c);
        }
        Collections.sort(copy, (a, b) -> Long.compare(b.deletedAt, a.deletedAt));
        return copy;
    }

    public long trashRemainMs(Countdown c) {
        if (c == null || c.deletedAt <= 0L) return 0L;
        long left = c.deletedAt + TRASH_KEEP_MS - System.currentTimeMillis();
        return Math.max(0L, left);
    }

    /** 回收站最多保留条数，超出时丢弃最早删除的。 */
    public static final int TRASH_MAX = 100;
    /** 清理过期的回收站条目，并把超出上限的最旧条目丢掉。 */
    public void purgeExpired() {
        long now = System.currentTimeMillis();
        boolean changed = items.removeIf(c -> c.inTrash() && now - c.deletedAt >= TRASH_KEEP_MS);
        List<Countdown> trash = new ArrayList<>();
        for (Countdown c : items) if (c.inTrash()) trash.add(c);
        if (trash.size() > TRASH_MAX) {
            Collections.sort(trash, (a, b) -> Long.compare(b.deletedAt, a.deletedAt));
            for (int i = TRASH_MAX; i < trash.size(); i++) {
                if (items.remove(trash.get(i))) changed = true;
            }
        }
        if (changed) save();
    }

    public void restore(String id) {
        Countdown c = find(id);
        if (c == null || !c.inTrash()) return;
        c.deletedAt = 0L;
        save();
        CountdownAlarm.schedule(app, c);
    }

    public void deleteForever(String id) {
        if (items.removeIf(c -> c.id.equals(id))) save();
    }

    public int clearTrash() {
        int before = items.size();
        items.removeIf(Countdown::inTrash);
        int removed = before - items.size();
        if (removed > 0) save();
        return removed;
    }
}

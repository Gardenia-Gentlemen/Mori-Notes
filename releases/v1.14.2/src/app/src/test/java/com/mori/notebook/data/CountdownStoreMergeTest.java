package com.mori.notebook.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * CountdownStore 磁盘加载合并逻辑的单测（不依赖 Android 框架）。
 *
 * 回归场景：新建倒数日后在 300ms 防抖落盘前回到列表，后台加载不能把内存里的新条目清掉。
 */
class CountdownStoreMergeTest {

    private static Countdown item(String id) {
        Countdown c = new Countdown();
        c.id = id;
        return c;
    }

    @Test
    void keepsUnsavedMemoryItemWhenMutated() {
        Countdown fresh = item("new-1");
        List<Countdown> items = new ArrayList<>();
        items.add(fresh);

        List<Countdown> disk = new ArrayList<>();
        disk.add(item("old-1"));

        boolean changed = CountdownStore.mergeLoaded(items, disk, true);

        assertEquals(2, items.size());
        assertSame(fresh, items.get(0));
        assertEquals("old-1", items.get(1).id);
        assertTrue(changed, "补排序号应回报需要回写");
    }

    @Test
    void doesNotDuplicateWhenDiskAndMemoryShareId() {
        List<Countdown> items = new ArrayList<>();
        items.add(item("same"));
        List<Countdown> disk = new ArrayList<>();
        disk.add(item("same"));

        CountdownStore.mergeLoaded(items, disk, true);

        assertEquals(1, items.size());
        assertEquals("same", items.get(0).id);
    }

    @Test
    void overwritesMemoryWhenNotMutated() {
        List<Countdown> items = new ArrayList<>();
        items.add(item("gone"));
        List<Countdown> disk = new ArrayList<>();
        disk.add(item("disk-1"));

        CountdownStore.mergeLoaded(items, disk, false);

        assertEquals(1, items.size());
        assertEquals("disk-1", items.get(0).id);
    }

    @Test
    void fillsSortIndexOnlyForUnsortedItems() {
        List<Countdown> items = new ArrayList<>();
        Countdown kept = item("a");
        kept.sortIndex = 7;
        items.add(kept);
        items.add(item("b"));

        boolean changed = CountdownStore.mergeLoaded(items, new ArrayList<>(), true);

        assertTrue(changed);
        assertEquals(7, items.get(0).sortIndex);
        assertEquals(1, items.get(1).sortIndex);
    }

    @Test
    void reportsNoChangeWhenNothingToFix() {
        List<Countdown> items = new ArrayList<>();
        Countdown a = item("a");
        a.sortIndex = 0;
        items.add(a);
        List<Countdown> disk = new ArrayList<>();
        Countdown b = item("b");
        b.sortIndex = 3;
        disk.add(b);

        boolean changed = CountdownStore.mergeLoaded(items, disk, true);

        assertFalse(changed);
        assertEquals(2, items.size());
    }
}

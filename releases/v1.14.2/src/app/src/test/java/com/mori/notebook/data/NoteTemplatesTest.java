package com.mori.notebook.data;

import com.mori.notebook.util.NoteTemplates;
import com.mori.notebook.util.TextSearch;

import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** v1.14：勾选项解析 / 待办转笔记 / 分享标题 / 查找替换 */
public class NoteTemplatesTest {

    @Test
    public void sharedTitlePrefersSubject() {
        assertEquals("主题", NoteTemplates.sharedTitle("主题", "正文第一行"));
        assertEquals("", NoteTemplates.sharedTitle(null, "  \n "));
        assertEquals("正文第一行", NoteTemplates.sharedTitle("", "\n正文第一行\n第二行"));
        String longLine = "一二三四五六七八九十一二三四五六七八九十一二三四五六七八九十";
        assertTrue(NoteTemplates.sharedTitle(null, longLine).length() <= 24);
    }

    @Test
    public void templateTitleAndContent() {
        long now = 0L;
        assertEquals("", NoteTemplates.title(NoteTemplates.NONE, now));
        assertEquals("", NoteTemplates.content(NoteTemplates.NONE, now));
        assertEquals("《书名》读书笔记", NoteTemplates.title(NoteTemplates.BOOK, now));
        assertFalse(NoteTemplates.content(NoteTemplates.DIARY, now).isEmpty());
        assertFalse(NoteTemplates.content(NoteTemplates.WEEKLY, now).isEmpty());
        assertTrue(NoteTemplates.content(NoteTemplates.MEETING, now).contains("#"));
    }

    @Test
    public void searchIgnoreCase() {
        String body = "Hello mori, MORI notes";
        assertEquals(0, TextSearch.indexOf(body, "hello", 0));
        assertEquals(6, TextSearch.indexOf(body, "MORI", 1));
        assertEquals(12, TextSearch.lastIndexOf(body, "mori", body.length()));
        assertEquals(2, TextSearch.count(body, "mori"));
        assertEquals(-1, TextSearch.indexOf(body, "zzz", 0));
        assertEquals(0, TextSearch.count(body, ""));
    }

    @Test
    public void replaceAllIgnoreCase() {
        int[] c = new int[1];
        String out = TextSearch.replaceAll("aaAbAA", "a", "Z", c);
        assertEquals("ZZZbZZ", out);
        assertEquals(5, c[0]);
    }
}

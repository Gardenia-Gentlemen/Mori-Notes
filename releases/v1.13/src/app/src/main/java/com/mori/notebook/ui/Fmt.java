package com.mori.notebook.ui;

import com.mori.notebook.data.MoriFile;

import java.io.File;
import java.io.FileInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Locale;
import java.util.TimeZone;

/** 设置页用到的纯格式化工具（从 SettingsFragment 抽出）。 */
final class Fmt {
    private Fmt() {
    }

    static String percent(float v) {
        return Math.round(v * 100) + "%";
    }

    /** GMT±HH:mm 形式的偏移标签。 */
    static String offsetLabel(String id) {
        int off = TimeZone.getTimeZone(id).getOffset(System.currentTimeMillis()) / 60000;
        int abs = Math.abs(off);
        return String.format(Locale.CHINA, "GMT%s%02d:%02d",
                off < 0 ? "-" : "+", abs / 60, abs % 60);
    }

    static byte[] readBytes(File f) {
        if (f == null || !f.isFile()) return null;
        try (FileInputStream in = new FileInputStream(f);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    /** 备份内容摘要文案 */
    static String describe(MoriFile.Content c) {
        StringBuilder sb = new StringBuilder();
        if (!c.notes.isEmpty()) sb.append(c.notes.size()).append(" 条笔记");
        if (!c.countdowns.isEmpty()) {
            if (sb.length() > 0) sb.append("、");
            sb.append(c.countdowns.size()).append(" 个倒数日");
        }
        if (!c.todos.isEmpty()) {
            if (sb.length() > 0) sb.append("、");
            sb.append(c.todos.size()).append(" 条待办");
        }
        if (!c.fonts.isEmpty()) {
            if (sb.length() > 0) sb.append("、");
            sb.append(c.fonts.size()).append(" 个字体");
        }
        return sb.toString();
    }
}

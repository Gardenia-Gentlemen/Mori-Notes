package com.mori.notebook.util;

/** v1.14：笔记内查找与替换用的纯文本检索（忽略大小写，纯 Java）。 */
public final class TextSearch {

    private TextSearch() {
    }

    /** 从 from 向后找，找不到返回 -1 */
    public static int indexOf(String body, String key, int from) {
        if (body == null || key == null || key.isEmpty()) return -1;
        int limit = body.length() - key.length();
        int start = Math.max(0, from);
        for (int i = start; i <= limit; i++) {
            if (body.regionMatches(true, i, key, 0, key.length())) return i;
        }
        return -1;
    }

    /** 从 from 向前找（含 from），找不到返回 -1 */
    public static int lastIndexOf(String body, String key, int from) {
        if (body == null || key == null || key.isEmpty()) return -1;
        int limit = body.length() - key.length();
        int start = Math.min(from, limit);
        for (int i = start; i >= 0; i--) {
            if (body.regionMatches(true, i, key, 0, key.length())) return i;
        }
        return -1;
    }

    /** 出现次数 */
    public static int count(String body, String key) {
        if (body == null || key == null || key.isEmpty()) return 0;
        int c = 0;
        int i = 0;
        while (true) {
            int p = indexOf(body, key, i);
            if (p < 0) break;
            c++;
            i = p + key.length();
        }
        return c;
    }

    /** 全部替换；countOut[0] 回传替换次数（可为 null） */
    public static String replaceAll(String body, String key, String rep, int[] countOut) {
        if (countOut != null && countOut.length > 0) countOut[0] = 0;
        if (body == null) return "";
        if (key == null || key.isEmpty()) return body;
        StringBuilder sb = new StringBuilder();
        int i = 0;
        int c = 0;
        int p;
        while ((p = indexOf(body, key, i)) >= 0) {
            sb.append(body, i, p).append(rep == null ? "" : rep);
            i = p + key.length();
            c++;
        }
        sb.append(body, i, body.length());
        if (countOut != null && countOut.length > 0) countOut[0] = c;
        return sb.toString();
    }
}

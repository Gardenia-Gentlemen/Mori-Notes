package com.mori.notebook.util;

import com.mori.notebook.data.MoriFile;
import com.mori.notebook.data.Note;
import com.mori.notebook.data.NoteStore;
import com.mori.notebook.ui.MindActivity;
import com.mori.notebook.ui.NoteEditActivity;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.ImageSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.UnderlineSpan;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 轻量 Markdown 渲染：标题、粗斜体、删除线、行内/块代码、列表、待办、引用、分割线、链接、图片占位。 */
public class MarkdownRenderer {

    private static final int GRAY = 0xFF6E6E73;
    private static final int LINK = 0xFF6750A4;
    private static final int CODE_BG = 0x1F6750A4;

    private static final Pattern HEADING = Pattern.compile("^(#{1,6})\\s+(.*)$");
    private static final Pattern BULLET = Pattern.compile("^[-*+]\\s+(.*)$");
    private static final Pattern CHECKBOX = Pattern.compile("^[-*+]\\s+\\[( |x|X)\\]\\s*(.*)$");
    private static final Pattern NUM = Pattern.compile("^(\\d+)[.)]\\s+(.*)$");
    private static final Pattern IMG = Pattern.compile("^!\\[([^\\]]*)\\]\\((.+)\\)$");
    private static final Pattern HR = Pattern.compile("^(-{3,}|\\*{3,}|_{3,})$");

    public static CharSequence render(String md) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        if (md == null) return out;
        String[] lines = md.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        boolean inCode = false;
        StringBuilder code = new StringBuilder();

        for (int li = 0; li < lines.length; li++) {
            String line = lines[li];
            String t = line.trim();
            if (t.startsWith("```")) {
                if (inCode) {
                    appendCode(out, code.toString());
                    code.setLength(0);
                    inCode = false;
                } else {
                    inCode = true;
                }
                continue;
            }
            if (inCode) {
                code.append(line).append('\n');
                continue;
            }
            if (t.isEmpty()) {
                out.append("\n");
                continue;
            }
            Matcher im = IMG.matcher(t);
            if (im.matches() && appendImage(out, im.group(2))) {
                out.append('\n');
                continue;
            }
            if (isTableStart(lines, li)) {
                int end = li;
                while (end + 1 < lines.length && lines[end + 1].trim().startsWith("|")) end++;
                int s0 = out.length();
                out.append(tableRow(lines[li])).append('\n');
                int e0 = out.length() - 1;
                out.setSpan(new StyleSpan(Typeface.BOLD), s0, e0, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(LINK), s0, e0, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                for (int k = li + 2; k <= end; k++) {
                    out.append(tableRow(lines[k])).append('\n');
                }
                out.append('\n');
                li = end;
                continue;
            }
            if (HR.matcher(t).matches()) {
                int s = out.length();
                out.append("──────────────\n");
                out.setSpan(new ForegroundColorSpan(GRAY), s, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                continue;
            }
            Matcher h = HEADING.matcher(t);
            if (h.matches()) {
                int level = h.group(1).length();
                int s = out.length();
                out.append(h.group(2)).append('\n');
                int e = out.length() - 1;
                out.setSpan(new StyleSpan(Typeface.BOLD), s, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new RelativeSizeSpan(sizeFor(level)), s, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                continue;
            }
            if (t.startsWith(">")) {
                int s = out.length();
                out.append(t.substring(1).trim()).append('\n');
                int e = out.length() - 1;
                out.setSpan(new StyleSpan(Typeface.ITALIC), s, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(GRAY), s, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                continue;
            }
            Matcher cb = CHECKBOX.matcher(t);
            if (cb.matches()) {
                boolean done = !cb.group(1).trim().isEmpty();
                out.append(done ? "☑  " : "☐  ");
                inline(out, cb.group(2));
                out.append('\n');
                continue;
            }
            Matcher b = BULLET.matcher(t);
            if (b.matches()) {
                out.append("•  ");
                inline(out, b.group(1));
                out.append('\n');
                continue;
            }
            Matcher n = NUM.matcher(t);
            if (n.matches()) {
                out.append(n.group(1)).append(".  ");
                inline(out, n.group(2));
                out.append('\n');
                continue;
            }
            inline(out, t);
            out.append('\n');
        }
        if (inCode && code.length() > 0) appendCode(out, code.toString());
        return out;
    }

    /** 表格起始：本行以 | 开头且下一行是分隔行 */
    private static boolean isTableStart(String[] lines, int i) {
        if (lines == null || i < 0 || i + 1 >= lines.length) return false;
        String cur = lines[i].trim();
        if (!cur.startsWith("|") || cur.length() < 2) return false;
        return isTableSep(lines[i + 1].trim());
    }

    /** 表格分隔行：只含 | - : 空格，且至少有 '-' */
    private static boolean isTableSep(String s) {
        if (s == null || s.isEmpty() || s.indexOf('-') < 0) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '|' && c != '-' && c != ':' && c != ' ') return false;
        }
        return true;
    }

    /** 一行 | a | b | 转成 a │ b */
    private static String tableRow(String line) {
        String t = line.trim();
        if (t.startsWith("|")) t = t.substring(1);
        if (t.endsWith("|")) t = t.substring(0, t.length() - 1);
        String[] cells = t.split("\\|", -1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) sb.append(" │ ");
            sb.append(cells[i].trim());
        }
        return sb.toString();
    }

    private static float sizeFor(int level) {
        switch (level) {
            case 1: return 1.7f;
            case 2: return 1.45f;
            case 3: return 1.25f;
            case 4: return 1.12f;
            case 5: return 1.04f;
            default: return 1.0f;
        }
    }

    /** 将本地图片插入为 ImageSpan，成功返回 true。 */
    private static boolean appendImage(SpannableStringBuilder out, String target) {
        try {
            String path = target.trim();
            if (path.startsWith("<") && path.endsWith(">")) path = path.substring(1, path.length() - 1);
            if (path.startsWith("file://")) path = android.net.Uri.parse(path).getPath();
            if (path.startsWith(String.valueOf((char)34)) && path.endsWith(String.valueOf((char)34))) path = path.substring(1, path.length() - 1);
            java.io.File f = new java.io.File(path);
            if (!f.exists() || !f.isFile()) return false;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, o);
            int sample = 1;
            while (o.outWidth / sample > 1600) sample *= 2;
            o.inJustDecodeBounds = false;
            o.inSampleSize = sample;
            Bitmap bmp = BitmapFactory.decodeFile(path, o);
            if (bmp == null) return false;
            int w = bmp.getWidth();
            int h = bmp.getHeight();
            int maxW = 720;
            if (w > maxW) {
                int nh = Math.max(1, (int) (h * (maxW / (float) w)));
                bmp = Bitmap.createScaledBitmap(bmp, maxW, nh, true);
                w = maxW;
                h = nh;
            }
            BitmapDrawable d = new BitmapDrawable(android.content.res.Resources.getSystem(), bmp);
            d.setBounds(0, 0, w, h);
            int s0 = out.length();
            out.append(" ");
            out.setSpan(new ImageSpan(d, ImageSpan.ALIGN_BOTTOM), s0, s0 + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    private static void appendCode(SpannableStringBuilder out, String code) {
        int s = out.length();
        out.append(code);
        int e = out.length();
        out.setSpan(new TypefaceSpan("monospace"), s, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.setSpan(new BackgroundColorSpan(CODE_BG), s, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.setSpan(new RelativeSizeSpan(0.92f), s, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.append('\n');
    }

    private static void inline(SpannableStringBuilder out, String text) {
        int i = 0;
        int n = text.length();
        while (i < n) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < n) {
                out.append(text.charAt(i + 1));
                i += 2;
                continue;
            }
            if (text.startsWith("**", i)) {
                int end = text.indexOf("**", i + 2);
                if (end > 0) {
                    int s = out.length();
                    out.append(text, i + 2, end);
                    out.setSpan(new StyleSpan(Typeface.BOLD), s, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 2;
                    continue;
                }
            }
            if (text.startsWith("~~", i)) {
                int end = text.indexOf("~~", i + 2);
                if (end > 0) {
                    int s = out.length();
                    out.append(text, i + 2, end);
                    out.setSpan(new StrikethroughSpan(), s, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 2;
                    continue;
                }
            }
            if (c == '`') {
                int end = text.indexOf('`', i + 1);
                if (end > 0) {
                    int s = out.length();
                    out.append(text, i + 1, end);
                    out.setSpan(new TypefaceSpan("monospace"), s, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new BackgroundColorSpan(CODE_BG), s, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 1;
                    continue;
                }
            }
            if (c == '*') {
                int end = text.indexOf('*', i + 1);
                if (end > i + 1) {
                    int s = out.length();
                    out.append(text, i + 1, end);
                    out.setSpan(new StyleSpan(Typeface.ITALIC), s, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 1;
                    continue;
                }
            }
            if (text.startsWith("![", i)) {
                int close = text.indexOf("](", i + 2);
                int paren = close > 0 ? text.indexOf(')', close + 2) : -1;
                if (close > 0 && paren > 0) {
                    int s = out.length();
                    out.append("🖼 ");
                    out.append(text, i + 2, close);
                    out.setSpan(new StyleSpan(Typeface.ITALIC), s, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = paren + 1;
                    continue;
                }
            }
            if (text.startsWith("[[", i)) {
                int end = text.indexOf("]]", i + 2);
                if (end > i + 2) {
                    String inner = text.substring(i + 2, end).trim();
                    String target = inner;
                    String label = inner;
                    int pipe = inner.indexOf('|');
                    if (pipe > 0) {
                        target = inner.substring(0, pipe).trim();
                        label = inner.substring(pipe + 1).trim();
                    }
                    if (!target.isEmpty()) {
                        if (label.isEmpty()) label = target;
                        int s = out.length();
                        out.append(label);
                        out.setSpan(new WikiSpan(target), s, out.length(),
                                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                        i = end + 2;
                        continue;
                    }
                }
            }
            if (c == '[') {
                int close = text.indexOf("](", i + 1);
                int paren = close > 0 ? text.indexOf(')', close + 2) : -1;
                if (close > 0 && paren > 0) {
                    int s = out.length();
                    out.append(text, i + 1, close);
                    int e = out.length();
                    out.setSpan(new ForegroundColorSpan(LINK), s, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new StyleSpan(Typeface.BOLD), s, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new UnderlineSpan(), s, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = paren + 1;
                    continue;
                }
            }
            out.append(c);
            i++;
        }
    }

    /** [[双链]] 点击：按标题打开对应笔记 */
    public static class WikiSpan extends android.text.style.ClickableSpan {
        public final String target;

        public WikiSpan(String target) {
            this.target = target;
        }

        @Override
        public void updateDrawState(android.text.TextPaint ds) {
            ds.setColor(LINK);
            ds.setUnderlineText(true);
        }

        @Override
        public void onClick(android.view.View widget) {
            openWiki(widget.getContext(), target);
        }
    }

    /** 按标题打开笔记：精确匹配优先，其次取第一个标题包含关键词的 */
    public static void openWiki(android.content.Context c, String target) {
        if (c == null || target == null) return;
        final String key = target.trim();
        if (key.isEmpty()) return;
        NoteStore s = NoteStore.get(c);
        Note hit = null;
        String low = key.toLowerCase();
        for (Note n : s.notesForScope(MoriFile.SCOPE_ALL)) {
            if (n == null || n.inTrash()) continue;
            String t = n.title == null ? "" : n.title.trim();
            if (t.equalsIgnoreCase(key)) {
                hit = n;
                break;
            }
        }
        if (hit == null) {
            for (Note n : s.notesForScope(MoriFile.SCOPE_ALL)) {
                if (n == null || n.inTrash()) continue;
                String t = n.title == null ? "" : n.title.trim().toLowerCase();
                if (!t.isEmpty() && t.contains(low)) {
                    hit = n;
                    break;
                }
            }
        }
        if (hit == null) {
            com.mori.notebook.util.Tips.show(c, "还没有标题为「" + key + "」的笔记", android.widget.Toast.LENGTH_SHORT);
            return;
        }
        android.content.Intent i = new android.content.Intent(c,
                hit.type == 1 ? MindActivity.class : NoteEditActivity.class);
        i.putExtra("note_id", hit.id);
        if (!(c instanceof android.app.Activity)) {
            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        try {
            c.startActivity(i);
        } catch (Exception ignored) {
        }
    }

    /** 去除 Markdown 语法标记，得到纯文本。 */
    public static String toPlainText(String md) {
        if (md == null) return "";
        String[] lines = md.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        StringBuilder out = new StringBuilder();
        boolean inCode = false;
        for (String line : lines) {
            String t = line.trim();
            if (t.startsWith("```")) {
                inCode = !inCode;
                continue;
            }
            if (inCode) {
                out.append(line).append('\n');
                continue;
            }
            if (HR.matcher(t).matches()) continue;
            Matcher im = IMG.matcher(t);
            if (im.matches()) {
                String alt = im.group(1).trim();
                out.append(alt.isEmpty() ? "[图片]" : "[" + alt + "]").append('\n');
                continue;
            }
            String l = t;
            Matcher m;
            if (l.startsWith("|") && l.length() > 1) {
                if (isTableSep(l)) continue;
                l = l.replaceAll("^\\|", "").replaceAll("\\|$", "").replace('|', ' ');
            } else if ((m = HEADING.matcher(l)).matches()) {
                l = m.group(2);
            } else if ((m = CHECKBOX.matcher(l)).matches()) {
                l = ("x".equalsIgnoreCase(m.group(1)) ? "[x] " : "[ ] ") + m.group(2);
            } else if ((m = BULLET.matcher(l)).matches()) {
                l = "· " + m.group(1);
            } else if ((m = NUM.matcher(l)).matches()) {
                l = m.group(1) + ". " + m.group(2);
            } else if (l.startsWith(">")) {
                l = l.replaceFirst("^>\\s*", "");
            }
            l = l.replaceAll("!\\[[^\\]]*\\]\\([^)]*\\)", "[图片]");
            l = l.replaceAll("\\[\\[([^\\]]+)\\]\\]", "$1");
            l = l.replaceAll("\\[([^\\]]*)\\]\\([^)]*\\)", "$1");
            l = l.replaceAll("`([^`]*)`", "$1");
            l = l.replaceAll("\\*\\*([^*]+)\\*\\*", "$1");
            l = l.replaceAll("__([^_]+)__", "$1");
            l = l.replaceAll("~~([^~]+)~~", "$1");
            l = l.replaceAll("\\*([^*]+)\\*", "$1");
            l = l.replaceAll("<[^>]+>", "");
            out.append(l).append('\n');
        }
        String r = out.toString();
        while (r.endsWith("\n\n")) r = r.substring(0, r.length() - 1);
        return r;
    }

    // ---------- v1.14：查看视图（保留源码，只加样式，可直接编辑） ----------
    private static final class MdSize extends RelativeSizeSpan {
        MdSize(float p) { super(p); }
    }
    private static final class MdStyle extends StyleSpan {
        MdStyle(int s) { super(s); }
    }
    private static final class MdFg extends ForegroundColorSpan {
        MdFg(int c) { super(c); }
    }
    private static final class MdBg extends BackgroundColorSpan {
        MdBg(int c) { super(c); }
    }
    private static final class MdMono extends TypefaceSpan {
        MdMono() { super("monospace"); }
    }
    private static final class MdStrike extends StrikethroughSpan {
    }
    private static final Pattern BOLD = Pattern.compile("\\*\\*([^*\\n]+)\\*\\*");
    private static final Pattern STRIKE = Pattern.compile("~~([^~\\n]+)~~");
    private static final Pattern INLINE_CODE = Pattern.compile("`([^`\\n]+)`");
    private static final Pattern ITALIC = Pattern.compile("(?<!\\*)\\*([^*\\n]+)\\*(?!\\*)");
    private static final Pattern MD_LINK = Pattern.compile("\\[([^\\]\\n]*)\\]\\(([^)\\n]+)\\)");
    private static final int SP = Spannable.SPAN_EXCLUSIVE_EXCLUSIVE;

    public static CharSequence styled(String md) {
        SpannableStringBuilder sb = new SpannableStringBuilder(md == null ? "" : md);
        styleInto(sb);
        return sb;
    }

    /** 在已有字符序列上重刷样式（不改动文本，光标位置不受影响） */
    public static void styleInto(Spannable sb) {
        int n = sb.length();
        for (MdSize x : sb.getSpans(0, n, MdSize.class)) sb.removeSpan(x);
        for (MdStyle x : sb.getSpans(0, n, MdStyle.class)) sb.removeSpan(x);
        for (MdFg x : sb.getSpans(0, n, MdFg.class)) sb.removeSpan(x);
        for (MdBg x : sb.getSpans(0, n, MdBg.class)) sb.removeSpan(x);
        for (MdMono x : sb.getSpans(0, n, MdMono.class)) sb.removeSpan(x);
        for (MdStrike x : sb.getSpans(0, n, MdStrike.class)) sb.removeSpan(x);
        String text = sb.toString();
        int pos = 0;
        boolean inCode = false;
        for (String line : text.split("\n", -1)) {
            int ls = pos;
            int le = pos + line.length();
            pos = le + 1;
            if (le <= ls) continue;
            String t = line.trim();
            if (t.startsWith("```")) {
                sb.setSpan(new MdMono(), ls, le, SP);
                sb.setSpan(new MdFg(GRAY), ls, le, SP);
                inCode = !inCode;
                continue;
            }
            if (inCode) {
                sb.setSpan(new MdMono(), ls, le, SP);
                continue;
            }
            if (t.isEmpty()) continue;
            int base = ls + (line.length() - t.length());
            Matcher hm = HEADING.matcher(line);
            if (hm.matches()) {
                int lvl = hm.group(1).length();
                float p = lvl <= 1 ? 1.6f : lvl == 2 ? 1.4f : lvl == 3 ? 1.25f : 1.12f;
                sb.setSpan(new MdFg(GRAY), ls + hm.start(1), ls + hm.end(1), SP);
                sb.setSpan(new MdSize(p), ls + hm.start(2), le, SP);
                sb.setSpan(new MdStyle(Typeface.BOLD), ls + hm.start(2), le, SP);
                markInline(sb, text, base, le);
                continue;
            }
            Matcher m;
            int pfx = -1;
            if ((m = CHECKBOX.matcher(t)).matches()) pfx = le - m.group(2).length();
            else if ((m = NUM.matcher(t)).matches()) pfx = le - m.group(2).length();
            else if ((m = BULLET.matcher(t)).matches()) pfx = le - m.group(1).length();
            else if (t.startsWith(">")) pfx = base + 1;
            if (pfx > base && pfx <= le) sb.setSpan(new MdFg(GRAY), base, pfx, SP);
            markInline(sb, text, base, le);
        }
    }

    private static void markInline(Spannable sb, String text, int from, int to) {
        if (to <= from) return;
        String seg = text.substring(from, to);
        Matcher m = MD_LINK.matcher(seg);
        while (m.find()) {
            int a = from + m.start(1), b = from + m.end(1);
            if (b > a) sb.setSpan(new MdFg(LINK), a, b, SP);
            sb.setSpan(new MdFg(GRAY), from + m.start(2), from + m.end(2), SP);
        }
        m = BOLD.matcher(seg);
        while (m.find()) {
            int a = from + m.start(1), b = from + m.end(1);
            if (b > a) sb.setSpan(new MdStyle(Typeface.BOLD), a, b, SP);
            sb.setSpan(new MdFg(GRAY), from + m.start(), from + m.end(), SP);
        }
        m = STRIKE.matcher(seg);
        while (m.find()) {
            int a = from + m.start(1), b = from + m.end(1);
            if (b > a) sb.setSpan(new MdStrike(), a, b, SP);
            sb.setSpan(new MdFg(GRAY), from + m.start(), from + m.end(), SP);
        }
        m = INLINE_CODE.matcher(seg);
        while (m.find()) {
            int a = from + m.start(1), b = from + m.end(1);
            if (b > a) {
                sb.setSpan(new MdMono(), a, b, SP);
                sb.setSpan(new MdBg(CODE_BG), a, b, SP);
            }
            sb.setSpan(new MdFg(GRAY), from + m.start(), from + m.end(), SP);
        }
        m = ITALIC.matcher(seg);
        while (m.find()) {
            int a = from + m.start(1), b = from + m.end(1);
            if (b > a) sb.setSpan(new MdStyle(Typeface.ITALIC), a, b, SP);
            sb.setSpan(new MdFg(GRAY), from + m.start(), from + m.end(), SP);
        }
        for (int i = from; i < to; i++) {
            if (text.charAt(i) == '|') sb.setSpan(new MdFg(GRAY), i, i + 1, SP);
        }
    }
}

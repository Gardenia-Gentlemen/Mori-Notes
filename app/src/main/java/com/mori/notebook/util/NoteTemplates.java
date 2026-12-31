package com.mori.notebook.util;


import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * v1.14：新建笔记模板与分享标题处理。
 * 纯 Java，便于单元测试。
 */
public final class NoteTemplates {

    public static final int NONE = 0;
    public static final int DIARY = 1;
    public static final int WEEKLY = 2;
    public static final int MEETING = 3;
    public static final int BOOK = 4;


    private NoteTemplates() {
    }

    /** 模板的默认标题（NONE 返回空串） */
    public static String title(int kind, long now) {
        SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);
        switch (kind) {
            case DIARY:
                return df.format(new Date(now)) + "日记";
            case WEEKLY: {
                Calendar c = Calendar.getInstance();
                c.setTimeInMillis(now);
                return c.get(Calendar.YEAR) + "年第" + c.get(Calendar.WEEK_OF_YEAR) + "周周记";
            }
            case MEETING:
                return df.format(new Date(now)) + "会议记录";
            case BOOK:
                return "《书名》读书笔记";
            default:
                return "";
        }
    }

    /** 模板正文骨架（NONE 返回空串） */
    public static String content(int kind, long now) {
        SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);
        SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.CHINA);
        SimpleDateFormat md = new SimpleDateFormat("MM-dd", Locale.CHINA);
        String day = df.format(new Date(now));
        switch (kind) {
            case DIARY:
                return "# " + day + " 日记\n\n"
                        + "## 今日事项\n- \n\n"
                        + "## 今日感受\n\n"
                        + "## 明日计划\n- [ ] \n";
            case WEEKLY: {
                Calendar c = Calendar.getInstance();
                c.setTimeInMillis(now);
                int dow = c.get(Calendar.DAY_OF_WEEK);
                Calendar mon = (Calendar) c.clone();
                mon.add(Calendar.DAY_OF_MONTH, dow == Calendar.SUNDAY ? -6 : Calendar.MONDAY - dow);
                Calendar sun = (Calendar) mon.clone();
                sun.add(Calendar.DAY_OF_MONTH, 6);
                return "# " + c.get(Calendar.YEAR) + " 年第 " + c.get(Calendar.WEEK_OF_YEAR)
                        + " 周（" + md.format(mon.getTime()) + " ~ " + md.format(sun.getTime()) + "）\n\n"
                        + "## 本周回顾\n- \n\n"
                        + "## 本周收获\n\n"
                        + "## 下周计划\n- [ ] \n";
            }
            case MEETING:
                return "# 会议记录\n\n"
                        + "- 时间：" + day + " " + hm.format(new Date(now)) + "\n"
                        + "- 地点：\n"
                        + "- 参会：\n\n"
                        + "## 议题 1\n\n"
                        + "## 结论\n- \n\n"
                        + "## 行动项\n- [ ] \n";
            case BOOK:
                return "# 《书名》读书笔记\n\n"
                        + "- 作者：\n"
                        + "- 阅读时间：\n\n"
                        + "## 摘录\n> \n\n"
                        + "## 感想\n- \n";
            default:
                return "";
        }
    }

    /** 系统分享进来的文本：默认标题取 EXTRA_SUBJECT，没有则取正文第一行 */
    public static String sharedTitle(String subject, String text) {
        String t = subject == null ? "" : subject.trim();
        if (!t.isEmpty()) return t.length() > 30 ? t.substring(0, 30) : t;
        if (text == null) return "";
        for (String line : text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1)) {
            String s = line.trim();
            if (s.isEmpty()) continue;
            return s.length() > 24 ? s.substring(0, 24) : s;
        }
        return "";
    }
}

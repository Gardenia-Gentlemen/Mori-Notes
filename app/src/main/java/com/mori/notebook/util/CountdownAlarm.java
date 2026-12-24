package com.mori.notebook.util;

import com.mori.notebook.data.Countdown;
import com.mori.notebook.data.CountdownStore;
import com.mori.notebook.data.CountdownTime;
import com.mori.notebook.widget.CountdownReceiver;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * 倒数日提醒的定时：触发时刻 = 目标日（按应用时区）往前 N 天的 remindHour:remindMinute。
 *
 * 只用「非精确」的定时（setAndAllowWhileIdle），不申请精确闹钟权限、不出现在系统闹钟里，
 * 到点只发一条普通通知；误差通常几秒，深度省电模式下可能晚几分钟。
 */
public final class CountdownAlarm {
    private static final String SCHEME = "mori://countdown/";
    /** 取消时遍历的提前天数上限（覆盖界面可选范围） */
    private static final int MAX_OFFSET = 30;

    private CountdownAlarm() {
    }

    private static PendingIntent pending(Context c, String id, int offset, int extraFlags) {
        Intent i = new Intent(c, CountdownReceiver.class);
        i.setAction(CountdownReceiver.ACTION_FIRE);
        i.setData(Uri.parse(SCHEME + (id == null ? "" : id) + "?d=" + offset));
        int flags = extraFlags | PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, 0, i, flags);
    }

    /** 该条在「提前 offset 天」这一档的下一次提醒时刻；0 表示不再提醒。 */
    public static long nextTrigger(Countdown c, int offset, long now) {
        if (c == null || c.date <= 0L || offset < 0 || !c.remindOn()) return 0L;
        // 累计模式：提醒挂在纪念日命中日上，不推进 c.date
        if (c.annivType != Countdown.ANNIV_NONE && c.repeatType == Countdown.REPEAT_NONE
                && Countdown.MODE_UP.equals(c.mode)) {
            long base = CountdownTime.nextAnniversary(c, now);
            int guardAnniv = 0;
            while (base > 0L && guardAnniv++ < 400) {
                long atAnniv = triggerOf(c, base, offset);
                if (atAnniv > now) return atAnniv;
                base = CountdownTime.nextAnniversary(c, base + 86400000L);
            }
            return 0L;
        }
        long date = c.date;
        int guard = 0;
        while (guard++ < 4000) {
            long at = triggerOf(c, date, offset);
            if (at > now) return at;
            if (c.repeatType == Countdown.REPEAT_NONE) return 0L;
            long next = step(c, date);
            if (next <= date) return 0L;
            date = next;
        }
        return 0L;
    }

    /** 该条所有提前档里最早的一次提醒；0 表示不再提醒。 */
    public static long nextTrigger(Countdown c, long now) {
        if (c == null || !c.remindOn()) return 0L;
        int[] offsets = c.remindOffsets();
        if (offsets.length == 0) offsets = new int[]{0};
        long best = 0L;
        for (int off : offsets) {
            long t = nextTrigger(c, off, now);
            if (t > 0L && (best == 0L || t < best)) best = t;
        }
        return best;
    }

    private static long triggerOf(Countdown c, long dateUtcMillis, int offset) {
        int[] a = CountdownTime.ymd(dateUtcMillis);
        Calendar cal = Calendar.getInstance(CountdownTime.timeZone(), Locale.CHINA);
        cal.clear();
        cal.set(a[0], a[1] - 1, a[2], clamp(c.remindHour, 0, 23), clamp(c.remindMinute, 0, 59), 0);
        cal.add(Calendar.DAY_OF_MONTH, -Math.max(0, offset));
        return cal.getTimeInMillis();
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static long step(Countdown c, long date) {
        int n = Math.max(1, c.repeatInterval);
        if (c.repeatType == Countdown.REPEAT_YEARLY) return CountdownTime.addYears(date, n);
        if (c.repeatType == Countdown.REPEAT_MONTHLY) return CountdownTime.addMonths(date, n);
        if (c.repeatType == Countdown.REPEAT_WEEKLY) return CountdownTime.addDays(date, 7 * n);
        if (c.repeatType == Countdown.REPEAT_DAILY) return CountdownTime.addDays(date, n);
        return date;
    }

    /** 为这条倒数日安排提醒：每个提前天数各排一条；未开启 / 已进回收站则只取消。 */
    public static void schedule(Context c, Countdown cd) {
        if (c == null || cd == null) return;
        cancel(c, cd.id);
        if (cd.inTrash() || !cd.remindOn()) return;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        long now = System.currentTimeMillis();
        int[] offsets = cd.remindOffsets();
        if (offsets.length == 0) offsets = new int[]{0};
        for (int off : offsets) {
            long at = nextTrigger(cd, off, now);
            if (at <= 0L) continue;
            setLoose(am, at, pending(c, cd.id, off, 0));
        }
    }

    /** 取消这条倒数日已排的全部提醒（0~MAX_OFFSET 天各一档）。 */
    public static void cancel(Context c, String id) {
        if (c == null || id == null) return;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        for (int off = 0; off <= MAX_OFFSET; off++) {
            try {
                PendingIntent pi = pending(c, id, off, PendingIntent.FLAG_NO_CREATE);
                if (pi != null) {
                    am.cancel(pi);
                    pi.cancel();
                }
            } catch (Exception ignored) {
            }
        }
    }

    /** 全量重排（开机、时间 / 时区变动后调用）；不阻塞主线程。 */
    public static void rescheduleAll(final Context c) {
        if (c == null) return;
        try {
            final CountdownStore store = CountdownStore.get(c);
            store.postLoaded(() -> {
                try {
                    List<Countdown> list = store.getAll();
                    for (Countdown cd : list) schedule(c, cd);
                } catch (Exception ignored) {
                }
            });
        } catch (Exception ignored) {
        }
    }

    /** 非精确定时：不申请精确闹钟权限，省电模式下允许多晚几分钟。 */
    private static void setLoose(AlarmManager am, long at, PendingIntent pi) {
        try {
            if (Build.VERSION.SDK_INT >= 23) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            } else {
                am.set(AlarmManager.RTC_WAKEUP, at, pi);
            }
        } catch (Exception e) {
            try {
                am.set(AlarmManager.RTC_WAKEUP, at, pi);
            } catch (Exception ignored) {
            }
        }
    }
}

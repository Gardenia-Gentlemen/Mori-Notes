package com.mori.notebook.widget;

import com.mori.notebook.R;
import com.mori.notebook.data.Countdown;
import com.mori.notebook.data.CountdownStore;
import com.mori.notebook.data.CountdownTime;
import com.mori.notebook.ui.CountdownFullScreenActivity;
import com.mori.notebook.util.CountdownAlarm;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

/** 倒数日提醒：到点发通知；开机 / 时间 / 时区变化后重排。 */
public class CountdownReceiver extends BroadcastReceiver {
    public static final String ACTION_FIRE = "com.mori.notebook.action.COUNTDOWN_FIRE";
    public static final String CHANNEL_ID = "countdown_reminder";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        final Context c = context.getApplicationContext();
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || "android.intent.action.QUICKBOOT_POWERON".equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
            CountdownAlarm.rescheduleAll(c);
            return;
        }
        if (!ACTION_FIRE.equals(action)) return;
        String id = intent.getData() != null ? intent.getData().getLastPathSegment() : null;
        if (id == null || id.isEmpty()) return;
        int offset = 0;
        try {
            String d = intent.getData().getQueryParameter("d");
            if (d != null) offset = Math.max(0, Integer.parseInt(d));
        } catch (Exception ignored) {
        }
        CountdownStore store = CountdownStore.get(c);
        store.ensureLoaded();
        Countdown cd = store.find(id);
        if (cd == null || cd.inTrash()) {
            CountdownAlarm.cancel(c, id);
            return;
        }
        show(c, cd, offset);
        // 重复类型会自动推进到下一次；单次类型不会再排
        CountdownAlarm.schedule(c, cd);
    }

    private static void show(Context c, Countdown cd, int offset) {
        try {
            if (Build.VERSION.SDK_INT >= 33
                    && !NotificationManagerCompat.from(c).areNotificationsEnabled()) {
                return;
            }
        } catch (Exception ignored) {
        }
        ensureChannel(c);
        String title = cd.title == null || cd.title.trim().isEmpty() ? "倒数日提醒" : cd.title.trim();
        long today = CountdownTime.today(cd.dayStartHourOf());
        long diff = CountdownTime.dayDiff(today, cd.date);
        String when;
        if (diff > 0) when = "还有 " + diff + " 天";
        else if (diff == 0) when = "就是今天";
        else when = "已过去 " + (-diff) + " 天";
        String text = when + " · " + CountdownTime.formatDate(cd.date);
        if (!cd.note.trim().isEmpty()) {
            String note = cd.note.trim();
            if (note.length() > 40) note = note.substring(0, 40) + "…";
            text = text + "\n" + note;
        }
        Intent open = new Intent(c, CountdownFullScreenActivity.class);
        open.putExtra("countdown_id", cd.id);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(c, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT
                        | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        NotificationCompat.Builder b = new NotificationCompat.Builder(c, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_todo_notify)
                .setContentTitle(title)
                .setContentText(when + " · " + CountdownTime.formatDate(cd.date))
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(content)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_ALL);
        try {
            NotificationManagerCompat.from(c).notify(notifId(cd.id, offset), b.build());
        } catch (Exception ignored) {
        }
    }

    private static int notifId(String id, int offset) {
        if (id == null) return 0;
        return Math.abs((id + "#" + offset).hashCode() % 100000) + 200000;
    }

    /** 创建通知渠道（幂等）。 */
    public static void ensureChannel(Context c) {
        if (c == null || Build.VERSION.SDK_INT < 26) return;
        try {
            NotificationManager nm =
                    (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return;
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "倒数日提醒", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("倒数日到点提醒");
            ch.enableVibration(true);
            nm.createNotificationChannel(ch);
        } catch (Exception ignored) {
        }
    }
}
package com.mori.notebook;

import com.mori.notebook.data.BackupSnapshot;
import com.mori.notebook.data.CountdownTime;
import com.mori.notebook.util.CountdownPrefs;
import com.mori.notebook.util.UiPrefs;
import com.mori.notebook.widget.CountdownReceiver;
import com.mori.notebook.widget.TodoReceiver;

import android.app.Application;
import android.content.Context;

import androidx.appcompat.app.AppCompatDelegate;

/** 全局 Application：启动时套用深色模式偏好。 */
public class NotebookApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        applyTheme(this);
        CountdownTime.setDayStartHour(CountdownPrefs.getDayStartHour(this));
        // 首次启动：时区默认取手机系统时区；之后沿用用户选择
        CountdownTime.setTimeZone(CountdownPrefs.resolveTimeZoneId(this));
        if (CountdownPrefs.getSeenSystemTimeZone(this).isEmpty()) {
            CountdownPrefs.setSeenSystemTimeZone(this, java.util.TimeZone.getDefault().getID());
        }
        // 待办提醒通知渠道（幂等）
        TodoReceiver.ensureChannel(this);
        // 倒数日提醒通知渠道（幂等）
        CountdownReceiver.ensureChannel(this);
        // v1.12 每日首次启动在后台留一份本地快照
        final android.content.Context ctx = this;
        new Thread(() -> {
            try {
                BackupSnapshot.maybeAuto(ctx);
            } catch (Throwable ignored) {
            }
        }, "mori-auto-backup").start();
    }

    public static void applyTheme(Context c) {
        int mode = UiPrefs.getThemeMode(c);
        int night;
        if (mode == 1) night = AppCompatDelegate.MODE_NIGHT_NO;
        else if (mode == 2) night = AppCompatDelegate.MODE_NIGHT_YES;
        else night = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        AppCompatDelegate.setDefaultNightMode(night);
    }
}

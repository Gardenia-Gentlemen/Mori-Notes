package com.mori.notebook.util;
import android.content.Context;
import android.widget.Toast;
/**
 * 统一轻提示：全局只保留一条 Toast，连续操作时新的顶替旧的，不会排成队列堆叠。
 * 统一拿 ApplicationContext，避免持有 Activity 泄漏。
 */
public final class Tips {
    private static Toast last;
    private Tips() {
    }
    public static void show(Context c, CharSequence msg) {
        show(c, msg, Toast.LENGTH_SHORT);
    }
    public static void show(Context c, CharSequence msg, int duration) {
        if (c == null || msg == null || msg.length() == 0) return;
        try {
            if (last != null) last.cancel();
            last = Toast.makeText(c.getApplicationContext(), msg, duration);
            last.show();
        } catch (Throwable ignored) {
        }
    }
}

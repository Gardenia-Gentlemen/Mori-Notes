package com.mori.notebook.ui;

import android.app.Activity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.TextView;

import com.mori.notebook.R;

/** 编辑页的轻量动画与分段控件样式（从 CountdownEditActivity 抽出）。 */
final class UiAnim {
    private UiAnim() {
    }

    static float dp(Activity a, float v) {
        return v * a.getResources().getDisplayMetrics().density;
    }

    /** 轻按反馈：按下微缩后回弹。 */
    static void press(View v) {
        if (v == null) return;
        v.animate().scaleX(0.985f).scaleY(0.985f).setDuration(70).start();
        v.postDelayed(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(140)
                .setInterpolator(new DecelerateInterpolator()).start(), 80);
    }

    /** 选中反馈：轻微放大回弹。 */
    static void bounce(View v) {
        if (v == null) return;
        v.animate().scaleX(1.06f).scaleY(1.06f).setDuration(90)
                .setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f))
                .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f)
                        .setDuration(140)
                        .setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f))
                        .start())
                .start();
    }

    /** 文本轻微上浮淡入；delay 让三行自上而下错峰。 */
    static void fadeIn(Activity a, View v, long delay) {
        if (v == null || !v.isLaidOut()) return;
        v.animate().cancel();
        v.setAlpha(0f);
        v.setTranslationY(dp(a, 8));
        v.setScaleX(0.985f);
        v.setScaleY(0.985f);
        v.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                .setStartDelay(delay)
                .setDuration(260)
                .setInterpolator(new PathInterpolator(0.22f, 0f, 0f, 1f))
                .start();
    }

    static void setRow(Activity a, TextView v, String text, long delay) {
        if (v == null) return;
        if (text.contentEquals(v.getText())) return;
        v.setText(text);
        fadeIn(a, v, delay);
    }

    /** 取主题属性色。 */
    static int themeColor(Activity a, int attr) {
        android.util.TypedValue tv = new android.util.TypedValue();
        if (a.getTheme().resolveAttribute(attr, tv, true)) {
            if (tv.resourceId != 0) return androidx.core.content.ContextCompat.getColor(a, tv.resourceId);
            return tv.data;
        }
        return 0xFF1B1B1F;
    }

    /** 分段控件选中态（背景 + 文字色）。 */
    static void segStyle(TextView v, boolean selected, int onColor, int offColor) {
        if (v == null) return;
        v.setBackgroundResource(R.drawable.bg_seg_ripple);
        v.setTextColor(selected ? onColor : offColor);
        v.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(
                selected ? onColor : offColor));
        v.setTypeface(null, selected ? android.graphics.Typeface.BOLD
                : android.graphics.Typeface.NORMAL);
    }
}

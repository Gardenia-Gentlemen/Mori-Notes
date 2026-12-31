package com.mori.notebook.widget;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
/** 分享背景取景：视图本身就是取景框，可单指拖动、双指缩放。 */
public class CropBgView extends View {
    private Bitmap bmp;
    private final Matrix m = new Matrix();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final RectF tmp = new RectF();
    private final ScaleGestureDetector sgd;
    private float lastX, lastY;
    private RectF pending;

    public CropBgView(Context c) {
        super(c);
        sgd = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                zoom(d.getFocusX(), d.getFocusY(), d.getScaleFactor());
                return true;
            }
        });
        setBackgroundColor(0xFF000000);
    }

    /** srcNorm 为 null 时从整张图开始，否则先把该归一化区域铺满视图。 */
    public void setBitmap(Bitmap b, RectF srcNorm) {
        bmp = b;
        pending = srcNorm;
        if (getWidth() > 0 && getHeight() > 0) {
            apply(srcNorm);
            pending = null;
        }
        invalidate();
    }

    private RectF pixelRect(RectF n) {
        if (bmp == null) return new RectF();
        float iw = bmp.getWidth();
        float ih = bmp.getHeight();
        if (n == null) return new RectF(0, 0, iw, ih);
        RectF r = new RectF(n.left * iw, n.top * ih, n.right * iw, n.bottom * ih);
        if (r.width() < 1f || r.height() < 1f) return new RectF(0, 0, iw, ih);
        return r;
    }

    private void apply(RectF srcNorm) {
        if (bmp == null || getWidth() <= 0 || getHeight() <= 0) return;
        RectF r = pixelRect(srcNorm);
        float s = Math.max(getWidth() / r.width(), getHeight() / r.height());
        m.reset();
        m.setScale(s, s);
        m.postTranslate(getWidth() / 2f - s * (r.left + r.right) / 2f,
                getHeight() / 2f - s * (r.top + r.bottom) / 2f);
        clamp();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (bmp == null) return;
        apply(pending);
        pending = null;
    }

    private float scaleNow() {
        float[] v = new float[]{1f, 0f};
        m.mapVectors(v);
        return (float) Math.hypot(v[0], v[1]);
    }

    private float minScale() {
        if (bmp == null || getWidth() <= 0 || getHeight() <= 0) return 1f;
        return Math.max(getWidth() / (float) bmp.getWidth(),
                getHeight() / (float) bmp.getHeight());
    }

    private void zoom(float fx, float fy, float factor) {
        if (bmp == null) return;
        float cur = scaleNow();
        if (cur <= 0) return;
        float min = minScale();
        float max = min * 6f;
        float target = Math.max(min, Math.min(max, cur * factor));
        factor = target / cur;
        if (factor <= 0 || Float.isNaN(factor)) return;
        m.postScale(factor, factor, fx, fy);
        clamp();
        invalidate();
    }

    /** 保证图片始终铺满视图，不漏边。 */
    private void clamp() {
        if (bmp == null) return;
        tmp.set(0, 0, bmp.getWidth(), bmp.getHeight());
        m.mapRect(tmp);
        float dx = 0, dy = 0;
        if (tmp.left > 0) dx = -tmp.left;
        else if (tmp.right < getWidth()) dx = getWidth() - tmp.right;
        if (tmp.top > 0) dy = -tmp.top;
        else if (tmp.bottom < getHeight()) dy = getHeight() - tmp.bottom;
        if (dx != 0 || dy != 0) m.postTranslate(dx, dy);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (bmp == null) return false;
        sgd.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = e.getX();
                lastY = e.getY();
                break;
            case MotionEvent.ACTION_MOVE:
                if (!sgd.isInProgress()) {
                    m.postTranslate(e.getX() - lastX, e.getY() - lastY);
                    clamp();
                    invalidate();
                }
                lastX = e.getX();
                lastY = e.getY();
                break;
            default:
                break;
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        if (bmp == null) return;
        c.drawBitmap(bmp, m, paint);
    }

    /** 当前可见区域，相对原图的 0~1 归一化矩形。 */
    public RectF getCropNorm() {
        if (bmp == null || getWidth() <= 0 || getHeight() <= 0) return new RectF(0, 0, 1, 1);
        Matrix inv = new Matrix();
        if (!m.invert(inv)) return new RectF(0, 0, 1, 1);
        tmp.set(0, 0, getWidth(), getHeight());
        inv.mapRect(tmp);
        float iw = bmp.getWidth();
        float ih = bmp.getHeight();
        RectF r = new RectF(
                Math.max(0f, tmp.left) / iw, Math.max(0f, tmp.top) / ih,
                Math.min(iw, tmp.right) / iw, Math.min(ih, tmp.bottom) / ih);
        if (r.width() <= 0f || r.height() <= 0f) return new RectF(0, 0, 1, 1);
        return r;
    }
}
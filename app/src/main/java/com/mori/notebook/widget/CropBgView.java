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
/** 全屏取景：图片铺满整页，中央是按导出比例固定的取景框，拖动/缩放图片改变框内取景。 */
public class CropBgView extends View {
    private Bitmap bmp;
    private final Matrix m = new Matrix();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint dim = new Paint();
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF frame = new RectF();
    private final RectF tmp = new RectF();
    private final ScaleGestureDetector sgd;
    private float lastX, lastY;
    private RectF pending;
    private float aspect = 1f;
    public CropBgView(Context c) {
        this(c, null);
    }
    public CropBgView(Context c, android.util.AttributeSet a) {
        super(c, a);
        dim.setColor(0xB3000000);
        dim.setStyle(Paint.Style.FILL);
        border.setColor(0xFFFFFFFF);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(dp(3));
        sgd = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                zoom(d.getFocusX(), d.getFocusY(), d.getScaleFactor());
                return true;
            }
        });
        setBackgroundColor(0xFF000000);
    }
    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }
    /** 取景框宽高比（宽 / 高），应传导出画布的比例。 */
    public void setAspect(float a) {
        if (a > 0.02f && a < 50f) aspect = a;
    }
    /** srcNorm 为 null 时从整张图开始，否则先把该归一化区域对准取景框。 */
    public void setBitmap(Bitmap b, RectF srcNorm) {
        bmp = b;
        pending = srcNorm;
        if (bmp != null && getWidth() > 0 && getHeight() > 0) {
            layoutFrame();
            apply(srcNorm);
            pending = null;
        }
        invalidate();
    }
    /** 把取景框按比例居中放在页面里（四周留边给暗区和按钮）。 */
    private void layoutFrame() {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float padX = Math.max(dp(16), w * 0.08f);
        float padY = Math.max(dp(16), h * 0.10f);
        float availW = w - padX * 2;
        float availH = h - padY * 2;
        float fw, fh;
        if (availW / availH > aspect) {
            fh = availH;
            fw = fh * aspect;
        } else {
            fw = availW;
            fh = fw / aspect;
        }
        fw = Math.max(dp(48), Math.min(availW, fw));
        fh = Math.max(dp(48), Math.min(availH, fh));
        frame.set((w - fw) / 2f, (h - fh) / 2f, (w + fw) / 2f, (h + fh) / 2f);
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
        if (bmp == null || frame.isEmpty()) return;
        RectF r = pixelRect(srcNorm);
        float s;
        if (srcNorm == null) {
            // 初始状态按整页铺满，框外也能看到被压暗的图片（仿微信头像取图）。
            float cover = Math.max(getWidth() / r.width(), getHeight() / r.height());
            float fit = Math.max(frame.width() / r.width(), frame.height() / r.height());
            s = Math.max(cover, fit);
        } else {
            s = Math.max(frame.width() / r.width(), frame.height() / r.height());
        }
        m.reset();
        m.setScale(s, s);
        m.postTranslate(frame.centerX() - s * (r.left + r.right) / 2f,
                frame.centerY() - s * (r.top + r.bottom) / 2f);
        clamp();
        invalidate();
    }
    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        layoutFrame();
        if (bmp != null) {
            apply(pending);
            pending = null;
        }
    }
    private float scaleNow() {
        float[] v = new float[]{1f, 0f};
        m.mapVectors(v);
        return (float) Math.hypot(v[0], v[1]);
    }
    private float minScale() {
        if (bmp == null || frame.isEmpty()) return 1f;
        return Math.max(frame.width() / (float) bmp.getWidth(),
                frame.height() / (float) bmp.getHeight());
    }
    private void zoom(float fx, float fy, float factor) {
        if (bmp == null) return;
        float cur = scaleNow();
        if (cur <= 0) return;
        float min = minScale();
        float target = Math.max(min, Math.min(min * 8f, cur * factor));
        factor = target / cur;
        if (factor <= 0 || Float.isNaN(factor)) return;
        m.postScale(factor, factor, fx, fy);
        clamp();
        invalidate();
    }
    /** 保证图片始终铺满取景框，框内不露黑边。 */
    private void clamp() {
        if (bmp == null || frame.isEmpty()) return;
        tmp.set(0, 0, bmp.getWidth(), bmp.getHeight());
        m.mapRect(tmp);
        float dx = 0, dy = 0;
        if (tmp.left > frame.left) dx = frame.left - tmp.left;
        else if (tmp.right < frame.right) dx = frame.right - tmp.right;
        if (tmp.top > frame.top) dy = frame.top - tmp.top;
        else if (tmp.bottom < frame.bottom) dy = frame.bottom - tmp.bottom;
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
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                break;
            default:
                break;
        }
        return true;
    }
    @Override
    protected void onDraw(Canvas c) {
        if (bmp == null || frame.isEmpty()) return;
        c.drawBitmap(bmp, m, paint);
        float w = getWidth();
        float h = getHeight();
        c.drawRect(0, 0, w, frame.top, dim);
        c.drawRect(0, frame.bottom, w, h, dim);
        c.drawRect(0, frame.top, frame.left, frame.bottom, dim);
        c.drawRect(frame.right, frame.top, w, frame.bottom, dim);
        c.drawRect(frame, border);
    }
    /** 取景框内对应的原图区域，归一化 0~1。 */
    public RectF getCropNorm() {
        if (bmp == null || frame.isEmpty()) return new RectF(0, 0, 1, 1);
        Matrix inv = new Matrix();
        if (!m.invert(inv)) return new RectF(0, 0, 1, 1);
        tmp.set(frame);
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

package com.mori.notebook.util;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Rect;
import android.graphics.Shader;
/** 分享图片的背景：纯色 / 预设渐变 / 图片。保存在 share_bg 偏好里。 */
public final class ShareBg {
    public static final int TYPE_COLOR = 0;
    public static final int TYPE_PRESET = 1;
    public static final int TYPE_IMAGE = 2;
    /** 预设渐变，名称与全局背景保持一致。 */
    public static final String[] PRESET_NAMES = {"默认", "蓝紫渐变", "日落渐变"};
    private static final int TEXT_DARK = 0xFF1C1B1F;
    private static final int TEXT_LIGHT = 0xFFFFFFFF;
    public int type = TYPE_PRESET;
    public int preset = 0;
    public int color = 0xFFFFFFFF;
    public String imageUri = "";
    /** 图片背景的取景区域（相对原图 0~1），默认整张图。 */
    public float cropL = 0f, cropT = 0f, cropR = 1f, cropB = 1f;

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("share_bg", Context.MODE_PRIVATE);
    }
    public static ShareBg load(Context c) {
        ShareBg bg = new ShareBg();
        SharedPreferences p = prefs(c);
        bg.type = p.getInt("type", TYPE_PRESET);
        bg.preset = p.getInt("preset", 0);
        bg.color = p.getInt("color", 0xFFFFFFFF);
        bg.imageUri = p.getString("uri", "");
        bg.cropL = p.getFloat("cropL", 0f);
        bg.cropT = p.getFloat("cropT", 0f);
        bg.cropR = p.getFloat("cropR", 1f);
        bg.cropB = p.getFloat("cropB", 1f);
        if (bg.cropR <= bg.cropL || bg.cropB <= bg.cropT) {
            bg.cropL = 0f;
            bg.cropT = 0f;
            bg.cropR = 1f;
            bg.cropB = 1f;
        }
        bg.cropL = Math.max(0f, bg.cropL);
        bg.cropT = Math.max(0f, bg.cropT);
        bg.cropR = Math.min(1f, bg.cropR);
        bg.cropB = Math.min(1f, bg.cropB);
        if (bg.type < 0 || bg.type > TYPE_IMAGE) bg.type = TYPE_PRESET;
        if (bg.preset < 0 || bg.preset >= PRESET_NAMES.length) bg.preset = 0;
        if (bg.type == TYPE_IMAGE && (bg.imageUri == null || bg.imageUri.isEmpty())) {
            bg.type = TYPE_PRESET;
        }
        return bg;
    }
    public void save(Context c) {
        prefs(c).edit().putInt("type", type).putInt("preset", preset)
                .putInt("color", color)
                .putString("uri", imageUri == null ? "" : imageUri)
                .putFloat("cropL", cropL).putFloat("cropT", cropT)
                .putFloat("cropR", cropR).putFloat("cropB", cropB).apply();
    }
    public ShareBg copy() {
        ShareBg b = new ShareBg();
        b.type = type;
        b.preset = preset;
        b.color = color;
        b.imageUri = imageUri;
        b.cropL = cropL;
        b.cropT = cropT;
        b.cropR = cropR;
        b.cropB = cropB;
        return b;
    }
    public void setColor(int c) {
        type = TYPE_COLOR;
        color = 0xFF000000 | (c & 0x00FFFFFF);
    }
    public void setPreset(int p) {
        type = TYPE_PRESET;
        preset = Math.max(0, Math.min(PRESET_NAMES.length - 1, p));
    }
    public void setImage(String uri) {
        type = TYPE_IMAGE;
        imageUri = uri == null ? "" : uri;
        cropL = 0f;
        cropT = 0f;
        cropR = 1f;
        cropB = 1f;
    }
    /** 设置取景区域（归一化 0~1），非法时回到整张图。 */
    public void setCrop(RectF n) {
        if (n == null) {
            cropL = 0f;
            cropT = 0f;
            cropR = 1f;
            cropB = 1f;
            return;
        }
        float l = Math.max(0f, Math.min(1f, n.left));
        float t = Math.max(0f, Math.min(1f, n.top));
        float r = Math.max(0f, Math.min(1f, n.right));
        float b = Math.max(0f, Math.min(1f, n.bottom));
        if (r - l < 0.01f || b - t < 0.01f) {
            cropL = 0f;
            cropT = 0f;
            cropR = 1f;
            cropB = 1f;
            return;
        }
        cropL = l;
        cropT = t;
        cropR = r;
        cropB = b;
    }
    public RectF crop() {
        return new RectF(cropL, cropT, cropR, cropB);
    }
    /** 正文文字颜色：浅底用深字，深底与图片用白字。 */
    public int textColor() {
        if (type == TYPE_IMAGE) return TEXT_LIGHT;
        if (type == TYPE_COLOR) return CardBg.isLight(color) ? TEXT_DARK : TEXT_LIGHT;
        return TEXT_DARK;
    }
    private static int[] presetColors(int preset) {
        if (preset == 1) return new int[]{0xFFE8EAFF, 0xFFF3E7FF, 0xFFFFE9F2};
        if (preset == 2) return new int[]{0xFFFFF1E1, 0xFFFFE3E9, 0xFFF6E7FF};
        return new int[]{0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF};
    }
    /** 在宽 w 高 h 的画布上铺满背景。 */
    public void draw(Context ctx, Canvas canvas, int w, int h) {
        if (w <= 0 || h <= 0) return;
        if (type == TYPE_COLOR) {
            canvas.drawColor(color);
            return;
        }
        if (type == TYPE_IMAGE) {
            Bitmap bmp = CardBg.preview(ctx, imageUri);
            if (bmp != null && bmp.getWidth() > 0 && bmp.getHeight() > 0) {
                int iw = bmp.getWidth();
                int ih = bmp.getHeight();
                Rect src = new Rect(Math.round(cropL * iw), Math.round(cropT * ih),
                        Math.round(cropR * iw), Math.round(cropB * ih));
                if (src.left < 0) src.left = 0;
                if (src.top < 0) src.top = 0;
                if (src.right > iw) src.right = iw;
                if (src.bottom > ih) src.bottom = ih;
                if (src.width() < 1) src.right = Math.min(iw, src.left + 1);
                if (src.height() < 1) src.bottom = Math.min(ih, src.top + 1);
                if (src.width() < 1 || src.height() < 1) {
                    canvas.drawColor(0xFFFFFFFF);
                    return;
                }
                // 取景框与导出画布同比例，直接把取景区域铺满整张画布。
                float s = Math.max(w / (float) src.width(), h / (float) src.height());
                int dw = Math.max(1, Math.round(src.width() * s));
                int dh = Math.max(1, Math.round(src.height() * s));
                Rect dst = new Rect((w - dw) / 2, (h - dh) / 2, (w - dw) / 2 + dw, (h - dh) / 2 + dh);
                canvas.drawBitmap(bmp, src, dst, null);
                canvas.drawColor(0x99000000);
                return;
            }
            canvas.drawColor(0xFFFFFFFF);
            return;
        }
        int[] cs = presetColors(preset);
        if (cs[0] == cs[1] && cs[1] == cs[2]) {
            canvas.drawColor(cs[0]);
            return;
        }
        Paint p = new Paint();
        p.setShader(new LinearGradient(0, 0, w, h, cs, null, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, p);
    }
}

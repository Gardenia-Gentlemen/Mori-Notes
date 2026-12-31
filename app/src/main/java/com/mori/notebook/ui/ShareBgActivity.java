package com.mori.notebook.ui;
import com.mori.notebook.R;
import com.mori.notebook.data.Note;
import com.mori.notebook.data.NoteStore;
import com.mori.notebook.util.CardBg;
import com.mori.notebook.util.ColorCodes;
import com.mori.notebook.util.ShareBg;
import com.mori.notebook.util.ShareUtils;
import com.mori.notebook.util.Tips;
import com.mori.notebook.widget.ColorWheelView;
import com.mori.notebook.widget.CropBgView;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.ArrayList;
import java.util.List;

/** 分享图片前的背景页：导入图片 / 预设渐变 / 纯色，预览后再分享。 */
public class ShareBgActivity extends BaseActivity {
    public static final String EXTRA_IDS = "note_ids";
    /** true 时页面为「导出图片」：右上角变成保存，不拉起系统分享。 */
    public static final String EXTRA_SAVE = "save";
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<Note> notes = new ArrayList<>();
    private final List<Bitmap> layers = new ArrayList<>();
    private ShareBg bg = new ShareBg();
    private int layerText = Integer.MIN_VALUE;
    private int seq = 0;
    private boolean busy = false;
    private ImageView ivPreview;
    private TextView tvLoading;
    private TextView tvBgName;
    private ActivityResultLauncher<Intent> imagePicker;
    private View btnCrop;
    private String pendingUri;
    private ActivityResultLauncher<Intent> cropLauncher;

    private boolean saveMode;
    /** 打开背景页，传入要分享的笔记 id。 */
    public static void launch(Context ctx, String... ids) {
        open(ctx, false, ids);
    }
    /** 打开背景页的导出模式（右上角保存图片），传入要导出的笔记 id。 */
    public static void launchSave(Context ctx, String... ids) {
        open(ctx, true, ids);
    }
    private static void open(Context ctx, boolean save, String... ids) {
        if (ctx == null || ids == null || ids.length == 0) return;
        Intent i = new Intent(ctx, ShareBgActivity.class);
        i.putExtra(EXTRA_IDS, ids);
        if (save) i.putExtra(EXTRA_SAVE, true);
        if (!(ctx instanceof android.app.Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_share_bg);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        saveMode = getIntent().getBooleanExtra(EXTRA_SAVE, false);
        toolbar.inflateMenu(R.menu.menu_share_bg);
        if (saveMode) {
            toolbar.setTitle("导出图片");
            android.view.MenuItem mi = toolbar.getMenu().findItem(R.id.action_share);
            if (mi != null) mi.setTitle("保存");
        }
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_share) {
                doShare();
                return true;
            }
            return false;
        });
        ivPreview = findViewById(R.id.iv_preview);
        tvLoading = findViewById(R.id.tv_loading);
        tvBgName = findViewById(R.id.tv_bg_name);
        bg = ShareBg.load(this);
        String[] ids = getIntent().getStringArrayExtra(EXTRA_IDS);
        NoteStore store = NoteStore.get(this);
        if (ids != null) {
            for (String id : ids) {
                Note n = store.find(id);
                if (n != null) notes.add(n);
            }
        }
        if (notes.isEmpty()) {
            Tips.show(this, "没有可分享的笔记", Toast.LENGTH_SHORT);
            finish();
            return;
        }
        cropLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), r -> {
                    String uri = pendingUri;
                    pendingUri = null;
                    if (uri == null) return;
                    if (r.getResultCode() == RESULT_OK && r.getData() != null) {
                        RectF rect = r.getData().getParcelableExtra(CropBgActivity.EXTRA_CROP);
                        applyImage(uri, rect);
                    } else if (!uri.equals(bg.imageUri)) {
                        Gallery.deleteCopy(this, uri);
                    }
                });
        imagePicker = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), r -> {
                    Intent data = r.getData();
                    Uri src = data == null ? null : data.getData();
                    if (src == null) return;
                    String saved = Gallery.save(this, src);
                    if (saved == null) {
                        Tips.show(this, "图片读取失败", Toast.LENGTH_SHORT);
                        return;
                    }
                    showCrop(saved, false);
                });
        findViewById(R.id.btn_image).setOnClickListener(v -> {
            try {
                imagePicker.launch(Gallery.intent());
            } catch (Exception e) {
                Tips.show(this, "无法打开相册", Toast.LENGTH_SHORT);
            }
        });
        findViewById(R.id.btn_preset).setOnClickListener(v -> pickPreset());
        findViewById(R.id.btn_color).setOnClickListener(v -> pickColor());
        btnCrop = findViewById(R.id.btn_crop);
        btnCrop.setOnClickListener(v -> {
            if (bg.type == ShareBg.TYPE_IMAGE && !bg.imageUri.isEmpty()) {
                showCrop(bg.imageUri, true);
            }
        });
        updateBgName();
        renderLayers();
    }

    private void updateBgName() {
        String desc;
        if (bg.type == ShareBg.TYPE_IMAGE) desc = "图片";
        else if (bg.type == ShareBg.TYPE_COLOR) desc = ColorCodes.hex(bg.color);
        else desc = ShareBg.PRESET_NAMES[bg.preset];
        tvBgName.setText("背景：" + desc);
        if (btnCrop != null) {
            btnCrop.setVisibility(bg.type == ShareBg.TYPE_IMAGE ? View.VISIBLE : View.GONE);
        }
    }
    /** 打开全屏取景页：拖动/缩放图片决定用哪一块；existing 为 true 时用已有取景区域初始化。 */
    private void showCrop(final String uri, final boolean existing) {
        if (CardBg.preview(this, uri) == null) {
            if (!existing) applyImage(uri, null);
            return;
        }
        pendingUri = uri;
        Intent i = new Intent(this, CropBgActivity.class);
        i.putExtra(CropBgActivity.EXTRA_URI, uri);
        i.putExtra(CropBgActivity.EXTRA_ASPECT, canvasAspect());
        if (existing) i.putExtra(CropBgActivity.EXTRA_CROP, bg.crop());
        cropLauncher.launch(i);
    }
    /** 导出画布（宽 / 高），取景框按它固定比例。 */
    private float canvasAspect() {
        int gap = layers.size() > 1 ? dp(16) : 0;
        int width = 1;
        int height = gap;
        for (Bitmap b : layers) {
            width = Math.max(width, b.getWidth());
            height += b.getHeight() + gap;
        }
        if (width <= 0 || height <= 0) return 1f;
        return width / (float) height;
    }
    /** 应用图片背景：rect 为取景区域（归一化），null 表示整张图。 */
    private void applyImage(String uri, android.graphics.RectF rect) {
        String old = bg.imageUri;
        bg.setImage(uri);
        if (rect != null) bg.setCrop(rect);
        bg.save(this);
        if (old != null && !old.equals(uri)) Gallery.deleteCopy(this, old);
        CardBg.clear();
        updateBgName();
        if (!layers.isEmpty() && layerText == bg.textColor()) refresh();
        else renderLayers();
    }

    /** 当前文字颜色下重新渲染正文图层（要在主线程建 TextView，所以直接同步做）。 */
    private void renderLayers() {
        final int tc = bg.textColor();
        List<Bitmap> out = new ArrayList<>();
        try {
            for (Note n : notes) out.add(ShareUtils.renderNoteLayer(this, n, tc));
        } catch (Exception ignored) {
        }
        layers.clear();
        layers.addAll(out);
        layerText = tc;
        refresh();
    }

    /** 按当前背景合成预览图。 */
    private void refresh() {
        if (layers.isEmpty() || layerText != bg.textColor()) {
            renderLayers();
            return;
        }
        final ShareBg snapshot = bg.copy();
        final List<Bitmap> parts = new ArrayList<>(layers);
        final int my = ++seq;
        tvLoading.setVisibility(View.VISIBLE);
        new Thread(() -> {
            Bitmap preview = null;
            try {
                Bitmap full = ShareUtils.compose(this, parts, snapshot);
                preview = scaleDown(full, 720, 1600);
            } catch (Exception ignored) {
            }
            final Bitmap p = preview;
            ui.post(() -> {
                if (my != seq || isFinishing() || isDestroyed()) return;
                tvLoading.setVisibility(View.GONE);
                if (p != null) ivPreview.setImageBitmap(p);
            });
        }).start();
    }

    private static Bitmap scaleDown(Bitmap src, int maxW, int maxH) {
        if (src == null) return null;
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= 0 || h <= 0) return src;
        float s = Math.min(1f, Math.min(maxW / (float) w, maxH / (float) h));
        if (s >= 0.999f) return src;
        return Bitmap.createScaledBitmap(src, Math.max(1, Math.round(w * s)),
                Math.max(1, Math.round(h * s)), true);
    }

    private void applyBgChange() {
        bg.save(this);
        updateBgName();
        if (!layers.isEmpty() && layerText == bg.textColor()) refresh();
        else renderLayers();
    }

    private void pickPreset() {
        new MaterialAlertDialogBuilder(this)
                .setTitle("预设背景")
                .setSingleChoiceItems(ShareBg.PRESET_NAMES,
                        bg.type == ShareBg.TYPE_PRESET ? bg.preset : -1, (d, which) -> {
                            d.dismiss();
                            bg.setPreset(which);
                            applyBgChange();
                        })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 纯色背景：色盘 + 亮度 + HEX/RGB 输入。 */
    private void pickColor() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(4));
        final ColorWheelView wheel = new ColorWheelView(this);
        int init = bg.type == ShareBg.TYPE_COLOR ? bg.color : 0xFF3F6FD8;
        wheel.setColor(init);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(dp(230), dp(230));
        wlp.gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(wheel, wlp);
        final View preview = new View(this);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        plp.topMargin = dp(14);
        box.addView(preview, plp);
        preview.setBackgroundColor(wheel.getColor());
        final SeekBar bright = new SeekBar(this);
        bright.setMax(100);
        bright.setProgress(Math.round(wheel.getValue() * 100f));
        box.addView(bright);
        final TextView tip = new TextView(this);
        tip.setTextSize(12);
        tip.setTextColor(0x99000000);
        tip.setText("亮度");
        box.addView(tip);
        final TextView hexNow = new TextView(this);
        hexNow.setTextSize(13);
        hexNow.setTextColor(0xFF000000);
        hexNow.setText("当前 " + ColorCodes.hex(wheel.getColor()));
        box.addView(hexNow);
        final int[] presetColors = {0xFF000000, 0xFFFFFFFF, 0xFFE53935, 0xFFFB8C00,
                0xFFFDD835, 0xFF43A047, 0xFF00ACC1, 0xFF1E88E5, 0xFF8E24AA};
        final String[] presetNames = {"黑", "白", "红", "橙", "黄", "绿", "青", "蓝", "紫"};
        LinearLayout presets = new LinearLayout(this);
        presets.setOrientation(LinearLayout.HORIZONTAL);
        presets.setGravity(Gravity.CENTER);
        for (int i = 0; i < presetColors.length; i++) {
            final int pc = presetColors[i];
            View dot = new View(this);
            android.graphics.drawable.GradientDrawable gd =
                    new android.graphics.drawable.GradientDrawable();
            gd.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            gd.setColor(pc);
            gd.setStroke(dp(1), 0x33000000);
            dot.setBackground(gd);
            dot.setContentDescription(presetNames[i]);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(26), dp(26));
            dlp.setMarginEnd(dp(7));
            presets.addView(dot, dlp);
            dot.setOnClickListener(v -> {
                wheel.setColor(pc);
                bright.setProgress(Math.round(wheel.getValue() * 100f));
                preview.setBackgroundColor(wheel.getColor());
                hexNow.setText("当前 " + ColorCodes.hex(wheel.getColor()));
            });
        }
        LinearLayout.LayoutParams presetsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        presetsLp.topMargin = dp(14);
        box.addView(presets, 1, presetsLp);
        final EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setTextSize(13);
        et.setHint("HEX：#FF5733　或　RGB：255,87,51");
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.topMargin = dp(8);
        box.addView(et, elp);
        final TextView codeTip = new TextView(this);
        codeTip.setTextSize(12);
        codeTip.setTextColor(0x99000000);
        codeTip.setText("支持 HEX（#RRGGBB / RRGGBB）与 RGB（255,87,51），也可直接点色盘取色。");
        box.addView(codeTip);
        final TextView applyCode = new TextView(this);
        applyCode.setText("套用编码");
        applyCode.setTextSize(14);
        applyCode.setPadding(0, dp(10), 0, dp(10));
        applyCode.setTextColor(0xFF1A73E8);
        box.addView(applyCode);
        wheel.setOnColorChanged(c -> {
            preview.setBackgroundColor(c);
            hexNow.setText("当前 " + ColorCodes.hex(c));
        });
        bright.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                wheel.setValue(Math.max(0.05f, p / 100f));
                preview.setBackgroundColor(wheel.getColor());
                hexNow.setText("当前 " + ColorCodes.hex(wheel.getColor()));
            }
            @Override
            public void onStartTrackingTouch(SeekBar sb) {
            }
            @Override
            public void onStopTrackingTouch(SeekBar sb) {
            }
        });
        applyCode.setOnClickListener(v -> {
            int c = ColorCodes.parse(et.getText().toString());
            if (c == 0) {
                Tips.show(this, "格式不对，HEX 写 #RRGGBB，RGB 写 255,87,51", Toast.LENGTH_SHORT);
                return;
            }
            wheel.setColor(c);
            bright.setProgress(Math.round(wheel.getValue() * 100f));
            preview.setBackgroundColor(wheel.getColor());
            hexNow.setText("当前 " + ColorCodes.hex(wheel.getColor()));
        });
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        new MaterialAlertDialogBuilder(this)
                .setTitle("背景颜色")
                .setView(sv)
                .setNegativeButton("取消", null)
                .setPositiveButton("应用", (d, w) -> {
                    bg.setColor(wheel.getColor());
                    applyBgChange();
                })
                .show();
    }

    private static String fileName(Note n) {
        String t = n.title == null ? "" : n.title.trim();
        if (t.isEmpty()) t = "笔记";
        t = t.replaceAll("[\\\\/:*?\"<>|\\r\\n]", "_");
        if (t.length() > 24) t = t.substring(0, 24);
        return t;
    }

    /** 按当前背景生成完整图片并拉起系统分享。 */
    private void doShare() {
        if (busy) return;
        if (layers.isEmpty() || layerText != bg.textColor()) {
            Tips.show(this, "预览还在生成，请稍候", Toast.LENGTH_SHORT);
            return;
        }
        busy = true;
        final ShareBg snapshot = bg.copy();
        final List<Bitmap> parts = new ArrayList<>(layers);
        final List<Note> ns = new ArrayList<>(notes);
        Tips.show(this, "正在生成图片…", Toast.LENGTH_SHORT);
        new Thread(() -> {
            Bitmap out = null;
            try {
                out = ShareUtils.compose(this, parts, snapshot);
            } catch (Exception ignored) {
            }
            final Bitmap fout = out;
            ui.post(() -> {
                busy = false;
                if (isFinishing() || isDestroyed()) return;
                if (fout == null) {
                    Tips.show(this, "生成图片失败", Toast.LENGTH_SHORT);
                    return;
                }
                String name = ns.size() == 1 ? fileName(ns.get(0))
                        : "笔记合集_" + ns.size() + "条";
                if (saveMode) {
                    try {
                        String path = com.mori.notebook.util.ExportUtils.saveBitmap(this, name, fout);
                        Tips.show(this, "已导出到 " + path, Toast.LENGTH_LONG);
                    } catch (Exception e) {
                        Tips.show(this, "导出失败：" + e.getMessage(), Toast.LENGTH_SHORT);
                    }
                } else if (ns.size() == 1) {
                    Note n = ns.get(0);
                    ShareUtils.shareBitmap(this, fout, fileName(n),
                            n.title == null ? "" : n.title, "分享笔记图片");
                } else {
                    ShareUtils.shareBitmap(this, fout, "笔记合集_" + ns.size() + "条",
                            "笔记合集", "分享笔记图片");
                }
            });
        }).start();
    }

    /**
     * 退出分享 / 导出图片页时清空导入的背景图：删掉私有副本，回到预设背景。
     * 只在用户离开页面（走 finish）时执行；系统重建、切后台不会触发。
     */
    @Override
    public void finish() {
        clearImportedImage();
        super.finish();
    }
    /** 清空导入的图片背景（预设 / 纯色保留）。 */
    private void clearImportedImage() {
        if (bg == null || bg.type != ShareBg.TYPE_IMAGE || notes.isEmpty()) return;
        String uri = bg.imageUri;
        bg.type = ShareBg.TYPE_PRESET;
        bg.preset = 0;
        bg.color = 0xFFFFFFFF;
        bg.imageUri = "";
        bg.cropL = 0f;
        bg.cropT = 0f;
        bg.cropR = 1f;
        bg.cropB = 1f;
        bg.save(this);
        Gallery.deleteCopy(this, uri);
        CardBg.clear();
    }
}

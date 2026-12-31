package com.mori.notebook.ui;
import com.mori.notebook.R;
import com.mori.notebook.util.CardBg;
import com.mori.notebook.widget.CropBgView;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.os.Bundle;
/** 全屏取景页：图片铺满整页，中央固定比例的取景框决定用哪一块作分享背景。 */
public class CropBgActivity extends BaseActivity {
    public static final String EXTRA_URI = "uri";
    public static final String EXTRA_ASPECT = "aspect";
    public static final String EXTRA_CROP = "crop";
    private CropBgView view;
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_crop_bg);
        view = findViewById(R.id.crop_view);
        Intent in = getIntent();
        view.setAspect(in.getFloatExtra(EXTRA_ASPECT, 1f));
        findViewById(R.id.btn_cancel).setOnClickListener(v -> {
            setResult(RESULT_CANCELED);
            finish();
        });
        findViewById(R.id.btn_ok).setOnClickListener(v -> {
            Intent data = new Intent();
            data.putExtra(EXTRA_CROP, view.getCropNorm());
            setResult(RESULT_OK, data);
            finish();
        });
        String uri = in.getStringExtra(EXTRA_URI);
        Bitmap bmp = CardBg.preview(this, uri);
        if (bmp == null) {
            setResult(RESULT_CANCELED);
            finish();
            return;
        }
        RectF crop = in.getParcelableExtra(EXTRA_CROP);
        view.setBitmap(bmp, crop);
    }
}

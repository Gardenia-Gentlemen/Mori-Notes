package com.mori.notebook.ui;

import android.os.Bundle;
import android.widget.TextView;

import com.google.android.material.appbar.MaterialToolbar;
import com.mori.notebook.R;
import com.mori.notebook.util.MarkdownRenderer;

/** v1.14：整页 Markdown 预览（只读，全屏滚动）。 */
public class PreviewActivity extends BaseActivity {
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_CONTENT = "content";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_preview);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        toolbar.setTitle("预览");
        String title = getIntent().getStringExtra(EXTRA_TITLE);
        if (title == null) title = "";
        title = title.trim();
        if (!title.isEmpty()) toolbar.setTitle(title);
        String md = getIntent().getStringExtra(EXTRA_CONTENT);
        if (md == null) md = "";
        TextView tv = findViewById(R.id.tv_preview);
        tv.setTextColor(themeColor(com.google.android.material.R.attr.colorOnSurface, 0xFF1C1B1F));
        if (md.trim().isEmpty()) {
            tv.setText("还没有可预览的内容");
        } else {
            tv.setText(MarkdownRenderer.render(md));
        }
        tv.setTextIsSelectable(true);
    }
}

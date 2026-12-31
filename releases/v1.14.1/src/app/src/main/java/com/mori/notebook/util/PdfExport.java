package com.mori.notebook.util;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.print.PageRange;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;
import android.print.PrintManager;
import android.print.pdf.PrintedPdfDocument;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;

import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * v1.14：用系统打印框架导出 PDF（系统打印界面里选「保存为 PDF」即可落地成文件）。
 * 不引第三方依赖：PrintedPdfDocument + StaticLayout 分页。
 */
public final class PdfExport {

    private PdfExport() {
    }

    /** 打开系统打印界面；返回是否成功发起 */
    public static boolean print(Activity act, String title, String markdown) {
        if (act == null) return false;
        try {
            PrintManager pm = (PrintManager) act.getSystemService(Context.PRINT_SERVICE);
            if (pm == null) return false;
            String job = (title == null || title.trim().isEmpty()) ? "笔记" : title.trim();
            PrintAttributes attrs = new PrintAttributes.Builder()
                    .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                    .setResolution(new PrintAttributes.Resolution("mori", "Mori", 300, 300))
                    .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                    .build();
            pm.print(job, new Adapter(act, job, markdown == null ? "" : markdown), attrs);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    private static class Adapter extends PrintDocumentAdapter {

        private final Context ctx;
        private final String title;
        private final String md;
        private PrintAttributes attrs;
        private StaticLayout layout;
        private final List<Integer> pageStarts = new ArrayList<>();
        private int pageCount = 1;
        private int pad;

        Adapter(Context ctx, String title, String md) {
            this.ctx = ctx;
            this.title = title;
            this.md = md;
        }

        private int dpi() {
            if (attrs == null || attrs.getResolution() == null) return 300;
            return attrs.getResolution().getHorizontalDpi();
        }

        /** 把标题 + Markdown 渲染后的富文本排成一个 StaticLayout，再按页高切页 */
        private void build() {
            int dpi = dpi();
            int pageW = attrs.getMediaSize().getWidthMils() * dpi / 1000;
            int pageH = attrs.getMediaSize().getHeightMils() * dpi / 1000;
            pad = (int) (dpi * 0.7f);
            int width = Math.max(1, pageW - pad * 2);

            TextPaint paint = new TextPaint();
            paint.setAntiAlias(true);
            paint.setColor(0xFF1C1B1F);
            paint.setTextSize(11f * dpi / 72f);

            SpannableStringBuilder sb = new SpannableStringBuilder();
            int ts = sb.length();
            sb.append(title);
            sb.append("\n");
            int te = sb.length();
            sb.setSpan(new StyleSpan(Typeface.BOLD), ts, te, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new RelativeSizeSpan(1.6f), ts, te, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.append("\n");
            sb.append(MarkdownRenderer.render(md));

            layout = StaticLayout.Builder
                    .obtain(sb, 0, sb.length(), paint, width)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(0f, 1.25f)
                    .setIncludePad(false)
                    .build();

            int avail = Math.max(1, pageH - pad * 2);
            pageStarts.clear();
            int line = 0;
            int total = layout.getLineCount();
            while (line < total) {
                int startLine = line;
                float used = 0f;
                while (line < total) {
                    float lh = layout.getLineBottom(line) - layout.getLineTop(line);
                    if (used + lh > avail && line > startLine) break;
                    used += lh;
                    line++;
                }
                pageStarts.add(startLine);
            }
            pageCount = pageStarts.isEmpty() ? 1 : pageStarts.size();
        }

        @Override
        public void onLayout(PrintAttributes oldAttributes, PrintAttributes newAttributes,
                             CancellationSignal cancellationSignal, LayoutResultCallback callback,
                             Bundle extras) {
            attrs = newAttributes;
            try {
                build();
                PrintDocumentInfo info = new PrintDocumentInfo.Builder(title + ".pdf")
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(pageCount)
                        .build();
                callback.onLayoutFinished(info, !newAttributes.equals(oldAttributes));
            } catch (Throwable e) {
                callback.onLayoutFailed(e.getMessage() == null ? "排版失败" : e.getMessage());
            }
        }

        private static boolean inRanges(PageRange[] pages, int index) {
            if (pages == null || pages.length == 0) return true;
            for (PageRange r : pages) {
                if (index >= r.getStart() && index <= r.getEnd()) return true;
            }
            return false;
        }

        @Override
        public void onWrite(PageRange[] pages, ParcelFileDescriptor destination,
                            CancellationSignal cancellationSignal,
                            WriteResultCallback callback) {
            PrintedPdfDocument doc = null;
            try {
                if (layout == null) build();
                doc = new PrintedPdfDocument(ctx, attrs);
                for (int i = 0; i < pageCount; i++) {
                    if (!inRanges(pages, i)) continue;
                    int startLine = pageStarts.get(Math.min(i, pageStarts.size() - 1));
                    PrintedPdfDocument.Page page = doc.startPage(i);
                    Canvas cv = page.getCanvas();
                    cv.drawColor(Color.WHITE);
                    int pdpi = dpi();
                    Rect rect = new Rect(0, 0,
                            attrs.getMediaSize().getWidthMils() * pdpi / 1000,
                            attrs.getMediaSize().getHeightMils() * pdpi / 1000);
                    cv.save();
                    cv.clipRect(rect);
                    cv.translate(rect.left + pad, rect.top + pad - layout.getLineTop(startLine));
                    layout.draw(cv);
                    cv.restore();
                    doc.finishPage(page);
                }
                FileOutputStream fos = new FileOutputStream(destination.getFileDescriptor());
                doc.writeTo(fos);
                fos.flush();
                doc.close();
                doc = null;
                try {
                    destination.close();
                } catch (Throwable ignored) {
                }
                callback.onWriteFinished(new PageRange[]{PageRange.ALL_PAGES});
            } catch (Throwable e) {
                if (doc != null) {
                    try {
                        doc.close();
                    } catch (Throwable ignored) {
                    }
                }
                callback.onWriteFailed(e.getMessage() == null ? "写入失败" : e.getMessage());
            }
        }
    }
}

package com.mori.notebook.ui;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import com.mori.notebook.data.Countdown;
import com.mori.notebook.util.ExportUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 倒数日整屏截图与保存/分享（从 CountdownFullScreenActivity 抽出）。 */
final class CardShot {
    private CardShot() {
    }

    private static void toast(Activity a, String msg) {
        com.mori.notebook.util.Tips.show(a, msg, Toast.LENGTH_SHORT);
    }

    /** 把整屏画成一张图（临时隐藏菜单与提示文字）。 */
    static Bitmap snapshot(Activity a, View menuView, View hintView) {
        View contentRoot = a.getWindow().getDecorView().findViewById(android.R.id.content);
        if (!(contentRoot instanceof ViewGroup) || ((ViewGroup) contentRoot).getChildCount() == 0) {
            return null;
        }
        View root = ((ViewGroup) contentRoot).getChildAt(0);
        if (root.getWidth() <= 0 || root.getHeight() <= 0) {
            return null;
        }
        int menuVis = menuView.getVisibility();
        int hintVis = hintView.getVisibility();
        menuView.setVisibility(View.INVISIBLE);
        hintView.setVisibility(View.INVISIBLE);
        try {
            Bitmap bmp = Bitmap.createBitmap(root.getWidth(), root.getHeight(),
                    Bitmap.Config.ARGB_8888);
            root.draw(new Canvas(bmp));
            return bmp;
        } catch (Exception e) {
            return null;
        } finally {
            menuView.setVisibility(menuVis);
            hintView.setVisibility(hintVis);
        }
    }

    /** 图片文件名：标题去掉非法字符后加时间戳。 */
    static String name(Countdown item) {
        String base = TextUtils.isEmpty(item.title) ? "倒数日" : item.title.trim();
        base = base.replaceAll("[\\/:*?\"<>|\s]+", "-");
        return base + "-"
                + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA).format(new Date());
    }

    /** 保存整屏图片到相册。 */
    static void save(Activity a, View menuView, View hintView, Countdown item) {
        Bitmap bmp = snapshot(a, menuView, hintView);
        if (bmp == null) {
            toast(a, "画面还没准备好");
            return;
        }
        try {
            String path = ExportUtils.saveBitmap(a, name(item), bmp);
            toast(a, "已保存到 " + path);
        } catch (Exception e) {
            toast(a, "保存失败：" + e.getMessage());
        } finally {
            bmp.recycle();
        }
    }

    /** 分享整屏图片：先写缓存，再交给系统分享面板。 */
    static void share(Activity a, View menuView, View hintView, Countdown item) {
        Bitmap bmp = snapshot(a, menuView, hintView);
        if (bmp == null) {
            toast(a, "画面还没准备好");
            return;
        }
        File file = new File(a.getCacheDir(), "share/" + name(item) + ".png");
        try {
            File dir = file.getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();
            FileOutputStream os = new FileOutputStream(file);
            bmp.compress(Bitmap.CompressFormat.PNG, 100, os);
            os.flush();
            os.close();
        } catch (Exception e) {
            toast(a, "分享失败：" + e.getMessage());
            return;
        } finally {
            bmp.recycle();
        }
        try {
            Uri uri = androidx.core.content.FileProvider.getUriForFile(a,
                    a.getPackageName() + ".fileprovider", file);
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("image/png");
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(Intent.createChooser(send, "分享图片"));
        } catch (Exception e) {
            toast(a, "没有可用的分享应用");
        }
    }
}

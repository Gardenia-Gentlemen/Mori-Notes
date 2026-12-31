package com.mori.notebook.util;

import android.content.Context;
import android.content.SharedPreferences;

/** 界面偏好设置 */
public class UiPrefs {
    private static final String P = "ui_prefs";
    private static final String K_BOLD = "home_title_bold";
    private static final String K_SCALE = "home_title_scale";

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(P, Context.MODE_PRIVATE);
    }

    private static Boolean cBold;
    private static Float cScale;

    public static boolean isHomeTitleBold(Context c) {
        Boolean v = cBold;
        if (v == null) {
            v = sp(c).getBoolean(K_BOLD, true);
            cBold = v;
        }
        return v;
    }

    public static void setHomeTitleBold(Context c, boolean v) {
        cBold = v;
        sp(c).edit().putBoolean(K_BOLD, v).apply();
    }

    /** 标题字号倍率，范围 0.9 ~ 1.3 */
    public static float getHomeTitleScale(Context c) {
        Float v = cScale;
        if (v == null) {
            v = sp(c).getFloat(K_SCALE, 1.0f);
            cScale = v;
        }
        return v;
    }

    public static void setHomeTitleScale(Context c, float v) {
        cScale = v;
        sp(c).edit().putFloat(K_SCALE, v).apply();
    }

    private static final String K_TREE = "store_tree_uri";

    public static android.net.Uri getTreeUri(Context c) {
        String v = sp(c).getString(K_TREE, null);
        return v == null ? null : android.net.Uri.parse(v);
    }

    public static void setTreeUri(Context c, android.net.Uri uri) {
        if (uri == null) {
            sp(c).edit().remove(K_TREE).apply();
        } else {
            sp(c).edit().putString(K_TREE, uri.toString()).apply();
        }
    }

    private static final String K_START_PAGE = "start_page";
    /** 启动页：0=倒数日 1=记事本 2=待办，默认 1 */
    public static int getStartPage(Context c) {
        return sp(c).getInt(K_START_PAGE, 1);
    }
    public static void setStartPage(Context c, int v) {
        sp(c).edit().putInt(K_START_PAGE, v).apply();
    }
    private static final String K_THEME = "theme_mode";
    public static int getThemeMode(Context c) {
        return sp(c).getInt(K_THEME, 0);
    }
    public static void setThemeMode(Context c, int v) {
        sp(c).edit().putInt(K_THEME, v).apply();
    }
    private static final String K_GRID = "grid_mode";
    public static boolean isGridMode(Context c) {
        return sp(c).getBoolean(K_GRID, false);
    }
    public static void setGridMode(Context c, boolean v) {
        sp(c).edit().putBoolean(K_GRID, v).apply();
    }
    private static final String K_FONT_SP = "editor_font_sp";
    private static final String K_FONT_FAMILY = "editor_font_family";
    public static float getEditorFontSp(Context c) {
        return sp(c).getFloat(K_FONT_SP, 16f);
    }
    public static void setEditorFontSp(Context c, float v) {
        sp(c).edit().putFloat(K_FONT_SP, v).apply();
    }
    public static String getEditorFontFamily(Context c) {
        return sp(c).getString(K_FONT_FAMILY, "sans");
    }
    public static void setEditorFontFamily(Context c, String v) {
        sp(c).edit().putString(K_FONT_FAMILY, v).apply();
    }

    // ============ 排序 / 筛选 ============

    private static final String K_SORT = "sort_mode";
    /** 排序方式：0=更新时间 1=创建时间 2=标题 */
    public static int getSortMode(Context c) {
        return sp(c).getInt(K_SORT, 0);
    }
    public static void setSortMode(Context c, int v) {
        sp(c).edit().putInt(K_SORT, v).apply();
    }

    private static final String K_TAG_FILTER = "tag_filter";
    /** 标签筛选，空字符串 = 不筛选 */
    public static String getTagFilter(Context c) {
        return sp(c).getString(K_TAG_FILTER, "");
    }
    public static void setTagFilter(Context c, String v) {
        sp(c).edit().putString(K_TAG_FILTER, v == null ? "" : v).apply();
    }

    private static final String K_FAV_ONLY = "fav_only";
    /** 只看收藏 */
    public static boolean isFavOnly(Context c) {
        return sp(c).getBoolean(K_FAV_ONLY, false);
    }
    public static void setFavOnly(Context c, boolean v) {
        sp(c).edit().putBoolean(K_FAV_ONLY, v).apply();
    }

    // ============ 编辑器 ============

    private static final String K_DRAFT = "draft_enabled";
    /** 草稿自动保存开关，默认开 */
    public static boolean isDraftEnabled(Context c) {
        return sp(c).getBoolean(K_DRAFT, true);
    }
    public static void setDraftEnabled(Context c, boolean v) {
        sp(c).edit().putBoolean(K_DRAFT, v).apply();
    }

    private static final String K_OUTLINE = "outline_enabled";
    public static boolean isOutlineEnabled(Context c) {
        return sp(c).getBoolean(K_OUTLINE, true);
    }
    public static void setOutlineEnabled(Context c, boolean v) {
        sp(c).edit().putBoolean(K_OUTLINE, v).apply();
    }
    private static final String K_LIST_AUTO = "list_auto_enter";
    /** 列表回车自动续写开关，默认关 */
    public static boolean isListAutoEnabled(Context c) {
        return sp(c).getBoolean(K_LIST_AUTO, false);
    }
    public static void setListAutoEnabled(Context c, boolean v) {
        sp(c).edit().putBoolean(K_LIST_AUTO, v).apply();
    }
    private static final String K_LIST_AUTO_UL = "list_auto_bullet";
    /** 无序列表（- / - [ ]）回车自动续写开关，默认关 */
    public static boolean isListBulletAutoEnabled(Context c) {
        return sp(c).getBoolean(K_LIST_AUTO_UL, false);
    }
    public static void setListBulletAuto(Context c, boolean v) {
        sp(c).edit().putBoolean(K_LIST_AUTO_UL, v).apply();
    }
    /** 设置页总开关：有序与无序一起开 / 关 */
    public static void setListAutoAll(Context c, boolean v) {
        sp(c).edit().putBoolean(K_LIST_AUTO, v).putBoolean(K_LIST_AUTO_UL, v).apply();
    }
    public static boolean isListAutoAny(Context c) {
        return isListAutoEnabled(c) || isListBulletAutoEnabled(c);
    }
}

package dev.lynkcohud;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Point;
import android.view.Display;

/** 只保存显示设置，不保存任何导航内容。 */
final class Prefs {
    static final String BOOT = "boot", MAP = "streets", RAW_MAP = "rawMap", CLARITY = "clarity", CARD = "cardType", SCALE = "scale", X = "x", Y = "y";
    private static final String DISPLAY_ID = "displayId", DISPLAY_NAME = "displayName",
            DISPLAY_SIZE = "displaySize", DISPLAY_UNIQUE = "displayUnique";

    final SharedPreferences sp;

    Prefs(Context c) { sp = c.getSharedPreferences("hud", Context.MODE_PRIVATE); }

    int displayId() { return sp.getInt(DISPLAY_ID, -1); }

    String displayName() { return sp.getString(DISPLAY_NAME, ""); }

    void display(Display d, Display[] all) {
        int sameName = 0;
        for (Display o : all) if (o.getName().equals(d.getName())) sameName++;
        sp.edit().putInt(DISPLAY_ID, d.getDisplayId()).putString(DISPLAY_NAME, d.getName())
                .putString(DISPLAY_SIZE, size(d)).putBoolean(DISPLAY_UNIQUE, sameName == 1).apply();
    }

    /**
     * 找回用户选过的屏幕。名称和分辨率必须一致；编号变了时，只有当初名称唯一才跟随新编号，
     * 否则宁可不显示，也不画到仪表或副驾屏。
     */
    Display findDisplay(Display[] all) {
        Display moved = null;
        for (Display d : all) {
            if (d.getDisplayId() == Display.DEFAULT_DISPLAY || !d.getName().equals(displayName())
                    || !size(d).equals(sp.getString(DISPLAY_SIZE, ""))) continue;
            if (d.getDisplayId() == displayId()) return d;
            if (moved != null) return null;
            moved = d;
        }
        return sp.getBoolean(DISPLAY_UNIQUE, false) ? moved : null;
    }

    private static String size(Display d) {
        Point p = new Point();
        d.getRealSize(p);
        return p.x + "x" + p.y;
    }

    boolean boot() { return sp.getBoolean(BOOT, false); }

    /** 是否显示街道地图。 */
    boolean map() { return sp.getBoolean(MAP, true); }

    /** 保留地图原来的背景，道路识别不好时使用。 */
    boolean rawMap() { return sp.getBoolean(RAW_MAP, false); }

    /** 三项都是百分比：大小 30-100，横向/纵向位置 0-100。 */
    int scale() { return sp.getInt(SCALE, 80); }

    /** 告诉地图画哪种桌面卡片：旧版 0 小、1 大，新版 4 小、5 大。 */
    int cardType() { return sp.getInt(CARD, 1); }

    /** 街道清晰度 0-100。 */
    int clarity() { return sp.getInt(CLARITY, 50); }

    int x() { return sp.getInt(X, 50); }

    int y() { return sp.getInt(Y, 50); }
}

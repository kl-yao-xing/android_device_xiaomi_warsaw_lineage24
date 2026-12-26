package org.lineageos.warsaw.displayenhance;

import android.content.Context;
import android.content.SharedPreferences;

public final class Prefs {
    private static final String FILE = "display_enhance";
    public static final String KEY_LDSR = "ldsr";
    public static final String KEY_MEMC = "memc";
    public static final String KEY_SDR2HDR = "sdr2hdr";
    public static final String KEY_LIMIT_FPS = "limit_fps";
    public static final String KEY_INPUT_FPS = "input_fps";
    public static final String KEY_TARGET_FPS = "target_fps";

    public static final int DEFAULT_INPUT_FPS = 55;
    public static final int DEFAULT_TARGET_FPS = 165;

    private Prefs() {}

    public static SharedPreferences get(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static boolean flag(Context context, String packageName, String key) {
        return get(context).getBoolean(key + ":" + packageName, false);
    }

    public static int intValue(Context context, String packageName, String key, int def) {
        return get(context).getInt(key + ":" + packageName, def);
    }

    public static void setFlag(Context context, String packageName, String key,
                               boolean value) {
        get(context).edit().putBoolean(key + ":" + packageName, value).apply();
    }

    public static void setInt(Context context, String packageName, String key, int value) {
        get(context).edit().putInt(key + ":" + packageName, value).apply();
    }

    /**
     * Per-title game scene NNID from /odm/etc/dqe/ASICScene.xml.  The Novatek
     * service selects GEX_* scenes by this value; video/general apps use 0.
     */
    public static int gexModeForPackage(String packageName) {
        if (packageName == null) {
            return 0;
        }
        switch (packageName) {
            case "com.miHoYo.Yuanshen":       // GEX_GENSHIN
                return 1;
            case "com.miHoYo.Nap":            // GEX_ZERO (绝区零)
                return 2;
            case "com.miHoYo.hkrpg":          // GEX_STAR
                return 3;
            case "com.tencent.tmgp.sgame":    // GEX_HONOR
                return 4;
            case "com.tencent.tmgp.pubgmhd":  // GEX_PUBG
                return 5;
            case "tv.danmaku.bili":           // GEX_ANIME_VIDEO
                return 6;
            case "com.tencent.KiHan":         // GEX_FIRE
                return 7;
            case "com.tencent.tmgp.dfm":      // GEX_DELTAFORCE
                return 8;
            default:
                return 0;
        }
    }
}

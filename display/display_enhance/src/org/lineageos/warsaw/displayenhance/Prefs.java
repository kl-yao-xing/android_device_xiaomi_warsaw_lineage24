package org.lineageos.warsaw.displayenhance;

import android.content.Context;
import android.content.SharedPreferences;

public final class Prefs {
    private static final String FILE = "display_enhance";
    public static final String KEY_LDSR = "ldsr";
    public static final String KEY_MEMC = "memc";
    public static final String KEY_SDR2HDR = "sdr2hdr";
    public static final String KEY_SHARPNESS = "sharpness";
    public static final String KEY_LIMIT_FPS = "limit_fps";
    public static final String KEY_INPUT_FPS = "input_fps";
    public static final String KEY_TARGET_FPS = "target_fps";
    public static final String KEY_VIDEO_MODE = "video_mode";
    public static final String KEY_MEMC_MODE = "memc_mode";
    public static final String KEY_LDSR_MODE = "ldsr_mode";
    public static final String KEY_LDSR_V2_MODE = "ldsr_v2_mode";
    public static final String KEY_SDR2HDR_MODE = "sdr2hdr_mode";
    public static final String KEY_SHARPNESS_MODE = "sharpness_mode";
    public static final String KEY_GEX_MODE = "gex_mode";
    public static final String KEY_CATEGORY = "category";
    public static final String KEY_ACTIVITY = "activity";

    public static final String CATEGORY_GAME = "game";
    public static final String CATEGORY_VIDEO = "video";

    public static final int DEFAULT_INPUT_FPS = 55;
    public static final int DEFAULT_TARGET_FPS = 165;

    private static final String[] PACKAGE_KEYS = {
            KEY_LDSR, KEY_MEMC, KEY_SDR2HDR, KEY_SHARPNESS, KEY_LIMIT_FPS, KEY_INPUT_FPS,
            KEY_TARGET_FPS, KEY_VIDEO_MODE, KEY_MEMC_MODE, KEY_LDSR_MODE,
            KEY_LDSR_V2_MODE, KEY_SDR2HDR_MODE, KEY_SHARPNESS_MODE, KEY_GEX_MODE
    };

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
     * Resolve the app type.  Stock cloud/VideoToolbox apps are classified by
     * their bundled config; other apps only appear after the user adds them
     * and chooses game or video.
     */
    public static String resolveCategory(Context context, String packageName) {
        if (packageName == null) {
            return null;
        }
        if (VideoConfig.isOfficial(context, packageName)) {
            return CATEGORY_VIDEO;
        }
        if (CloudConfig.isOfficial(context, packageName)) {
            return CATEGORY_GAME;
        }
        String saved = get(context).getString(KEY_CATEGORY + ":" + packageName, null);
        if (CATEGORY_GAME.equals(saved) || CATEGORY_VIDEO.equals(saved)) {
            return saved;
        }
        return null;
    }

    public static boolean isCustom(Context context, String packageName) {
        if (packageName == null) {
            return false;
        }
        if (VideoConfig.isOfficial(context, packageName)
                || CloudConfig.isOfficial(context, packageName)) {
            return false;
        }
        String saved = get(context).getString(KEY_CATEGORY + ":" + packageName, null);
        return CATEGORY_GAME.equals(saved) || CATEGORY_VIDEO.equals(saved);
    }

    public static void setCategory(Context context, String packageName, String category) {
        get(context).edit().putString(KEY_CATEGORY + ":" + packageName, category).apply();
    }

    public static String manualActivity(Context context, String packageName) {
        return get(context).getString(KEY_ACTIVITY + ":" + packageName, "");
    }

    public static void setManualActivity(Context context, String packageName,
                                         String activity) {
        get(context).edit().putString(KEY_ACTIVITY + ":" + packageName,
                activity == null ? "" : activity.trim()).apply();
    }

    public static int defaultInputFps(Context context, String packageName) {
        return CloudConfig.defaultParams(context, packageName).inputFps;
    }

    /**
     * Load the effective mode parameters for a package: cloud/generic defaults
     * overridden by values explicitly saved in the per-app dialog.
     */
    public static CloudConfig.Params loadParams(Context context, String packageName) {
        if (CATEGORY_VIDEO.equals(resolveCategory(context, packageName))) {
            CloudConfig.Params video = VideoConfig.defaultParams(context);
            video.inputFps = 0;
            video.targetFps = VideoConfig.FIXED_TARGET_FPS;
            video.gex = 0;
            video.gexMode = 0;
            video.hasGex = false;
            video.ldsrV2Mode = 0;
            return video;
        }
        CloudConfig.Params p = CloudConfig.defaultParams(context, packageName);
        SharedPreferences sp = get(context);
        p.memcMode = sp.getInt(KEY_MEMC_MODE + ":" + packageName, p.memcMode);
        p.ldsrMode = sp.getInt(KEY_LDSR_MODE + ":" + packageName, p.ldsrMode);
        p.ldsrV2Mode = sp.getInt(KEY_LDSR_V2_MODE + ":" + packageName, p.ldsrV2Mode);
        p.sdr2hdrMode = sp.getInt(KEY_SDR2HDR_MODE + ":" + packageName, p.sdr2hdrMode);
        p.sharpnessMode = sp.getInt(KEY_SHARPNESS_MODE + ":" + packageName, p.sharpnessMode);
        p.gexMode = sp.getInt(KEY_GEX_MODE + ":" + packageName, p.gexMode);
        p.inputFps = sp.getInt(KEY_INPUT_FPS + ":" + packageName, p.inputFps);
        if (p.gexMode > 0) {
            p.gex = 1;
        } else {
            p.gex = 0;
        }
        return p;
    }

    /**
     * True when the package has at least one enhancement switch enabled.
     * Used to pin configured apps at the top of the list.
     */
    public static boolean isConfigured(Context context, String packageName) {
        return flag(context, packageName, KEY_LDSR)
                || flag(context, packageName, KEY_MEMC)
                || flag(context, packageName, KEY_SDR2HDR)
                || flag(context, packageName, KEY_SHARPNESS);
    }

    public static void resetPackage(Context context, String packageName) {
        SharedPreferences.Editor editor = get(context).edit();
        for (String key : PACKAGE_KEYS) {
            editor.remove(key + ":" + packageName);
        }
        editor.apply();
    }
}

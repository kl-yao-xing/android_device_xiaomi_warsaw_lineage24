package org.lineageos.warsaw.displayenhance;

import android.content.Context;
import android.content.SharedPreferences;

public final class Prefs {
    private static final String FILE = "display_enhance";
    public static final String KEY_MASTER = "master_enabled";
    public static final String KEY_LDSR = "ldsr";
    public static final String KEY_MEMC = "memc";

    private Prefs() {}

    public static SharedPreferences get(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static boolean masterEnabled(Context context) {
        return get(context).getBoolean(KEY_MASTER, true);
    }

    public static boolean flag(Context context, String packageName, String key) {
        return get(context).getBoolean(key + ":" + packageName, false);
    }

    public static void setFlag(Context context, String packageName, String key,
                               boolean value) {
        get(context).edit().putBoolean(key + ":" + packageName, value).apply();
    }
}

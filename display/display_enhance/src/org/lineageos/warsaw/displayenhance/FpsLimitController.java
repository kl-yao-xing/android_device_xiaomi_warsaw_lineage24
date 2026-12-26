package org.lineageos.warsaw.displayenhance;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.SystemProperties;
import android.util.Log;

/**
 * Publishes the foreground application UID and target frame rate to the
 * libgui frame-rate limiter.  The value is intentionally non-persistent: a
 * reboot or a dead monitor must not leave a game throttled forever.
 */
final class FpsLimitController {
    private static final String TAG = "WarsawDisplayEnhance";
    private static final String PROPERTY = "sys.warsaw.fps_limit";
    private static String sLastValue;

    private FpsLimitController() {}

    static void clear() {
        set("0:0");
    }

    static void update(Context context, String packageName, int fps) {
        String value = "0:0";
        if (context != null && packageName != null && fps > 0) {
            try {
                ApplicationInfo ai = context.getPackageManager()
                        .getApplicationInfo(packageName, 0);
                if (ai.uid > 0) {
                    value = ai.uid + ":" + fps;
                }
            } catch (PackageManager.NameNotFoundException ignored) {
            }
        }
        set(value);
    }

    private static void set(String value) {
        if (value.equals(sLastValue)) {
            return;
        }
        try {
            SystemProperties.set(PROPERTY, value);
            sLastValue = value;
            Log.i(TAG, "fps limit " + value);
        } catch (Throwable t) {
            Log.w(TAG, "fps limit set failed: " + value, t);
        }
    }
}

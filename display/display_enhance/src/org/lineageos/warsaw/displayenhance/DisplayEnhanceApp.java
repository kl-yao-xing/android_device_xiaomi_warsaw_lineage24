package org.lineageos.warsaw.displayenhance;

import android.app.ActivityManager;
import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Point;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.UserManager;
import android.util.Log;
import android.view.Display;
import android.view.Surface;
import android.view.WindowManager;

import com.google.android.material.color.DynamicColors;

import java.util.List;

public class DisplayEnhanceApp extends Application {
    private static final String TAG = "WarsawDisplayEnhance";
    private static final int POLL_MS = 250;
    private static final long SETTLE_MS = 800;
    private static boolean sStarted;
    private static volatile boolean sLoggedTaskDenied;

    @Override
    public void onCreate() {
        super.onCreate();
        DynamicColors.applyToActivitiesIfAvailable(this);
        startMonitor(this);
    }

    public static void startMonitor(Context context) {
        synchronized (DisplayEnhanceApp.class) {
            if (sStarted) {
                return;
            }
            sStarted = true;
            final Context app = context.getApplicationContext();
            Thread thread = new Thread(() -> monitorLoop(app), "DisplayEnhanceMonitor");
            thread.setDaemon(true);
            thread.start();
        }
    }

    private static void monitorLoop(Context context) {
        ActivityManager am = (ActivityManager) context.getSystemService(
                Context.ACTIVITY_SERVICE);
        PowerManager pm = (PowerManager) context.getSystemService(
                Context.POWER_SERVICE);
        UserManager um = (UserManager) context.getSystemService(
                Context.USER_SERVICE);
        WindowManager wm = (WindowManager) context.getSystemService(
                Context.WINDOW_SERVICE);

        boolean initialOffDone = false;
        boolean applied = false;
        Profile lastApplied = null;
        long settleUntil = 0;
        int lastRotation = -1;
        int lastWidth = -1;
        int lastHeight = -1;

        String activePackage = null;
        String activeActivity = null;
        String activeCategory = null;
        int activeGameRefresh = 0;

        while (true) {
            try {
                if (!initialOffDone) {
                    // Clear anything left over by a previous app process or a
                    // crash before starting to apply per-app profiles.
                    if (NovatekClient.applyOff()) {
                        FpsLimitController.clear();
                        initialOffDone = true;
                    }
                    Thread.sleep(POLL_MS);
                    continue;
                }
                if (um != null && !um.isUserUnlocked()) {
                    applied = turnOffIfNeeded(applied);
                    lastApplied = null;
                    activePackage = null;
                    activeActivity = null;
                    activeCategory = null;
                    activeGameRefresh = 0;
                    FpsLimitController.clear();
                    Thread.sleep(300);
                    continue;
                }

                Display display = wm != null ? wm.getDefaultDisplay() : null;
                int rotation = display != null ? display.getRotation()
                        : Surface.ROTATION_0;
                boolean landscape = rotation == Surface.ROTATION_90
                        || rotation == Surface.ROTATION_270;
                Point size = new Point();
                if (display != null) {
                    display.getRealSize(size);
                }
                boolean screenOn = pm == null || pm.isInteractive();

                // Only geometry/rotation is watched continuously.  Panel
                // refresh rate is deliberately NOT monitored:
                //   - games sample it once when the game is launched
                //   - videos always use the stock fixed TargetFPS 60
                boolean geometryChanged = rotation != lastRotation
                        || size.x != lastWidth || size.y != lastHeight;
                if (geometryChanged) {
                    applied = turnOffIfNeeded(applied);
                    lastApplied = null;
                    FpsLimitController.clear();
                    lastRotation = rotation;
                    lastWidth = size.x;
                    lastHeight = size.y;
                    NovatekClient.updateScreenIfNeeded(context);
                    settleUntil = SystemClock.uptimeMillis() + SETTLE_MS;
                    Thread.sleep(POLL_MS);
                    continue;
                }

                // Retry geometry delivery if the service was unavailable above.
                NovatekClient.updateScreenIfNeeded(context);

                if (!screenOn) {
                    applied = turnOffIfNeeded(applied);
                    lastApplied = null;
                    activePackage = null;
                    activeActivity = null;
                    activeCategory = null;
                    activeGameRefresh = 0;
                    FpsLimitController.clear();
                    Thread.sleep(POLL_MS);
                    continue;
                }

                ComponentName top = topComponent(am);
                String pkg = top != null ? top.getPackageName() : null;
                String activity = top != null ? top.getClassName() : null;
                String category = pkg != null ? Prefs.resolveCategory(context, pkg) : null;

                if (pkg == null || category == null) {
                    applied = turnOffIfNeeded(applied);
                    lastApplied = null;
                    activePackage = null;
                    activeActivity = null;
                    activeCategory = null;
                    activeGameRefresh = 0;
                    FpsLimitController.clear();
                    Thread.sleep(POLL_MS);
                    continue;
                }

                boolean video = Prefs.CATEGORY_VIDEO.equals(category);
                if (video) {
                    // Stock DualDPU video path only runs for its configured
                    // package/activity pair and only in landscape.
                    if (!landscape || !matchesVideoActivity(context, pkg, activity)) {
                        applied = turnOffIfNeeded(applied);
                        lastApplied = null;
                        activePackage = null;
                        activeActivity = null;
                        activeCategory = null;
                        activeGameRefresh = 0;
                        FpsLimitController.clear();
                        Thread.sleep(POLL_MS);
                        continue;
                    }
                }

                boolean sameTarget = pkg.equals(activePackage)
                        && category.equals(activeCategory)
                        && (!video || (activity != null && activity.equals(activeActivity)));
                if (!sameTarget) {
                    // Switching app/activity/category: always go through an
                    // OFF + settle period before the new profile is applied.
                    if (applied) {
                        applied = turnOffIfNeeded(applied);
                        settleUntil = SystemClock.uptimeMillis() + SETTLE_MS;
                    }
                    lastApplied = null;
                    FpsLimitController.clear();
                    activePackage = pkg;
                    activeActivity = activity;
                    activeCategory = category;
                    if (video) {
                        activeGameRefresh = 0;
                    } else {
                        // Sample the panel refresh exactly once per game
                        // launch; later refresh changes are intentionally ignored.
                        activeGameRefresh = NovatekClient.currentPanelRefreshRate(context);
                    }
                } else if (video) {
                    activeActivity = activity;
                }

                Profile desired = Profile.load(context, pkg,
                        video ? 0 : activeGameRefresh, activity);
                if (!desired.anyFeature()) {
                    applied = turnOffIfNeeded(applied);
                    lastApplied = null;
                    FpsLimitController.clear();
                    Thread.sleep(POLL_MS);
                    continue;
                }

                if (applied && lastApplied != null && lastApplied.sameD2(desired)) {
                    updateLimiter(context, pkg, desired);
                    Thread.sleep(POLL_MS);
                    continue;
                }

                if (applied) {
                    // Never change directly between different D2 modes/paths.
                    NovatekClient.applyOff();
                    applied = false;
                    lastApplied = null;
                    settleUntil = SystemClock.uptimeMillis() + SETTLE_MS;
                    FpsLimitController.clear();
                    Thread.sleep(POLL_MS);
                    continue;
                }

                long now = SystemClock.uptimeMillis();
                if (now < settleUntil) {
                    FpsLimitController.clear();
                    Thread.sleep(POLL_MS);
                    continue;
                }

                if (NovatekClient.applyEnhance(desired)) {
                    applied = true;
                    lastApplied = desired;
                    updateLimiter(context, pkg, desired);
                    Log.i(TAG, "profile pkg=" + pkg
                            + (video ? " activity=" + activity : "")
                            + " " + desired.describe()
                            + " rotation=" + rotation);
                } else {
                    FpsLimitController.clear();
                }
                Thread.sleep(POLL_MS);
            } catch (InterruptedException e) {
                return;
            } catch (Throwable t) {
                Log.w(TAG, "monitor loop error", t);
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }

    private static boolean turnOffIfNeeded(boolean applied) {
        if (applied) {
            NovatekClient.applyOff();
            FpsLimitController.clear();
        }
        return false;
    }

    private static void updateLimiter(Context context, String pkg, Profile profile) {
        if (!profile.isVideo && profile.anyFeature() && profile.memc
                && profile.limitFps) {
            FpsLimitController.update(context, pkg, profile.inputFps);
        } else {
            FpsLimitController.clear();
        }
    }

    private static boolean matchesVideoActivity(Context context, String pkg,
                                                String activity) {
        if (activity == null) {
            return false;
        }
        if (VideoConfig.isOfficial(context, pkg)) {
            return VideoConfig.matchesActivity(context, pkg, activity);
        }
        String raw = Prefs.manualActivity(context, pkg);
        if (raw == null || raw.trim().isEmpty()) {
            return false;
        }
        for (String token : raw.split("[,;\\n]+")) {
            String candidate = token.trim();
            if (candidate.isEmpty()) {
                continue;
            }
            if (candidate.contains("/")) {
                candidate = candidate.substring(candidate.indexOf('/') + 1);
            }
            if (candidate.startsWith(".")) {
                candidate = pkg + candidate;
            }
            if (activity.equals(candidate)) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("deprecation")
    private static ComponentName topComponent(ActivityManager am) {
        if (am == null) {
            return null;
        }
        try {
            List<ActivityManager.RunningTaskInfo> tasks = am.getRunningTasks(1);
            if (tasks != null && !tasks.isEmpty()) {
                ActivityManager.RunningTaskInfo info = tasks.get(0);
                if (info.topActivity != null) {
                    return info.topActivity;
                }
            }
        } catch (SecurityException e) {
            if (!sLoggedTaskDenied) {
                sLoggedTaskDenied = true;
                Log.w(TAG, "getRunningTasks denied", e);
            }
        }
        return null;
    }
}

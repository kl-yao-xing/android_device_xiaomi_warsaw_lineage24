package org.lineageos.warsaw.displayenhance;

import android.app.ActivityManager;
import android.app.Application;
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
    private static final long VIDEO_SETTLE_MS = 1000;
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
        int lastRefresh = -1;
        long videoWaitStart = 0;
        String videoPackage = null;
        int videoFps = 0;
        int videoFpsAttempts = 0;
        boolean lastLandscape = false;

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
                    FpsLimitController.clear();
                    videoWaitStart = 0;
                    videoPackage = null;
                    videoFps = 0;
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
                int refresh = NovatekClient.currentPanelRefreshRate(context);
                boolean screenOn = pm == null || pm.isInteractive();

                boolean geometryChanged = rotation != lastRotation
                        || size.x != lastWidth || size.y != lastHeight
                        || refresh != lastRefresh;
                if (geometryChanged) {
                    // Always turn D2 off before changing geometry/rotation and
                    // only apply the new profile after a short settle time.
                    applied = turnOffIfNeeded(applied);
                    lastApplied = null;
                    FpsLimitController.clear();
                    lastRotation = rotation;
                    lastWidth = size.x;
                    lastHeight = size.y;
                    lastRefresh = refresh;
                    NovatekClient.updateScreenIfNeeded(context);
                    settleUntil = SystemClock.uptimeMillis() + SETTLE_MS;
                    videoWaitStart = 0;
                    videoPackage = null;
                    videoFps = 0;
                    videoFpsAttempts = 0;
                    lastLandscape = landscape;
                    Thread.sleep(POLL_MS);
                    continue;
                }

                // Retry geometry delivery if the service was unavailable above.
                NovatekClient.updateScreenIfNeeded(context);

                if (!screenOn) {
                    applied = turnOffIfNeeded(applied);
                    lastApplied = null;
                    FpsLimitController.clear();
                    videoWaitStart = 0;
                    videoPackage = null;
                    videoFps = 0;
                    videoFpsAttempts = 0;
                    lastLandscape = landscape;
                    Thread.sleep(POLL_MS);
                    continue;
                }

                String pkg = topPackage(am);
                Profile desired = pkg != null ? Profile.load(context, pkg, refresh) : null;
                boolean isVideoMode = desired != null && desired.videoMode;
                boolean hasFeature = desired != null && desired.anyFeature();

                if (pkg == null || !hasFeature || (isVideoMode && !landscape)) {
                    applied = turnOffIfNeeded(applied);
                    lastApplied = null;
                    FpsLimitController.clear();
                    if (isVideoMode && !landscape) {
                        videoWaitStart = 0;
                        videoPackage = pkg;
                        videoFps = 0;
                        videoFpsAttempts = 0;
                    } else if (!hasFeature) {
                        videoWaitStart = 0;
                        videoPackage = pkg;
                        videoFps = 0;
                        videoFpsAttempts = 0;
                    }
                    lastLandscape = landscape;
                    Thread.sleep(POLL_MS);
                    continue;
                }

                if (isVideoMode) {
                    long now = SystemClock.uptimeMillis();
                    boolean entered = videoPackage == null
                            || !videoPackage.equals(pkg) || !lastLandscape
                            || videoWaitStart == 0;
                    if (entered) {
                        applied = turnOffIfNeeded(applied);
                        lastApplied = null;
                        FpsLimitController.clear();
                        videoPackage = pkg;
                        videoWaitStart = now;
                        videoFps = 0;
                        videoFpsAttempts = 0;
                        lastLandscape = landscape;
                        Thread.sleep(POLL_MS);
                        continue;
                    }
                    if (now - videoWaitStart < VIDEO_SETTLE_MS) {
                        applied = turnOffIfNeeded(applied);
                        lastApplied = null;
                        FpsLimitController.clear();
                        lastLandscape = landscape;
                        Thread.sleep(POLL_MS);
                        continue;
                    }
                    if (videoFps <= 0) {
                        int fps = VideoFpsReader.read(pkg);
                        if (fps > 0) {
                            videoFps = fps;
                            videoFpsAttempts = 0;
                        } else {
                            videoFpsAttempts++;
                            if (videoFpsAttempts < 4) {
                                lastLandscape = landscape;
                                Thread.sleep(500);
                                continue;
                            }
                            videoFps = Math.max(1, desired.inputFps);
                            Log.w(TAG, "video fps unavailable, fallback=" + videoFps);
                        }
                    }
                    desired.inputFps = videoFps;
                    desired.targetFps = refresh > 0 ? refresh : desired.targetFps;
                    desired.limitFps = false;
                } else {
                    videoWaitStart = 0;
                    videoPackage = null;
                    videoFps = 0;
                    videoFpsAttempts = 0;
                }
                lastLandscape = landscape;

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
                    FpsLimitController.clear();
                    settleUntil = SystemClock.uptimeMillis() + SETTLE_MS;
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
                    Log.i(TAG, "profile pkg=" + pkg + " " + desired.describe()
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
        if (profile.anyFeature() && profile.memc && profile.limitFps
                && !profile.videoMode) {
            FpsLimitController.update(context, pkg, profile.inputFps);
        } else {
            FpsLimitController.clear();
        }
    }

    @SuppressWarnings("deprecation")
    private static String topPackage(ActivityManager am) {
        if (am == null) {
            return null;
        }
        try {
            List<ActivityManager.RunningTaskInfo> tasks = am.getRunningTasks(1);
            if (tasks != null && !tasks.isEmpty()) {
                ActivityManager.RunningTaskInfo info = tasks.get(0);
                if (info.topActivity != null) {
                    return info.topActivity.getPackageName();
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

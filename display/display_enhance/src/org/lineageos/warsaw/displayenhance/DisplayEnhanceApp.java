package org.lineageos.warsaw.displayenhance;

import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.os.PowerManager;
import android.os.UserManager;
import android.util.Log;

import com.google.android.material.color.DynamicColors;

import java.util.List;

public class DisplayEnhanceApp extends Application {
    private static final String TAG = "WarsawDisplayEnhance";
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
            Thread thread = new Thread(() -> monitorLoop(app),
                    "DisplayEnhanceMonitor");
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
        boolean lastLdsr = false;
        boolean lastMemc = false;
        boolean lastSdr2hdr = false;
        int lastInputFps = 0;
        int lastTargetFps = 0;
        int lastGexMode = 0;
        boolean applied = false;
        FpsLimitController.clear();

        while (true) {
            try {
                if (um != null && !um.isUserUnlocked()) {
                    Thread.sleep(500);
                    continue;
                }
                boolean screenOn = pm == null || pm.isInteractive();
                String pkg = null;
                boolean ldsr = false;
                boolean memc = false;
                boolean sdr2hdr = false;
                boolean limitFps = false;
                int inputFps = 0;
                int targetFps = 0;
                int gexMode = 0;
                if (screenOn) {
                    pkg = topPackage(am);
                    if (pkg != null) {
                        ldsr = Prefs.flag(context, pkg, Prefs.KEY_LDSR);
                        memc = Prefs.flag(context, pkg, Prefs.KEY_MEMC);
                        sdr2hdr = Prefs.flag(context, pkg, Prefs.KEY_SDR2HDR);
                        if (ldsr || memc || sdr2hdr) {
                            gexMode = Prefs.gexModeForPackage(pkg);
                        }
                        if (memc) {
                            inputFps = Prefs.intValue(context, pkg,
                                    Prefs.KEY_INPUT_FPS, Prefs.DEFAULT_INPUT_FPS);
                            targetFps = Prefs.intValue(context, pkg,
                                    Prefs.KEY_TARGET_FPS, Prefs.DEFAULT_TARGET_FPS);
                            limitFps = Prefs.flag(context, pkg, Prefs.KEY_LIMIT_FPS);
                        }
                    }
                    NovatekClient.updateScreenIfNeeded(context);
                }

                if (!screenOn || pkg == null || !memc || !limitFps) {
                    FpsLimitController.clear();
                } else {
                    FpsLimitController.update(context, pkg, inputFps);
                }

                if (!applied || ldsr != lastLdsr || memc != lastMemc
                        || sdr2hdr != lastSdr2hdr
                        || gexMode != lastGexMode
                        || (memc && (inputFps != lastInputFps || targetFps != lastTargetFps))) {
                    boolean ok = NovatekClient.applyEnhance(ldsr, memc, sdr2hdr,
                            inputFps, targetFps, gexMode);
                    if (ok) {
                        lastLdsr = ldsr;
                        lastMemc = memc;
                        lastSdr2hdr = sdr2hdr;
                        lastGexMode = gexMode;
                        lastInputFps = inputFps;
                        lastTargetFps = targetFps;
                        applied = true;
                        Log.i(TAG, "profile pkg=" + pkg + " ldsr=" + ldsr
                                + " memc=" + memc + " sdr2hdr=" + sdr2hdr
                                + " gexMode=" + gexMode
                                + " inputFps=" + inputFps + " targetFps=" + targetFps);
                    }
                }
                Thread.sleep(300);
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

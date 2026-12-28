package org.lineageos.warsaw.displayenhance;

import android.content.Context;
import android.graphics.Point;
import android.os.IBinder;
import android.os.Parcel;
import android.os.ServiceManager;
import android.util.Log;
import android.view.Display;
import android.view.Surface;
import android.view.WindowManager;

/**
 * Talks to the stock Novatek display enhancement service (InvokeID 36 and 61).
 * The command carries the full mode set so both the generic DP2 path and the
 * cloud-tuned GEX paths are reproduced exactly.
 */
public final class NovatekClient {
    private static final String TAG = "WarsawDisplayEnhance";
    private static final String SERVICE =
            "vendor.novatek.hardware.visdisplaysrv_v2.IVisdisplaysrv/default";
    private static final String DESCRIPTOR =
            "vendor.novatek.hardware.visdisplaysrv_v2.IVisdisplaysrv";
    private static final int TRANSACTION_INVOKE_STR = 6;

    private static IBinder sBinder;
    private static int sScreenWidth = -1;
    private static int sScreenHeight = -1;
    private static int sOrientation = -1;
    private static boolean sLoggedUnavailable;

    private NovatekClient() {}

    private static synchronized IBinder binder() {
        if (sBinder == null || !sBinder.isBinderAlive()) {
            sBinder = ServiceManager.getService(SERVICE);
            if (sBinder == null && !sLoggedUnavailable) {
                sLoggedUnavailable = true;
                Log.w(TAG, "Novatek service unavailable: " + SERVICE);
            } else if (sBinder != null) {
                sLoggedUnavailable = false;
            }
        }
        return sBinder;
    }

    private static synchronized boolean invoke(String command) {
        IBinder b = binder();
        if (b == null) {
            return false;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeString(command);
            boolean ok = b.transact(TRANSACTION_INVOKE_STR, data, reply, 0);
            if (!ok) {
                Log.w(TAG, "binder transaction failed: " + command);
                sBinder = null;
                return false;
            }
            int status = reply.readInt();
            int ret = reply.readInt();
            if (status != 0 || ret != 0) {
                Log.w(TAG, "invoke rejected: status=" + status + " ret=" + ret
                        + " " + command);
                return false;
            }
            Log.i(TAG, "invoke ok: " + command);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "binder transaction exception", t);
            sBinder = null;
            return false;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    public static boolean applyOff() {
        return invoke("InvokeID:36, Category:0, InputFPS:0, TargetFPS:0"
                + ", MEMC:0, MEMCMode:0, LDSR:0, LDSRMode:0, LDSRV2Mode:0"
                + ", SDR2HDR:0, SDR2HDRMode:0, Sharpness:0, SharpnessMode:0"
                + ", 3DLUT:0, 3DLUTMode:0, GEX:0, GEXMode:0, EMV:0, EMVMode:0");
    }

    public static boolean applyEnhance(Profile p) {
        if (p == null || !p.anyFeature()) {
            return applyOff();
        }
        if (p.isVideo) {
            // Stock VideoToolbox dualDPU path: Category=1, no InputFPS, no
            // GEX, and TargetFPS is always fixed to 60 regardless of the
            // current panel refresh rate.
            String videoCommand = "InvokeID:36, Category:1"
                    + ", TargetFPS:" + VideoConfig.FIXED_TARGET_FPS
                    + ", MEMC:" + (p.memc ? 1 : 0)
                    + ", MEMCMode:" + (p.memc ? p.memcMode : 0)
                    + ", LDSR:" + (p.ldsr ? 1 : 0)
                    + ", LDSRMode:" + (p.ldsr ? p.ldsrMode : 0)
                    + ", SDR2HDR:" + (p.sdr2hdr ? 1 : 0)
                    + ", SDR2HDRMode:" + (p.sdr2hdr ? p.sdr2hdrMode : 0)
                    + ", Sharpness:" + (p.sharpness ? 1 : 0)
                    + ", SharpnessMode:" + (p.sharpness ? p.sharpnessMode : 0);
            return invoke(videoCommand);
        }
        String command = "InvokeID:36, Category:0"
                + ", InputFPS:" + (p.memc ? p.inputFps : 0)
                + ", TargetFPS:" + (p.memc ? p.targetFps : 0)
                + ", MEMC:" + (p.memc ? 1 : 0)
                + ", MEMCMode:" + (p.memc ? p.memcMode : 0)
                + ", LDSR:" + (p.ldsr ? 1 : 0)
                + ", LDSRMode:" + (p.ldsr ? p.ldsrMode : 0)
                + ", LDSRV2Mode:" + (p.ldsr ? p.ldsrV2Mode : 0)
                + ", SDR2HDR:" + (p.sdr2hdr ? 1 : 0)
                + ", SDR2HDRMode:" + (p.sdr2hdr ? p.sdr2hdrMode : 0)
                + ", Sharpness:" + (p.sharpness ? 1 : 0)
                + ", SharpnessMode:" + (p.sharpness ? p.sharpnessMode : 0)
                + ", GEX:" + (p.gexMode > 0 ? 1 : 0)
                + ", GEXMode:" + (p.gexMode > 0 ? p.gexMode : 0);
        return invoke(command);
    }

    @SuppressWarnings("deprecation")
    public static int currentPanelRefreshRate(Context context) {
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) {
            return 0;
        }
        Display display = wm.getDefaultDisplay();
        if (display == null) {
            return 0;
        }
        try {
            Display.Mode mode = display.getMode();
            float refresh = mode != null ? mode.getRefreshRate() : display.getRefreshRate();
            if (refresh <= 0) {
                return 0;
            }
            return Math.round(refresh);
        } catch (Throwable t) {
            return 0;
        }
    }

    /**
     * Push current natural panel geometry and rotation (InvokeID:61) when any
     * of them changes.  Returns true when a new command was sent.
     */
    @SuppressWarnings("deprecation")
    public static boolean updateScreenIfNeeded(Context context) {
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) {
            return false;
        }
        Display display = wm.getDefaultDisplay();
        if (display == null) {
            return false;
        }
        Point size = new Point();
        display.getRealSize(size);
        if (size.x <= 0 || size.y <= 0) {
            return false;
        }
        int rotation = display.getRotation();
        boolean portrait = rotation == Surface.ROTATION_0
                || rotation == Surface.ROTATION_180;
        int naturalWidth = portrait ? size.x : size.y;
        int naturalHeight = portrait ? size.y : size.x;

        synchronized (NovatekClient.class) {
            if (naturalWidth == sScreenWidth && naturalHeight == sScreenHeight
                    && rotation == sOrientation) {
                return false;
            }
        }

        String command = "InvokeID:61, screenWidth:" + naturalWidth
                + ", screenHeight:" + naturalHeight + ", orientation:" + rotation;
        if (invoke(command)) {
            synchronized (NovatekClient.class) {
                sScreenWidth = naturalWidth;
                sScreenHeight = naturalHeight;
                sOrientation = rotation;
            }
            return true;
        }
        return false;
    }
}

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
 * Talks to the stock Novatek display enhancement service.
 *
 * InvokeID 36 is the ASIC parameter command:
 *   - MEMC / MEMCMode: frame interpolation on/off and mode (mode 1 is the
 *     normal stock tuning; mode 0 is not effective for the GEX game scenes)
 *   - InputFPS: actual render FPS of the foreground content
 *   - TargetFPS: interpolation output FPS
 *   - LDSR / LDSRMode: super resolution on/off and mode (mode 1)
 *   - SDR2HDR: SDR to HDR enhancement on/off
 *   - GEX/GEXMode: game scene override. Games use a per-title scene (the
 *     GEXMode value is the scene NNID from ASICScene.xml); video/general apps
 *     use GEXMode 0. Without this, MEMC/LDSR only configure the generic video
 *     scene and game layers are not enhanced.
 *
 * The top-level "Fps" field in InvokeID 36 is not the render FPS (the service
 * stores it in a small scene code field); panel refresh is controlled by the
 * system scene and is deliberately not changed here. InvokeID 61 only carries
 * panel geometry and rotation.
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

    public static boolean applyEnhance(boolean ldsr, boolean memc, boolean sdr2hdr,
                                       int inputFps, int targetFps, int gexMode) {
        String command = "InvokeID:36, MEMC:" + (memc ? 1 : 0)
                + ", MEMCMode:" + (memc ? 1 : 0)
                + ", LDSR:" + (ldsr ? 1 : 0)
                + ", LDSRMode:" + (ldsr ? 1 : 0)
                + ", SDR2HDR:" + (sdr2hdr ? 1 : 0)
                + ", GEX:" + (gexMode > 0 ? 1 : 0)
                + ", GEXMode:" + Math.max(0, gexMode)
                + ", InputFPS:" + (memc ? inputFps : 0)
                + ", TargetFPS:" + (memc ? targetFps : 0);
        return invoke(command);
    }

    @SuppressWarnings("deprecation")
    public static void updateScreenIfNeeded(Context context) {
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) {
            return;
        }
        Display display = wm.getDefaultDisplay();
        if (display == null) {
            return;
        }
        Point size = new Point();
        display.getRealSize(size);
        if (size.x <= 0 || size.y <= 0) {
            return;
        }
        int rotation = display.getRotation();
        boolean portrait = rotation == Surface.ROTATION_0
                || rotation == Surface.ROTATION_180;
        int naturalWidth = portrait ? size.x : size.y;
        int naturalHeight = portrait ? size.y : size.x;

        synchronized (NovatekClient.class) {
            if (naturalWidth == sScreenWidth && naturalHeight == sScreenHeight
                    && rotation == sOrientation) {
                return;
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
        }
    }
}

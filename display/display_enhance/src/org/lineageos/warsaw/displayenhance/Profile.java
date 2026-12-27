package org.lineageos.warsaw.displayenhance;

import android.content.Context;

/** Effective per-app display enhancement state. */
public final class Profile {
    public boolean ldsr;
    public boolean memc;
    public boolean sdr2hdr;
    public boolean limitFps;
    public boolean videoMode;

    public int inputFps;
    public int targetFps;
    public int memcMode;
    public int ldsrMode;
    public int ldsrV2Mode;
    public int sdr2hdrMode;
    public int gex;
    public int gexMode;

    private Profile() {}

    public static Profile load(Context context, String packageName, int panelRefresh) {
        CloudConfig.Params modes = Prefs.loadParams(context, packageName);
        Profile p = new Profile();
        p.ldsr = Prefs.flag(context, packageName, Prefs.KEY_LDSR);
        p.memc = Prefs.flag(context, packageName, Prefs.KEY_MEMC);
        p.sdr2hdr = Prefs.flag(context, packageName, Prefs.KEY_SDR2HDR);
        p.videoMode = !CloudConfig.isOfficial(context, packageName)
                && Prefs.flag(context, packageName, Prefs.KEY_VIDEO_MODE);
        p.inputFps = modes.inputFps;
        p.targetFps = panelRefresh > 0 ? panelRefresh : modes.targetFps;
        p.memcMode = modes.memcMode;
        p.ldsrMode = modes.ldsrMode;
        p.ldsrV2Mode = modes.ldsrV2Mode;
        p.sdr2hdrMode = modes.sdr2hdrMode;
        p.gexMode = modes.gexMode;
        p.gex = modes.gexMode > 0 ? 1 : 0;
        p.limitFps = Prefs.flag(context, packageName, Prefs.KEY_LIMIT_FPS)
                && p.memc && !p.videoMode;
        return p;
    }

    public boolean anyFeature() {
        return ldsr || memc || sdr2hdr;
    }

    /**
     * Compare the fields that actually form the Novatek InvokeID:36 command.
     * A change requires a full OFF -> settle -> ON transition so the D2 chip
     * never switches directly between DB3 and DP2/GEX paths.
     */
    public boolean sameD2(Profile o) {
        if (o == null || ldsr != o.ldsr || memc != o.memc || sdr2hdr != o.sdr2hdr) {
            return false;
        }
        if (ldsr && (ldsrMode != o.ldsrMode || ldsrV2Mode != o.ldsrV2Mode)) {
            return false;
        }
        if (memc && (memcMode != o.memcMode || inputFps != o.inputFps
                || targetFps != o.targetFps)) {
            return false;
        }
        if (sdr2hdr && sdr2hdrMode != o.sdr2hdrMode) {
            return false;
        }
        if ((ldsr || memc || sdr2hdr)
                && (gex != o.gex || gexMode != o.gexMode)) {
            return false;
        }
        return true;
    }

    public String describe() {
        return "ldsr=" + ldsr + "(" + ldsrMode + "," + ldsrV2Mode + ")"
                + " memc=" + memc + "(" + memcMode + "," + inputFps + "->" + targetFps + ")"
                + " sdr2hdr=" + sdr2hdr + "(" + sdr2hdrMode + ")"
                + " gex=" + gex + "(" + gexMode + ") limit=" + limitFps
                + " video=" + videoMode;
    }
}

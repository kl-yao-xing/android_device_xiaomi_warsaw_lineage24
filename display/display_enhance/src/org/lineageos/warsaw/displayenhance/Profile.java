package org.lineageos.warsaw.displayenhance;

import android.content.Context;

/** Effective per-app display enhancement state. */
public final class Profile {
    public boolean ldsr;
    public boolean memc;
    public boolean sdr2hdr;
    public boolean sharpness;
    public boolean limitFps;
    public boolean isVideo;

    public int inputFps;
    public int targetFps;
    public int memcMode;
    public int ldsrMode;
    public int ldsrV2Mode;
    public int sdr2hdrMode;
    public int sharpnessMode;
    public int gex;
    public int gexMode;

    private Profile() {}

    /**
     * @param gameTargetRefresh panel refresh rate sampled once when a game is
     *                          launched; ignored for video apps (fixed 60)
     * @param activityName      current foreground activity for video activity
     *                          matching
     */
    public static Profile load(Context context, String packageName,
                               int gameTargetRefresh, String activityName) {
        boolean video = Prefs.CATEGORY_VIDEO.equals(
                Prefs.resolveCategory(context, packageName));
        CloudConfig.Params modes;
        if (video) {
            if (VideoConfig.isOfficial(context, packageName)) {
                modes = VideoConfig.paramsFor(context, packageName, activityName);
                if (modes == null) {
                    modes = VideoConfig.defaultParams(context);
                }
            } else {
                modes = VideoConfig.defaultParams(context);
            }
        } else {
            modes = Prefs.loadParams(context, packageName);
        }

        Profile p = new Profile();
        p.isVideo = video;
        p.ldsr = Prefs.flag(context, packageName, Prefs.KEY_LDSR);
        p.memc = Prefs.flag(context, packageName, Prefs.KEY_MEMC);
        p.sdr2hdr = Prefs.flag(context, packageName, Prefs.KEY_SDR2HDR);
        p.sharpness = Prefs.flag(context, packageName, Prefs.KEY_SHARPNESS);

        p.inputFps = video ? 0 : modes.inputFps;
        p.targetFps = video
                ? VideoConfig.FIXED_TARGET_FPS
                : (gameTargetRefresh > 0 ? gameTargetRefresh : modes.targetFps);
        p.memcMode = modes.memcMode;
        p.ldsrMode = modes.ldsrMode;
        p.ldsrV2Mode = video ? 0 : modes.ldsrV2Mode;
        p.sdr2hdrMode = modes.sdr2hdrMode;
        p.sharpnessMode = modes.sharpnessMode;
        if (p.sharpness && p.sharpnessMode <= 0) {
            // Cloud/video entries without sharpening fall back to mode 1 when
            // the user enables sharpening manually.
            p.sharpnessMode = 1;
        }
        p.gexMode = video ? 0 : modes.gexMode;
        p.gex = p.gexMode > 0 ? 1 : 0;
        p.limitFps = !video
                && Prefs.flag(context, packageName, Prefs.KEY_LIMIT_FPS)
                && p.memc;
        return p;
    }

    public boolean anyFeature() {
        return ldsr || memc || sdr2hdr || sharpness;
    }

    /**
     * Compare the fields that actually form the Novatek InvokeID:36 command.
     * A change requires a full OFF -> settle -> ON transition so the D2 chip
     * never switches directly between DB3 and DP2/GEX or video paths.
     */
    public boolean sameD2(Profile o) {
        if (o == null || isVideo != o.isVideo
                || ldsr != o.ldsr || memc != o.memc || sdr2hdr != o.sdr2hdr
                || sharpness != o.sharpness) {
            return false;
        }
        if (ldsr && (ldsrMode != o.ldsrMode || ldsrV2Mode != o.ldsrV2Mode)) {
            return false;
        }
        if (memc && (memcMode != o.memcMode || inputFps != o.inputFps
                || targetFps != o.targetFps)) {
            return false;
        }
        if (!memc && targetFps != o.targetFps) {
            return false;
        }
        if (sdr2hdr && sdr2hdrMode != o.sdr2hdrMode) {
            return false;
        }
        if (sharpness && sharpnessMode != o.sharpnessMode) {
            return false;
        }
        if ((ldsr || memc || sdr2hdr || sharpness)
                && (gex != o.gex || gexMode != o.gexMode)) {
            return false;
        }
        return true;
    }

    public String describe() {
        return (isVideo ? "video" : "game")
                + " ldsr=" + ldsr + "(" + ldsrMode + "," + ldsrV2Mode + ")"
                + " memc=" + memc + "(" + memcMode + "," + inputFps + "->" + targetFps + ")"
                + " sdr2hdr=" + sdr2hdr + "(" + sdr2hdrMode + ")"
                + " sharpness=" + sharpness + "(" + sharpnessMode + ")"
                + " gex=" + gex + "(" + gexMode + ") limit=" + limitFps;
    }
}

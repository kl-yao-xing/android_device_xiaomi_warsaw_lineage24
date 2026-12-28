package org.lineageos.warsaw.displayenhance;

import android.content.Context;
import android.util.Log;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Cloud Novatek profiles bundled from the stock Joyose cloud config
 * (novatek_game_params, fiAndSr first record).  Applications present in this
 * table are the first category: they use the cloud tuned modes as defaults.
 */
public final class CloudConfig {
    private static final String TAG = "WarsawDisplayEnhance";
    private static final String ASSET_NAME = "novatek_cloud.json";

    private static Map<String, Params> sPackages;
    private static boolean sLoadAttempted;

    public static final class Params {
        public int inputFps;
        public int targetFps;
        public int memc;
        public int memcMode;
        public int ldsr;
        public int ldsrMode;
        public int sdr2hdr;
        public int sdr2hdrMode;
        public int sharpness;
        public int sharpnessMode;
        public int dlut;
        public int dlutMode;
        public int ldsrV2Mode;
        public int gex;
        public int gexMode;
        public int emv;
        public int emvMode;
        public boolean hasGex;

        public Params() {}

        public Params(Params other) {
            inputFps = other.inputFps;
            targetFps = other.targetFps;
            memc = other.memc;
            memcMode = other.memcMode;
            ldsr = other.ldsr;
            ldsrMode = other.ldsrMode;
            sdr2hdr = other.sdr2hdr;
            sdr2hdrMode = other.sdr2hdrMode;
            sharpness = other.sharpness;
            sharpnessMode = other.sharpnessMode;
            dlut = other.dlut;
            dlutMode = other.dlutMode;
            ldsrV2Mode = other.ldsrV2Mode;
            gex = other.gex;
            gexMode = other.gexMode;
            emv = other.emv;
            emvMode = other.emvMode;
            hasGex = other.hasGex;
        }
    }

    private CloudConfig() {}

    public static Params genericDefaults() {
        Params p = new Params();
        p.inputFps = 55;
        p.targetFps = 165;
        p.memcMode = 0x2702;
        p.ldsrMode = 1;
        p.ldsrV2Mode = 0x22;
        p.sdr2hdrMode = 0x717;
        // Generic apps default to the DP2/GEX path; DB3 is selected when
        // GEXMode is 0 and LDSR/MEMC only processing is started.
        p.gex = 1;
        p.gexMode = 2;
        p.hasGex = true;
        return p;
    }

    public static synchronized Map<String, Params> packages(Context context) {
        if (!sLoadAttempted) {
            sLoadAttempted = true;
            sPackages = loadPackages(context);
        }
        return sPackages;
    }

    public static boolean isOfficial(Context context, String packageName) {
        if (packageName == null || "OTHER".equals(packageName)) {
            return false;
        }
        return packages(context).containsKey(packageName);
    }

    public static Params cloudParams(Context context, String packageName) {
        if (packageName == null) {
            return null;
        }
        Params p = packages(context).get(packageName);
        return p != null ? new Params(p) : null;
    }

    /** True when the bundled cloud entry explicitly configures sharpening. */
    public static boolean hasCloudSharpness(Context context, String packageName) {
        Params p = cloudParams(context, packageName);
        return p != null && (p.sharpness != 0 || p.sharpnessMode != 0);
    }

    /**
     * Effective defaults for a package before user overrides.  Cloud apps use
     * their bundled cloud modes; cloud entries without GEX fields get the DP2
     * default (GEX=1, GEXMode=2) so selecting only LDSR/HDR cannot fall into
     * the DB3 path accidentally.  Other apps use the generic DP2 defaults.
     */
    public static Params defaultParams(Context context, String packageName) {
        Params p = cloudParams(context, packageName);
        if (p == null) {
            // Custom games use the cloud OTHER game profile.  Keep its
            // parameters but force the clean DP2/GEX2 path below because the
            // OTHER entry itself has no GEX fields and a GEX=0-only command
            // walks the DB3 path on this display pipeline.
            p = cloudParams(context, "OTHER");
            if (p == null) {
                p = genericDefaults();
            }
        } else if (!p.hasGex || p.gexMode <= 0) {
            p.gex = 1;
            p.gexMode = 2;
        }
        if (!p.hasGex || p.gexMode <= 0) {
            p.gex = 1;
            p.gexMode = 2;
        }
        if (p.gexMode > 0) {
            p.gex = 1;
        }
        if (p.inputFps <= 0) {
            p.inputFps = 55;
        }
        if (p.targetFps <= 0) {
            p.targetFps = 165;
        }
        return p;
    }

    private static Params parse(JSONObject o) {
        Params p = new Params();
        p.inputFps = o.optInt("inputFps", 0);
        p.targetFps = o.optInt("targetFps", 0);
        p.memc = o.optInt("memc", 0);
        p.memcMode = o.optInt("memcMode", 0);
        p.ldsr = o.optInt("ldsr", 0);
        p.ldsrMode = o.optInt("ldsrMode", 0);
        p.sdr2hdr = o.optInt("sdr2hdr", 0);
        p.sdr2hdrMode = o.optInt("sdr2hdrMode", 0);
        p.sharpness = o.optInt("sharpness", 0);
        p.sharpnessMode = o.optInt("sharpnessMode", 0);
        p.dlut = o.optInt("dlut", 0);
        p.dlutMode = o.optInt("dlutMode", 0);
        p.ldsrV2Mode = o.optInt("ldsrV2Mode", 0);
        p.gex = o.optInt("gex", 0);
        p.gexMode = o.optInt("gexMode", 0);
        p.emv = o.optInt("emv", 0);
        p.emvMode = o.optInt("emvMode", 0);
        p.hasGex = o.optBoolean("hasGex", false);
        return p;
    }

    private static Map<String, Params> loadPackages(Context context) {
        Map<String, Params> result = new HashMap<>();
        try (InputStream in = context.getAssets().open(ASSET_NAME)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) > 0) {
                out.write(buffer, 0, n);
            }
            String text = out.toString(StandardCharsets.UTF_8.name());
            JSONObject root = new JSONObject(text);
            JSONObject pkgs = root.optJSONObject("packages");
            if (pkgs != null) {
                Iterator<String> keys = pkgs.keys();
                while (keys.hasNext()) {
                    String key = keys.next();
                    JSONObject obj = pkgs.optJSONObject(key);
                    if (obj != null) {
                        result.put(key, parse(obj));
                    }
                }
            }
            Log.i(TAG, "cloud profiles loaded: " + result.size());
        } catch (Throwable t) {
            Log.w(TAG, "cloud profile asset load failed", t);
        }
        return result;
    }
}

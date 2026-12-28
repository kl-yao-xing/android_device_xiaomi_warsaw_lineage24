package org.lineageos.warsaw.displayenhance;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Stock VideoToolbox "dualDPU" video profiles.
 *
 * Source: stock framework-ext-res.apk assets/ui_service_cloud_config.xml,
 * module dualdpu (version 20231222).  The stock configuration is activity
 * based: only the listed package/activity pairs receive the DualDPU video
 * command.  The video path does not use InputFPS and always targets 60 FPS.
 */
public final class VideoConfig {
    private static final String TAG = "WarsawDisplayEnhance";
    private static final String ASSET_NAME = "video_dualdpu.json";
    public static final int FIXED_TARGET_FPS = 60;

    private static Map<String, PackageEntry> sPackages;
    private static CloudConfig.Params sDefaults;
    private static boolean sLoadAttempted;

    public static final class ActivityEntry {
        public final String name;
        public final CloudConfig.Params params;

        ActivityEntry(String name, CloudConfig.Params params) {
            this.name = name;
            this.params = params;
        }
    }

    public static final class PackageEntry {
        public final List<ActivityEntry> activities;

        PackageEntry(List<ActivityEntry> activities) {
            this.activities = activities;
        }
    }

    private VideoConfig() {}

    public static synchronized Map<String, PackageEntry> packages(Context context) {
        ensureLoaded(context);
        return sPackages != null ? sPackages : Collections.emptyMap();
    }

    public static boolean isOfficial(Context context, String packageName) {
        if (packageName == null) {
            return false;
        }
        return packages(context).containsKey(packageName);
    }

    public static List<ActivityEntry> activities(Context context, String packageName) {
        if (packageName == null) {
            return Collections.emptyList();
        }
        PackageEntry entry = packages(context).get(packageName);
        return entry != null ? entry.activities : Collections.emptyList();
    }

    public static boolean matchesActivity(Context context, String packageName,
                                          String activityName) {
        if (packageName == null || activityName == null) {
            return false;
        }
        for (ActivityEntry entry : activities(context, packageName)) {
            if (entry.name.equals(activityName)) {
                return true;
            }
        }
        return false;
    }

    /** Find the configured params for one package/activity pair. */
    public static CloudConfig.Params paramsFor(Context context, String packageName,
                                               String activityName) {
        if (packageName != null && activityName != null) {
            for (ActivityEntry entry : activities(context, packageName)) {
                if (entry.name.equals(activityName)) {
                    return new CloudConfig.Params(entry.params);
                }
            }
        }
        return null;
    }

    /** Fixed DualDPU defaults for a custom video application. */
    public static CloudConfig.Params defaultParams(Context context) {
        ensureLoaded(context);
        return sDefaults != null ? new CloudConfig.Params(sDefaults)
                : builtInDefaults();
    }

    private static CloudConfig.Params builtInDefaults() {
        CloudConfig.Params p = new CloudConfig.Params();
        p.inputFps = 0;
        p.targetFps = FIXED_TARGET_FPS;
        p.memcMode = 2;
        p.ldsrMode = 3;
        p.sdr2hdrMode = 0x636;
        p.ldsrV2Mode = 0;
        p.gex = 0;
        p.gexMode = 0;
        p.hasGex = false;
        return p;
    }

    private static synchronized void ensureLoaded(Context context) {
        if (sLoadAttempted) {
            return;
        }
        sLoadAttempted = true;
        Map<String, PackageEntry> packages = new HashMap<>();
        CloudConfig.Params defaults = null;
        try (InputStream in = context.getAssets().open(ASSET_NAME)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) > 0) {
                out.write(buffer, 0, n);
            }
            String text = out.toString(StandardCharsets.UTF_8.name());
            JSONObject root = new JSONObject(text);
            JSONObject defaultsObj = root.optJSONObject("defaultParams");
            if (defaultsObj != null) {
                defaults = parseParams(defaultsObj);
                defaults.targetFps = FIXED_TARGET_FPS;
                defaults.inputFps = 0;
            }
            JSONObject pkgs = root.optJSONObject("packages");
            if (pkgs != null) {
                Iterator<String> keys = pkgs.keys();
                while (keys.hasNext()) {
                    String pkg = keys.next();
                    JSONObject pkgObj = pkgs.optJSONObject(pkg);
                    if (pkgObj == null) {
                        continue;
                    }
                    JSONArray acts = pkgObj.optJSONArray("activities");
                    List<ActivityEntry> list = new ArrayList<>();
                    if (acts != null) {
                        for (int i = 0; i < acts.length(); i++) {
                            JSONObject a = acts.optJSONObject(i);
                            if (a == null) {
                                continue;
                            }
                            String name = a.optString("name", "");
                            JSONObject po = a.optJSONObject("params");
                            if (name.isEmpty() || po == null) {
                                continue;
                            }
                            CloudConfig.Params params = parseParams(po);
                            params.targetFps = FIXED_TARGET_FPS;
                            params.inputFps = 0;
                            params.gex = 0;
                            params.gexMode = 0;
                            params.hasGex = false;
                            params.ldsrV2Mode = 0;
                            list.add(new ActivityEntry(name, params));
                            if (defaults == null) {
                                defaults = new CloudConfig.Params(params);
                            }
                        }
                    }
                    if (!list.isEmpty()) {
                        packages.put(pkg, new PackageEntry(list));
                    }
                }
            }
            Log.i(TAG, "video profiles loaded: " + packages.size());
        } catch (Throwable t) {
            Log.w(TAG, "video profile asset load failed", t);
        }
        sPackages = packages;
        sDefaults = defaults != null ? defaults : builtInDefaults();
    }

    private static CloudConfig.Params parseParams(JSONObject o) {
        CloudConfig.Params p = new CloudConfig.Params();
        p.inputFps = o.optInt("inputFps", 0);
        p.targetFps = o.optInt("targetFps", FIXED_TARGET_FPS);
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
}

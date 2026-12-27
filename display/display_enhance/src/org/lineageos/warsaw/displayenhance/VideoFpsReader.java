package org.lineageos.warsaw.displayenhance;

import android.os.IBinder;
import android.os.ParcelFileDescriptor;
import android.os.ServiceManager;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads the actual presented frame rate of the video app's surfaces through
 * SurfaceFlinger's standard --latency dump.  Only used by the per-app video
 * mode after the device has settled in landscape for one second.
 */
final class VideoFpsReader {
    private static final String TAG = "WarsawDisplayEnhance";
    private static final int MAX_DUMP_BYTES = 4 * 1024 * 1024;

    private VideoFpsReader() {}

    static int read(String packageName) {
        if (packageName == null) {
            return 0;
        }
        try {
            IBinder sf = ServiceManager.getService("SurfaceFlinger");
            if (sf == null) {
                return 0;
            }
            String dump = dump(sf, new String[0]);
            List<String> layers = findLayers(dump, packageName);
            for (String layer : layers) {
                String latency = dump(sf, new String[]{"--latency", layer});
                int fps = parseFps(latency);
                Log.i(TAG, "video fps layer=" + layer + " fps=" + fps);
                if (fps > 0) {
                    return fps;
                }
            }
            Log.i(TAG, "video fps unavailable pkg=" + packageName + " layers=" + layers.size());
        } catch (Throwable t) {
            Log.w(TAG, "video fps read failed", t);
        }
        return 0;
    }

    private static String dump(IBinder binder, String[] args) throws Exception {
        ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
        final ParcelFileDescriptor readEnd = pipe[0];
        final ParcelFileDescriptor writeEnd = pipe[1];
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        Thread reader = new Thread(() -> {
            try (FileInputStream in = new FileInputStream(readEnd.getFileDescriptor())) {
                byte[] buffer = new byte[8192];
                int n;
                while ((n = in.read(buffer)) > 0) {
                    if (out.size() < MAX_DUMP_BYTES) {
                        out.write(buffer, 0, n);
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                try {
                    readEnd.close();
                } catch (Throwable ignored) {
                }
            }
        }, "VideoFpsRead");
        reader.start();
        try {
            binder.dump(writeEnd.getFileDescriptor(), args);
        } finally {
            try {
                writeEnd.close();
            } catch (Throwable ignored) {
            }
        }
        reader.join(2500);
        return out.toString("UTF-8");
    }

    private static List<String> findLayers(String dump, String packageName) {
        final Map<String, Integer> scored = new LinkedHashMap<>();
        if (dump == null) {
            return new ArrayList<>();
        }
        for (String line : dump.split("\n")) {
            String t = line.trim();
            if (!t.startsWith("Layer [")) {
                continue;
            }
            int close = t.indexOf(']');
            if (close < 0 || close + 2 > t.length()) {
                continue;
            }
            String name = t.substring(close + 2).trim();
            if (!name.contains(packageName)) {
                continue;
            }
            int score = 20;
            if (name.contains("SurfaceView[")) {
                score = 0;
            } else if (name.contains("VRI-")) {
                score = 5;
            } else if (name.contains("Background for")) {
                score = 30;
            } else if (name.contains("InputSink")) {
                score = 40;
            }
            Integer old = scored.get(name);
            if (old == null || score < old) {
                scored.put(name, score);
            }
        }
        List<Map.Entry<String, Integer>> entries = new ArrayList<>(scored.entrySet());
        Collections.sort(entries, Comparator.comparingInt(Map.Entry::getValue));
        List<String> result = new ArrayList<>();
        for (Map.Entry<String, Integer> e : entries) {
            result.add(e.getKey());
        }
        return result;
    }

    private static int parseFps(String output) {
        if (output == null) {
            return 0;
        }
        List<Long> actual = new ArrayList<>();
        for (String line : output.split("\n")) {
            String t = line.trim();
            if (t.isEmpty()) {
                continue;
            }
            String[] parts = t.split("\\s+");
            if (parts.length < 3) {
                continue;
            }
            try {
                long desired = Long.parseLong(parts[0]);
                long presented = Long.parseLong(parts[1]);
                long ready = Long.parseLong(parts[2]);
                if (desired >= 0 && presented > 0 && ready >= 0) {
                    actual.add(presented);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        if (actual.size() < 2) {
            return 0;
        }
        Collections.sort(actual);
        int start = Math.max(0, actual.size() - 60);
        List<Long> gaps = new ArrayList<>();
        for (int i = start + 1; i < actual.size(); i++) {
            long gap = actual.get(i) - actual.get(i - 1);
            if (gap > 0 && gap < 1_000_000_000L) {
                gaps.add(gap);
            }
        }
        if (gaps.isEmpty()) {
            return 0;
        }
        Collections.sort(gaps);
        long median = gaps.get(gaps.size() / 2);
        if (median <= 0) {
            return 0;
        }
        long fps = Math.round(1_000_000_000.0 / median);
        if (fps < 5 || fps > 240) {
            return 0;
        }
        return (int) fps;
    }
}

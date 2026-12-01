package com.starlight.camera;

import android.content.Context;
import android.media.MediaFormat;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.List;

/**
 * Public facade exposing package-private Starlight engine diagnostics, policy,
 * and hardware capability probes to Kotlin UI/ViewModel layers.
 */
public final class StarlightEngineBridge {
    private StarlightEngineBridge() {}

    public static final class HardwareReport {
        public final String encoder;
        public final String decoder;
        public final int maxEdge;
        public final boolean hardware4k;
        public final boolean lowRam;
        public final int tier;
        public final int thermalStatus;
        public final boolean powerSave;

        public HardwareReport(String encoder, String decoder, int maxEdge,
                              boolean hardware4k, boolean lowRam, int tier,
                              int thermalStatus, boolean powerSave) {
            this.encoder = encoder;
            this.decoder = decoder;
            this.maxEdge = maxEdge;
            this.hardware4k = hardware4k;
            this.lowRam = lowRam;
            this.tier = tier;
            this.thermalStatus = thermalStatus;
            this.powerSave = powerSave;
        }
    }

    public static void initLogging(Context context) {
        StarlightLog.init(context);
    }

    public static void logInfo(String message) {
        StarlightLog.i(message);
    }

    public static void logJob(String message) {
        StarlightLog.job(message);
    }

    public static HardwareReport probeHardware(Context context) {
        int requestedEdge = StarlightPolicy.videoMaxEdge(context);
        int fps = StarlightPolicy.videoFps(context, 30);
        StarlightCapabilities.Probe p = StarlightCapabilities.probe(
                context, MediaFormat.MIMETYPE_VIDEO_AVC, requestedEdge, fps);
        return new HardwareReport(
                p.encoder != null ? p.encoder : "Software / Fallback",
                p.decoder != null ? p.decoder : "Software / Fallback",
                p.maxEdge,
                p.hardware4k,
                p.lowRam,
                p.tier,
                StarlightPolicy.thermalStatus(context),
                StarlightPolicy.powerSave(context)
        );
    }

    public static boolean isPotatoMode(Context context) {
        return StarlightPolicy.potato(context);
    }

    public static long photoCap(Context context, boolean maxQuality) {
        return StarlightPolicy.photoCap(context, maxQuality);
    }

    public static int photoQuality(Context context, boolean maxQuality) {
        return StarlightPolicy.photoQuality(context, maxQuality);
    }

    public static float photoSharpen(Context context) {
        return StarlightPolicy.photoSharpen(context);
    }

    public static int photoScale(Context context, int requested) {
        return StarlightPolicy.photoScale(context, requested);
    }

    public static boolean shouldDeleteOriginal(Context context) {
        return StarlightPolicy.deleteOriginal(context);
    }

    public static List<String> readRecentLogs(Context context, int maxLines) {
        List<String> lines = new ArrayList<>();
        try {
            File dir = context.getExternalFilesDir("starlight");
            if (dir == null) {
                dir = new File(context.getFilesDir(), "starlight");
            }
            File logFile = new File(dir, "starlight.log");
            if (!logFile.exists()) {
                return lines;
            }
            List<String> all = new ArrayList<>();
            try (BufferedReader reader = new BufferedReader(new FileReader(logFile))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    all.add(line);
                }
            }
            int start = Math.max(0, all.size() - maxLines);
            for (int i = start; i < all.size(); i++) {
                lines.add(all.get(i));
            }
        } catch (Throwable ignored) {
        }
        return lines;
    }
}

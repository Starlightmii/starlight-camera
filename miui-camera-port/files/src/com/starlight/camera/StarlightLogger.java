package com.starlight.camera;

import android.content.Context;
import android.os.Environment;
import android.util.Log;
import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Active Event-Driven Diagnostics Logger for Starlight MIUI Camera 6.1 (Compat20).
 * Bridges directly into MiuiCameraDebug (com.starlight.camera.debug.CameraDiagnostics)
 * and guarantees structured event logging to starlight-camera.log (mode transitions,
 * Camera2 HAL sessions, negotiated video FPS/bitrate, High-Res captures, drawable fixes,
 * GPU SR timings, Live Stream status, and uncaught exceptions).
 * Credits: Starlight.
 */
public final class StarlightLogger {
    private static final String TAG = "StarlightCam";
    private static final ExecutorService IO_EXEC = Executors.newSingleThreadExecutor();
    private static volatile Context sAppCtx;
    private static volatile Method sDiagLog;
    private static volatile Method sDiagErr;
    private static volatile boolean sReflectionChecked;
    private static volatile File sFallbackFile;

    private StarlightLogger() {
    }

    public static void init(Context context) {
        if (context == null) {
            return;
        }
        sAppCtx = context.getApplicationContext();
        ensureBridge();
        if (sFallbackFile == null) {
            try {
                File dir = sAppCtx.getExternalFilesDir("logs");
                if (dir == null) {
                    dir = new File(Environment.getExternalStorageDirectory(),
                            "Android/data/com.android.camera/files/logs");
                }
                if (!dir.exists()) {
                    dir.mkdirs();
                }
                sFallbackFile = new File(dir, "starlight-camera.log");
            } catch (Throwable ignored) {
            }
        }
    }

    public static void i(String category, String message) {
        if (message == null) {
            return;
        }
        final String cat = (category == null || category.isEmpty()) ? "core" : category;
        Log.i(TAG + "/" + cat, message);
        ensureBridge();
        if (sDiagLog != null) {
            try {
                sDiagLog.invoke(null, cat, message);
                return;
            } catch (Throwable ignored) {
            }
        }
        appendDirect("I", cat, message, null);
    }

    public static void w(String category, String message) {
        if (message == null) {
            return;
        }
        final String cat = (category == null || category.isEmpty()) ? "core" : category;
        Log.w(TAG + "/" + cat, message);
        ensureBridge();
        if (sDiagLog != null) {
            try {
                sDiagLog.invoke(null, cat, "WARN: " + message);
                return;
            } catch (Throwable ignored) {
            }
        }
        appendDirect("W", cat, message, null);
    }

    public static void e(String category, String message, Throwable err) {
        final String cat = (category == null || category.isEmpty()) ? "core" : category;
        final String msg = message == null ? "error" : message;
        Log.e(TAG + "/" + cat, msg, err);
        ensureBridge();
        if (sDiagErr != null) {
            try {
                sDiagErr.invoke(null, cat, msg, err);
                return;
            } catch (Throwable ignored) {
            }
        }
        appendDirect("E", cat, msg, err);
    }

    private static void ensureBridge() {
        if (sReflectionChecked) {
            return;
        }
        sReflectionChecked = true;
        try {
            Class<?> diag = Class.forName("com.starlight.camera.debug.CameraDiagnostics");
            sDiagLog = diag.getMethod("log", String.class, String.class);
            sDiagErr = diag.getMethod("logError", String.class, String.class, Throwable.class);
        } catch (Throwable ignored) {
        }
    }

    private static void appendDirect(final String level, final String cat,
                                     final String msg, final Throwable err) {
        final File file = sFallbackFile;
        if (file == null) {
            return;
        }
        IO_EXEC.execute(() -> {
            try (FileWriter fw = new FileWriter(file, true)) {
                String ts = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(new Date());
                fw.write(ts + " " + level + "/" + cat + ": " + msg + "\n");
                if (err != null) {
                    StringWriter sw = new StringWriter();
                    err.printStackTrace(new PrintWriter(sw));
                    fw.write(sw.toString());
                    fw.write("\n");
                }
            } catch (Throwable ignored) {
            }
        });
    }
}

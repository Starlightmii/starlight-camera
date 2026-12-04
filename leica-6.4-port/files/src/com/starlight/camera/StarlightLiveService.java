package com.starlight.camera;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Log;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Starlight Camera-Only LAN Live Stream & Remote Assist API Server for Xiaomi Leica Camera v6.4.
 *
 * ZERO SCREEN CAPTURE / ZERO MediaProjection!
 * Captures frames directly from Leica Camera's viewfinder SurfaceView (via PixelCopy.request)
 * or TextureView (via getBitmap) so LAN viewers see ONLY the clean camera optical feed — never
 * notifications, camera UI overlays, or system chrome!
 *
 * Endpoints:
 *   GET  /              -> ColorOS 17 Liquid Glass Web Controller
 *   GET  /stream.mjpeg  -> Live MJPEG camera-only video feed (also /stream.mjpg)
 *   GET  /snapshot.jpg  -> Instant JPEG frame snapshot
 *   POST /control/*     -> Remote camera controls (capture, record, zoom, switch, flash, ev, leica, sr, status)
 *   POST /api/*         -> Alias for /control/*
 *
 * Credits: Starlight.
 */
public final class StarlightLiveService {
    private static final String TAG = "StarlightLive64";
    private static final String CHANNEL = "starlight_live_64";
    private static final int NOTIFICATION_ID = 9134;

    private static volatile boolean sRunning = false;
    private static volatile boolean sOnlineRelayConnected = false;
    private static volatile boolean sStopping = false;
    private static final AtomicInteger sStreamClients = new AtomicInteger(0);
    private static final AtomicLong sHttpPushCount = new AtomicLong(0L);
    private static final AtomicReference<byte[]> sLatestJpeg = new AtomicReference<>();
    private static final Set<Socket> sClients = Collections.synchronizedSet(new HashSet<>());

    private static volatile ServerSocket sServer;
    private static volatile ExecutorService sClientPool;
    private static volatile Thread sCaptureThread;
    private static volatile Thread sOnlinePushThread;
    private static volatile HandlerThread sCopyThread;
    private static volatile Handler sCopyHandler;
    private static volatile Context sAppCtx;

    private static volatile int sPort = 8080;
    private static volatile boolean sAuthRequired = false;
    private static volatile String sUsername = "starlight";
    private static volatile String sPassword = "";
    private static volatile String sTransport = "lan";
    private static volatile String sOnlineUrl = "";
    private static volatile String sOnlineKey = "";
    private static volatile boolean sRemoteControlEnabled = true;
    private static volatile int sTargetFps = 15;
    private static volatile int sJpegQuality = 72;
    private static volatile int sMaxWidth = 960;

    private StarlightLiveService() {
    }

    public static boolean isRunning() {
        return sRunning;
    }

    public static boolean isRtmpConnected() {
        return sOnlineRelayConnected;
    }

    public static boolean isOnlineRelayConnected() {
        return sOnlineRelayConnected;
    }

    public static long getHttpPushCount() {
        return sHttpPushCount.get();
    }

    public static int getClientCount() {
        return sStreamClients.get();
    }

    /**
     * Validates an Online Relay URL. Only real HTTP/HTTPS JPEG frame-push endpoints are supported;
     * raw RTMP/RTMPS URLs are explicitly rejected rather than faked with a stub handshake.
     */
    public static boolean isValidOnlineRelayUrl(String url) {
        if (url == null) return false;
        String trimmed = url.trim().toLowerCase(Locale.US);
        if (trimmed.isEmpty()) return false;
        if (trimmed.startsWith("rtmp://") || trimmed.startsWith("rtmps://")) return false;
        return (trimmed.startsWith("http://") || trimmed.startsWith("https://")) && trimmed.length() > 10;
    }

    /**
     * Applies updated Settings (Basic Auth, Remote Control, credentials, relay URL) live
     * without interrupting active LAN viewers.
     */
    public static void syncLiveSettings(Context context) {
        Context ctx = context != null ? context.getApplicationContext() : sAppCtx;
        if (ctx == null) return;
        try {
            SharedPreferences prefs = StarlightGlass.prefs(ctx);
            sAuthRequired = prefs.getBoolean(StarlightGlass.KEY_AUTH, false);
            sUsername = prefs.getString(StarlightGlass.KEY_USER, "starlight");
            sPassword = prefs.getString(StarlightGlass.KEY_PASS, "");
            sRemoteControlEnabled = prefs.getBoolean(StarlightGlass.KEY_REMOTE_API, true);
            sOnlineUrl = prefs.getString(StarlightGlass.KEY_ONLINE_URL, "").trim();
            sOnlineKey = prefs.getString(StarlightGlass.KEY_ONLINE_KEY, "").trim();
        } catch (Throwable ignored) {
        }
    }

    public static String getUrl(Context context) {
        int p = context == null ? sPort : StarlightGlass.prefs(context).getInt(StarlightGlass.KEY_PORT, 8080);
        return "http://" + localIp() + ":" + p + "/";
    }

    /**
     * Starts Camera-Only LAN Live Broadcast immediately — zero MediaProjection prompt needed!
     */
    public static synchronized boolean startCameraOnly(Context context) {
        if (context == null) {
            return false;
        }
        if (sRunning) {
            return true;
        }
        sAppCtx = context.getApplicationContext();
        SharedPreferences prefs = StarlightGlass.prefs(sAppCtx);
        sPort = Math.max(1024, Math.min(65535, prefs.getInt(StarlightGlass.KEY_PORT, 8080)));
        sAuthRequired = prefs.getBoolean(StarlightGlass.KEY_AUTH, false);
        sUsername = prefs.getString(StarlightGlass.KEY_USER, "starlight");
        sPassword = prefs.getString(StarlightGlass.KEY_PASS, "");
        sTransport = prefs.getString(StarlightGlass.KEY_STREAM_TRANSPORT, "lan");
        sOnlineUrl = prefs.getString(StarlightGlass.KEY_ONLINE_URL, "").trim();
        sOnlineKey = prefs.getString(StarlightGlass.KEY_ONLINE_KEY, "").trim();
        sRemoteControlEnabled = prefs.getBoolean(StarlightGlass.KEY_REMOTE_API, true);

        String quality = prefs.getString(StarlightGlass.KEY_STREAM_QUALITY, "720p15");
        int savedFps = prefs.getInt(StarlightGlass.KEY_STREAM_FPS, 0);
        if (savedFps >= 5 && savedFps <= 30) {
            sTargetFps = savedFps;
        } else if (quality.endsWith("24")) {
            sTargetFps = 24;
        } else if (quality.endsWith("30")) {
            sTargetFps = 30;
        } else {
            sTargetFps = 15;
        }
        if (quality.startsWith("1080")) {
            sMaxWidth = 1080;
            sJpegQuality = 78;
        } else if (quality.startsWith("540") || quality.startsWith("480")) {
            sMaxWidth = 640;
            sJpegQuality = 62;
        } else {
            sMaxWidth = 960;
            sJpegQuality = 72;
        }

        sStopping = false;
        boolean needLan = !"online".equalsIgnoreCase(sTransport);
        boolean needOnline = "online".equalsIgnoreCase(sTransport) || "dual".equalsIgnoreCase(sTransport);

        if (needLan && !startServer()) {
            stop(sAppCtx);
            return false;
        }

        startCameraCaptureLoop();
        if (needOnline && !sOnlineUrl.isEmpty()) {
            startOnlineRelayLoop();
        }
        sRunning = true;
        postNotification(sAppCtx);
        StarlightGlass.refreshLiveHud();
        String banner = needLan ? ("Camera-Only Live: " + getUrl(sAppCtx)) : ("Live Online: " + sOnlineUrl);
        StarlightGlass.status(banner);
        StarlightLogger.i("LIVE", "Started Camera-Only Live Broadcast: " + banner);
        toast(sAppCtx, banner);
        return true;
    }

    public static synchronized void stop(Context context) {
        sStopping = true;
        sRunning = false;
        sOnlineRelayConnected = false;
        sStreamClients.set(0);
        try {
            if (sServer != null) {
                sServer.close();
                sServer = null;
            }
        } catch (Throwable ignored) {
        }
        if (sClientPool != null) {
            try {
                sClientPool.shutdownNow();
            } catch (Throwable ignored) {
            }
            sClientPool = null;
        }
        if (sCaptureThread != null) {
            sCaptureThread.interrupt();
            sCaptureThread = null;
        }
        if (sOnlinePushThread != null) {
            sOnlinePushThread.interrupt();
            sOnlinePushThread = null;
        }
        if (sCopyThread != null) {
            try {
                sCopyThread.quitSafely();
            } catch (Throwable ignored) {
            }
            sCopyThread = null;
            sCopyHandler = null;
        }
        synchronized (sClients) {
            for (Socket socket : sClients) {
                try {
                    socket.close();
                } catch (Throwable ignored) {
                }
            }
            sClients.clear();
        }
        cancelNotification(context != null ? context : sAppCtx);
        StarlightGlass.refreshLiveHud();
        StarlightLogger.i("LIVE", "Stopped Camera-Only Live Broadcast");
    }

    private static void startCameraCaptureLoop() {
        sCopyThread = new HandlerThread("starlight-pixelcopy");
        sCopyThread.start();
        sCopyHandler = new Handler(sCopyThread.getLooper());

        sCaptureThread = new Thread(() -> {
            final long intervalMs = Math.max(33L, 1000L / Math.max(5, sTargetFps));
            while (!sStopping) {
                long t0 = System.currentTimeMillis();
                try {
                    if (sStreamClients.get() > 0 || !sOnlineUrl.isEmpty() || sLatestJpeg.get() == null) {
                        Bitmap frame = grabCameraOnlyBitmap();
                        if (frame != null) {
                            try {
                                ByteArrayOutputStream baos = new ByteArrayOutputStream(96 * 1024);
                                frame.compress(Bitmap.CompressFormat.JPEG, sJpegQuality, baos);
                                sLatestJpeg.set(baos.toByteArray());
                            } finally {
                                frame.recycle();
                            }
                        }
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "capture frame: " + t.getMessage());
                }
                long elapsed = System.currentTimeMillis() - t0;
                long wait = Math.max(12L, intervalMs - elapsed);
                try {
                    Thread.sleep(wait);
                } catch (InterruptedException ignored) {
                    break;
                }
            }
        }, "starlight-camera-grabber");
        sCaptureThread.start();
    }

    /**
     * Grabs ONLY the camera preview surface (SurfaceView via PixelCopy or TextureView via getBitmap) —
     * never captures the Activity window or UI chrome!
     */
    private static Bitmap grabCameraOnlyBitmap() {
        Activity act = StarlightGlass.currentActivity();
        if (act == null || act.isFinishing()) {
            return null;
        }
        View decor = act.getWindow() == null ? null : act.getWindow().getDecorView();
        if (decor == null) {
            return null;
        }
        View preview = findLargestCameraPreviewView(decor);
        if (preview == null || preview.getWidth() < 32 || preview.getHeight() < 32) {
            return null;
        }

        int srcW = preview.getWidth();
        int srcH = preview.getHeight();
        int targetW = Math.min(sMaxWidth, srcW);
        int targetH = Math.max(2, Math.round(srcH * (targetW / (float) srcW)) & ~1);
        targetW = Math.max(2, targetW & ~1);

        if (preview instanceof TextureView) {
            final TextureView tv = (TextureView) preview;
            if (!tv.isAvailable()) return null;
            final AtomicReference<Bitmap> holder = new AtomicReference<>();
            final CountDownLatch latch = new CountDownLatch(1);
            int finalW = targetW;
            int finalH = targetH;
            act.runOnUiThread(() -> {
                try {
                    holder.set(tv.getBitmap(finalW, finalH));
                } catch (Throwable ignored) {
                } finally {
                    latch.countDown();
                }
            });
            try {
                latch.await(250L, TimeUnit.MILLISECONDS);
            } catch (InterruptedException ignored) {
            }
            return holder.get();
        }

        if (preview instanceof SurfaceView && Build.VERSION.SDK_INT >= 24 && sCopyHandler != null) {
            SurfaceView sv = (SurfaceView) preview;
            if (sv.getHolder() == null || sv.getHolder().getSurface() == null
                    || !sv.getHolder().getSurface().isValid()) {
                return null;
            }
            final Bitmap bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888);
            final CountDownLatch latch = new CountDownLatch(1);
            final int[] result = {-1};
            try {
                PixelCopy.request(sv, bmp, copyResult -> {
                    result[0] = copyResult;
                    latch.countDown();
                }, sCopyHandler);
                latch.await(300L, TimeUnit.MILLISECONDS);
                if (result[0] == PixelCopy.SUCCESS) {
                    return bmp;
                }
            } catch (Throwable ignored) {
            }
            bmp.recycle();
        }
        return null;
    }

    private static View findLargestCameraPreviewView(View root) {
        View[] best = new View[1];
        long[] bestArea = {0L};
        scanPreviewViews(root, best, bestArea);
        return best[0];
    }

    private static void scanPreviewViews(View v, View[] best, long[] bestArea) {
        if (v == null || v.getVisibility() != View.VISIBLE) {
            return;
        }
        if (v instanceof SurfaceView || v instanceof TextureView) {
            long area = (long) v.getWidth() * v.getHeight();
            if (area > bestArea[0]) {
                bestArea[0] = area;
                best[0] = v;
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                scanPreviewViews(vg.getChildAt(i), best, bestArea);
            }
        }
    }

    private static void startOnlineRelayLoop() {
        if (!isValidOnlineRelayUrl(sOnlineUrl)) {
            sOnlineRelayConnected = false;
            if (sOnlineUrl != null && !sOnlineUrl.isEmpty()) {
                StarlightLogger.w("LIVE", "Unsupported Online Relay URL (use http:// or https:// JPEG push): " + sOnlineUrl);
                toast(sAppCtx, "Online Relay supports HTTP/HTTPS JPEG push URLs only");
            }
            return;
        }
        sOnlinePushThread = new Thread(() -> {
            byte[] lastSent = null;
            long frameDelay = Math.max(50L, 1000L / Math.max(5, sTargetFps));
            while (!sStopping) {
                try {
                    String endpoint = sOnlineUrl;
                    if (isValidOnlineRelayUrl(endpoint)) {
                        byte[] jpeg = sLatestJpeg.get();
                        if (jpeg != null && jpeg != lastSent) {
                            pushHttpFrame(endpoint, jpeg);
                            lastSent = jpeg;
                            sHttpPushCount.incrementAndGet();
                            sOnlineRelayConnected = true;
                        }
                        Thread.sleep(frameDelay);
                    } else {
                        sOnlineRelayConnected = false;
                        Thread.sleep(1500L);
                    }
                } catch (Throwable t) {
                    sOnlineRelayConnected = false;
                    try {
                        Thread.sleep(2000L);
                    } catch (InterruptedException ignored) {
                        break;
                    }
                }
            }
            sOnlineRelayConnected = false;
        }, "starlight-online-relay");
        sOnlinePushThread.start();
    }

    private static void pushHttpFrame(String endpoint, byte[] jpeg) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
        conn.setConnectTimeout(4000);
        conn.setReadTimeout(4000);
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "image/jpeg");
        if (!sOnlineKey.isEmpty()) {
            conn.setRequestProperty("X-Stream-Key", sOnlineKey);
        }
        try (OutputStream out = conn.getOutputStream()) {
            out.write(jpeg);
            out.flush();
        }
        int code = conn.getResponseCode();
        conn.disconnect();
        if (code >= 400) {
            throw new IllegalStateException("HTTP relay error " + code);
        }
    }

    private static boolean startServer() {
        try {
            sServer = new ServerSocket();
            sServer.setReuseAddress(true);
            sServer.bind(new InetSocketAddress(sPort));
            sClientPool = Executors.newFixedThreadPool(8);
            Thread thread = new Thread(() -> {
                while (!sStopping && sServer != null && !sServer.isClosed()) {
                    try {
                        final Socket socket = sServer.accept();
                        ExecutorService pool = sClientPool;
                        if (pool == null || pool.isShutdown()) {
                            try { socket.close(); } catch (Throwable ignored) {}
                            break;
                        }
                        sClients.add(socket);
                        pool.execute(() -> handle(socket));
                    } catch (Throwable t) {
                        if (!sStopping) {
                            Log.w(TAG, "accept: " + t.getMessage());
                        }
                        break;
                    }
                }
            }, "starlight-live-server");
            thread.start();
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "startServer", t);
            toast(sAppCtx, "Could not open port " + sPort + ": " + t.getMessage());
            return false;
        }
    }

    private static void handle(Socket socket) {
        try {
            socket.setSoTimeout(15000);
            BufferedReader readerIn = new BufferedReader(new InputStreamReader(
                    socket.getInputStream(), StandardCharsets.ISO_8859_1));
            String request = readerIn.readLine();
            if (request == null) return;
            String auth = null;
            String line;
            while ((line = readerIn.readLine()) != null && !line.isEmpty()) {
                int colon = line.indexOf(':');
                if (colon > 0 && "authorization".equalsIgnoreCase(line.substring(0, colon).trim())) {
                    auth = line.substring(colon + 1).trim();
                }
            }
            String[] parts = request.split(" ");
            String rawPath = parts.length > 1 ? parts[1] : "/";
            String path = rawPath;
            int query = path.indexOf('?');
            if (query >= 0) path = path.substring(0, query);
            OutputStream out = socket.getOutputStream();
            if (!authorized(auth)) {
                byte[] body = "Authentication required".getBytes(StandardCharsets.UTF_8);
                out.write(("HTTP/1.1 401 Unauthorized\r\nWWW-Authenticate: Basic realm=\"Starlight\"\r\n"
                        + "Content-Type: text/plain\r\nContent-Length: " + body.length + "\r\nConnection: close\r\n\r\n")
                        .getBytes(StandardCharsets.ISO_8859_1));
                out.write(body);
                out.flush();
                return;
            }
            if (path.startsWith("/control/") || path.startsWith("/api/")) {
                control(rawPath, out);
            } else if (path.startsWith("/stream")) {
                socket.setSoTimeout(0);
                stream(socket, out);
            } else if (path.startsWith("/snapshot")) {
                snapshot(out);
            } else {
                page(out);
            }
        } catch (Throwable ignored) {
        } finally {
            sClients.remove(socket);
            try {
                socket.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private static boolean authorized(String header) {
        return verifyBasicAuthHeader(header, sAuthRequired, sUsername, sPassword);
    }

    public static boolean verifyBasicAuthHeader(String header, boolean authRequired,
                                                String expectedUser, String expectedPass) {
        if (!authRequired) return true;
        if (header == null || header.length() < 6 || !header.regionMatches(true, 0, "Basic ", 0, 6)) {
            return false;
        }
        try {
            byte[] decoded = Base64.getDecoder().decode(header.substring(6).trim());
            String u = expectedUser == null ? "" : expectedUser;
            String p = expectedPass == null ? "" : expectedPass;
            byte[] expected = (u + ":" + p).getBytes(StandardCharsets.UTF_8);
            return java.security.MessageDigest.isEqual(decoded, expected);
        } catch (Throwable t) {
            return false;
        }
    }

    private static void control(String path, OutputStream out) throws Exception {
        String json = sRemoteControlEnabled
                ? StarlightControl.handle(path)
                : "{\"ok\":false,\"error\":\"remote control disabled in settings\"}";
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        out.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: "
                + body.length + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.ISO_8859_1));
        out.write(body);
        out.flush();
    }

    private static void stream(Socket socket, OutputStream out) throws Exception {
        sStreamClients.incrementAndGet();
        StarlightGlass.refreshLiveHud();
        try {
            out.write(("HTTP/1.1 200 OK\r\nContent-Type: multipart/x-mixed-replace; boundary=frame\r\n"
                    + "Cache-Control: no-cache, no-store\r\nPragma: no-cache\r\nConnection: close\r\n\r\n")
                    .getBytes(StandardCharsets.ISO_8859_1));
            out.flush();
            byte[] previous = null;
            long sleepMs = Math.max(33L, 1000L / Math.max(5, sTargetFps));
            while (sRunning && !sStopping && !socket.isClosed()) {
                byte[] jpeg = sLatestJpeg.get();
                if (jpeg != null && jpeg != previous) {
                    out.write(("--frame\r\nContent-Type: image/jpeg\r\nContent-Length: " + jpeg.length + "\r\n\r\n")
                            .getBytes(StandardCharsets.ISO_8859_1));
                    out.write(jpeg);
                    out.write("\r\n".getBytes(StandardCharsets.ISO_8859_1));
                    out.flush();
                    previous = jpeg;
                }
                Thread.sleep(sleepMs);
            }
        } finally {
            sStreamClients.decrementAndGet();
            StarlightGlass.refreshLiveHud();
        }
    }

    private static void snapshot(OutputStream out) throws Exception {
        byte[] jpeg = sLatestJpeg.get();
        long deadline = System.currentTimeMillis() + 2500L;
        while (jpeg == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(80L);
            jpeg = sLatestJpeg.get();
        }
        if (jpeg == null) {
            byte[] body = "No camera frame yet".getBytes(StandardCharsets.UTF_8);
            out.write(("HTTP/1.1 503 Service Unavailable\r\nContent-Type: text/plain\r\n"
                    + "Content-Length: " + body.length + "\r\nConnection: close\r\n\r\n")
                    .getBytes(StandardCharsets.ISO_8859_1));
            out.write(body);
        } else {
            out.write(("HTTP/1.1 200 OK\r\nContent-Type: image/jpeg\r\nContent-Length: " + jpeg.length
                    + "\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n")
                    .getBytes(StandardCharsets.ISO_8859_1));
            out.write(jpeg);
        }
        out.flush();
    }

    private static void page(OutputStream out) throws Exception {
        String html = "<!doctype html><html><head><meta charset=utf-8>"
                + "<meta name=viewport content='width=device-width,initial-scale=1'>"
                + "<title>Starlight Leica 6.4 · Camera-Only Live</title><style>"
                + "html,body{margin:0;min-height:100%;background:radial-gradient(circle at top,#102033,#05070b 65%);"
                + "color:#f2f7fc;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',sans-serif}"
                + "body{display:flex;align-items:center;justify-content:center;flex-direction:column;gap:12px;padding:16px;box-sizing:border-box}"
                + ".glass{padding:12px 16px;border-radius:24px;background:linear-gradient(180deg,rgba(24,36,54,.68),rgba(10,16,26,.58));"
                + "border:1px solid rgba(255,255,255,.22);box-shadow:0 18px 46px rgba(0,0,0,.55),inset 0 1px 0 rgba(255,255,255,.22);"
                + "backdrop-filter:blur(22px);-webkit-backdrop-filter:blur(22px)}"
                + ".hdr{display:flex;align-items:center;gap:10px;font-size:14px}"
                + ".dot{width:9px;height:9px;border-radius:50%;background:#ce1126;box-shadow:0 0 12px #ce1126}"
                + "img{max-width:94vw;max-height:66vh;border-radius:24px;border:1px solid rgba(255,255,255,.16);box-shadow:0 20px 52px rgba(0,0,0,.6)}"
                + ".row{display:flex;flex-wrap:wrap;justify-content:center;gap:8px}"
                + "button{border:1px solid rgba(124,224,255,.32);border-radius:18px;padding:10px 15px;color:#f2f7fc;"
                + "background:rgba(124,224,255,.14);font:600 13px sans-serif;cursor:pointer}"
                + ".shutter{background:rgba(206,17,38,.36);border-color:rgba(255,110,104,.65)}"
                + ".meta{font:500 11px monospace;color:#9cb0c4;text-align:center}"
                + "a{color:#7ce0ff;text-decoration:none}</style></head><body>"
                + "<div class='glass hdr'><span class=dot></span><b>Starlight Leica 6.4 · Camera-Only</b>"
                + "<span class=meta id=st>Port " + sPort + " · Zero UI Feed</span></div>"
                + "<img src='stream.mjpeg' alt='Starlight Camera-Only Live Feed'>"
                + "<div class='glass row'>"
                + "<button class=shutter onclick=\"cmd('capture')\">Capture</button>"
                + "<button onclick=\"cmd('record')\">Rec</button>"
                + "<button onclick=\"cmd('switch')\">Flip</button>"
                + "<button onclick=\"cmd('flash')\">Flash</button>"
                + "<button onclick=\"cmd('leica')\">Leica</button>"
                + "</div>"
                + "<div class='glass row'>"
                + "<button onclick=\"setZoom(0.6)\">0.6×</button>"
                + "<button onclick=\"setZoom(1)\">1×</button>"
                + "<button onclick=\"setZoom(2)\">2×</button>"
                + "<button onclick=\"setZoom(5)\">5×</button>"
                + "<button onclick=\"setZoom(10)\">10×</button>"
                + "<button onclick=\"stepEv(-1)\">EV-</button>"
                + "<button onclick=\"stepEv(1)\">EV+</button>"
                + "</div>"
                + "<div class='glass meta'><a href='snapshot.jpg'>Snapshot</a> · "
                + "<a href='control/status'>JSON Status</a> · Credits: Starlight</div>"
                + "<script>let ev=0;"
                + "async function cmd(p){await fetch('/control/'+p,{method:'POST'});refresh();}"
                + "function setZoom(z){cmd('zoom?value='+z)}"
                + "function stepEv(d){ev=Math.max(-6,Math.min(6,ev+d));cmd('ev?value='+ev)}"
                + "async function refresh(){try{const j=await(await fetch('/control/status')).json();"
                + "document.getElementById('st').textContent=j.mode+' · '+j.zoom+'x · Leica '+j.leica+' · '+j.clients+' viewer(s)';}catch(e){}}"
                + "setInterval(refresh,2000);refresh();</script></body></html>";
        byte[] body = html.getBytes(StandardCharsets.UTF_8);
        out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: "
                + body.length + "\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.ISO_8859_1));
        out.write(body);
        out.flush();
    }

    private static void postNotification(Context ctx) {
        if (ctx == null) return;
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new NotificationChannel(
                        CHANNEL, "Starlight Camera-Only Live", NotificationManager.IMPORTANCE_LOW));
            }
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(ctx, CHANNEL)
                    : new Notification.Builder(ctx);
            b.setSmallIcon(android.R.drawable.stat_sys_upload)
                    .setContentTitle("Starlight Leica 6.4 · Camera-Only Live")
                    .setContentText("http://" + localIp() + ":" + sPort + "/")
                    .setOngoing(true)
                    .setOnlyAlertOnce(true);
            nm.notify(NOTIFICATION_ID, b.build());
        } catch (Throwable ignored) {
        }
    }

    private static void cancelNotification(Context ctx) {
        if (ctx == null) return;
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(NOTIFICATION_ID);
        } catch (Throwable ignored) {
        }
    }

    static String localIp() {
        try {
            for (NetworkInterface network : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (network.isLoopback() || !network.isUp()) continue;
                for (InetAddress address : Collections.list(network.getInetAddresses())) {
                    if (address.isLoopbackAddress() || address.isLinkLocalAddress()) continue;
                    String host = address.getHostAddress();
                    if (host != null && host.indexOf(':') < 0) return host;
                }
            }
        } catch (Throwable ignored) {
        }
        return "127.0.0.1";
    }

    private static void toast(final Context ctx, final String text) {
        if (ctx == null) return;
        try {
            new Handler(Looper.getMainLooper()).post(() ->
                    Toast.makeText(ctx.getApplicationContext(), text, Toast.LENGTH_SHORT).show());
        } catch (Throwable ignored) {
        }
    }
}

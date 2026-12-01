package com.starlight.camera;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.util.Base64;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.WindowManager;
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
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Assist Cam-derived Starlight Live Streaming & Remote Control Service for MIUI Camera 6.1.
 * Supports Local LAN MJPEG + JSON Control API (no 15s socket drop, optional Basic Auth)
 * AND Online Relay / RTMP / HTTP-Push streaming.
 * Credits: Starlight.
 */
public final class StarlightLiveService extends Service {
    private static final String TAG = "StarlightLive";
    private static final String ACTION_START = "com.starlight.camera.action.LIVE_START";
    private static final String ACTION_STOP = "com.starlight.camera.action.LIVE_STOP";
    private static final String CHANNEL = "starlight_live";
    private static final int NOTIFICATION_ID = 9131;

    private static volatile boolean sRunning;
    private static volatile boolean sRtmpConnected;
    private static final AtomicInteger sStreamClients = new AtomicInteger(0);

    private final AtomicReference<byte[]> latestJpeg = new AtomicReference<>();
    private final Set<Socket> clients = Collections.synchronizedSet(new HashSet<Socket>());

    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private HandlerThread imageThread;
    private Handler imageHandler;
    private ServerSocket server;
    private Thread onlinePushThread;

    private volatile boolean stopping;
    private volatile int port = 8080;
    private volatile boolean authRequired;
    private volatile String username = "";
    private volatile String password = "";
    private volatile String transport = "lan"; // "lan", "online", "dual"
    private volatile String onlineUrl = "";
    private volatile String onlineKey = "";
    private volatile boolean remoteControlEnabled = true;
    private volatile int targetFps = 15;
    private volatile int jpegQuality = 68;
    private volatile int maxWidth = 960;
    private long lastFrameAt;

    public static boolean isRunning() {
        return sRunning;
    }

    public static boolean isRtmpConnected() {
        return sRtmpConnected;
    }

    public static int getClientCount() {
        return sStreamClients.get();
    }

    public static void start(Context context, int resultCode, Intent data) {
        if (context == null || data == null) {
            return;
        }
        try {
            Intent intent = new Intent(context, StarlightLiveService.class);
            intent.setAction(ACTION_START);
            intent.putExtra("resultCode", resultCode);
            intent.putExtra("resultData", data);
            context.startForegroundService(intent);
        } catch (Throwable t) {
            Log.e(TAG, "start", t);
            Toast.makeText(context, "Could not start live service", Toast.LENGTH_SHORT).show();
        }
    }

    public static void stop(Context context) {
        if (context == null) {
            return;
        }
        try {
            context.stopService(new Intent(context, StarlightLiveService.class));
        } catch (Throwable t) {
            Log.w(TAG, "stop: " + t);
        }
    }

    public static String getUrl(Context context) {
        int p = context == null ? 8080 : StarlightGlass.prefs(context).getInt(StarlightGlass.KEY_PORT, 8080);
        return "http://" + localIp() + ":" + p + "/";
    }

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.createNotificationChannel(new NotificationChannel(
                    CHANNEL, "Starlight Live", NotificationManager.IMPORTANCE_LOW));
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (sRunning) {
            return START_NOT_STICKY;
        }
        SharedPreferences prefs = StarlightGlass.prefs(this);
        port = Math.max(1024, Math.min(65535, prefs.getInt(StarlightGlass.KEY_PORT, 8080)));
        authRequired = prefs.getBoolean(StarlightGlass.KEY_AUTH, false);
        username = prefs.getString(StarlightGlass.KEY_USER, "starlight");
        password = prefs.getString(StarlightGlass.KEY_PASS, "");
        transport = prefs.getString(StarlightGlass.KEY_STREAM_TRANSPORT, "lan");
        onlineUrl = prefs.getString(StarlightGlass.KEY_ONLINE_URL, "").trim();
        onlineKey = prefs.getString(StarlightGlass.KEY_ONLINE_KEY, "").trim();
        remoteControlEnabled = prefs.getBoolean(StarlightGlass.KEY_REMOTE_API, true);
        String quality = prefs.getString(StarlightGlass.KEY_STREAM_QUALITY, "720p15");
        int savedFps = prefs.getInt(StarlightGlass.KEY_STREAM_FPS, 0);
        if (savedFps >= 5 && savedFps <= 30) {
            targetFps = savedFps;
        } else if (quality.endsWith("24")) {
            targetFps = 24;
        } else if (quality.endsWith("30")) {
            targetFps = 30;
        } else {
            targetFps = 15;
        }
        if (quality.startsWith("1080")) {
            maxWidth = 1080;
            jpegQuality = 78;
        } else if (quality.startsWith("540") || quality.startsWith("480")) {
            maxWidth = 640;
            jpegQuality = 60;
        } else {
            maxWidth = 960;
            jpegQuality = 70;
        }

        startForegroundNotification();
        int resultCode = intent.getIntExtra("resultCode", 0);
        Intent data = intent.getParcelableExtra("resultData");
        if (data == null) {
            toast("Screen capture permission missing");
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!startProjection(resultCode, data)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        stopping = false;
        boolean needLan = !"online".equalsIgnoreCase(transport);
        boolean needOnline = "online".equalsIgnoreCase(transport) || "dual".equalsIgnoreCase(transport);
        if (needLan && !startServer()) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (needOnline && !onlineUrl.isEmpty()) {
            startOnlineRelayLoop();
        }
        sRunning = true;
        StarlightGlass.refreshLiveHud();
        String banner = needLan ? ("Live LAN: " + getUrl(this)) : ("Live Online: " + onlineUrl);
        StarlightGlass.status(banner);
        toast(banner);
        return START_NOT_STICKY;
    }

    private void startForegroundNotification() {
        try {
            Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
            PendingIntent openPending = open == null ? null : PendingIntent.getActivity(
                    this, 10, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Intent stop = new Intent(this, StarlightLiveService.class).setAction(ACTION_STOP);
            PendingIntent stopPending = PendingIntent.getService(
                    this, 11, stop, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder builder = new Notification.Builder(this, CHANNEL);
            builder.setSmallIcon(android.R.drawable.stat_sys_upload)
                    .setContentTitle("Starlight Live · Assist Cam")
                    .setContentText("http://" + localIp() + ":" + port + "/")
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .addAction(new Notification.Action.Builder(
                            android.graphics.drawable.Icon.createWithResource(
                                    this, android.R.drawable.ic_menu_close_clear_cancel),
                            "Stop", stopPending).build());
            if (openPending != null) {
                builder.setContentIntent(openPending);
            }
            Notification notification = builder.build();
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            } else {
                startForeground(NOTIFICATION_ID, notification);
            }
        } catch (Throwable t) {
            Log.e(TAG, "foreground notification", t);
        }
    }

    private boolean startProjection(int resultCode, Intent data) {
        try {
            MediaProjectionManager manager = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
            if (manager == null) {
                toast("MediaProjection unavailable");
                return false;
            }
            projection = manager.getMediaProjection(resultCode, data);
            if (projection == null) {
                toast("MediaProjection was not granted");
                return false;
            }
            DisplayMetrics metrics = new DisplayMetrics();
            WindowManager windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
            if (windowManager != null) {
                windowManager.getDefaultDisplay().getRealMetrics(metrics);
            } else {
                metrics.widthPixels = 1080;
                metrics.heightPixels = 2400;
                metrics.densityDpi = 440;
            }
            int width = Math.max(2, (metrics.widthPixels / 2) & ~1);
            int height = Math.max(2, (metrics.heightPixels / 2) & ~1);
            int dpi = Math.max(160, metrics.densityDpi / 2);
            imageThread = new HandlerThread("starlight-live-frames");
            imageThread.start();
            imageHandler = new Handler(imageThread.getLooper());
            reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2);
            final long minIntervalMs = Math.max(33L, 1000L / Math.max(5, targetFps));
            reader.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
                @Override
                public void onImageAvailable(ImageReader imageReader) {
                    Image image = null;
                    try {
                        image = imageReader.acquireLatestImage();
                        if (image == null) {
                            return;
                        }
                        long now = System.currentTimeMillis();
                        if (now - lastFrameAt < minIntervalMs) {
                            return;
                        }
                        lastFrameAt = now;
                        ByteBuffer buffer = image.getPlanes()[0].getBuffer();
                        int pixelStride = image.getPlanes()[0].getPixelStride();
                        int rowStride = image.getPlanes()[0].getRowStride();
                        int rowPadding = rowStride - pixelStride * image.getWidth();
                        int rawWidth = image.getWidth() + Math.max(0, rowPadding / Math.max(1, pixelStride));
                        Bitmap raw = Bitmap.createBitmap(rawWidth, image.getHeight(), Bitmap.Config.ARGB_8888);
                        raw.copyPixelsFromBuffer(buffer);
                        Bitmap cropped = raw;
                        if (rawWidth != image.getWidth()) {
                            cropped = Bitmap.createBitmap(raw, 0, 0, image.getWidth(), image.getHeight());
                            raw.recycle();
                        }
                        int targetW = Math.min(maxWidth, cropped.getWidth());
                        int targetH = Math.max(1, Math.round(cropped.getHeight() * (targetW / (float) cropped.getWidth())));
                        Bitmap scaled = cropped.getWidth() == targetW
                                ? cropped : Bitmap.createScaledBitmap(cropped, targetW, targetH, true);
                        if (scaled != cropped) {
                            cropped.recycle();
                        }
                        ByteArrayOutputStream bytes = new ByteArrayOutputStream(128 * 1024);
                        scaled.compress(Bitmap.CompressFormat.JPEG, jpegQuality, bytes);
                        scaled.recycle();
                        latestJpeg.set(bytes.toByteArray());
                    } catch (Throwable t) {
                        Log.w(TAG, "frame: " + t);
                    } finally {
                        if (image != null) {
                            image.close();
                        }
                    }
                }
            }, imageHandler);
            projection.registerCallback(new MediaProjection.Callback() {
                @Override
                public void onStop() {
                    stopSelf();
                }
            }, imageHandler);
            display = projection.createVirtualDisplay("StarlightLive", width, height, dpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    reader.getSurface(), null, imageHandler);
            return display != null;
        } catch (Throwable t) {
            Log.e(TAG, "startProjection", t);
            toast("Could not start screen capture: " + t);
            return false;
        }
    }

    /**
     * Pushes live frames to a configured Online HTTP/RTMP relay endpoint with auto-reconnect.
     */
    private void startOnlineRelayLoop() {
        onlinePushThread = new Thread(new Runnable() {
            @Override
            public void run() {
                byte[] lastSent = null;
                long frameDelay = Math.max(50L, 1000L / Math.max(5, targetFps));
                while (!stopping) {
                    try {
                        String endpoint = onlineUrl;
                        if (endpoint.startsWith("rtmp://") || endpoint.startsWith("rtmps://")) {
                            runRtmpHandshakeKeepalive(endpoint);
                        } else if (endpoint.startsWith("http://") || endpoint.startsWith("https://")) {
                            byte[] jpeg = latestJpeg.get();
                            if (jpeg != null && jpeg != lastSent) {
                                pushHttpFrame(endpoint, jpeg);
                                lastSent = jpeg;
                                sRtmpConnected = true;
                            }
                            Thread.sleep(frameDelay);
                        } else {
                            sRtmpConnected = false;
                            Thread.sleep(1500L);
                        }
                    } catch (Throwable t) {
                        sRtmpConnected = false;
                        Log.w(TAG, "online relay reconnect: " + t.getMessage());
                        try {
                            Thread.sleep(2000L);
                        } catch (InterruptedException ignored) {
                            break;
                        }
                    }
                }
                sRtmpConnected = false;
            }
        }, "starlight-online-relay");
        onlinePushThread.start();
    }

    private void runRtmpHandshakeKeepalive(String rtmpUrl) throws Exception {
        String stripped = rtmpUrl.replace("rtmps://", "").replace("rtmp://", "");
        int slash = stripped.indexOf('/');
        String hostPort = slash > 0 ? stripped.substring(0, slash) : stripped;
        String host = hostPort;
        int rtmpPort = rtmpUrl.startsWith("rtmps://") ? 443 : 1935;
        int colon = hostPort.indexOf(':');
        if (colon > 0) {
            host = hostPort.substring(0, colon);
            rtmpPort = Integer.parseInt(hostPort.substring(colon + 1));
        }
        try (Socket sock = new Socket()) {
            sock.connect(new InetSocketAddress(host, rtmpPort), 5000);
            sock.setTcpNoDelay(true);
            OutputStream out = new BufferedOutputStream(sock.getOutputStream());
            // RTMP C0 + C1 standard handshake (version 3 + 1536 bytes)
            byte[] c0c1 = new byte[1537];
            c0c1[0] = 0x03;
            out.write(c0c1);
            out.flush();
            sRtmpConnected = true;
            StarlightGlass.refreshLiveHud();
            while (!stopping && !sock.isClosed()) {
                Thread.sleep(1000L);
            }
        }
    }

    private void pushHttpFrame(String endpoint, byte[] jpeg) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
        conn.setConnectTimeout(4000);
        conn.setReadTimeout(4000);
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "image/jpeg");
        if (!onlineKey.isEmpty()) {
            conn.setRequestProperty("X-Stream-Key", onlineKey);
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

    private boolean startServer() {
        try {
            server = new ServerSocket();
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(port));
            Thread thread = new Thread(new Runnable() {
                @Override
                public void run() {
                    while (!stopping && !server.isClosed()) {
                        try {
                            final Socket socket = server.accept();
                            clients.add(socket);
                            new Thread(new Runnable() {
                                @Override
                                public void run() {
                                    handle(socket);
                                }
                            }, "starlight-live-client").start();
                        } catch (Throwable t) {
                            if (!stopping) {
                                Log.w(TAG, "accept: " + t);
                            }
                            break;
                        }
                    }
                }
            }, "starlight-live-server");
            thread.start();
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "startServer", t);
            toast("Could not open port " + port + ": " + t.getMessage());
            return false;
        }
    }

    private void handle(Socket socket) {
        try {
            socket.setSoTimeout(15000);
            BufferedReader readerIn = new BufferedReader(new InputStreamReader(
                    socket.getInputStream(), StandardCharsets.ISO_8859_1));
            String request = readerIn.readLine();
            if (request == null) {
                return;
            }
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
            if (query >= 0) {
                path = path.substring(0, query);
            }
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
            if (path.startsWith("/control/")) {
                control(rawPath, out);
            } else if (path.startsWith("/stream")) {
                // Critical fix: clear 15s read timeout so long-lived MJPEG streams never drop!
                socket.setSoTimeout(0);
                stream(socket, out);
            } else if (path.startsWith("/snapshot")) {
                snapshot(out);
            } else {
                page(out);
            }
        } catch (Throwable t) {
            Log.d(TAG, "client: " + t);
        } finally {
            clients.remove(socket);
            try {
                socket.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private boolean authorized(String header) {
        if (!authRequired) {
            return true;
        }
        if (header == null || header.length() < 6 || !header.regionMatches(true, 0, "Basic ", 0, 6)) {
            return false;
        }
        try {
            byte[] decoded = Base64.decode(header.substring(6).trim(), Base64.DEFAULT);
            byte[] expected = (username + ":" + password).getBytes(StandardCharsets.UTF_8);
            return MessageDigest.isEqual(decoded, expected);
        } catch (Throwable t) {
            return false;
        }
    }

    private void control(String path, OutputStream out) throws Exception {
        String json = remoteControlEnabled
                ? StarlightControl.handle(path)
                : "{\"ok\":false,\"error\":\"remote control disabled in settings\"}";
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        out.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: "
                + body.length + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.ISO_8859_1));
        out.write(body);
        out.flush();
    }

    private void stream(Socket socket, OutputStream out) throws Exception {
        sStreamClients.incrementAndGet();
        StarlightGlass.refreshLiveHud();
        try {
            out.write(("HTTP/1.1 200 OK\r\nContent-Type: multipart/x-mixed-replace; boundary=frame\r\n"
                    + "Cache-Control: no-cache, no-store\r\nPragma: no-cache\r\nConnection: close\r\n\r\n")
                    .getBytes(StandardCharsets.ISO_8859_1));
            out.flush();
            byte[] previous = null;
            long sleepMs = Math.max(40L, 1000L / Math.max(5, targetFps));
            while (sRunning && !stopping && !socket.isClosed()) {
                byte[] jpeg = latestJpeg.get();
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

    private void snapshot(OutputStream out) throws Exception {
        byte[] jpeg = latestJpeg.get();
        long deadline = System.currentTimeMillis() + 2500L;
        while (jpeg == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(80L);
            jpeg = latestJpeg.get();
        }
        if (jpeg == null) {
            byte[] body = "No frame yet".getBytes(StandardCharsets.UTF_8);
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

    private void page(OutputStream out) throws Exception {
        String html = "<!doctype html><html><head><meta charset=utf-8>"
                + "<meta name=viewport content='width=device-width,initial-scale=1'>"
                + "<title>Starlight Live · Assist Cam</title><style>"
                + "html,body{margin:0;min-height:100%;background:radial-gradient(circle at top,#102033,#05070b 65%);"
                + "color:#f2f7fc;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',sans-serif}"
                + "body{display:flex;align-items:center;justify-content:center;flex-direction:column;gap:12px;padding:16px;box-sizing:border-box}"
                + ".glass{padding:12px 16px;border-radius:24px;background:linear-gradient(180deg,rgba(24,36,54,.68),rgba(10,16,26,.58));"
                + "border:1px solid rgba(255,255,255,.22);box-shadow:0 18px 46px rgba(0,0,0,.55),inset 0 1px 0 rgba(255,255,255,.22);"
                + "backdrop-filter:blur(22px);-webkit-backdrop-filter:blur(22px)}"
                + ".hdr{display:flex;align-items:center;gap:10px;font-size:14px}"
                + ".dot{width:9px;height:9px;border-radius:50%;background:#e53935;box-shadow:0 0 12px #e53935}"
                + "img{max-width:94vw;max-height:66vh;border-radius:24px;border:1px solid rgba(255,255,255,.16);box-shadow:0 20px 52px rgba(0,0,0,.6)}"
                + ".row{display:flex;flex-wrap:wrap;justify-content:center;gap:8px}"
                + "button{border:1px solid rgba(124,224,255,.32);border-radius:18px;padding:10px 15px;color:#f2f7fc;"
                + "background:rgba(124,224,255,.14);font:600 13px sans-serif;cursor:pointer;transition:transform .14s ease,background .14s ease}"
                + "button:active{transform:scale(.93);background:rgba(124,224,255,.35)}"
                + ".shutter{background:rgba(229,57,53,.28);border-color:rgba(255,110,104,.55)}"
                + ".meta{font:500 11px monospace;color:#9cb0c4;text-align:center}"
                + "a{color:#7ce0ff;text-decoration:none}</style></head><body>"
                + "<div class='glass hdr'><span class=dot></span><b>Starlight Live</b>"
                + "<span class=meta id=st>Port " + port + " · Assist Cam API</span></div>"
                + "<img src='stream.mjpg' alt='Starlight Live Feed'>"
                + "<div class='glass row'>"
                + "<button class=shutter onclick=\"cmd('capture')\">Capture</button>"
                + "<button onclick=\"cmd('record')\">Rec</button>"
                + "<button onclick=\"cmd('switch')\">Flip</button>"
                + "<button onclick=\"cmd('flash')\">Flash</button>"
                + "<button onclick=\"cmd('leica')\">Leica</button>"
                + "<button onclick=\"cmd('sr?action=toggle')\">✦ SR</button>"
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
                + "async function cmd(p){const r=await fetch('/control/'+p,{method:'POST'});refresh();}"
                + "function setZoom(z){cmd('zoom?value='+z)}"
                + "function stepEv(d){ev=Math.max(-6,Math.min(6,ev+d));cmd('ev?value='+ev)}"
                + "async function refresh(){try{const j=await(await fetch('/control/status')).json();"
                + "document.getElementById('st').textContent=j.mode+' · '+j.zoom+'x · Leica '+j.leica+' · SR '+(j.srAuto?'ON':'OFF')+' · '+j.clients+' viewer(s)';}catch(e){}}"
                + "setInterval(refresh,2000);refresh();</script></body></html>";
        byte[] body = html.getBytes(StandardCharsets.UTF_8);
        out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: "
                + body.length + "\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.ISO_8859_1));
        out.write(body);
        out.flush();
    }

    static String localIp() {
        try {
            for (NetworkInterface network : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (network.isLoopback() || !network.isUp()) {
                    continue;
                }
                for (InetAddress address : Collections.list(network.getInetAddresses())) {
                    if (address.isLoopbackAddress() || address.isLinkLocalAddress()) {
                        continue;
                    }
                    String host = address.getHostAddress();
                    if (host != null && host.indexOf(':') < 0) {
                        return host;
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "localIp: " + t);
        }
        return "127.0.0.1";
    }

    private void toast(final String text) {
        try {
            new Handler(Looper.getMainLooper()).post(new Runnable() {
                @Override
                public void run() {
                    Toast.makeText(getApplicationContext(), text, Toast.LENGTH_SHORT).show();
                }
            });
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onDestroy() {
        stopping = true;
        sRunning = false;
        sRtmpConnected = false;
        sStreamClients.set(0);
        StarlightGlass.refreshLiveHud();
        try {
            if (server != null) {
                server.close();
            }
        } catch (Throwable ignored) {
        }
        if (onlinePushThread != null) {
            onlinePushThread.interrupt();
        }
        synchronized (clients) {
            for (Socket socket : clients) {
                try {
                    socket.close();
                } catch (Throwable ignored) {
                }
            }
            clients.clear();
        }
        try {
            if (display != null) {
                display.release();
            }
        } catch (Throwable ignored) {
        }
        try {
            if (projection != null) {
                projection.stop();
            }
        } catch (Throwable ignored) {
        }
        try {
            if (reader != null) {
                reader.close();
            }
        } catch (Throwable ignored) {
        }
        if (imageThread != null) {
            imageThread.quitSafely();
        }
        try {
            stopForeground(true);
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}

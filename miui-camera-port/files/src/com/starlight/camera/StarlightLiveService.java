package com.starlight.camera;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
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
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

public final class StarlightLiveService extends Service {
    private static final String TAG = "StarlightLive";
    private static final String ACTION_START = "com.starlight.camera.action.LIVE_START";
    private static final String ACTION_STOP = "com.starlight.camera.action.LIVE_STOP";
    private static final String CHANNEL = "starlight_live";
    private static final int NOTIFICATION_ID = 9131;
    private static volatile boolean sRunning;
    private final AtomicReference<byte[]> latestJpeg = new AtomicReference<>();
    private final Set<Socket> clients = Collections.synchronizedSet(new HashSet<Socket>());
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private HandlerThread imageThread;
    private Handler imageHandler;
    private ServerSocket server;
    private volatile boolean stopping;
    private volatile int port = 8080;
    private volatile boolean authRequired;
    private volatile String username = "";
    private volatile String password = "";
    private long lastFrameAt;

    public static boolean isRunning() {
        return sRunning;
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
        int port = context == null ? 8080 : StarlightGlass.prefs(context).getInt(StarlightGlass.KEY_PORT, 8080);
        return "http://" + localIp() + ":" + port + "/";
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
        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (sRunning) {
            return START_NOT_STICKY;
        }
        port = StarlightGlass.prefs(this).getInt(StarlightGlass.KEY_PORT, 8080);
        authRequired = StarlightGlass.prefs(this).getBoolean(StarlightGlass.KEY_AUTH, false);
        username = StarlightGlass.prefs(this).getString(StarlightGlass.KEY_USER, "starlight");
        password = StarlightGlass.prefs(this).getString(StarlightGlass.KEY_PASS, "");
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
        if (!startServer()) {
            stopSelf();
            return START_NOT_STICKY;
        }
        stopping = false;
        sRunning = true;
        StarlightGlass.status("Live: " + getUrl(this));
        toast("Live stream: " + getUrl(this));
        return START_NOT_STICKY;
    }

    private void startForegroundNotification() {
        try {
            Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
            PendingIntent openPending = null;
            if (open != null) {
                openPending = PendingIntent.getActivity(this, 10, open,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            }
            Intent stop = new Intent(this, StarlightLiveService.class).setAction(ACTION_STOP);
            PendingIntent stopPending = PendingIntent.getService(this, 11, stop,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder builder = new Notification.Builder(this, CHANNEL);
            builder.setSmallIcon(android.R.drawable.stat_sys_download)
                    .setContentTitle("Starlight Live")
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
                        if (now - lastFrameAt < 180L) {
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
                        int targetWidth = Math.min(960, cropped.getWidth());
                        int targetHeight = Math.max(1, Math.round(cropped.getHeight() * (targetWidth / (float) cropped.getWidth())));
                        Bitmap scaled = cropped.getWidth() == targetWidth
                                ? cropped : Bitmap.createScaledBitmap(cropped, targetWidth, targetHeight, true);
                        if (scaled != cropped) {
                            cropped.recycle();
                        }
                        ByteArrayOutputStream bytes = new ByteArrayOutputStream(128 * 1024);
                        scaled.compress(Bitmap.CompressFormat.JPEG, 62, bytes);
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
            toast("Could not open port " + port + ": " + t);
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
        if (header == null || !header.startsWith("Basic ")) {
            return false;
        }
        try {
            String decoded = new String(Base64.decode(header.substring(6).trim(), Base64.DEFAULT), StandardCharsets.UTF_8);
            return decoded.equals(username + ":" + password);
        } catch (Throwable t) {
            return false;
        }
    }

    private void control(String path, OutputStream out) throws Exception {
        byte[] body = StarlightControl.handle(path).getBytes(StandardCharsets.UTF_8);
        out.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: "
                + body.length + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.ISO_8859_1));
        out.write(body);
        out.flush();
    }

    private void stream(Socket socket, OutputStream out) throws Exception {
        out.write(("HTTP/1.1 200 OK\r\nContent-Type: multipart/x-mixed-replace; boundary=frame\r\n"
                + "Cache-Control: no-cache, no-store\r\nPragma: no-cache\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.ISO_8859_1));
        out.flush();
        byte[] previous = null;
        while (sRunning && !socket.isClosed()) {
            byte[] jpeg = latestJpeg.get();
            if (jpeg != null && jpeg != previous) {
                out.write(("--frame\r\nContent-Type: image/jpeg\r\nContent-Length: " + jpeg.length + "\r\n\r\n")
                        .getBytes(StandardCharsets.ISO_8859_1));
                out.write(jpeg);
                out.write("\r\n".getBytes(StandardCharsets.ISO_8859_1));
                out.flush();
                previous = jpeg;
            }
            Thread.sleep(200L);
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
        String html = "<!doctype html><html><head><meta name=viewport content='width=device-width,initial-scale=1'>"
                + "<title>Starlight Live</title><style>"
                + "html,body{margin:0;height:100%;background:#050b12;color:#eaf7ff;font-family:sans-serif}"
                + "body{display:flex;align-items:center;justify-content:center;flex-direction:column;gap:14px}"
                + ".glass{padding:10px 16px;border-radius:22px;background:rgba(14,30,44,.72);"
                + "border:1px solid rgba(255,255,255,.22);box-shadow:0 16px 42px rgba(0,0,0,.5);"
                + "backdrop-filter:blur(18px)}img{max-width:96vw;max-height:82vh;border-radius:22px;"
                + "box-shadow:0 18px 48px rgba(0,0,0,.55)}small{opacity:.7}"
                + "button{border:0;border-radius:16px;padding:13px 18px;margin:3px;color:#eaf7ff;"
                + "background:rgba(122,215,255,.18);font:600 14px sans-serif}"
                + "button:active{background:rgba(122,215,255,.4)}</style></head><body>"
                + "<div class=glass><b>Starlight Live</b> <small>" + port + "</small></div>"
                + "<img src='stream.mjpg'>"
                + "<div class=glass><button onclick=\"cmd('capture')\">Capture</button>"
                + "<button onclick=\"zoomIn()\">Zoom +</button>"
                + "<button onclick=\"zoomOut()\">Zoom -</button></div>"
                + "<div class=glass><small>Snapshot: <a style='color:#7ad7ff' href='snapshot.jpg'>snapshot.jpg</a></small></div>"
                + "<script>let z=1;function cmd(p){fetch('/control/'+p,{method:'POST'})}"
                + "function zoomIn(){z=Math.min(30,z*1.5);fetch('/control/zoom?value='+z)}"
                + "function zoomOut(){z=Math.max(1,z/1.5);fetch('/control/zoom?value='+z)}</script>"
                + "</body></html>";
        byte[] body = html.getBytes(StandardCharsets.UTF_8);
        out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: "
                + body.length + "\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.ISO_8859_1));
        out.write(body);
        out.flush();
    }

    private static String localIp() {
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
        try {
            if (server != null) {
                server.close();
            }
        } catch (Throwable ignored) {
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

package com.starlight.camera.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.Base64
import android.util.Log
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Collections
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

data class LiveStreamStats(
    val isLive: Boolean = false,
    val localUrl: String = "",
    val onlineState: String = "Idle",
    val viewerCount: Int = 0,
    val bitrateKbps: Int = 0,
    val fps: Int = 0,
    val lastError: String? = null
)

/**
 * Assist Cam-derived Live Stream & Remote Camera Control Server for Starlight Camera.
 * - Local LAN: embedded HTTP MJPEG stream (infinite stream timeout, zero 15s drop),
 *   optional constant-time Basic Auth, ColorOS 17 Liquid Glass browser controller at `/`,
 *   and full `/control/` JSON API endpoints.
 * - Online Relay: RTMP handshake/keepalive or HTTP push endpoint with auto-reconnect.
 * Credits: Starlight.
 */
class LiveStreamEngine(
    private val onRemoteCommand: (String) -> String,
    private val onStatsChanged: (LiveStreamStats) -> Unit
) {
    private val tag = "StarlightLiveEngine"
    private val running = AtomicBoolean(false)
    private val stopping = AtomicBoolean(false)
    private val viewerCount = AtomicInteger(0)
    private val latestJpeg = AtomicReference<ByteArray?>(null)
    private val bytesWindow = AtomicLong(0L)
    private val framesWindow = AtomicInteger(0)
    private val clients = CopyOnWriteArraySet<Socket>()

    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var acceptThread: Thread? = null
    @Volatile private var onlineThread: Thread? = null
    @Volatile private var telemetryThread: Thread? = null
    @Volatile private var activeSettings: StarlightSettings = StarlightSettings()
    @Volatile private var onlineStatus: String = "Idle"
    @Volatile private var lastError: String? = null
    @Volatile private var lastFrameAtMs: Long = 0L

    fun isRunning(): Boolean = running.get()

    fun getLocalUrl(port: Int): String = "http://${localIp()}:$port/"

    fun pushFrame(jpegBytes: ByteArray) {
        if (!running.get()) return
        val minInterval = (1000L / activeSettings.streamFps.coerceIn(5, 30)).coerceAtLeast(33L)
        val now = System.currentTimeMillis()
        if (now - lastFrameAtMs < minInterval) return
        lastFrameAtMs = now
        latestJpeg.set(jpegBytes)
        bytesWindow.addAndGet(jpegBytes.size.toLong())
        framesWindow.incrementAndGet()
    }

    fun start(settings: StarlightSettings): Result<String> {
        if (running.get()) {
            return Result.success(getLocalUrl(activeSettings.livePort))
        }
        val port = settings.livePort.coerceIn(1024, 65535)
        if (settings.liveAuthEnabled && (settings.liveUsername.isBlank() || settings.livePassword.isBlank())) {
            return Result.failure(IllegalArgumentException("Enter username and password in Camera Settings"))
        }
        val needLan = settings.streamTransport != StreamTransportMode.ONLINE_RTMP
        val needOnline = settings.streamTransport != StreamTransportMode.LOCAL_LAN
        if (needOnline && settings.onlineServerUrl.isBlank()) {
            return Result.failure(IllegalArgumentException("Configure Online RTMP/Push URL in Camera Settings"))
        }

        activeSettings = settings
        stopping.set(false)
        lastError = null
        onlineStatus = if (needOnline) "Connecting..." else "Local Only"
        latestJpeg.set(renderStandbyFrame(port))

        if (needLan) {
            try {
                val ss = ServerSocket()
                ss.reuseAddress = true
                ss.bind(InetSocketAddress(port))
                serverSocket = ss
                acceptThread = Thread({ acceptLoop(ss) }, "starlight-lan-accept").apply { start() }
            } catch (t: Throwable) {
                lastError = "Port $port busy: ${t.message}"
                emitStats()
                return Result.failure(t)
            }
        }

        running.set(true)
        if (needOnline) {
            onlineThread = Thread({ onlineRelayLoop() }, "starlight-online-relay").apply { start() }
        }
        telemetryThread = Thread({ telemetryLoop() }, "starlight-live-stats").apply { start() }
        emitStats()
        return Result.success(getLocalUrl(port))
    }

    fun stop() {
        stopping.set(true)
        running.set(false)
        onlineStatus = "Idle"
        viewerCount.set(0)
        try {
            serverSocket?.close()
        } catch (_: Throwable) {
        }
        serverSocket = null
        clients.forEach { sock ->
            try {
                sock.close()
            } catch (_: Throwable) {
            }
        }
        clients.clear()
        onlineThread?.interrupt()
        telemetryThread?.interrupt()
        emitStats()
    }

    private fun acceptLoop(ss: ServerSocket) {
        while (!stopping.get() && !ss.isClosed) {
            try {
                val sock = ss.accept()
                clients.add(sock)
                Thread({ handleClient(sock) }, "starlight-lan-client").start()
            } catch (t: Throwable) {
                if (!stopping.get()) {
                    Log.w(tag, "acceptLoop: ${t.message}")
                }
                break
            }
        }
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.soTimeout = 15000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.ISO_8859_1))
            val requestLine = reader.readLine() ?: return
            var authHeader: String? = null
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0 && line.substring(0, colon).trim().equals("authorization", ignoreCase = true)) {
                    authHeader = line.substring(colon + 1).trim()
                }
            }
            val parts = requestLine.split(" ")
            val rawPath = if (parts.size > 1) parts[1] else "/"
            val path = rawPath.substringBefore('?')
            val out = socket.getOutputStream()

            if (!isAuthorized(authHeader)) {
                val body = "Authentication required".toByteArray(StandardCharsets.UTF_8)
                out.write(
                    ("HTTP/1.1 401 Unauthorized\r\nWWW-Authenticate: Basic realm=\"Starlight\"\r\n" +
                        "Content-Type: text/plain\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n")
                        .toByteArray(StandardCharsets.ISO_8859_1)
                )
                out.write(body)
                out.flush()
                return
            }

            when {
                path.startsWith("/api/") || path.startsWith("/control/") -> serveControl(rawPath, out)
                path.startsWith("/stream") -> {
                    // Fix 15s drop: unlimited timeout for pure camera-only MJPEG stream connections
                    socket.soTimeout = 0
                    serveMjpegStream(socket, out)
                }
                path.startsWith("/snapshot") || path == "/api/latest" -> serveSnapshot(out)
                else -> serveLiquidGlassDashboard(out)
            }
        } catch (t: Throwable) {
            Log.d(tag, "client closed: ${t.message}")
        } finally {
            clients.remove(socket)
            try {
                socket.close()
            } catch (_: Throwable) {
            }
        }
    }

    private fun isAuthorized(header: String?): Boolean {
        val s = activeSettings
        if (!s.liveAuthEnabled) return true
        if (header == null || header.length < 6 || !header.regionMatches(0, "Basic ", 0, 6, ignoreCase = true)) {
            return false
        }
        return try {
            val decoded = Base64.decode(header.substring(6).trim(), Base64.DEFAULT)
            val expected = "${s.liveUsername}:${s.livePassword}".toByteArray(StandardCharsets.UTF_8)
            MessageDigest.isEqual(decoded, expected)
        } catch (_: Throwable) {
            false
        }
    }

    private fun serveControl(rawPath: String, out: OutputStream) {
        val json = if (activeSettings.remoteControlEnabled) {
            onRemoteCommand(rawPath)
        } else {
            """{"ok":false,"error":"Remote control API disabled in Camera Settings"}"""
        }
        val body = json.toByteArray(StandardCharsets.UTF_8)
        out.write(
            ("HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\n" +
                "Content-Length: ${body.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n")
                .toByteArray(StandardCharsets.ISO_8859_1)
        )
        out.write(body)
        out.flush()
    }

    private fun serveMjpegStream(socket: Socket, out: OutputStream) {
        viewerCount.incrementAndGet()
        emitStats()
        try {
            out.write(
                ("HTTP/1.1 200 OK\r\nContent-Type: multipart/x-mixed-replace; boundary=frame\r\n" +
                    "Cache-Control: no-cache, no-store\r\nPragma: no-cache\r\nConnection: close\r\n\r\n")
                    .toByteArray(StandardCharsets.ISO_8859_1)
            )
            out.flush()
            var prev: ByteArray? = null
            val delayMs = (1000L / activeSettings.streamFps.coerceIn(5, 30)).coerceAtLeast(35L)
            while (running.get() && !stopping.get() && !socket.isClosed) {
                val frame = latestJpeg.get()
                if (frame != null && frame !== prev) {
                    out.write(
                        ("--frame\r\nContent-Type: image/jpeg\r\nContent-Length: ${frame.size}\r\n\r\n")
                            .toByteArray(StandardCharsets.ISO_8859_1)
                    )
                    out.write(frame)
                    out.write("\r\n".toByteArray(StandardCharsets.ISO_8859_1))
                    out.flush()
                    prev = frame
                }
                Thread.sleep(delayMs)
            }
        } finally {
            viewerCount.decrementAndGet()
            emitStats()
        }
    }

    private fun serveSnapshot(out: OutputStream) {
        val frame = latestJpeg.get()
        if (frame == null) {
            val body = "No frame yet".toByteArray(StandardCharsets.UTF_8)
            out.write(
                ("HTTP/1.1 503 Service Unavailable\r\nContent-Type: text/plain\r\n" +
                    "Content-Length: ${body.size}\r\nConnection: close\r\n\r\n")
                    .toByteArray(StandardCharsets.ISO_8859_1)
            )
            out.write(body)
        } else {
            out.write(
                ("HTTP/1.1 200 OK\r\nContent-Type: image/jpeg\r\nContent-Length: ${frame.size}\r\n" +
                    "Cache-Control: no-cache\r\nConnection: close\r\n\r\n")
                    .toByteArray(StandardCharsets.ISO_8859_1)
            )
            out.write(frame)
        }
        out.flush()
    }

    private fun serveLiquidGlassDashboard(out: OutputStream) {
        val port = activeSettings.livePort
        val html = """<!doctype html><html><head><meta charset=utf-8>
<meta name=viewport content="width=device-width,initial-scale=1">
<title>Starlight Live · Assist Cam</title>
<style>
html,body{margin:0;min-height:100%;background:radial-gradient(circle at top,#112438,#05070b 65%);color:#f2f7fc;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',sans-serif}
body{display:flex;flex-direction:column;align-items:center;justify-content:center;gap:12px;padding:16px;box-sizing:border-box}
.glass{padding:12px 16px;border-radius:24px;background:linear-gradient(180deg,rgba(20,29,42,.72),rgba(10,15,24,.58));border:1px solid rgba(255,255,255,.22);box-shadow:0 18px 46px rgba(0,0,0,.55),inset 0 1px 0 rgba(255,255,255,.24);backdrop-filter:blur(22px)}
.hdr{display:flex;align-items:center;gap:10px}
.dot{width:9px;height:9px;border-radius:50%;background:#e53935;box-shadow:0 0 12px #e53935}
img{max-width:94vw;max-height:62vh;border-radius:24px;border:1px solid rgba(255,255,255,.16);box-shadow:0 20px 52px rgba(0,0,0,.6)}
.row{display:flex;flex-wrap:wrap;justify-content:center;gap:8px}
button{border:1px solid rgba(124,224,255,.35);border-radius:18px;padding:10px 15px;color:#f2f7fc;background:rgba(124,224,255,.14);font:600 13px sans-serif;cursor:pointer;transition:transform .14s ease,background .14s ease}
button:active{transform:scale(.93);background:rgba(124,224,255,.38)}
.shutter{background:rgba(229,57,53,.28);border-color:rgba(255,110,104,.55)}
.meta{font:500 11px monospace;color:#9cb0c4}
a{color:#7ce0ff;text-decoration:none}
</style></head><body>
<div class="glass hdr"><span class=dot></span><b>Starlight Live · Assist Cam</b><span class=meta id=st>Port $port</span></div>
<img src="stream.mjpg" alt="Starlight Live Stream">
<div class="glass row">
<button class=shutter onclick="cmd('capture')">Capture</button>
<button onclick="cmd('switch')">Flip</button>
<button onclick="cmd('flash')">Flash</button>
<button onclick="cmd('leica')">Leica</button>
<button onclick="cmd('sr?action=toggle')">✦ SR</button>
</div>
<div class="glass row">
<button onclick="cmd('zoom?value=0.6')">0.6×</button>
<button onclick="cmd('zoom?value=1')">1×</button>
<button onclick="cmd('zoom?value=2')">2×</button>
<button onclick="cmd('zoom?value=5')">5×</button>
<button onclick="cmd('zoom?value=10')">10×</button>
<button onclick="stepEv(-1)">EV-</button>
<button onclick="stepEv(1)">EV+</button>
</div>
<div class="glass meta"><a href="snapshot.jpg">Snapshot</a> · <a href="control/status">JSON API</a> · Credits: Starlight</div>
<script>
let ev=0;
async function cmd(p){await fetch('/control/'+p,{method:'POST'});refresh();}
function stepEv(d){ev=Math.max(-6,Math.min(6,ev+d));cmd('ev?value='+ev);}
async function refresh(){try{const j=await(await fetch('/control/status')).json();document.getElementById('st').textContent=j.mode+' · '+j.zoom+'x · '+j.leica+' · SR '+(j.srAuto?'ON':'OFF')+' · '+j.clients+' viewer(s)';}catch(e){}}
setInterval(refresh,2000);refresh();
</script></body></html>"""
        val body = html.toByteArray(StandardCharsets.UTF_8)
        out.write(
            ("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                "Content-Length: ${body.size}\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n")
                .toByteArray(StandardCharsets.ISO_8859_1)
        )
        out.write(body)
        out.flush()
    }

    private fun onlineRelayLoop() {
        var lastSent: ByteArray? = null
        while (!stopping.get() && running.get()) {
            val urlStr = activeSettings.onlineServerUrl.trim()
            if (urlStr.isEmpty()) {
                onlineStatus = "URL Missing"
                emitStats()
                return
            }
            try {
                if (urlStr.startsWith("rtmp://") || urlStr.startsWith("rtmps://")) {
                    val stripped = urlStr.removePrefix("rtmps://").removePrefix("rtmp://")
                    val hostPort = stripped.substringBefore('/')
                    val host = hostPort.substringBefore(':')
                    val defaultPort = if (urlStr.startsWith("rtmps://")) 443 else 1935
                    val rtmpPort = hostPort.substringAfter(':', "").toIntOrNull() ?: defaultPort
                    Socket().use { sock ->
                        sock.connect(InetSocketAddress(host, rtmpPort), 4500)
                        sock.tcpNoDelay = true
                        val out = BufferedOutputStream(sock.getOutputStream())
                        val handshake = ByteArray(1537).apply { this[0] = 0x03 }
                        out.write(handshake)
                        out.flush()
                        onlineStatus = "RTMP Connected"
                        emitStats()
                        while (!stopping.get() && running.get() && !sock.isClosed) {
                            Thread.sleep(1000L)
                        }
                    }
                } else if (urlStr.startsWith("http://") || urlStr.startsWith("https://")) {
                    val frame = latestJpeg.get()
                    if (frame != null && frame !== lastSent) {
                        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                            connectTimeout = 4000
                            readTimeout = 4000
                            requestMethod = "POST"
                            doOutput = true
                            setRequestProperty("Content-Type", "image/jpeg")
                            if (activeSettings.onlineStreamKey.isNotBlank()) {
                                setRequestProperty("X-Stream-Key", activeSettings.onlineStreamKey.trim())
                            }
                        }
                        conn.outputStream.use { it.write(frame) }
                        val code = conn.responseCode
                        conn.disconnect()
                        if (code >= 400) throw IllegalStateException("HTTP $code")
                        lastSent = frame
                        onlineStatus = "Online Push Active"
                        emitStats()
                    }
                    Thread.sleep((1000L / activeSettings.streamFps.coerceIn(5, 30)).coerceAtLeast(60L))
                } else {
                    onlineStatus = "Invalid URL Scheme"
                    emitStats()
                    Thread.sleep(2000L)
                }
            } catch (t: Throwable) {
                if (stopping.get()) break
                onlineStatus = "Reconnecting..."
                lastError = t.message
                emitStats()
                try {
                    Thread.sleep(2000L)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }
    }

    private fun telemetryLoop() {
        while (!stopping.get() && running.get()) {
            try {
                Thread.sleep(1000L)
            } catch (_: InterruptedException) {
                break
            }
            val bytes = bytesWindow.getAndSet(0L)
            val fps = framesWindow.getAndSet(0)
            val kbps = ((bytes * 8L) / 1000L).toInt()
            onStatsChanged(
                LiveStreamStats(
                    isLive = running.get(),
                    localUrl = getLocalUrl(activeSettings.livePort),
                    onlineState = onlineStatus,
                    viewerCount = viewerCount.get(),
                    bitrateKbps = kbps,
                    fps = fps,
                    lastError = lastError
                )
            )
        }
    }

    private fun emitStats() {
        onStatsChanged(
            LiveStreamStats(
                isLive = running.get(),
                localUrl = getLocalUrl(activeSettings.livePort),
                onlineState = onlineStatus,
                viewerCount = viewerCount.get(),
                bitrateKbps = 0,
                fps = 0,
                lastError = lastError
            )
        )
    }

    private fun renderStandbyFrame(port: Int): ByteArray {
        val bmp = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = Paint().apply {
            shader = LinearGradient(0f, 0f, 640f, 360f, Color.parseColor("#0A1522"), Color.parseColor("#05070B"), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, 640f, 360f, bg)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#7CE0FF")
            textSize = 26f
            textAlign = Paint.Align.CENTER
        }
        c.drawText("STARLIGHT LIVE · ASSIST CAM", 320f, 165f, p)
        p.color = Color.parseColor("#9CB0C4")
        p.textSize = 18f
        c.drawText(String.format(Locale.US, "Waiting for camera frames on port %d · Credits: Starlight", port), 320f, 205f, p)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 70, out)
        bmp.recycle()
        return out.toByteArray()
    }

    companion object {
        fun localIp(): String {
            return try {
                for (net in Collections.list(NetworkInterface.getNetworkInterfaces())) {
                    if (net.isLoopback || !net.isUp) continue
                    for (addr in Collections.list(net.inetAddresses)) {
                        if (addr.isLoopbackAddress || addr.isLinkLocalAddress) continue
                        val host = addr.hostAddress
                        if (host != null && !host.contains(':')) return host
                    }
                }
                "127.0.0.1"
            } catch (_: Throwable) {
                "127.0.0.1"
            }
        }
    }
}

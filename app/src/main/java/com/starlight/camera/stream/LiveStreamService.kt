package com.starlight.camera.stream

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

/**
 * Foreground service hosting the Camera-Only LAN Live Stream Studio & mDNS `_starlightcam._tcp`
 * discovery beacon so browsers, VLC/OBS, terminal clients, and remote apps stay connected seamlessly.
 * Credits: Starlight.
 */
class LiveStreamService : Service() {
    companion object {
        private const val CHANNEL_ID = "starlight_live_stream"
        private const val NOTIF_ID = 4207
        const val EXTRA_URL = "extra_url"
        const val EXTRA_PORT = "extra_port"
        const val EXTRA_MDNS = "extra_mdns"

        fun start(context: Context, url: String, port: Int, enableMdns: Boolean) {
            val intent = Intent(context, LiveStreamService::class.java).apply {
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_PORT, port)
                putExtra(EXTRA_MDNS, enableMdns)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Throwable) {
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, LiveStreamService::class.java))
            } catch (_: Throwable) {
            }
        }
    }

    private var nsdManager: NsdManager? = null
    private var nsdListener: NsdManager.RegistrationListener? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val url = intent?.getStringExtra(EXTRA_URL) ?: "http://127.0.0.1:8080/"
        val port = intent?.getIntExtra(EXTRA_PORT, 8080) ?: 8080
        val enableMdns = intent?.getBooleanExtra(EXTRA_MDNS, true) ?: true

        ensureChannel()
        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("Starlight Live Studio · Camera Only")
            .setContentText("Streaming clean lens feed at $url")
            .setOngoing(true)
            .build()
        try {
            startForeground(NOTIF_ID, notif)
        } catch (_: Throwable) {
        }

        if (enableMdns) registerMdns(port)
        return START_NOT_STICKY
    }

    private fun registerMdns(port: Int) {
        unregisterMdns()
        try {
            val mgr = getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            val info = NsdServiceInfo().apply {
                serviceName = "StarlightCamera"
                serviceType = "_starlightcam._tcp."
                setPort(port)
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) = Unit
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            }
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
            nsdManager = mgr
            nsdListener = listener
        } catch (_: Throwable) {
        }
    }

    private fun unregisterMdns() {
        try {
            nsdListener?.let { nsdManager?.unregisterService(it) }
        } catch (_: Throwable) {
        }
        nsdListener = null
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Starlight Live Stream Studio",
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(ch)
        }
    }

    override fun onDestroy() {
        unregisterMdns()
        super.onDestroy()
    }
}

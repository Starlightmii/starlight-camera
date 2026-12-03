package com.starlight.camera.platform

import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.FileProvider
import com.starlight.camera.MainActivity
import com.starlight.camera.data.AppIconOption
import java.io.File

/**
 * Deterministic ColorOS 17 Gallery2 Bridge & Dynamic Launcher Icon Switcher.
 * Verified against sweet ColorOS 17 recon (`03_coloros_integration`):
 * - Uses `com.oppo.gallery3d.action.review` targeting `com.oneplus.gallery/com.oppo.gallery3d.app.Gallery2`.
 * - Falls back cleanly to `com.android.camera.action.REVIEW` when Gallery2 is absent.
 * - Detects lockscreen (`isKeyguardLocked`) and routes to Starlight's secure in-app Studio viewer instead.
 * Credits: Starlight.
 */
object ColorOsGalleryBridge {

    fun isDeviceLocked(context: Context): Boolean {
        return try {
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            km?.isKeyguardLocked == true
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Attempts to open media in ColorOS 17 Gallery2. Returns true if handed off externally,
     * or false when caller should open Starlight's built-in Studio / Secure Review Viewer.
     */
    fun tryOpenInColorOsGallery(context: Context, file: File, isVideo: Boolean): Boolean {
        if (isDeviceLocked(context) || !file.exists()) return false
        val uri: Uri = try {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } catch (_: Throwable) {
            return false
        }
        val mime = if (isVideo) "video/mp4" else "image/jpeg"

        val directGallery2 = Intent("com.oppo.gallery3d.action.review").apply {
            setComponent(ComponentName("com.oneplus.gallery", "com.oppo.gallery3d.app.Gallery2"))
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStart(context, directGallery2)) return true

        val oplusReview = Intent("oplus.gallery.action.review").apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStart(context, oplusReview)) return true

        val cameraReview = Intent("com.android.camera.action.REVIEW").apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return tryStart(context, cameraReview)
    }

    private fun tryStart(context: Context, intent: Intent): Boolean {
        return try {
            val pm = context.packageManager
            if (intent.resolveActivity(pm) != null) {
                context.startActivity(intent)
                true
            } else false
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Switches between the 5 custom Starlight launcher icons via PackageManager component aliases.
     */
    fun applyAppIcon(context: Context, selected: AppIconOption): Boolean {
        return try {
            val pm = context.packageManager
            val pkg = context.packageName
            // Always keep MainActivity enabled if default Leica Lens is chosen; otherwise toggle alias
            val mainComp = ComponentName(pkg, MainActivity::class.java.name)
            pm.setComponentEnabledSetting(
                mainComp,
                if (selected.aliasSuffix == null) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
            AppIconOption.entries.forEach { opt ->
                val suffix = opt.aliasSuffix ?: return@forEach
                val aliasComp = ComponentName(pkg, "$pkg$suffix")
                pm.setComponentEnabledSetting(
                    aliasComp,
                    if (opt == selected) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
            true
        } catch (_: Throwable) {
            false
        }
    }
}

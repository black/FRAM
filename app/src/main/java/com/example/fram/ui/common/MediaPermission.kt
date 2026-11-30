package com.example.fram.ui.common

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

/** Media library access level. */
enum class MediaAccess {
    /** No access at all. */
    NONE,

    /**
     * Only part of the library is visible: Android 14+ "Select photos and videos"
     * (can be zero items), or photos allowed but videos not. Re-requesting the
     * permission lets the user pick more or allow all.
     */
    PARTIAL,

    /** All photos and videos. */
    FULL,
}

/** Which runtime permissions are needed to read photos and videos on this Android version. */
object MediaPermission {

    /** Bump when [required] changes, so users are asked once for the new access. */
    const val VERSION = 2

    val required: Array<String>
        get() = when {
            Build.VERSION.SDK_INT >= 34 -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED, // enables "Select photos and videos"
            )
            Build.VERSION.SDK_INT >= 33 -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
            )
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    fun access(context: Context): MediaAccess {
        fun granted(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
        if (Build.VERSION.SDK_INT < 33) {
            return if (granted(Manifest.permission.READ_EXTERNAL_STORAGE)) MediaAccess.FULL else MediaAccess.NONE
        }
        val images = granted(Manifest.permission.READ_MEDIA_IMAGES)
        val videos = granted(Manifest.permission.READ_MEDIA_VIDEO)
        val selected = Build.VERSION.SDK_INT >= 34 &&
            granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        return when {
            images && videos -> MediaAccess.FULL
            images || videos || selected -> MediaAccess.PARTIAL
            else -> MediaAccess.NONE
        }
    }

    /**
     * Opens Android's "All files access" page for FRAM (Android 11+), needed to
     * read hidden (.nomedia / dot) folders. Falls back to the global list, then
     * to FRAM's app settings, because some OEM settings apps (e.g. MIUI) don't
     * handle every intent.
     */
    fun openAllFilesAccess(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val pkg = Uri.fromParts("package", context.packageName, null)
        val attempts = listOf(
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkg),
            Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg),
        )
        for (intent in attempts) {
            val started = runCatching {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
            if (started) return
        }
    }

    /** App settings page: fallback when the system won't show the permission dialog again. */
    fun openAppSettings(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

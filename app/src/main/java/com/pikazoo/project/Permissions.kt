package com.pikazoo.project

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import rikka.shizuku.Shizuku

/**
 * The four things the app must have before the main screen may open.
 * Every check is a live read, nothing is cached, so the gate always shows the real state.
 */
object PermissionGate {
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

    /** Storage permissions asked on Android 10 and older. Android 11+ uses "All files access" instead. */
    val LEGACY_STORAGE = arrayOf(
        Manifest.permission.READ_EXTERNAL_STORAGE,
        Manifest.permission.WRITE_EXTERNAL_STORAGE
    )

    fun shizukuRunning(): Boolean =
        try {
            Shizuku.pingBinder()
        } catch (e: Throwable) {
            false
        }

    fun shizukuAllowed(): Boolean =
        try {
            shizukuRunning() && !Shizuku.isPreV11() &&
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (e: Throwable) {
            false
        }

    fun storageGranted(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            LEGACY_STORAGE.all {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }
        }

    fun notificationsGranted(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun allGranted(context: Context): Boolean =
        shizukuAllowed() && storageGranted(context) && notificationsGranted(context)
}

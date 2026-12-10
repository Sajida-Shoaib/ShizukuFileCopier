package com.example.shizukucopier

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/** Foreground service: keeps the copy alive when you leave the app and shows a progress notification. */
class CopyService : Service() {

    companion object {
        const val ACTION_START = "com.example.shizukucopier.START"
        const val ACTION_CANCEL = "com.example.shizukucopier.CANCEL"
        const val EXTRA_SOURCES = "sources"
        const val EXTRA_DEST = "dest"
        const val EXTRA_MODE = "mode"
        private const val CHANNEL_ID = "copy_progress"
        private const val NOTIF_ID = 1
        private const val DONE_NOTIF_ID = 2

        fun start(ctx: Context, sources: List<String>, dest: String, mode: Int) {
            if (!Guard.check(ctx)) return
            Guard.toast(ctx)
            CopyState.begin(dest)
            val i = Intent(ctx, CopyService::class.java)
                .setAction(ACTION_START)
                .putStringArrayListExtra(EXTRA_SOURCES, ArrayList(sources))
                .putExtra(EXTRA_DEST, dest)
                .putExtra(EXTRA_MODE, mode)
            ContextCompat.startForegroundService(ctx, i)
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var started = false
    private var lastNotif = 0L

    private val callback = object : IProgressCallback.Stub() {
        override fun onProgress(
            scanning: Boolean,
            total: Int,
            done: Int,
            current: String,
            bytesCopied: Long,
            bytesTotal: Long
        ) {
            CopyState.scanning = scanning
            CopyState.total = total
            CopyState.done = done
            CopyState.current = current
            CopyState.bytes = bytesCopied
            CopyState.bytesTotal = bytesTotal
            CopyState.notifyChanged()
            val now = System.currentTimeMillis()
            if (CopyState.running && now - lastNotif > 600) {
                lastNotif = now
                val text = if (scanning) getString(R.string.notif_scanning, total)
                else getString(R.string.files_progress, done, total)
                getSystemService(NotificationManager::class.java)
                    .notify(NOTIF_ID, buildNotification(text, total, done, scanning || total == 0))
            }
        }

        override fun onFinished(copied: Int, skipped: Int, failed: Int, cancelled: Boolean) {
            Thread {
                val lines = ArrayList<String>()
                try {
                    val s = ServiceBridge.service
                    if (s != null) {
                        var off = 0
                        while (true) {
                            val page = s.getFailures(off, 500)
                            if (page.isEmpty()) break
                            lines.addAll(page)
                            off += page.size
                        }
                    }
                } catch (e: Exception) {
                    lines.add("Could not read the full failure list: " + e.message)
                }
                complete(copied, skipped, failed, cancelled, lines)
            }.start()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (intent == null || action == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        when (action) {
            ACTION_CANCEL -> {
                Thread {
                    try {
                        ServiceBridge.service?.cancel()
                    } catch (e: Exception) {
                    }
                }.start()
                if (!started) stopSelf()
            }

            ACTION_START -> {
                if (started) return START_NOT_STICKY
                started = true
                createChannel()
                val n = buildNotification(getString(R.string.notif_preparing), 0, 0, true)
                if (Build.VERSION.SDK_INT >= 29) {
                    ServiceCompat.startForeground(
                        this, NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                    )
                } else {
                    startForeground(NOTIF_ID, n)
                }
                val sources = intent.getStringArrayListExtra(EXTRA_SOURCES) ?: arrayListOf()
                val dest = intent.getStringExtra(EXTRA_DEST) ?: Prefs.DEFAULT_DEST
                val mode = intent.getIntExtra(EXTRA_MODE, MODE_KEEP_BOTH)
                ServiceBridge.whenReady(
                    ok = { svc -> Thread { startOnService(svc, sources, dest, mode) }.start() },
                    fail = { complete(0, 0, 1, false, listOf(getString(R.string.err_engine))) }
                )
            }

            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startOnService(svc: IFileService, sources: List<String>, dest: String, mode: Int) {
        try {
            val ok = svc.startCopy(sources, dest, mode, callback)
            if (!ok) complete(0, 0, 1, false, listOf(getString(R.string.err_already_running)))
        } catch (e: Exception) {
            complete(0, 0, 1, false, listOf(getString(R.string.err_engine) + " (" + e.message + ")"))
        }
    }

    private fun complete(copied: Int, skipped: Int, failed: Int, cancelled: Boolean, lines: List<String>) {
        LogStore.saveFailures(this, lines)
        Prefs.saveResult(this, copied, skipped, failed, cancelled, CopyState.dest)
        CopyState.running = false
        CopyState.scanning = false
        CopyState.notifyChanged()
        main.post {
            stopForeground(STOP_FOREGROUND_REMOVE)
            showDoneNotification(copied, skipped, failed, cancelled)
            Guard.toast(this)
            stopSelf()
        }
    }

    private fun createChannel() {
        val ch = NotificationChannel(
            CHANNEL_ID, getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    private fun openIntent(target: Class<*>): PendingIntent {
        val i = Intent(this, target)
        i.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        return PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun buildNotification(text: String, total: Int, done: Int, indeterminate: Boolean): Notification {
        val cancelIntent = Intent(this, CopyService::class.java).setAction(ACTION_CANCEL)
        val cancelPi = PendingIntent.getService(
            this, 1, cancelIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(text)
            .setSubText(Guard.credit())
            .setProgress(total, done, indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent(ProgressActivity::class.java))
            .addAction(0, getString(R.string.btn_cancel), cancelPi)
            .build()
    }

    private fun showDoneNotification(copied: Int, skipped: Int, failed: Int, cancelled: Boolean) {
        val title = getString(if (cancelled) R.string.result_cancelled else R.string.result_finished)
        val n = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(getString(R.string.notif_done_text, copied, skipped, failed))
            .setSubText(Guard.credit())
            .setAutoCancel(true)
            .setContentIntent(openIntent(ResultActivity::class.java))
            .build()
        getSystemService(NotificationManager::class.java).notify(DONE_NOTIF_ID, n)
    }
}

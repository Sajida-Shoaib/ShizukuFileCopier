package com.pikazoo.project

import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.Toast
import java.io.File
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.pikazoo.project.databinding.ActivityMainBinding
import rikka.shizuku.Shizuku

/**
 * PIKAZOO PROJECT 4.7
 * 1) Dropdown: GLOBAL / KOREA / FLASH
 * 2) Add 4.7 Resources: assets/resources.zip -> <game>/.../Saved   (with 1%..100% progress bar)
 * 3) Apply Smoother:    assets/sav.zip       -> <game>/.../Saved/SaveGames
 * File access is done by FileService inside the Shizuku process.
 */
class MainActivity : AppCompatActivity() {

    private companion object {
        const val TAG = "PikazooProject"
        const val REQ_SHIZUKU = 4701

        /** Bump when FileService changes: Shizuku restarts a user service whose version differs. */
        const val SERVICE_VERSION = 50

        const val PERMISSION_WAIT_MS = 60_000L
        const val BIND_WAIT_MS = 20_000L
        const val START_WAIT_MS = 20_000L
        const val STALL_WAIT_MS = 45_000L
    }

    private class Job(
        val asset: String,
        val destDir: String,
        val requiredDir: String,
        val label: String,
        val withBar: Boolean
    )

    private lateinit var ui: ActivityMainBinding
    private val main = Handler(Looper.getMainLooper())
    private val versions = GameVersion.values()
    private var selected: GameVersion = GameVersion.valueOf(BuildConfig.DEFAULT_VERSION)

    private var service: IFileService? = null
    private var bound = false
    private var busy = false
    private var redirected = false
    private var currentJob: Job? = null
    private var pending: ((IFileService) -> Unit)? = null

    private val userServiceArgs = Shizuku.UserServiceArgs(
        ComponentName(BuildConfig.APPLICATION_ID, FileService::class.java.name)
    )
        .daemon(false)
        .processNameSuffix("filesvc")
        .debuggable(false)
        .version(SERVICE_VERSION)

    private var watchdogMessage: () -> String = { "" }
    private var bindStartedAt = 0L

    /** Fires when a step of the job (permission, bind, start, progress) goes silent for too long. */
    private val watchdog = Runnable {
        if (busy) {
            val message = watchdogMessage()
            Log.w(TAG, "watchdog fired: $message")
            teardownService()
            abort(message)
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder != null && binder.pingBinder()) {
                service = IFileService.Stub.asInterface(binder)
                main.post { proceed() }
            } else {
                Log.w(TAG, "Shizuku gave a null or dead binder")
                main.post {
                    if (busy) {
                        teardownService()
                        abort(getString(R.string.err_service, "empty binder"))
                    }
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            bound = false
            main.post { if (busy) abort(getString(R.string.err_lost)) }
        }
    }

    private val callback = object : IProgressCallback.Stub() {
        override fun onProgress(percent: Int, files: Int, current: String?) {
            main.post { showProgress(percent, files, current.orEmpty()) }
        }

        override fun onFinished(ok: Boolean, files: Int, failed: Int, message: String?) {
            main.post { showFinished(ok, files, failed, message.orEmpty()) }
        }
    }

    private val onBinderReceived = Shizuku.OnBinderReceivedListener { main.post { renderShizuku() } }

    private val onBinderDead = Shizuku.OnBinderDeadListener {
        main.post {
            service = null
            bound = false
            renderShizuku()
            if (busy) abort(getString(R.string.err_lost))
        }
    }

    private val onPermission = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == REQ_SHIZUKU) {
            main.post {
                if (grantResult == PackageManager.PERMISSION_GRANTED) proceed()
                else abort(getString(R.string.err_shizuku_denied))
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (redirectToGate()) return
        ui = ActivityMainBinding.inflate(layoutInflater)
        setContentView(ui.root)

        ui.actVersion.setSimpleItems(versions.map { it.name }.toTypedArray())
        ui.actVersion.setText(selected.name, false)
        ui.actVersion.setOnItemClickListener { _, _, position, _ ->
            selected = versions[position]
            renderPaths()
        }

        ui.btnResources.setOnClickListener {
            val v = selected
            begin(
                Job(GameConfig.RESOURCES_ASSET, GamePaths.savedDir(v), GamePaths.packageDir(v), v.name, true)
            )
        }
        ui.btnSmoother.setOnClickListener {
            val v = selected
            begin(
                Job(GameConfig.SMOOTHER_ASSET, GamePaths.saveGamesDir(v), GamePaths.packageDir(v), v.name, false)
            )
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (busy) {
                    Toast.makeText(this@MainActivity, R.string.wait_finish, Toast.LENGTH_SHORT).show()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        Shizuku.addBinderReceivedListenerSticky(onBinderReceived)
        Shizuku.addBinderDeadListener(onBinderDead)
        Shizuku.addRequestPermissionResultListener(onPermission)

        ui.tvStatus.setText(R.string.status_idle)
        renderPaths()
        renderShizuku()
    }

    override fun onResume() {
        super.onResume()
        if (redirected) return
        if (!busy && redirectToGate()) return
        renderShizuku()
    }

    /** The main screen never stays open without Shizuku, storage and notification access. */
    private fun redirectToGate(): Boolean {
        if (PermissionGate.allGranted(this)) return false
        redirected = true
        startActivity(Intent(this, PermissionGateActivity::class.java))
        finish()
        return true
    }

    override fun onDestroy() {
        if (redirected) {
            super.onDestroy()
            return
        }
        main.removeCallbacks(watchdog)
        Shizuku.removeBinderReceivedListener(onBinderReceived)
        Shizuku.removeBinderDeadListener(onBinderDead)
        Shizuku.removeRequestPermissionResultListener(onPermission)
        // While a job runs the Shizuku service stays bound so the job is not cut in half.
        if (bound && !busy) {
            try {
                Shizuku.unbindUserService(userServiceArgs, connection, true)
            } catch (e: Throwable) {
            }
        }
        super.onDestroy()
    }

    // ---- job flow -------------------------------------------------------------------------

    private fun hasAsset(name: String): Boolean =
        try {
            assets.list("")?.contains(name) == true
        } catch (e: Exception) {
            false
        }

    private fun begin(job: Job) {
        if (busy) {
            Toast.makeText(this, R.string.err_busy, Toast.LENGTH_SHORT).show()
            return
        }
        if (!hasAsset(job.asset)) {
            ui.tvStatus.text = getString(R.string.err_asset_missing, job.asset)
            return
        }
        busy = true
        currentJob = job
        setBusy(true)
        if (job.withBar) {
            ui.barGroup.visibility = View.VISIBLE
            renderPercent(1)
        }
        ui.tvStatus.text = getString(R.string.status_working, job.asset, job.label)
        pending = { svc -> launch(svc, job) }
        proceed()
    }

    /** Moves the waiting job one step forward: Shizuku running -> permission -> bound service -> start. */
    private fun proceed() {
        val action = pending ?: return
        try {
            if (!Shizuku.pingBinder()) {
                abort(getString(R.string.err_shizuku_not_running))
                return
            }
            if (Shizuku.isPreV11()) {
                abort(getString(R.string.err_shizuku_old))
                return
            }
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                if (Shizuku.shouldShowRequestPermissionRationale()) {
                    abort(getString(R.string.err_shizuku_denied))
                } else {
                    ui.tvStatus.setText(R.string.status_wait_permission)
                    arm(PERMISSION_WAIT_MS) { getString(R.string.err_perm_timeout) + diagnostics() }
                    Shizuku.requestPermission(REQ_SHIZUKU)
                }
                return
            }
            val svc = service
            if (svc == null) {
                if (!bound) {
                    ui.tvStatus.setText(R.string.status_connecting)
                    bindStartedAt = System.currentTimeMillis()
                    ServiceTrace.clear()
                    arm(BIND_WAIT_MS) { getString(R.string.err_bind_timeout) + diagnostics() }
                    Log.i(TAG, "binding Shizuku user service")
                    Shizuku.bindUserService(userServiceArgs, connection)
                    bound = true
                }
                return
            }
            pending = null
            ui.tvStatus.setText(R.string.status_starting)
            arm(START_WAIT_MS) { getString(R.string.err_no_reply) + diagnostics() }
            action(svc)
        } catch (t: Throwable) {
            Log.w(TAG, "proceed failed", t)
            teardownService()
            abort(getString(R.string.err_service, t.message ?: t.javaClass.simpleName))
        }
    }

    private fun launch(svc: IFileService, job: Job) {
        val accepted = svc.extractAsset(
            applicationInfo.sourceDir, job.asset, job.destDir, job.requiredDir, callback
        )
        if (!accepted) {
            Log.w(TAG, "service refused the job (still busy)")
            teardownService()
            abort(getString(R.string.err_busy_service))
        }
    }

    /** Plain-text facts about this phone, Shizuku and the service log, appended to every timeout message. */
    private fun diagnostics(): String {
        val sb = StringBuilder("\n\n--- Diagnostics ---\n")
        sb.append("Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}\n")
        sb.append("App ${BuildConfig.VERSION_NAME}, service v$SERVICE_VERSION\n")
        try {
            val uid = Shizuku.getUid()
            val kind = when (uid) {
                0 -> "root"
                2000 -> "adb"
                else -> "other"
            }
            sb.append("Shizuku API ${Shizuku.getVersion()}, server uid $uid ($kind)\n")
        } catch (e: Throwable) {
            sb.append("Shizuku info failed: ${e.javaClass.simpleName} ${e.message ?: ""}\n")
        }
        val apk = File(applicationInfo.sourceDir)
        sb.append("APK ${apk.length()} bytes, readable by app: ${apk.canRead()}\n")
        sb.append("APK path ${apk.path}\n")
        val lines = ServiceTrace.readSince(bindStartedAt)
        if (lines.isEmpty()) {
            sb.append("Service log: EMPTY. The Shizuku service class never ran (process did not start or could not load the class).")
        } else {
            sb.append("Service log:\n").append(lines.joinToString("\n"))
        }
        return sb.toString()
    }

    /** Stops the Shizuku service process so the next try starts a fresh one. */
    private fun teardownService() {
        service = null
        if (bound) {
            try {
                Shizuku.unbindUserService(userServiceArgs, connection, true)
            } catch (e: Throwable) {
                Log.w(TAG, "unbind failed", e)
            }
            bound = false
        }
    }

    private fun arm(delayMs: Long, message: () -> String) {
        main.removeCallbacks(watchdog)
        watchdogMessage = message
        main.postDelayed(watchdog, delayMs)
    }

    private fun abort(message: String) {
        main.removeCallbacks(watchdog)
        pending = null
        busy = false
        currentJob = null
        setBusy(false)
        ui.barGroup.visibility = View.GONE
        ui.tvStatus.text = message
    }

    // ---- results from the Shizuku process ------------------------------------------------

    private fun showProgress(percent: Int, files: Int, current: String) {
        if (!busy) return
        arm(STALL_WAIT_MS) { getString(R.string.err_stall) + diagnostics() }
        if (currentJob?.withBar == true) renderPercent(percent.coerceIn(1, 100))
        ui.tvStatus.text = getString(R.string.status_progress, files, current)
    }

    private fun showFinished(ok: Boolean, files: Int, failed: Int, message: String) {
        if (!busy) return
        main.removeCallbacks(watchdog)
        val job = currentJob
        busy = false
        currentJob = null
        setBusy(false)
        if (ok && job?.withBar == true) renderPercent(100)
        ui.tvStatus.text =
            if (ok) getString(R.string.status_done, files, job?.destDir.orEmpty())
            else getString(R.string.status_failed, files, failed, message)
    }

    // ---- UI helpers ------------------------------------------------------------------------

    private fun setBusy(b: Boolean) {
        ui.btnResources.isEnabled = !b
        ui.btnSmoother.isEnabled = !b
        ui.tilVersion.isEnabled = !b
    }

    private fun renderPercent(p: Int) {
        ui.tvPercent.text = "$p%"
        ui.bar.setIndeterminateMode(false)
        ui.bar.setFraction(p / 100f)
    }

    private fun renderPaths() {
        ui.tvPaths.text = getString(
            R.string.paths_text, GamePaths.savedDir(selected), GamePaths.saveGamesDir(selected)
        )
    }

    private fun renderShizuku() {
        val on = try {
            Shizuku.pingBinder()
        } catch (e: Throwable) {
            false
        }
        ui.tvShizuku.setText(if (on) R.string.shizuku_on else R.string.shizuku_off)
        ui.tvShizuku.setTextColor(getColor(if (on) R.color.ok_green else R.color.bad_red))
    }
}

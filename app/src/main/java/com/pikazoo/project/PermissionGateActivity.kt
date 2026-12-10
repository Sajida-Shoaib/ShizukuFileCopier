package com.pikazoo.project

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.pikazoo.project.databinding.ActivityGateBinding
import rikka.shizuku.Shizuku

/**
 * Launcher screen. The main screen only opens when all four checks pass:
 * Shizuku running, Shizuku allowed for this app, storage access, notifications.
 * One button always works on the first missing item; the screen re-checks by itself
 * when the person comes back from Shizuku or from a settings page.
 */
class PermissionGateActivity : AppCompatActivity() {

    private companion object {
        const val REQ_SHIZUKU = 4702
    }

    private enum class Step { SHIZUKU_RUNNING, SHIZUKU_ALLOWED, STORAGE, NOTIFICATIONS, DONE }

    private lateinit var ui: ActivityGateBinding
    private val main = Handler(Looper.getMainLooper())
    private var leaving = false
    private var storageDenied = false
    private var notificationDenied = false

    private val notificationLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) notificationDenied = true
            render()
        }

    private val storageLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (!PermissionGate.storageGranted(this)) storageDenied = true
            render()
        }

    private val onBinderReceived = Shizuku.OnBinderReceivedListener { main.post { render() } }
    private val onBinderDead = Shizuku.OnBinderDeadListener { main.post { render() } }
    private val onPermission = Shizuku.OnRequestPermissionResultListener { requestCode, _ ->
        if (requestCode == REQ_SHIZUKU) main.post { render() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = ActivityGateBinding.inflate(layoutInflater)
        setContentView(ui.root)

        ui.btnAction.setOnClickListener { onAction() }

        Shizuku.addBinderReceivedListenerSticky(onBinderReceived)
        Shizuku.addBinderDeadListener(onBinderDead)
        Shizuku.addRequestPermissionResultListener(onPermission)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(onBinderReceived)
        Shizuku.removeBinderDeadListener(onBinderDead)
        Shizuku.removeRequestPermissionResultListener(onPermission)
        super.onDestroy()
    }

    // ---- state ----------------------------------------------------------------------------

    private fun currentStep(): Step = when {
        !PermissionGate.shizukuRunning() -> Step.SHIZUKU_RUNNING
        !PermissionGate.shizukuAllowed() -> Step.SHIZUKU_ALLOWED
        !PermissionGate.storageGranted(this) -> Step.STORAGE
        !PermissionGate.notificationsGranted(this) -> Step.NOTIFICATIONS
        else -> Step.DONE
    }

    private fun shizukuInstalled(): Boolean =
        packageManager.getLaunchIntentForPackage(PermissionGate.SHIZUKU_PACKAGE) != null

    private fun shizukuWasDenied(): Boolean =
        try {
            Shizuku.shouldShowRequestPermissionRationale()
        } catch (e: Throwable) {
            false
        }

    private fun render() {
        if (leaving) return

        setRow(ui.rowShizukuRunning, R.string.gate_item_shizuku_running, PermissionGate.shizukuRunning())
        setRow(ui.rowShizukuAllowed, R.string.gate_item_shizuku_allowed, PermissionGate.shizukuAllowed())
        setRow(ui.rowStorage, R.string.gate_item_storage, PermissionGate.storageGranted(this))
        setRow(ui.rowNotifications, R.string.gate_item_notifications, PermissionGate.notificationsGranted(this))

        when (currentStep()) {
            Step.SHIZUKU_RUNNING -> {
                if (shizukuInstalled()) {
                    ui.tvHelp.setText(R.string.gate_help_shizuku_off)
                    ui.btnAction.setText(R.string.gate_btn_open_shizuku)
                } else {
                    ui.tvHelp.setText(R.string.gate_help_shizuku_missing)
                    ui.btnAction.setText(R.string.gate_btn_open_shizuku)
                }
            }
            Step.SHIZUKU_ALLOWED -> {
                ui.tvHelp.setText(R.string.gate_help_shizuku_allow)
                ui.btnAction.setText(
                    if (shizukuWasDenied()) R.string.gate_btn_shizuku_apps else R.string.gate_btn_shizuku_allow
                )
            }
            Step.STORAGE -> {
                ui.tvHelp.setText(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) R.string.gate_help_storage_r
                    else R.string.gate_help_storage_legacy
                )
                ui.btnAction.setText(R.string.gate_btn_storage)
            }
            Step.NOTIFICATIONS -> {
                ui.tvHelp.setText(R.string.gate_help_notifications)
                ui.btnAction.setText(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationDenied)
                        R.string.gate_btn_notifications
                    else R.string.gate_btn_notifications_settings
                )
            }
            Step.DONE -> {
                leaving = true
                ui.tvHelp.setText(R.string.gate_all_ok)
                ui.btnAction.isEnabled = false
                startActivity(Intent(this, MainActivity::class.java))
                finish()
            }
        }
    }

    private fun setRow(view: TextView, label: Int, ok: Boolean) {
        view.text = (if (ok) "\u2713  " else "\u2717  ") + getString(label)
        view.setTextColor(getColor(if (ok) R.color.ok_green else R.color.bad_red))
    }

    // ---- actions --------------------------------------------------------------------------

    private fun onAction() {
        when (currentStep()) {
            Step.SHIZUKU_RUNNING -> openShizuku()
            Step.SHIZUKU_ALLOWED -> {
                if (shizukuWasDenied()) {
                    openShizuku()
                } else {
                    try {
                        Shizuku.requestPermission(REQ_SHIZUKU)
                    } catch (e: Throwable) {
                        Toast.makeText(this, getString(R.string.err_service, e.message ?: e.javaClass.simpleName), Toast.LENGTH_LONG).show()
                    }
                }
            }
            Step.STORAGE -> askStorage()
            Step.NOTIFICATIONS -> askNotifications()
            Step.DONE -> Unit
        }
    }

    private fun openShizuku() {
        val intent = packageManager.getLaunchIntentForPackage(PermissionGate.SHIZUKU_PACKAGE)
        if (intent == null) {
            Toast.makeText(this, R.string.gate_help_shizuku_missing, Toast.LENGTH_LONG).show()
        } else {
            startActivity(intent)
        }
    }

    private fun askStorage() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val own = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))
            if (!safeStart(own)) safeStart(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        } else if (storageDenied) {
            safeStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        } else {
            storageLauncher.launch(PermissionGate.LEGACY_STORAGE)
        }
    }

    private fun askNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationDenied) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            if (!safeStart(intent)) {
                safeStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
        }
    }

    private fun safeStart(intent: Intent): Boolean =
        try {
            startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
}

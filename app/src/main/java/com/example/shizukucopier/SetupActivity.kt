package com.example.shizukucopier

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.shizukucopier.databinding.ActivitySetupBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import rikka.shizuku.Shizuku

class SetupActivity : AppCompatActivity() {

    private lateinit var ui: ActivitySetupBinding
    private val reqCode = 1001
    private var navigated = false

    private val onBinderReceived = Shizuku.OnBinderReceivedListener { runOnUiThread { refresh() } }
    private val onBinderDead = Shizuku.OnBinderDeadListener { runOnUiThread { refresh() } }
    private val onPermResult =
        Shizuku.OnRequestPermissionResultListener { _, _ -> runOnUiThread { refresh() } }

    private val legacyStorageLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = ActivitySetupBinding.inflate(layoutInflater)
        setContentView(ui.root)
        setSupportActionBar(ui.toolbar)

        Shizuku.addBinderReceivedListenerSticky(onBinderReceived)
        Shizuku.addBinderDeadListener(onBinderDead)
        Shizuku.addRequestPermissionResultListener(onPermResult)

        ui.btnGrantShizuku.setOnClickListener { grantShizuku() }
        ui.btnGrantStorage.setOnClickListener { StorageAccess.request(this, legacyStorageLauncher) }
        ui.btnOpenShizuku.setOnClickListener { openShizuku() }
        ui.btnContinue.setOnClickListener { goMain() }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onDestroy() {
        super.onDestroy()
        Shizuku.removeBinderReceivedListener(onBinderReceived)
        Shizuku.removeBinderDeadListener(onBinderDead)
        Shizuku.removeRequestPermissionResultListener(onPermResult)
    }

    private fun grantShizuku() {
        if (!ServiceBridge.isRunning()) {
            Toast.makeText(this, R.string.toast_start_shizuku, Toast.LENGTH_LONG).show()
            return
        }
        try {
            if (Shizuku.isPreV11()) {
                Toast.makeText(this, R.string.toast_shizuku_old, Toast.LENGTH_LONG).show()
            } else if (ServiceBridge.hasPermission()) {
                Toast.makeText(this, R.string.toast_already_granted, Toast.LENGTH_SHORT).show()
            } else if (Shizuku.shouldShowRequestPermissionRationale()) {
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.shizuku_denied_title)
                    .setMessage(R.string.shizuku_denied_msg)
                    .setPositiveButton(R.string.btn_open_shizuku) { _, _ -> openShizuku() }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            } else {
                Shizuku.requestPermission(reqCode)
            }
        } catch (e: Throwable) {
            Toast.makeText(this, getString(R.string.toast_shizuku_error, e.message), Toast.LENGTH_LONG).show()
        }
    }

    private fun openShizuku() {
        val i = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
        if (i != null) {
            startActivity(i)
        } else {
            Toast.makeText(this, R.string.shizuku_not_installed, Toast.LENGTH_LONG).show()
            try {
                startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/RikkaApps/Shizuku/releases"))
                )
            } catch (e: Exception) {
            }
        }
    }

    private fun setStatus(tv: TextView, ok: Boolean, okRes: Int, badRes: Int) {
        tv.text = (if (ok) "✔  " else "✘  ") + getString(if (ok) okRes else badRes)
        tv.setTextColor(ContextCompat.getColor(this, if (ok) R.color.ok_green else R.color.bad_red))
    }

    private fun refresh() {
        val running = ServiceBridge.isRunning()
        val perm = running && ServiceBridge.hasPermission()
        val storage = StorageAccess.has(this)
        setStatus(ui.tvShizukuStatus, running, R.string.status_shizuku_running, R.string.status_shizuku_not_running)
        setStatus(ui.tvPermStatus, perm, R.string.status_perm_granted, R.string.status_perm_not_granted)
        setStatus(ui.tvStorageStatus, storage, R.string.status_storage_granted, R.string.status_storage_not_granted)
        ui.btnContinue.visibility = if (perm && !storage) android.view.View.VISIBLE else android.view.View.GONE
        if (perm) ServiceBridge.bind()
        if (running && perm && storage) goMain()
    }

    private fun goMain() {
        if (navigated) return
        navigated = true
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}

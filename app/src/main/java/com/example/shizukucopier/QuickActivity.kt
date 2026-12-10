package com.example.shizukucopier

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.shizukucopier.databinding.ActivityQuickBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File

/**
 * One-tap Copy / Paste of ProgramBinaryCache (PBC). No Shizuku needed:
 * the app has the game's package name, so it runs with the game's own user id.
 */
class QuickActivity : AppCompatActivity() {

    private lateinit var ui: ActivityQuickBinding

    private val gameFiles get() = Prefs.ROOT + "/Android/data/" + packageName + "/files"
    private val pbcInGame get() = "$gameFiles/ProgramBinaryCache"
    private val workDir get() = Prefs.ROOT + "/Download/" + Guard.folderName()
    private val pbcInWork get() = workDir + "/" + Guard.PBC

    private val legacyPerm =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    private val notifPerm =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = ActivityQuickBinding.inflate(layoutInflater)
        setContentView(ui.root)
        if (!Guard.check(this)) return

        ui.tvVariant.text = BuildConfig.VARIANT + "  \u2022  " + packageName
        ui.tvCredit.text = Guard.credit()
        ui.tvPaths.text = getString(R.string.quick_paths, pbcInGame, pbcInWork)
        ui.btnQuickCopy.setOnClickListener { doCopy() }
        ui.btnQuickPaste.setOnClickListener { askPaste() }
        ui.btnTelegram.setOnClickListener { Guard.openTelegram(this) }
        ui.btnLog.setOnClickListener { startActivity(Intent(this, ResultActivity::class.java)) }

        Guard.toast(this)

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun ready(): Boolean {
        if (!Guard.check(this)) return false
        if (!StorageAccess.has(this)) {
            Toast.makeText(this, R.string.quick_need_storage, Toast.LENGTH_LONG).show()
            StorageAccess.request(this, legacyPerm)
            return false
        }
        if (CopyState.running) {
            Toast.makeText(this, R.string.copy_already_running, Toast.LENGTH_SHORT).show()
            startActivity(Intent(this, ProgressActivity::class.java))
            return false
        }
        return true
    }

    /** Game ProgramBinaryCache -> Download/<#VARIANT 4.7 PBC COPIER @handle>/PBC */
    private fun doCopy() {
        if (!ready()) return
        if (!File(pbcInGame).isDirectory) {
            Toast.makeText(this, getString(R.string.quick_no_game_pbc, pbcInGame), Toast.LENGTH_LONG).show()
            return
        }
        ServiceBridge.useLocal()
        CopyService.start(this, listOf(pbcInGame + SEP + Guard.PBC), workDir, MODE_OVERWRITE)
        startActivity(Intent(this, ProgressActivity::class.java))
    }

    /** Download/<...>/PBC -> game files/ProgramBinaryCache */
    private fun askPaste() {
        if (!ready()) return
        if (!File(pbcInWork).isDirectory) {
            Toast.makeText(this, getString(R.string.quick_no_work_pbc, pbcInWork), Toast.LENGTH_LONG).show()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.quick_paste_title)
            .setMessage(getString(R.string.quick_paste_msg, pbcInWork, pbcInGame))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.quick_paste_ok) { _, _ ->
                ServiceBridge.useLocal()
                CopyService.start(this, listOf(pbcInWork + SEP + "ProgramBinaryCache"), gameFiles, MODE_OVERWRITE)
                startActivity(Intent(this, ProgressActivity::class.java))
            }
            .show()
    }
}

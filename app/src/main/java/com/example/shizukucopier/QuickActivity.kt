package com.example.shizukucopier

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.example.shizukucopier.databinding.ActivityQuickBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * One-tap Copy / Paste of ProgramBinaryCache.
 * Runs inside this app's own process. When the app has the game's package name (com.tencent.ig),
 * that process has the game's own user id, so it can read the game's private (mode 600) files.
 */
class QuickActivity : AppCompatActivity() {

    private lateinit var ui: ActivityQuickBinding

    private val gameFiles get() = Prefs.ROOT + "/Android/data/" + packageName + "/files"
    private val pbcInGame get() = "$gameFiles/ProgramBinaryCache"
    private val downloadDir get() = Prefs.ROOT + "/Download"
    private val pbcInDownload get() = "$downloadDir/ProgramBinaryCache"

    private val legacyPerm =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = ActivityQuickBinding.inflate(layoutInflater)
        setContentView(ui.root)
        setSupportActionBar(ui.toolbar)
        supportActionBar?.setTitle(R.string.quick_title)

        ui.tvPaths.text = getString(R.string.quick_paths, packageName, pbcInGame, pbcInDownload)
        ui.btnQuickCopy.setOnClickListener { doCopy() }
        ui.btnQuickPaste.setOnClickListener { askPaste() }
        ui.btnBrowser.setOnClickListener {
            ServiceBridge.useShizuku()
            startActivity(Intent(this, SetupActivity::class.java))
        }
    }

    private fun ready(): Boolean {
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

    /** Game ProgramBinaryCache -> Download/ProgramBinaryCache */
    private fun doCopy() {
        if (!ready()) return
        ServiceBridge.useLocal()
        CopyService.start(this, listOf(pbcInGame), downloadDir, MODE_OVERWRITE)
        startActivity(Intent(this, ProgressActivity::class.java))
    }

    /** Download/ProgramBinaryCache -> game files/ProgramBinaryCache */
    private fun askPaste() {
        if (!ready()) return
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.quick_paste_title)
            .setMessage(getString(R.string.quick_paste_msg, pbcInDownload, pbcInGame))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.quick_paste) { _, _ ->
                ServiceBridge.useLocal()
                CopyService.start(this, listOf(pbcInDownload), gameFiles, MODE_OVERWRITE)
                startActivity(Intent(this, ProgressActivity::class.java))
            }
            .show()
    }
}

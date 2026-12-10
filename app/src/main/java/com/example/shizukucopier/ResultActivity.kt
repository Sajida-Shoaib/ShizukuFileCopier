package com.example.shizukucopier

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.shizukucopier.databinding.ActivityResultBinding
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ResultActivity : AppCompatActivity() {

    private lateinit var ui: ActivityResultBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = ActivityResultBinding.inflate(layoutInflater)
        setContentView(ui.root)
        if (!Guard.check(this)) return
        setSupportActionBar(ui.toolbar)
        supportActionBar?.setTitle(R.string.result_title)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        if (Prefs.resTime(this) == 0L) {
            ui.tvSummary.setText(R.string.result_none)
            ui.tvListTitle.visibility = View.GONE
            ui.btnCopyLog.isEnabled = false
            ui.btnSaveLog.isEnabled = false
            return
        }

        val head = getString(if (Prefs.resCancelled(this)) R.string.result_cancelled else R.string.result_finished)
        ui.tvSummary.text = head + "\n\n" + getString(
            R.string.result_summary,
            Prefs.resCopied(this), Prefs.resSkipped(this), Prefs.resFailed(this), Prefs.resDest(this)
        )

        val lines = LogStore.readFailures(this)
        ui.rvFailures.layoutManager = LinearLayoutManager(this)
        ui.rvFailures.adapter = LogAdapter(lines)
        ui.tvListTitle.visibility = if (lines.isEmpty()) View.GONE else View.VISIBLE

        ui.btnCopyLog.setOnClickListener {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("log", LogStore.fullLog(this)))
            Toast.makeText(this, R.string.log_copied, Toast.LENGTH_SHORT).show()
        }

        ui.btnSaveLog.setOnClickListener {
            try {
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                dir.mkdirs()
                val f = File(dir, "PBC_Copier_log_$stamp.txt")
                f.writeText(LogStore.fullLog(this))
                Toast.makeText(this, getString(R.string.log_saved, f.path), Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(this, getString(R.string.log_save_failed, e.message), Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}

package com.example.shizukucopier

import android.content.Intent
import android.os.Bundle
import android.text.format.Formatter
import androidx.appcompat.app.AppCompatActivity
import com.example.shizukucopier.databinding.ActivityProgressBinding

class ProgressActivity : AppCompatActivity() {

    private lateinit var ui: ActivityProgressBinding
    private var navigated = false
    private val listener: () -> Unit = { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = ActivityProgressBinding.inflate(layoutInflater)
        setContentView(ui.root)
        setSupportActionBar(ui.toolbar)
        supportActionBar?.setTitle(R.string.progress_title)

        ui.btnCancel.setOnClickListener {
            ui.btnCancel.isEnabled = false
            Thread {
                try {
                    ServiceBridge.service?.cancel()
                } catch (e: Exception) {
                }
            }.start()
        }
    }

    override fun onStart() {
        super.onStart()
        CopyState.addListener(listener)
        render()
    }

    override fun onStop() {
        super.onStop()
        CopyState.removeListener(listener)
    }

    private fun render() {
        if (navigated || isFinishing) return
        if (!CopyState.running) {
            navigated = true
            startActivity(Intent(this, ResultActivity::class.java))
            finish()
            return
        }
        val total = CopyState.total
        val done = CopyState.done
        if (CopyState.scanning || total == 0) {
            ui.progressBar.isIndeterminate = true
            ui.tvCount.text = getString(R.string.scanning_found, total)
            ui.tvSpeed.text = ""
        } else {
            ui.progressBar.isIndeterminate = false
            ui.progressBar.max = total
            ui.progressBar.progress = done
            ui.tvCount.text = getString(R.string.files_progress, done, total)
            val secs = (System.currentTimeMillis() - CopyState.startTime) / 1000.0
            val speed = if (secs > 0.5) (CopyState.bytes / secs).toLong() else 0L
            ui.tvSpeed.text = getString(R.string.speed_label, Formatter.formatFileSize(this, speed))
        }
        ui.tvCurrent.text = CopyState.current
        ui.tvBytes.text = getString(
            R.string.bytes_progress,
            Formatter.formatFileSize(this, CopyState.bytes),
            Formatter.formatFileSize(this, CopyState.bytesTotal)
        )
        ui.tvDestination.text = getString(R.string.dest_label, CopyState.dest)
    }
}

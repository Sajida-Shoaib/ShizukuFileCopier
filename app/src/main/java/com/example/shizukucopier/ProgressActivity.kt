package com.example.shizukucopier

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Intent
import android.os.Bundle
import android.text.format.Formatter
import androidx.appcompat.app.AppCompatActivity
import com.example.shizukucopier.databinding.ActivityProgressBinding

class ProgressActivity : AppCompatActivity() {

    private lateinit var ui: ActivityProgressBinding
    private var navigated = false
    private val listener: () -> Unit = { render() }

    private var shownPct = 0
    private var pctAnim: ValueAnimator? = null
    private var liveAnim: ObjectAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = ActivityProgressBinding.inflate(layoutInflater)
        setContentView(ui.root)
        if (!Guard.check(this)) return

        ui.tvCredit.text = Guard.credit()
        ui.btnTelegram.setOnClickListener { Guard.openTelegram(this) }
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
        liveAnim = ObjectAnimator.ofFloat(ui.tvLive, "alpha", 1f, 0.25f).apply {
            duration = 700
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            start()
        }
        render()
    }

    override fun onStop() {
        super.onStop()
        CopyState.removeListener(listener)
        liveAnim?.cancel()
    }

    override fun onDestroy() {
        pctAnim?.cancel()
        super.onDestroy()
    }

    private fun setPercent(p: Int) {
        if (p == shownPct) return
        pctAnim?.cancel()
        pctAnim = ValueAnimator.ofInt(shownPct, p).apply {
            duration = 400
            addUpdateListener {
                shownPct = it.animatedValue as Int
                ui.tvPercent.text = "$shownPct%"
            }
            start()
        }
    }

    private fun fmtTime(secs: Long): String {
        val m = secs / 60
        val s = secs % 60
        return String.format("%d:%02d", m, s)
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
            ui.bar.setIndeterminateMode(true)
            ui.bar.setLabel(getString(R.string.scanning_short))
            ui.tvCount.text = getString(R.string.scanning_found, total)
            ui.tvSpeed.text = "-"
            ui.tvEta.text = "-"
            setPercent(0)
        } else {
            val bt = CopyState.bytesTotal
            val frac = if (bt > 0) (CopyState.bytes.toDouble() / bt).toFloat() else done.toFloat() / total
            ui.bar.setIndeterminateMode(false)
            ui.bar.setFraction(frac)
            setPercent((frac * 100f).toInt().coerceIn(0, 100))
            ui.tvCount.text = getString(R.string.files_progress, done, total)
            val secs = (System.currentTimeMillis() - CopyState.startTime) / 1000.0
            val speed = if (secs > 0.5) (CopyState.bytes / secs).toLong() else 0L
            ui.tvSpeed.text = getString(R.string.speed_label, Formatter.formatFileSize(this, speed))
            val left = CopyState.bytesTotal - CopyState.bytes
            ui.tvEta.text = if (speed > 0 && left > 0) getString(R.string.eta_label, fmtTime(left / speed)) else "-"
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

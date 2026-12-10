package com.example.shizukucopier

import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.example.shizukucopier.databinding.ActivitySettingsBinding

class SettingsActivity : AppCompatActivity() {

    private lateinit var ui: ActivitySettingsBinding

    private val pickLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            if (r.resultCode == RESULT_OK) {
                val p = r.data?.getStringExtra(MainActivity.EXTRA_PATH)
                if (p != null) {
                    Prefs.setDest(this, p)
                    showDest()
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(ui.root)
        setSupportActionBar(ui.toolbar)
        supportActionBar?.setTitle(R.string.settings_title)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        showDest()
        ui.btnChangeDest.setOnClickListener {
            pickLauncher.launch(MainActivity.pickIntent(this, MainActivity.nearestExisting(Prefs.getDest(this))))
        }

        when (Prefs.getMode(this)) {
            MODE_OVERWRITE -> ui.rbOverwrite.isChecked = true
            MODE_SKIP -> ui.rbSkip.isChecked = true
            else -> ui.rbKeep.isChecked = true
        }
        ui.rgMode.setOnCheckedChangeListener { _, id ->
            val mode = when (id) {
                R.id.rbOverwrite -> MODE_OVERWRITE
                R.id.rbSkip -> MODE_SKIP
                else -> MODE_KEEP_BOTH
            }
            Prefs.setMode(this, mode)
        }
    }

    private fun showDest() {
        ui.tvDefaultDest.text = Prefs.getDest(this)
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}

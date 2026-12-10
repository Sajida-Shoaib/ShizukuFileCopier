package com.example.shizukucopier

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.EditText
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.shizukucopier.databinding.ActivityMainBinding
import com.example.shizukucopier.databinding.DialogCopyBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File

class MainActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PICK = "pick"
        const val EXTRA_PATH = "path"
        private const val PAGE = 1500

        fun pickIntent(ctx: Context, startPath: String): Intent =
            Intent(ctx, MainActivity::class.java)
                .putExtra(EXTRA_PICK, true)
                .putExtra(EXTRA_PATH, startPath)

        /** Walks up until it finds a folder that exists. */
        fun nearestExisting(path: String): String {
            var f: File? = File(path)
            while (f != null && !f.isDirectory) f = f.parentFile
            return f?.path ?: Prefs.ROOT
        }
    }

    private lateinit var ui: ActivityMainBinding
    private lateinit var adapter: FileAdapter
    private var pickMode = false
    private var currentPath = Prefs.ROOT
    private var allItems: List<FileItem> = emptyList()
    private var shown: List<FileItem> = emptyList()
    private var sortBy = 0 // 0 name, 1 size, 2 date
    private var sortAsc = true
    private var loadToken = 0
    private val selected = LinkedHashMap<String, FileItem>()

    private val pickLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            if (r.resultCode == RESULT_OK) {
                val p = r.data?.getStringExtra(EXTRA_PATH)
                if (p != null) {
                    Prefs.setDest(this, p)
                    updateBars()
                }
            }
        }

    private val notifLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = ActivityMainBinding.inflate(layoutInflater)
        setContentView(ui.root)
        setSupportActionBar(ui.toolbar)

        pickMode = intent.getBooleanExtra(EXTRA_PICK, false)
        supportActionBar?.title = getString(if (pickMode) R.string.pick_title else R.string.app_name)
        if (pickMode) supportActionBar?.setDisplayHomeAsUpEnabled(true)

        adapter = FileAdapter(
            showChecks = !pickMode,
            isSelected = { selected.containsKey(it.path) },
            onOpen = { load(it.path) },
            onToggle = { item, pos -> toggle(item, pos) }
        )
        ui.rvFiles.layoutManager = LinearLayoutManager(this)
        ui.rvFiles.adapter = adapter

        ui.btnUp.setOnClickListener { goUp() }
        ui.btnRefresh.setOnClickListener { load(currentPath) }
        ui.tvPath.setOnClickListener { askPath() }

        ui.chipData.setOnClickListener { load(Prefs.ROOT + "/Android/data") }
        ui.chipObb.setOnClickListener { load(Prefs.ROOT + "/Android/obb") }
        ui.chipDownload.setOnClickListener { load(Prefs.ROOT + "/Download") }
        ui.chipDocuments.setOnClickListener { load(Prefs.ROOT + "/Documents") }
        ui.chipRoot.setOnClickListener { load(Prefs.ROOT) }

        ui.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                applyFilter()
            }
        })

        ui.btnSelectDest.setOnClickListener {
            pickLauncher.launch(pickIntent(this, nearestExisting(Prefs.getDest(this))))
        }
        ui.btnCopy.setOnClickListener { onCopyClicked() }

        ui.btnUseFolder.setOnClickListener {
            setResult(RESULT_OK, Intent().putExtra(EXTRA_PATH, currentPath))
            finish()
        }
        ui.btnNewFolder.setOnClickListener { askNewFolder() }

        ui.barBrowse.visibility = if (pickMode) View.GONE else View.VISIBLE
        ui.barPick.visibility = if (pickMode) View.VISIBLE else View.GONE

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (currentPath != Prefs.ROOT && currentPath != "/") goUp() else finish()
            }
        })

        if (!pickMode && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        ServiceBridge.bind()
        val start = intent.getStringExtra(EXTRA_PATH)
            ?: if (pickMode) Prefs.ROOT else Prefs.getLastPath(this)
        updateBars()
        load(start)
    }

    override fun onResume() {
        super.onResume()
        if (!pickMode && !ServiceBridge.canBind()) {
            // Shizuku stopped or permission was removed: go back to the setup screen.
            startActivity(Intent(this, SetupActivity::class.java))
            finish()
            return
        }
        ServiceBridge.bind()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    // ------------------------------------------------------------------ listing

    private fun normalize(p: String): String {
        val t = p.trim().trimEnd('/')
        return if (t.isEmpty()) "/" else t
    }

    private fun load(path: String) {
        val p = normalize(path)
        currentPath = p
        ui.tvPath.text = p
        if (!pickMode) Prefs.setLastPath(this, p)
        val token = ++loadToken
        ServiceBridge.bind()
        ui.progressLoading.visibility = View.VISIBLE
        ui.tvEmpty.visibility = View.GONE
        Thread {
            val (items, error) = listPath(p)
            runOnUiThread {
                if (token != loadToken || isFinishing) return@runOnUiThread
                ui.progressLoading.visibility = View.GONE
                allItems = items
                applyFilter()
                if (error != null) {
                    ui.tvEmpty.text = error
                    ui.tvEmpty.visibility = View.VISIBLE
                } else if (items.isEmpty()) {
                    ui.tvEmpty.setText(R.string.empty_folder)
                    ui.tvEmpty.visibility = View.VISIBLE
                }
            }
        }.start()
    }

    private fun listPath(path: String): Pair<List<FileItem>, String?> {
        var detail = ""
        var waited = 0
        while (ServiceBridge.service == null && ServiceBridge.canBind() && waited < 8000) {
            Thread.sleep(100)
            waited += 100
        }
        val svc = ServiceBridge.service
        if (svc == null) {
            detail = "Shizuku service is not connected. " + ServiceBridge.lastError
        }
        if (svc != null) {
            try {
                val out = ArrayList<FileItem>()
                var offset = 0
                while (true) {
                    val page = svc.listDirectory(path, offset, PAGE)
                    if (page.isEmpty()) break
                    if (page[0].startsWith(ERR_PREFIX)) {
                        return Pair(emptyList(), page[0].removePrefix(ERR_PREFIX))
                    }
                    for (line in page) {
                        val fi = FileItem.parse(path, line)
                        if (fi != null) out.add(fi)
                    }
                    if (page.size < PAGE) break
                    offset += page.size
                }
                return Pair(out, null)
            } catch (e: Exception) {
                // fall through to the direct method below
                detail = "Shizuku service call failed: $e"
            }
        }
        val files = File(path).listFiles()
            ?: return Pair(emptyList(), getString(R.string.err_cannot_read) + "\n\n" + detail)
        val out = ArrayList<FileItem>()
        for (f in files) {
            val d = f.isDirectory
            out.add(FileItem(f.name, f.path, d, if (d) 0L else f.length(), f.lastModified()))
        }
        return Pair(out, null)
    }

    private fun applyFilter() {
        val q = ui.etSearch.text.toString().trim().lowercase()
        val filtered = if (q.isEmpty()) allItems else allItems.filter { it.name.lowercase().contains(q) }
        val base = Comparator<FileItem> { x, y ->
            when (sortBy) {
                1 -> x.size.compareTo(y.size)
                2 -> x.modified.compareTo(y.modified)
                else -> x.name.compareTo(y.name, ignoreCase = true)
            }
        }
        val dirsFirst = Comparator<FileItem> { x, y -> y.isDir.compareTo(x.isDir) }
        val order = if (sortAsc) base else base.reversed()
        shown = filtered.sortedWith(dirsFirst.then(order))
        adapter.submit(shown)
        updateBars()
    }

    private fun goUp() {
        val parent = File(currentPath).parent
        if (parent != null) load(parent)
    }

    private fun askPath() {
        val et = EditText(this)
        et.setText(currentPath)
        et.setSelection(et.text.length)
        et.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.go_to_path_title)
            .setView(et)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val t = et.text.toString().trim()
                if (t.startsWith("/")) load(t)
                else Toast.makeText(this, R.string.path_must_start, Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun askNewFolder() {
        val et = EditText(this)
        et.hint = getString(R.string.new_folder_hint)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.new_folder_title)
            .setView(et)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val name = et.text.toString().trim()
                if (name.isEmpty() || name.contains("/")) {
                    Toast.makeText(this, R.string.new_folder_bad, Toast.LENGTH_SHORT).show()
                } else {
                    val target = (if (currentPath == "/") "" else currentPath) + "/" + name
                    Thread {
                        var ok = false
                        try {
                            val svc = ServiceBridge.service
                            ok = if (svc != null) svc.makeDir(target) else File(target).mkdirs()
                        } catch (e: Exception) {
                        }
                        runOnUiThread {
                            if (!ok) Toast.makeText(this, R.string.new_folder_failed, Toast.LENGTH_LONG).show()
                            load(currentPath)
                        }
                    }.start()
                }
            }
            .show()
    }

    // ------------------------------------------------------------------ selection

    private fun toggle(item: FileItem, pos: Int) {
        if (selected.containsKey(item.path)) selected.remove(item.path) else selected[item.path] = item
        adapter.notifyItemChanged(pos)
        updateBars()
    }

    private fun updateBars() {
        ui.tvSelected.text = getString(R.string.selected_count, selected.size)
        ui.tvDest.text = getString(R.string.dest_label, Prefs.getDest(this))
        ui.btnCopy.isEnabled = selected.isNotEmpty()
    }

    // ------------------------------------------------------------------ copy

    private fun onCopyClicked() {
        if (selected.isEmpty()) return
        if (CopyState.running) {
            Toast.makeText(this, R.string.copy_already_running, Toast.LENGTH_SHORT).show()
            startActivity(Intent(this, ProgressActivity::class.java))
            return
        }
        val dest = Prefs.getDest(this)
        val dlg = DialogCopyBinding.inflate(layoutInflater)
        val names = selected.values.take(5).joinToString("\n") { "• " + it.name }
        val more = if (selected.size > 5) "\n… +" + (selected.size - 5) else ""
        dlg.tvSummary.text = getString(R.string.copy_summary, selected.size, names + more, dest)
        when (Prefs.getMode(this)) {
            MODE_OVERWRITE -> dlg.rbOverwrite.isChecked = true
            MODE_SKIP -> dlg.rbSkip.isChecked = true
            else -> dlg.rbKeep.isChecked = true
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.copy_title)
            .setView(dlg.root)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.start) { _, _ ->
                val mode = when {
                    dlg.rbOverwrite.isChecked -> MODE_OVERWRITE
                    dlg.rbSkip.isChecked -> MODE_SKIP
                    else -> MODE_KEEP_BOTH
                }
                Prefs.setMode(this, mode)
                CopyService.start(this, selected.keys.toList(), dest, mode)
                startActivity(Intent(this, ProgressActivity::class.java))
            }
            .show()
    }

    // ------------------------------------------------------------------ menu

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_main, menu)
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        val browse = !pickMode
        menu.findItem(R.id.action_select_all)?.isVisible = browse
        menu.findItem(R.id.action_clear)?.isVisible = browse
        menu.findItem(R.id.action_settings)?.isVisible = browse
        menu.findItem(R.id.action_logs)?.isVisible = browse
        return super.onPrepareOptionsMenu(menu)
    }

    private fun sort(by: Int) {
        if (sortBy == by) sortAsc = !sortAsc else {
            sortBy = by
            sortAsc = true
        }
        applyFilter()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_select_all -> {
                for (f in shown) selected[f.path] = f
                adapter.notifyDataSetChanged()
                updateBars()
            }

            R.id.action_clear -> {
                selected.clear()
                adapter.notifyDataSetChanged()
                updateBars()
            }

            R.id.sort_name -> sort(0)
            R.id.sort_size -> sort(1)
            R.id.sort_date -> sort(2)
            R.id.action_settings -> startActivity(Intent(this, SettingsActivity::class.java))
            R.id.action_logs -> startActivity(Intent(this, ResultActivity::class.java))
            R.id.action_about -> MaterialAlertDialogBuilder(this)
                .setTitle(R.string.about_title)
                .setMessage(R.string.about_text)
                .setPositiveButton(android.R.string.ok, null)
                .show()

            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }
}

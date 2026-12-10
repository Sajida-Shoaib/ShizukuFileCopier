package com.pikazoo.project

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import kotlin.system.exitProcess

/**
 * Runs inside the Shizuku "user service" process (shell or root permission).
 * No Android Context and no UI classes in here.
 *
 * It opens the app's own APK, reads assets/<name> (a zip inside the APK) as a stream
 * and extracts it as-is into the destination folder. Each file is written to a temp name
 * first and then moved over the target, so a stopped job never leaves a half-written file.
 */
class FileService() : IFileService.Stub() {

    /** Some Shizuku versions start the service through this constructor. The Context is not needed. */
    @Suppress("UNUSED_PARAMETER")
    constructor(context: Context) : this()

    init {
        ServiceTrace.write(
            "FileService created, pid=${android.os.Process.myPid()}, uid=${android.os.Process.myUid()}, " +
                "sdk=${android.os.Build.VERSION.SDK_INT}"
        )
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            ServiceTrace.writeError("Uncaught exception in ${t.name}", e)
            previous?.uncaughtException(t, e)
        }
    }

    private class Outcome(val ok: Boolean, val files: Int, val failed: Int, val message: String)

    /** The zip itself could not be read (damaged), as opposed to one output file failing. */
    private class ZipReadError(cause: Throwable) : Exception(cause)

    private class CountingInputStream(source: InputStream) : FilterInputStream(source) {
        @Volatile
        var count = 0L

        override fun read(): Int {
            val b = super.read()
            if (b >= 0) count++
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = super.read(b, off, len)
            if (n > 0) count += n
            return n
        }

        override fun skip(n: Long): Long {
            val s = super.skip(n)
            if (s > 0) count += s
            return s
        }
    }

    private companion object {
        const val TAG = "PikazooSvc"
        const val BUF = 256 * 1024
        const val MAX_NOTES = 20
        const val TMP_SUFFIX = ".pz_tmp"
    }

    @Volatile
    private var running = false

    @Volatile
    private var reportWarned = false

    override fun destroy() {
        ServiceTrace.write("destroy() called, exiting")
        exitProcess(0)
    }

    override fun extractAsset(
        apkPath: String,
        assetName: String,
        destDir: String,
        requiredDir: String,
        callback: IProgressCallback
    ): Boolean {
        ServiceTrace.write("extractAsset called: asset=$assetName dest=$destDir")
        synchronized(this) {
            if (running) {
                ServiceTrace.write("extractAsset refused: a job is already running")
                return false
            }
            running = true
        }
        Thread {
            // First sign of life, before any file access, so the app can tell "service started" from "service stuck".
            report(callback, 1, 0, "Service started")
            val outcome = try {
                extract(apkPath, assetName, destDir, requiredDir, callback)
            } catch (t: Throwable) {
                ServiceTrace.writeError("extract threw", t)
                Outcome(false, 0, 0, t.javaClass.simpleName + ": " + (t.message ?: ""))
            } finally {
                running = false
            }
            ServiceTrace.write("finished ok=${outcome.ok} files=${outcome.files} failed=${outcome.failed} msg=${outcome.message}")
            try {
                callback.onFinished(outcome.ok, outcome.files, outcome.failed, outcome.message)
            } catch (e: Throwable) {
                // The app is gone; nothing to report to.
                Log.w(TAG, "onFinished could not reach the app", e)
                ServiceTrace.writeError("onFinished could not reach the app", e)
            }
        }.start()
        return true
    }

    private fun fail(message: String) = Outcome(false, 0, 0, message)

    private fun isInside(root: File, f: File): Boolean =
        f.path == root.path || f.path.startsWith(root.path + File.separator)

    private fun report(cb: IProgressCallback, percent: Int, files: Int, current: String) {
        try {
            cb.onProgress(percent, files, current)
        } catch (e: Throwable) {
            // The app is gone; keep extracting.
            if (!reportWarned) {
                reportWarned = true
                Log.w(TAG, "onProgress could not reach the app", e)
                ServiceTrace.writeError("onProgress could not reach the app", e)
            }
        }
    }

    private fun extract(
        apkPath: String,
        assetName: String,
        destDir: String,
        requiredDir: String,
        cb: IProgressCallback
    ): Outcome {
        ServiceTrace.write("stage: checking game folder $requiredDir")
        report(cb, 1, 0, "Checking game folder ...")
        val dataRoot = File(GamePaths.DATA_ROOT).canonicalFile
        val dest = File(destDir).canonicalFile
        if (!isInside(dataRoot, dest) || dest.path == dataRoot.path) {
            return fail("Blocked: destination is not inside ${GamePaths.DATA_ROOT}")
        }
        if (!File(requiredDir).isDirectory) {
            return fail("Game folder not found:\n$requiredDir\nInstall the game and open it once, then try again.")
        }
        val apk = File(apkPath)
        if (!apk.isFile || !apk.canRead()) {
            return fail("Cannot read the app package file:\n$apkPath")
        }
        if (!dest.isDirectory && !dest.mkdirs()) {
            return fail("Cannot create folder:\n${dest.path}")
        }

        var files = 0
        var failed = 0
        val notes = ArrayList<String>()
        fun note(s: String) {
            if (notes.size < MAX_NOTES) notes.add(s)
        }

        ServiceTrace.write("stage: opening $assetName in $apkPath")
        report(cb, 1, 0, "Opening $assetName ...")
        return ZipFile(apk).use { apkZip ->
            val entry = apkZip.getEntry("assets/$assetName")
                ?: return fail("$assetName is not inside the app assets.")
            val total = entry.size
            ServiceTrace.write("stage: zip entry found, size=$total")
            val counter = CountingInputStream(apkZip.getInputStream(entry))
            val buf = ByteArray(BUF)
            var current = ""
            var lastPct = 0
            var lastTs = 0L

            fun tick(force: Boolean) {
                val pct = if (total > 0) ((counter.count * 100L) / total).toInt().coerceIn(1, 99) else 1
                val now = System.currentTimeMillis()
                if (force || pct != lastPct || now - lastTs >= 250L) {
                    lastPct = pct
                    lastTs = now
                    report(cb, pct, files, current)
                }
            }

            tick(true)
            try {
                ZipInputStream(counter).use { zin ->
                    while (true) {
                        val e = zin.nextEntry ?: break
                        current = e.name
                        val target = File(dest, e.name.replace('\\', '/')).canonicalFile
                        if (!isInside(dest, target)) {
                            failed++
                            note("Unsafe path skipped: ${e.name}")
                            continue
                        }
                        if (e.isDirectory) {
                            if (!target.isDirectory && !target.mkdirs()) {
                                failed++
                                note("Cannot create folder: ${e.name}")
                            }
                            continue
                        }
                        if (target.path == dest.path) {
                            failed++
                            note("Bad entry name: ${e.name}")
                            continue
                        }
                        try {
                            writeEntry(zin, target, buf) { tick(false) }
                            files++
                        } catch (io: IOException) {
                            failed++
                            note("${e.name}: ${io.message}")
                        }
                        tick(false)
                    }
                    // Read the rest of the stream so the progress reaches the end.
                    val sink = ByteArray(8192)
                    while (counter.read(sink) >= 0) {
                    }
                }
            } catch (z: ZipReadError) {
                return Outcome(false, files, failed + 1, "$assetName is damaged or not a normal zip: ${z.cause?.message}")
            } catch (io: IOException) {
                return Outcome(false, files, failed + 1, "$assetName could not be read: ${io.message}")
            }

            val message = when {
                files == 0 && failed == 0 -> "$assetName has no files inside."
                else -> notes.joinToString("\n")
            }
            Outcome(failed == 0 && files > 0, files, failed, message)
        }
    }

    private fun writeEntry(zin: ZipInputStream, target: File, buf: ByteArray, tick: () -> Unit) {
        val parent = target.parentFile
        if (parent != null && !parent.isDirectory && !parent.mkdirs()) {
            throw IOException("cannot create folder " + parent.path)
        }
        val tmp = File(target.path + TMP_SUFFIX)
        try {
            FileOutputStream(tmp).use { out ->
                while (true) {
                    val n = try {
                        zin.read(buf)
                    } catch (e: IOException) {
                        throw ZipReadError(e)
                    }
                    if (n < 0) break
                    out.write(buf, 0, n)
                    tick()
                }
            }
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
    }
}

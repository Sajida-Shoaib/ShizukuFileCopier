package com.example.shizukucopier

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.ArrayDeque
import kotlin.system.exitProcess

/**
 * This class runs inside the Shizuku "user service" process, which has shell permission.
 * Do not use Android Context or anything from the app UI in here.
 */
class FileService : IFileService.Stub() {

    private class Job(val src: File, val dst: File, val isDir: Boolean, val size: Long)

    companion object {
        private const val BUF = 256 * 1024
        private const val MAX_FAILURES = 20000
    }

    @Volatile private var cancelled = false
    @Volatile private var running = false
    @Volatile private var failureCount = 0

    private val failures = ArrayList<String>()

    private var copied = 0
    private var skipped = 0
    private var total = 0
    private var done = 0
    private var bytesCopied = 0L
    private var bytesTotal = 0L
    private var lastReport = 0L

    override fun destroy() {
        exitProcess(0)
    }

    override fun listDirectory(path: String, offset: Int, limit: Int): MutableList<String> {
        val out = ArrayList<String>()
        val dir = File(path)
        val files = dir.listFiles()
        if (files == null) {
            out.add(
                ERR_PREFIX + if (!dir.exists()) "Folder does not exist"
                else "Cannot read this folder (permission denied?)"
            )
            return out
        }
        files.sortBy { it.name.lowercase() }
        val end = minOf(files.size, offset + limit)
        var i = offset
        while (i < end) {
            val f = files[i]
            val d = f.isDirectory
            out.add(f.name + SEP + (if (d) "1" else "0") + SEP + (if (d) 0L else f.length()) + SEP + f.lastModified())
            i++
        }
        return out
    }

    override fun makeDir(path: String): Boolean {
        return try {
            val f = File(path)
            f.isDirectory || f.mkdirs()
        } catch (e: Throwable) {
            false
        }
    }

    override fun cancel() {
        cancelled = true
    }

    override fun getFailures(offset: Int, count: Int): MutableList<String> {
        synchronized(failures) {
            val out = ArrayList<String>()
            var i = offset
            while (i < failures.size && out.size < count) {
                out.add(failures[i])
                i++
            }
            return out
        }
    }

    override fun startCopy(
        sources: MutableList<String>,
        destDir: String,
        mode: Int,
        callback: IProgressCallback
    ): Boolean {
        if (running) return false
        running = true
        cancelled = false
        synchronized(failures) { failures.clear() }
        failureCount = 0
        copied = 0
        skipped = 0
        total = 0
        done = 0
        bytesCopied = 0L
        bytesTotal = 0L
        lastReport = 0L
        val list = ArrayList<String>(sources)
        Thread {
            try {
                runCopy(list, destDir, mode, callback)
            } catch (t: Throwable) {
                addFailure(destDir, "Unexpected error: " + (t.message ?: t.javaClass.simpleName), true)
            }
            try {
                callback.onFinished(copied, skipped, failureCount, cancelled)
            } catch (e: Throwable) {
                // App is gone; nothing to do.
            }
            running = false
        }.start()
        return true
    }

    private fun explain(reason: String): String {
        return if (reason.contains("EACCES") || reason.contains("Permission denied", true))
            "$reason  [private permission (mode 600): owned by the game]"
        else reason
    }

    private fun addFailure(path: String, rawReason: String, countAsFailure: Boolean) {
        val reason = explain(rawReason)
        if (countAsFailure) failureCount++
        synchronized(failures) {
            if (failures.size < MAX_FAILURES) {
                failures.add((if (countAsFailure) "" else "[skipped] ") + path + "  --  " + reason)
            }
        }
    }

    private fun runCopy(sources: List<String>, destDir: String, mode: Int, cb: IProgressCallback) {
        val destRoot = File(destDir)
        if (!destRoot.isDirectory && !destRoot.mkdirs()) {
            addFailure(destDir, "Cannot create destination folder", true)
            return
        }
        val destCanon = try {
            destRoot.canonicalPath
        } catch (e: Exception) {
            destRoot.absolutePath
        }

        // ---- Phase 1: scan everything so we know the totals ----
        val jobs = ArrayList<Job>()
        for (entry in sources) {
            if (cancelled) break
            val parts = entry.split(SEP)
            val s = parts[0]
            val rename = if (parts.size > 1 && parts[1].isNotEmpty()) parts[1] else null
            val src = File(s)
            if (!src.exists()) {
                addFailure(s, "Source not found", true)
                continue
            }
            if (src.isDirectory) {
                val srcCanon = try {
                    src.canonicalPath
                } catch (e: Exception) {
                    src.absolutePath
                }
                if (destCanon == srcCanon || destCanon.startsWith("$srcCanon/")) {
                    addFailure(s, "Cannot copy a folder into itself", true)
                    continue
                }
            }
            val isDir = src.isDirectory
            scan(Job(src, File(destRoot, rename ?: src.name), isDir, if (isDir) 0L else src.length()), jobs, cb)
        }
        report(cb, false, "", true)

        // ---- Phase 2: copy ----
        for (j in jobs) {
            if (cancelled) break
            if (j.isDir) {
                if (!j.dst.isDirectory && !j.dst.mkdirs()) {
                    addFailure(j.dst.path, "Cannot create folder", true)
                }
                continue
            }
            report(cb, false, j.src.path, false)
            try {
                var target = j.dst
                var skip = false
                if (target.exists()) {
                    when (mode) {
                        MODE_SKIP -> skip = true
                        MODE_KEEP_BOTH -> target = uniqueName(target)
                        else -> { /* overwrite */ }
                    }
                }
                if (skip) {
                    skipped++
                    addFailure(j.src.path, "File already exists at destination", false)
                } else {
                    target.parentFile?.mkdirs()
                    if (copyFile(j.src, target, cb)) {
                        copied++
                    } else {
                        target.delete()
                    }
                }
            } catch (e: Throwable) {
                addFailure(j.src.path, e.message ?: e.javaClass.simpleName, true)
                try {
                    // remove a half written file, but never a file that was already there
                    if (!j.dst.exists()) j.dst.delete()
                } catch (x: Throwable) {
                }
            }
            done++
        }
        report(cb, false, "", true)
    }

    private fun scan(root: Job, jobs: ArrayList<Job>, cb: IProgressCallback) {
        val stack = ArrayDeque<Job>()
        stack.push(root)
        while (!stack.isEmpty() && !cancelled) {
            val j = stack.pop()
            try {
                if (Files.isSymbolicLink(j.src.toPath())) {
                    skipped++
                    addFailure(j.src.path, "Symbolic link not followed", false)
                    continue
                }
                if (j.isDir) {
                    jobs.add(j)
                    val kids = j.src.listFiles()
                    if (kids == null) {
                        addFailure(j.src.path, "Cannot list folder (permission denied?)", true)
                    } else {
                        for (k in kids) {
                            val d = k.isDirectory
                            stack.push(Job(k, File(j.dst, k.name), d, if (d) 0L else k.length()))
                        }
                    }
                } else {
                    jobs.add(j)
                    total++
                    bytesTotal += j.size
                }
            } catch (e: Throwable) {
                addFailure(j.src.path, "Scan error: " + (e.message ?: e.javaClass.simpleName), true)
            }
            report(cb, true, j.src.path, false)
        }
    }

    /** Returns true when the whole file was copied, false when cancelled half way. */
    private fun copyFile(src: File, dst: File, cb: IProgressCallback): Boolean {
        BufferedInputStream(FileInputStream(src), BUF).use { input ->
            BufferedOutputStream(FileOutputStream(dst), BUF).use { output ->
                val buf = ByteArray(BUF)
                var n = input.read(buf)
                while (n >= 0) {
                    output.write(buf, 0, n)
                    bytesCopied += n
                    report(cb, false, src.path, false)
                    if (cancelled) return false
                    n = input.read(buf)
                }
            }
        }
        try {
            dst.setLastModified(src.lastModified())
        } catch (e: Throwable) {
        }
        return true
    }

    private fun uniqueName(f: File): File {
        val parent = f.parentFile
        val name = f.name
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        var c: File
        do {
            c = File(parent, "$base ($i)$ext")
            i++
        } while (c.exists())
        return c
    }

    private fun report(cb: IProgressCallback, scanning: Boolean, current: String, force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastReport < 250) return
        lastReport = now
        try {
            cb.onProgress(scanning, total, done, current, bytesCopied, bytesTotal)
        } catch (e: Throwable) {
            // App may be gone; keep copying anyway.
        }
    }
}

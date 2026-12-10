package com.example.shizukucopier

import java.io.BufferedWriter
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Same interface as the Shizuku user service, but talks to a helper process (ShellMain)
 * through its stdin/stdout. Used as a fallback.
 */
class ProcessFileService(private val proc: Process) : IFileService.Stub() {

    private val writer: BufferedWriter = proc.outputStream.bufferedWriter(Charsets.UTF_8)
    private val responses = LinkedBlockingQueue<String>()
    private val callLock = Any()
    private val errText = StringBuffer()

    @Volatile
    var alive = true
        private set

    @Volatile
    private var callback: IProgressCallback? = null

    init {
        val reader = Thread { readLoop() }
        reader.isDaemon = true
        reader.start()
        val err = Thread { errLoop() }
        err.isDaemon = true
        err.start()
    }

    fun errorText(): String = errText.toString().trim()

    private fun readLoop() {
        try {
            proc.inputStream.bufferedReader(Charsets.UTF_8).forEachLine { handle(it) }
        } catch (e: Exception) {
        }
        alive = false
        responses.offer("X")
        ServiceBridge.helperDied(this)
    }

    private fun errLoop() {
        try {
            val r = proc.errorStream.bufferedReader(Charsets.UTF_8)
            val buf = CharArray(512)
            while (true) {
                val n = r.read(buf)
                if (n < 0) break
                if (errText.length < 3000) errText.append(buf, 0, n)
            }
        } catch (e: Exception) {
        }
    }

    private fun handle(line: String) {
        val p = line.split("\t")
        try {
            when (p[0]) {
                "P" -> callback?.onProgress(
                    p[1].toBoolean(), p[2].toInt(), p[3].toInt(),
                    Wire.dec(p[6]), p[4].toLong(), p[5].toLong()
                )

                "D" -> callback?.onFinished(p[1].toInt(), p[2].toInt(), p[3].toInt(), p[4].toBoolean())
                else -> responses.offer(line)
            }
        } catch (e: Exception) {
            responses.offer("E\t" + Wire.enc(e.toString()))
        }
    }

    private fun send(cmd: String) {
        synchronized(writer) {
            try {
                writer.write(cmd)
                writer.write("\n")
                writer.flush()
            } catch (e: Exception) {
                alive = false
            }
        }
    }

    private fun call(cmd: String, timeoutSec: Long = 60): String? {
        synchronized(callLock) {
            if (!alive) return null
            responses.clear()
            send(cmd)
            return responses.poll(timeoutSec, TimeUnit.SECONDS)
        }
    }

    fun ping(): Boolean = call("PING", 10) == "B\ttrue"

    private fun parseList(r: String?): MutableList<String>? {
        if (r != null && r.startsWith("L\t")) return Wire.decList(r.substring(2))
        return null
    }

    override fun destroy() {
        send("EXIT")
        try {
            proc.destroy()
        } catch (e: Exception) {
        }
    }

    override fun listDirectory(path: String, offset: Int, limit: Int): MutableList<String> {
        val r = call("LIST\t" + Wire.enc(path) + "\t" + offset + "\t" + limit)
        val l = parseList(r)
        if (l != null) return l
        val out = ArrayList<String>()
        out.add(ERR_PREFIX + "Helper process error: " + (r ?: "no answer") + " " + errorText())
        return out
    }

    override fun makeDir(path: String): Boolean = call("MKDIR\t" + Wire.enc(path)) == "B\ttrue"

    override fun startCopy(
        sources: MutableList<String>,
        destDir: String,
        mode: Int,
        callback: IProgressCallback
    ): Boolean {
        this.callback = callback
        return call("COPY\t" + Wire.encList(sources) + "\t" + Wire.enc(destDir) + "\t" + mode) == "B\ttrue"
    }

    override fun cancel() {
        send("CANCEL")
    }

    override fun getFailures(offset: Int, count: Int): MutableList<String> {
        return parseList(call("FAILS\t$offset\t$count")) ?: ArrayList()
    }
}

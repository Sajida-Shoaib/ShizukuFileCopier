package com.pikazoo.project

import java.io.File
import java.io.FileWriter
import java.io.PrintWriter
import java.io.StringWriter

/**
 * A tiny log file shared by the two processes.
 * The Shizuku service (shell user) writes it, the app (with storage access) reads it and shows it
 * when something hangs. If the file has no new lines after a bind, the service class never ran.
 * Line format: <epoch millis>|<text>
 */
object ServiceTrace {
    const val FILE_PATH = "/storage/emulated/0/PikazooProject_service.log"
    private const val MAX_LINE = 600

    /** Service side. Never throws. */
    fun write(message: String) {
        try {
            val line = message.replace('\n', ' ').replace('\r', ' ').take(MAX_LINE)
            FileWriter(File(FILE_PATH), true).use { it.write("${System.currentTimeMillis()}|$line\n") }
        } catch (e: Throwable) {
            // Nothing else to do: this is the last-resort log.
        }
    }

    /** Service side. Writes the exception type, message and the first stack frames. */
    fun writeError(message: String, t: Throwable) {
        val sw = StringWriter()
        t.printStackTrace(PrintWriter(sw))
        write("$message: ${sw.toString().take(MAX_LINE * 2)}")
    }

    /** App side. Removes the old file so a new attempt starts clean. Failure is fine. */
    fun clear() {
        try {
            File(FILE_PATH).delete()
        } catch (e: Throwable) {
        }
    }

    /** App side. Returns the lines written at or after [sinceMs], or an explanation why it cannot. */
    fun readSince(sinceMs: Long): List<String> =
        try {
            val f = File(FILE_PATH)
            if (!f.exists()) {
                emptyList()
            } else {
                f.readLines().mapNotNull { raw ->
                    val i = raw.indexOf('|')
                    val ts = if (i > 0) raw.substring(0, i).toLongOrNull() else null
                    if (ts != null && ts >= sinceMs - 1000L) "+${ts - sinceMs}ms ${raw.substring(i + 1)}" else null
                }
            }
        } catch (e: Throwable) {
            listOf("cannot read the service log: ${e.javaClass.simpleName} ${e.message ?: ""}")
        }
}

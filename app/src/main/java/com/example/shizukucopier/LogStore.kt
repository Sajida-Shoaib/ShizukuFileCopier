package com.example.shizukucopier

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object LogStore {
    private fun file(c: Context) = File(c.filesDir, "last_failures.txt")

    fun saveFailures(c: Context, lines: List<String>) {
        try {
            file(c).writeText(lines.joinToString("\n"))
        } catch (e: Exception) {
        }
    }

    fun readFailures(c: Context): List<String> {
        return try {
            val f = file(c)
            if (f.exists()) f.readLines().filter { it.isNotBlank() } else emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun fullLog(c: Context): String {
        val df = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val t = Prefs.resTime(c)
        val sb = StringBuilder()
        sb.append("PBC Copier log\n")
        sb.append(Guard.credit()).append('\n')
        sb.append("Time: ").append(if (t == 0L) "-" else df.format(Date(t))).append('\n')
        sb.append("Destination: ").append(Prefs.resDest(c)).append('\n')
        sb.append("Copied OK: ").append(Prefs.resCopied(c)).append('\n')
        sb.append("Skipped: ").append(Prefs.resSkipped(c)).append('\n')
        sb.append("Failed: ").append(Prefs.resFailed(c)).append('\n')
        sb.append("Cancelled: ").append(Prefs.resCancelled(c)).append("\n\n")
        sb.append("Failed / skipped files:\n")
        for (l in readFailures(c)) sb.append(l).append('\n')
        return sb.toString()
    }
}

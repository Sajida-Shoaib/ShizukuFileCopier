package com.example.shizukucopier

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    const val ROOT = "/storage/emulated/0"
    const val DEFAULT_DEST = "/storage/emulated/0/Download/Backup"

    private fun sp(c: Context): SharedPreferences =
        c.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun getDest(c: Context): String = sp(c).getString("dest", DEFAULT_DEST) ?: DEFAULT_DEST
    fun setDest(c: Context, v: String) = sp(c).edit().putString("dest", v).apply()

    fun getMode(c: Context): Int = sp(c).getInt("mode", MODE_KEEP_BOTH)
    fun setMode(c: Context, v: Int) = sp(c).edit().putInt("mode", v).apply()

    fun getLastPath(c: Context): String = sp(c).getString("last_path", ROOT) ?: ROOT
    fun setLastPath(c: Context, v: String) = sp(c).edit().putString("last_path", v).apply()

    // ---- result of the last copy ----
    fun saveResult(c: Context, copied: Int, skipped: Int, failed: Int, cancelled: Boolean, dest: String) {
        sp(c).edit()
            .putInt("res_copied", copied)
            .putInt("res_skipped", skipped)
            .putInt("res_failed", failed)
            .putBoolean("res_cancelled", cancelled)
            .putString("res_dest", dest)
            .putLong("res_time", System.currentTimeMillis())
            .apply()
    }

    fun resCopied(c: Context) = sp(c).getInt("res_copied", 0)
    fun resSkipped(c: Context) = sp(c).getInt("res_skipped", 0)
    fun resFailed(c: Context) = sp(c).getInt("res_failed", 0)
    fun resCancelled(c: Context) = sp(c).getBoolean("res_cancelled", false)
    fun resDest(c: Context): String = sp(c).getString("res_dest", "") ?: ""
    fun resTime(c: Context) = sp(c).getLong("res_time", 0L)
}

package com.example.shizukucopier

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.widget.Toast
import java.security.MessageDigest

/**
 * Credit + Telegram handle. Nothing here is stored as readable text:
 * everything is encrypted and checked with a SHA-256 hash at runtime.
 * If someone edits the credit or the handle, the app shows a warning and closes.
 */
object Guard {

    const val PBC = "PBC"

    private val K = intArrayOf(90, 195, 23, 142, 66, 241, 105, 180, 45, 144, 123, 230, 51)
    private val A = intArrayOf(29, 181, 27, 161, 128, 9, 231, 27, 147, 220, 11, 227)
    private val B = intArrayOf(30, 151, 55, 142, 168, 39, 146, 116, 134, 235, 42, 223, 47, 178, 27, 162, 67, 116, 132, 109, 142, 244, 96, 241, 70, 114, 54, 221, 49, 93)
    private val X = intArrayOf(56, 131, 51, 218, 245, 106, 206, 98, 176, 183, 34, 138, 43, 241, 27, 174, 77, 49, 166, 4, 163, 222, 20, 153, 109, 88, 19, 182, 24, 96, 143, 8, 182, 128, 61, 237, 33, 83, 241, 254, 126, 136, 162, 76, 157, 117, 24, 166, 114, 235, 193, 52, 49, 130, 228, 9, 184, 42, 84, 173, 86, 207, 195, 119)
    private val Y = intArrayOf(110, 209, 55, 216, 247, 53, 201, 101, 228, 191, 127, 138, 122, 241, 28, 251, 79, 103, 160, 11, 243, 134, 71, 154, 106, 89, 18, 187, 73, 98, 217, 0, 187, 214, 62, 228, 43, 83, 161, 251, 36, 140, 166, 77, 155, 42, 25, 166, 126, 238, 194, 54, 49, 131, 183, 11, 184, 42, 81, 169, 2, 204, 202, 47)

    private val main = Handler(Looper.getMainLooper())

    private fun dec(a: IntArray): String {
        val b = ByteArray(a.size)
        for (i in a.indices) b[i] = (a[i] xor K[i % K.size] xor ((i * 31 + 7) and 0xFF)).toByte()
        return String(b, Charsets.UTF_8)
    }

    private fun sha(s: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder()
        for (x in d) sb.append(String.format("%02x", x))
        return sb.toString()
    }

    fun handle(): String = dec(A)

    fun credit(): String = dec(B)

    fun valid(): Boolean {
        return try {
            val h = dec(A)
            val c = dec(B)
            sha(h) == dec(X) && sha(c) == dec(Y) && c.endsWith(h) && h.startsWith("@")
        } catch (t: Throwable) {
            false
        }
    }

    /** True when everything is original. When not, a warning is shown and the app closes. */
    fun check(ctx: Context): Boolean {
        if (valid()) return true
        val app = ctx.applicationContext
        main.post {
            Toast.makeText(app, "Modified app detected. Please use the original build.", Toast.LENGTH_LONG).show()
        }
        main.postDelayed({ Process.killProcess(Process.myPid()) }, 1800L)
        return false
    }

    /** Credit toast. Shown on launch, when copy starts, when copy ends. */
    fun toast(ctx: Context) {
        if (!check(ctx)) return
        val app = ctx.applicationContext
        val text = credit()
        main.post { Toast.makeText(app, text, Toast.LENGTH_LONG).show() }
    }

    /** Download/#VARIANT 4.7 PBC COPIER @handle */
    fun folderName(): String = "#" + BuildConfig.VARIANT + " 4.7 PBC COPIER " + handle()

    fun openTelegram(ctx: Context) {
        if (!check(ctx)) return
        val name = handle().substring(1)
        try {
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=" + name))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            try {
                ctx.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/" + name))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (e2: Exception) {
                Toast.makeText(ctx.applicationContext, credit(), Toast.LENGTH_LONG).show()
            }
        }
    }
}

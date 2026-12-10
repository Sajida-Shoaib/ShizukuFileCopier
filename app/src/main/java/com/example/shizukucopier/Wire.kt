package com.example.shizukucopier

import java.net.URLDecoder
import java.net.URLEncoder

/** Tiny text format used between the app and its helper process (fallback mode). */
object Wire {
    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    fun dec(s: String): String = URLDecoder.decode(s, "UTF-8")

    fun encList(l: List<String>): String = l.joinToString(",") { enc(it) }

    fun decList(s: String): MutableList<String> {
        val out = ArrayList<String>()
        if (s.isEmpty()) return out
        for (part in s.split(",")) out.add(dec(part))
        return out
    }
}

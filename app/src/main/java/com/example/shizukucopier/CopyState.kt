package com.example.shizukucopier

import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArrayList

/** Live state of the running copy. Written by CopyService, read by ProgressActivity. */
object CopyState {
    @Volatile var running = false
    @Volatile var scanning = false
    @Volatile var total = 0
    @Volatile var done = 0
    @Volatile var current = ""
    @Volatile var bytes = 0L
    @Volatile var bytesTotal = 0L
    @Volatile var startTime = 0L
    @Volatile var dest = ""

    private val handler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    fun begin(destination: String) {
        running = true
        scanning = true
        total = 0
        done = 0
        current = ""
        bytes = 0L
        bytesTotal = 0L
        startTime = System.currentTimeMillis()
        dest = destination
        notifyChanged()
    }

    fun addListener(l: () -> Unit) {
        listeners.add(l)
    }

    fun removeListener(l: () -> Unit) {
        listeners.remove(l)
    }

    fun notifyChanged() {
        handler.post { for (l in listeners) l() }
    }
}

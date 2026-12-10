package com.example.shizukucopier

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import rikka.shizuku.Shizuku
import java.util.concurrent.CopyOnWriteArrayList

/**
 * One place that talks to Shizuku and keeps the connection to the privileged file service.
 *
 * Plan A: Shizuku "user service" (the normal way).
 * Plan B: if Plan A does not connect within 5 seconds, start our own helper process
 *         through Shizuku (app_process) and talk to it over stdin/stdout.
 */
object ServiceBridge {

    @Volatile
    var service: IFileService? = null
        private set

    private class Waiter(val ok: (IFileService) -> Unit, val fail: () -> Unit)

    private var binding = false
    private var bindStarted = 0L
    private var pkg = ""
    private lateinit var appContext: Context

    @Volatile
    private var userServiceUp = false

    /** Local mode: copy inside this app's own process (no Shizuku). Used when the app has the game's package name. */
    @Volatile
    var localMode = false
        private set

    fun useLocal() {
        localMode = true
        service = FileService()
    }

    fun useShizuku() {
        if (localMode) {
            localMode = false
            service = null
        }
    }

    @Volatile
    private var fallbackStarted = false

    @Volatile
    private var helper: ProcessFileService? = null

    private val main = Handler(Looper.getMainLooper())
    private val waiters = CopyOnWriteArrayList<Waiter>()
    private val events = CopyOnWriteArrayList<String>()

    private val args: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(ComponentName(pkg, FileService::class.java.name))
            .daemon(false)
            .processNameSuffix("fileservice")
            .debuggable(false)
            .version(1)
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            binding = false
            if (binder != null && binder.pingBinder()) {
                userServiceUp = true
                log("Shizuku user service connected")
                deliver(IFileService.Stub.asInterface(binder))
            } else {
                log("Shizuku user service gave a dead binder")
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            log("Shizuku user service disconnected")
            userServiceUp = false
            binding = false
            if (helper == null || service !== helper) service = null
        }
    }

    fun init(context: Context) {
        appContext = context.applicationContext
        pkg = context.packageName
        Shizuku.addBinderDeadListener {
            log("Shizuku binder died")
            if (!localMode) service = null
            binding = false
            userServiceUp = false
        }
        Shizuku.addBinderReceivedListenerSticky { bind() }
    }

    fun log(msg: String) {
        events.add(msg)
        while (events.size > 30) events.removeAt(0)
    }

    /** Text shown on screen when something does not work. */
    fun diagnostics(): String {
        val sb = StringBuilder()
        sb.append("Shizuku running: ").append(isRunning()).append('\n')
        sb.append("Permission: ").append(hasPermission()).append('\n')
        sb.append("User service: ").append(if (userServiceUp) "connected" else "not connected").append('\n')
        sb.append("Helper process: ").append(if (helper?.alive == true) "connected" else "not connected").append('\n')
        val h = helper
        if (h != null && h.errorText().isNotEmpty()) sb.append("Helper errors: ").append(h.errorText()).append('\n')
        sb.append("Log:\n")
        for (e in events.takeLast(12)) sb.append("- ").append(e).append('\n')
        return sb.toString()
    }

    fun isRunning(): Boolean = try {
        Shizuku.pingBinder()
    } catch (t: Throwable) {
        false
    }

    fun hasPermission(): Boolean = try {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (t: Throwable) {
        false
    }

    fun canBind(): Boolean = isRunning() && hasPermission()

    private fun deliver(s: IFileService) {
        service = s
        for (w in waiters.toList()) {
            if (waiters.remove(w)) w.ok(s)
        }
    }

    /** Call on the main thread. Safe to call many times. */
    fun bind() {
        if (service != null) return
        if (!canBind()) {
            log("bind skipped: Shizuku not running or permission missing")
            return
        }
        if (binding) {
            // A bind that never finishes: after 8 seconds throw it away and try again.
            if (System.currentTimeMillis() - bindStarted < 8000L) return
            try {
                Shizuku.unbindUserService(args, connection, true)
            } catch (t: Throwable) {
            }
            binding = false
        }
        binding = true
        bindStarted = System.currentTimeMillis()
        log("bindUserService called")
        try {
            Shizuku.bindUserService(args, connection)
        } catch (t: Throwable) {
            binding = false
            log("bindUserService failed: $t")
            startFallback()
            return
        }
        main.postDelayed({
            if (service == null) {
                log("User service did not connect in 5 seconds")
                startFallback()
            }
        }, 5000L)
    }

    /** Plan B: start our own helper process through Shizuku. */
    private fun startFallback() {
        synchronized(this) {
            if (fallbackStarted || service != null) return
            fallbackStarted = true
        }
        Thread {
            try {
                log("Starting helper process")
                val apk = appContext.applicationInfo.sourceDir
                val m = Shizuku::class.java.getDeclaredMethod(
                    "newProcess",
                    Array<String>::class.java,
                    Array<String>::class.java,
                    String::class.java
                )
                m.isAccessible = true
                val cmd = arrayOf(
                    "/system/bin/app_process",
                    "-Djava.class.path=$apk",
                    "/system/bin",
                    "--nice-name=shizukucopier_helper",
                    "com.example.shizukucopier.ShellMain"
                )
                val proc = m.invoke(null, cmd, null, null) as Process
                val svc = ProcessFileService(proc)
                if (svc.ping()) {
                    helper = svc
                    log("Helper process connected")
                    main.post { deliver(svc) }
                } else {
                    log("Helper process did not answer. " + svc.errorText())
                    fallbackStarted = false
                }
            } catch (t: Throwable) {
                log("Helper process failed: $t")
                fallbackStarted = false
            }
        }.start()
    }

    fun helperDied(h: ProcessFileService) {
        log("Helper process ended. " + h.errorText())
        if (service === h) service = null
        if (helper === h) helper = null
        fallbackStarted = false
    }

    /** Runs ok() when the privileged service is ready, or fail() after the timeout. */
    fun whenReady(ok: (IFileService) -> Unit, fail: () -> Unit, timeoutMs: Long = 25000L) {
        val s = service
        if (s != null) {
            ok(s)
            return
        }
        val w = Waiter(ok, fail)
        waiters.add(w)
        main.post { bind() }
        main.postDelayed({
            if (waiters.remove(w)) w.fail()
        }, timeoutMs)
    }
}

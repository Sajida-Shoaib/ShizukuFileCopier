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

/** One place that talks to Shizuku and keeps the connection to the privileged FileService. */
object ServiceBridge {

    @Volatile
    var service: IFileService? = null
        private set

    private class Waiter(val ok: (IFileService) -> Unit, val fail: () -> Unit)

    private var binding = false
    private var pkg = ""
    private val main = Handler(Looper.getMainLooper())
    private val waiters = CopyOnWriteArrayList<Waiter>()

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
                val s = IFileService.Stub.asInterface(binder)
                service = s
                for (w in waiters.toList()) {
                    if (waiters.remove(w)) w.ok(s)
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            binding = false
        }
    }

    fun init(context: Context) {
        pkg = context.packageName
        Shizuku.addBinderDeadListener {
            service = null
            binding = false
        }
        Shizuku.addBinderReceivedListenerSticky { bind() }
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

    /** Call on the main thread. Safe to call many times. */
    fun bind() {
        if (service != null || binding) return
        if (!canBind()) return
        binding = true
        try {
            Shizuku.bindUserService(args, connection)
        } catch (t: Throwable) {
            binding = false
        }
    }

    /** Runs ok() when the privileged service is ready, or fail() after the timeout. */
    fun whenReady(ok: (IFileService) -> Unit, fail: () -> Unit, timeoutMs: Long = 15000L) {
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

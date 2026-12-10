package com.example.shizukucopier

/**
 * Local copy engine. The app runs under the game's own user id (same package name),
 * so the copy runs inside this process. No Shizuku, no root.
 */
object ServiceBridge {

    @Volatile
    var service: IFileService? = null
        private set

    fun useLocal() {
        service = FileService()
    }

    /** Runs ok() when the engine is ready, otherwise fail(). */
    fun whenReady(ok: (IFileService) -> Unit, fail: () -> Unit, timeoutMs: Long = 0L) {
        val s = service
        if (s != null) ok(s) else fail()
    }
}

package com.example.shizukucopier

import java.io.BufferedReader
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.PrintStream

/**
 * Entry point of the helper process. The app starts it through Shizuku with app_process,
 * so it runs with shell/root permission. It reads one command per line from stdin and
 * answers on stdout. This is only used when the normal Shizuku user service does not start.
 */
class ShellMain {
    companion object {
        @JvmStatic
        fun main(args: Array<String>) {
            val out = PrintStream(FileOutputStream(FileDescriptor.out), false, "UTF-8")
            val input = BufferedReader(InputStreamReader(System.`in`, "UTF-8"))
            val svc = FileService()
            val lock = Any()

            fun send(line: String) {
                synchronized(lock) {
                    out.print(line)
                    out.print('\n')
                    out.flush()
                }
            }

            val cb = object : IProgressCallback.Stub() {
                override fun onProgress(
                    scanning: Boolean,
                    total: Int,
                    done: Int,
                    current: String,
                    bytesCopied: Long,
                    bytesTotal: Long
                ) {
                    send("P\t$scanning\t$total\t$done\t$bytesCopied\t$bytesTotal\t" + Wire.enc(current))
                }

                override fun onFinished(copied: Int, skipped: Int, failed: Int, cancelled: Boolean) {
                    send("D\t$copied\t$skipped\t$failed\t$cancelled")
                }
            }

            while (true) {
                val line = input.readLine() ?: break
                val p = line.split("\t")
                try {
                    when (p[0]) {
                        "PING" -> send("B\ttrue")
                        "LIST" -> send(
                            "L\t" + Wire.encList(
                                svc.listDirectory(Wire.dec(p[1]), p[2].toInt(), p[3].toInt())
                            )
                        )
                        "MKDIR" -> send("B\t" + svc.makeDir(Wire.dec(p[1])))
                        "COPY" -> send(
                            "B\t" + svc.startCopy(Wire.decList(p[1]), Wire.dec(p[2]), p[3].toInt(), cb)
                        )
                        "CANCEL" -> svc.cancel()
                        "FAILS" -> send("L\t" + Wire.encList(svc.getFailures(p[1].toInt(), p[2].toInt())))
                        "EXIT" -> break
                        else -> send("E\t" + Wire.enc("Unknown command: " + p[0]))
                    }
                } catch (t: Throwable) {
                    send("E\t" + Wire.enc(t.toString()))
                }
            }
            System.exit(0)
        }
    }
}

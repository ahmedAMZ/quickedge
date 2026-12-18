package com.quickedge

import android.content.Context
import java.io.OutputStream

/** Keeps one root process (RootMain "daemon") alive and sends it "tap x y" lines. */
class TapInjector(private val ctx: Context) {
    private var proc: Process? = null
    private var out: OutputStream? = null

    @Synchronized
    fun start() {
        if (proc?.isAlive == true) return
        try {
            val p = ProcessBuilder("su").redirectErrorStream(true).start()
            Thread {
                try {
                    val buf = ByteArray(512)
                    while (p.inputStream.read(buf) >= 0) { /* drain */ }
                } catch (_: Exception) {}
            }.apply { isDaemon = true }.start()
            out = p.outputStream
            out!!.write(
                ("CP=\$(pm path ${ctx.packageName} | head -n 1 | cut -d: -f2); " +
                    "CLASSPATH=\$CP exec app_process /system/bin com.quickedge.RootMain daemon\n").toByteArray()
            )
            out!!.flush()
            proc = p
        } catch (_: Exception) {
            proc = null
            out = null
        }
    }

    /** True if the tap was handed to the daemon. */
    @Synchronized
    fun tap(x: Int, y: Int): Boolean {
        start()
        val o = out ?: return false
        return try {
            o.write("tap $x $y\n".toByteArray())
            o.flush()
            true
        } catch (_: Exception) {
            stop()
            false
        }
    }

    @Synchronized
    fun stop() {
        try { proc?.destroy() } catch (_: Exception) {}
        proc = null
        out = null
    }
}

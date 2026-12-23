package com.quickedge

import java.io.OutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

/** Root shell helper: one persistent `su` session for fast fire-and-forget commands. */
object Root {
    private val executor = Executors.newSingleThreadExecutor()
    private var proc: Process? = null
    private var stdin: OutputStream? = null

    private fun ensure(): Boolean {
        if (proc?.isAlive == true) return true
        return try {
            val p = ProcessBuilder("su").redirectErrorStream(true).start()
            Thread {
                try {
                    val buf = ByteArray(1024)
                    while (p.inputStream.read(buf) >= 0) { /* drain */ }
                } catch (_: Exception) {}
            }.apply { isDaemon = true }.start()
            proc = p
            stdin = p.outputStream
            true
        } catch (_: Exception) {
            false
        }
    }

    /** Fire and forget (runs on a background thread). */
    fun run(cmd: String) {
        executor.execute {
            try {
                if (ensure()) {
                    stdin!!.write("$cmd\n".toByteArray())
                    stdin!!.flush()
                }
            } catch (_: Exception) {
                proc?.destroy()
                proc = null
            }
        }
    }

    /** Blocking, returns output. Call off the main thread. */
    fun exec(cmd: String): String = try {
        val p = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor()
        out
    } catch (_: Exception) {
        ""
    }

    private var rootAt = 0L
    @Volatile private var rootOk = false

    /**
     * `su -c id` starts a new root process, so the answer is remembered: a positive answer for 5 minutes,
     * a negative one only for 3 seconds (the user may just have granted root and come back to the app).
     */
    fun hasRoot(): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        val age = now - rootAt
        if (rootAt != 0L && age < (if (rootOk) 300_000L else 3_000L)) return rootOk
        val r = exec("id -u").trim() == "0"
        rootOk = r
        rootAt = now
        return r
    }
}

/** Persistent su session for request/response style queries (e.g. polling dumpsys cheaply). */
class RootSession {
    private val p: Process = ProcessBuilder("su").redirectErrorStream(true).start()
    private val w = p.outputStream
    private val r = p.inputStream.bufferedReader()

    @Synchronized
    fun query(cmd: String): String {
        w.write("$cmd\necho __QE_END__\n".toByteArray())
        w.flush()
        val sb = StringBuilder()
        while (true) {
            val line = r.readLine() ?: throw java.io.IOException("su closed")
            if (line.trim() == "__QE_END__") break
            sb.append(line).append('\n')
        }
        return sb.toString()
    }

    fun close() {
        try { p.destroy() } catch (_: Exception) {}
    }
}

/**
 * "Latest value wins" shell for the brightness slider. Each command is waited for, and only the newest
 * one that arrived meanwhile runs next, so a drag never piles up a backlog of stale values (and never
 * delays gesture actions, which use the Root shell).
 */
object BrightnessShell {
    private val executor = Executors.newSingleThreadExecutor()
    private val latest = AtomicReference<String?>()
    private var session: RootSession? = null

    fun send(cmd: String) {
        // a task is already queued when the slot is taken: replacing the command is enough
        if (latest.getAndSet(cmd) != null) return
        executor.execute {
            val c = latest.getAndSet(null) ?: return@execute
            try {
                val s = session ?: RootSession().also { session = it }
                s.query("{ $c; } >/dev/null 2>&1")
            } catch (_: Exception) {
                session?.close()
                session = null
                Root.run(c)
            }
        }
    }
}

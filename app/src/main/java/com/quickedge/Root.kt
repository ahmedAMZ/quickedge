package com.quickedge

import android.os.SystemClock
import java.io.BufferedReader
import java.io.OutputStream
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** One shared timer: kills a root process that does not answer in time, and closes idle root shells. */
internal object RootWatchdog {
    private val timer = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "qe-watchdog").apply { isDaemon = true }
    }

    fun after(ms: Long, block: () -> Unit): ScheduledFuture<*> = timer.schedule(block, ms, TimeUnit.MILLISECONDS)
}

/**
 * Root shell helper: one persistent `su` session for fast fire-and-forget commands.
 * The shell is closed after a minute without commands and started again when the next one comes, so an
 * unused app does not keep a root process alive.
 */
object Root {
    private const val IDLE_MS = 60_000L

    private val executor = Executors.newSingleThreadExecutor()
    private var proc: Process? = null
    private var stdin: OutputStream? = null
    private var lastRun = 0L
    private var idle: ScheduledFuture<*>? = null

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

    /** Opens the shell ahead of time, so the command that follows does not wait for `su` to start. */
    fun warm() {
        executor.execute {
            if (ensure()) {
                lastRun = SystemClock.elapsedRealtime()
                scheduleIdle()
            }
        }
    }

    /** Fire and forget (runs on a background thread). */
    fun run(cmd: String) {
        executor.execute {
            try {
                if (ensure()) {
                    stdin!!.write("$cmd\n".toByteArray())
                    stdin!!.flush()
                    lastRun = SystemClock.elapsedRealtime()
                    scheduleIdle()
                }
            } catch (_: Exception) {
                closeShell()
            }
        }
    }

    // both run on the executor thread, so they never race with run()
    private fun scheduleIdle() {
        idle?.cancel(false)
        idle = RootWatchdog.after(IDLE_MS) {
            executor.execute { if (SystemClock.elapsedRealtime() - lastRun >= IDLE_MS - 500) closeShell() }
        }
    }

    private fun closeShell() {
        try { proc?.destroy() } catch (_: Exception) {}
        proc = null
        stdin = null
    }

    /** Closes the shell (queued after the commands already sent). */
    fun close() { executor.execute { closeShell() } }

    /**
     * Blocking, returns output. Call off the main thread. A command that does not finish within
     * [timeoutMs] is killed instead of blocking the caller forever.
     */
    fun exec(cmd: String, timeoutMs: Long = 8_000L): String = try {
        val p = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
        val dog = RootWatchdog.after(timeoutMs) { try { p.destroy() } catch (_: Exception) {} }
        val out = try { p.inputStream.bufferedReader().readText() } finally { dog.cancel(false) }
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
        val now = SystemClock.elapsedRealtime()
        val age = now - rootAt
        if (rootAt != 0L && age < (if (rootOk) 300_000L else 3_000L)) return rootOk
        val r = exec("id -u").trim() == "0"
        rootOk = r
        rootAt = now
        return r
    }
}

/**
 * Persistent su session for request/response style queries (e.g. polling dumpsys cheaply).
 * It starts on the first query, ends after [idleMs] without one (and starts again by itself), and a query
 * that does not answer within its timeout kills the shell and throws instead of blocking forever.
 */
class RootSession(private val idleMs: Long = 60_000L) {
    private var p: Process? = null
    private var w: OutputStream? = null
    private var r: BufferedReader? = null
    private var last = 0L
    private var idle: ScheduledFuture<*>? = null

    private fun ensure() {
        if (p?.isAlive == true) return
        val np = ProcessBuilder("su").redirectErrorStream(true).start()
        p = np
        w = np.outputStream
        r = np.inputStream.bufferedReader()
    }

    @Synchronized
    fun query(cmd: String, timeoutMs: Long = 4_000L): String {
        ensure()
        val proc = p!!
        val dog = RootWatchdog.after(timeoutMs) { try { proc.destroy() } catch (_: Exception) {} }
        try {
            w!!.write("$cmd\necho __QE_END__\n".toByteArray())
            w!!.flush()
            val sb = StringBuilder()
            while (true) {
                val line = r!!.readLine() ?: throw java.io.IOException("su closed")
                if (line.trim() == "__QE_END__") break
                sb.append(line).append('\n')
            }
            return sb.toString()
        } catch (e: Exception) {
            closeLocked() // hung or dead: the next query starts a fresh shell
            throw e
        } finally {
            dog.cancel(false)
            last = SystemClock.elapsedRealtime()
            scheduleIdleLocked()
        }
    }

    private fun scheduleIdleLocked() {
        idle?.cancel(false)
        idle = RootWatchdog.after(idleMs) {
            synchronized(this) {
                if (SystemClock.elapsedRealtime() - last >= idleMs - 500) closeLocked()
            }
        }
    }

    private fun closeLocked() {
        idle?.cancel(false)
        try { p?.destroy() } catch (_: Exception) {}
        p = null
        w = null
        r = null
    }

    @Synchronized
    fun close() = closeLocked()
}

/**
 * "Latest value wins" shell for the brightness slider. Each command is waited for, and only the newest
 * one that arrived meanwhile runs next, so a drag never piles up a backlog of stale values (and never
 * delays gesture actions, which use the Root shell).
 */
object BrightnessShell {
    private val executor = Executors.newSingleThreadExecutor()
    private val latest = AtomicReference<String?>()
    private val session = RootSession()

    fun send(cmd: String) {
        // a task is already queued when the slot is taken: replacing the command is enough
        if (latest.getAndSet(cmd) != null) return
        executor.execute {
            val c = latest.getAndSet(null) ?: return@execute
            try {
                session.query("{ $c; } >/dev/null 2>&1")
            } catch (_: Exception) {
                Root.run(c)
            }
        }
    }

    fun close() = session.close()
}

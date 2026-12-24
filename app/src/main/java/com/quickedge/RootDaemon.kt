package com.quickedge

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.OutputStream
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * The one resident root helper (RootMain "daemon") that injects taps and key presses.
 *  - It is started on demand and ends itself after 2 minutes without a command, so it costs no memory
 *    while the phone is not being used through Quick Edge.
 *  - Every command is acknowledged ("ok"): callers know when the event was really injected.
 *  - If it cannot be used, callers fall back to the plain `input` shell command.
 * All blocking calls must run on [execute] (a single background thread), never on the main thread.
 */
object RootDaemon {
    /** The daemon quits after 120 s idle; a helper idle for longer than this is replaced, never written to. */
    private const val IDLE_RESTART_MS = 105_000L

    private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "qe-daemon").apply { isDaemon = true } }
    private val lines = LinkedBlockingQueue<String>()
    private var proc: Process? = null
    private var out: OutputStream? = null
    private var ready = false
    private var lastUse = 0L

    fun execute(block: () -> Unit) { executor.execute(block) }

    @Synchronized
    private fun startLocked(ctx: Context): Boolean {
        return try {
            val p = ProcessBuilder("su").redirectErrorStream(true).start()
            lines.clear()
            Thread {
                try {
                    p.inputStream.bufferedReader().forEachLine {
                        lines.offer(it)
                        while (lines.size > 64) lines.poll() // never grow if something prints a lot
                    }
                } catch (_: Exception) {}
            }.apply { isDaemon = true }.start()
            out = p.outputStream
            out!!.write(
                ("CP=\$(pm path ${ctx.packageName} | head -n 1 | cut -d: -f2); " +
                    "CLASSPATH=\$CP exec app_process /system/bin com.quickedge.RootMain daemon\n").toByteArray()
            )
            out!!.flush()
            proc = p
            ready = false
            lastUse = SystemClock.elapsedRealtime()
            true
        } catch (_: Exception) {
            proc = null
            out = null
            false
        }
    }

    @Synchronized
    private fun stopLocked() {
        try { proc?.destroy() } catch (_: Exception) {}
        proc = null
        out = null
        ready = false
    }

    @Synchronized
    fun stop() = stopLocked()

    private fun waitFor(token: String, timeoutMs: Long): Boolean {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (true) {
            val left = end - SystemClock.elapsedRealtime()
            if (left <= 0) return false
            val l = lines.poll(left, TimeUnit.MILLISECONDS) ?: return false
            if (l.trim() == token) return true
        }
    }

    /** Sends one command line and waits for its "ok". Returns false if the daemon could not do it. */
    @Synchronized
    private fun request(ctx: Context, line: String): Boolean {
        if (!Privileges.root) return false
        val now = SystemClock.elapsedRealtime()
        if (proc?.isAlive == true && now - lastUse > IDLE_RESTART_MS) stopLocked() // it is about to quit by itself
        if (proc?.isAlive != true && !startLocked(ctx)) return false
        if (!ready) {
            if (!waitFor("ready", 4000)) { stopLocked(); return false }
            ready = true
        }
        val o = out ?: return false
        return try {
            lines.clear()
            o.write((line + "\n").toByteArray())
            o.flush()
            val ok = waitFor("ok", 1500)
            lastUse = SystemClock.elapsedRealtime()
            ok
        } catch (_: Exception) {
            stopLocked()
            false
        }
    }

    /** Blocking. True once the tap was injected. */
    fun tap(ctx: Context, x: Int, y: Int): Boolean = request(ctx, "tap $x $y")

    /** Blocking. True once the key press was injected. */
    fun key(ctx: Context, code: Int): Boolean = request(ctx, "key $code")

    /**
     * Presses [codes] one after the other ([gapMs] apart) after [delayMs], off the main thread.
     * If the daemon cannot do it, [fallbackShell] (the equivalent `input keyevent ...`) is run instead.
     */
    fun keys(ctx: Context, codes: IntArray, gapMs: Long, delayMs: Long, fallbackShell: String) {
        val app = ctx.applicationContext
        val job = Runnable {
            execute {
                var ok = true
                for ((i, c) in codes.withIndex()) {
                    if (i > 0 && gapMs > 0) Thread.sleep(gapMs)
                    if (!key(app, c)) { ok = false; break }
                }
                if (!ok) Root.run(fallbackShell)
            }
        }
        if (delayMs > 0) Handler(Looper.getMainLooper()).postDelayed(job, delayMs) else job.run()
    }
}

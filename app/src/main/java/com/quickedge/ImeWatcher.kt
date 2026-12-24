package com.quickedge

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock

/**
 * Keyboard detection only answers "open or not": no frame/size parsing, so floating, split and
 * one-handed keyboards count too. Once open, the strips shrink (see Geometry.layout).
 *
 * Performance: there is no cheap "keyboard changed" event for a root process, so the check is driven by
 * TOUCH activity instead of a timer. A silent `getevent` stream tells us when the user touches the screen;
 * we look only after the finger has been idle for a moment (never while typing or scrolling), a couple of
 * times per touch burst, plus one slow safety check every 10 s. Idle screen = zero checks.
 * Never `dumpsys input_method` (it asks the keyboard app to dump itself and caused typing lag): only the
 * window manager's InputMethod window is read, on a background thread, in a `nice`d process.
 */
object ImeParser {
    fun hasImeWindow(out: String) = out.contains("Window{") || out.contains("Window #")

    fun windowOpen(out: String): Boolean {
        if (!hasImeWindow(out)) return false
        val surface = out.contains("mHasSurface=true")
        return out.contains("isReadyForDisplay()=true") || out.contains("isVisible=true") ||
            out.contains("isOnScreen=true") || (surface && out.contains("mViewVisibility=0x0"))
    }

    fun insetsOpen(out: String): Boolean =
        out.lines().any { it.contains("visible=true") || it.contains("mVisible=true") }
}

class ImeWatcher(private val ctx: Context, private val onChange: () -> Unit) {
    companion object {
        /** `nice` lowers the priority of the dumpsys process when the device has it. */
        const val CMD_WIN =
            "N=; command -v nice >/dev/null && N='nice -n 19'; \$N dumpsys window InputMethod | head -n 90"
        const val CMD_INS = "dumpsys window | grep -iE 'type=ime|ITYPE_IME'"

        private const val SETTLE_CLOSED_MS = 300L   // keyboard closed: look shortly after the finger lifts
        private const val FOLLOW_UP_MS = 800L       // ...and once more, slow keyboards need a moment
        private const val SETTLE_OPEN_MS = 1000L    // keyboard open: only after typing paused for a second
        private const val MIN_GAP_MS = 600L
        private const val SAFETY_MS = 10_000L       // slow safety net
        private const val FALLBACK_MS = 1500L       // only if getevent does not work on this device

        /** Diagnostics: how many touch bursts the getevent stream reported. */
        @Volatile var touchBursts = 0L

        /** One-shot diagnostics for the settings screen (blocking, run off the main thread). */
        fun testOnce(ctx: Context): String {
            val win = Root.exec(CMD_WIN)
            val sb = StringBuilder()
            sb.append("window query: ").append(
                if (!ImeParser.hasImeWindow(win)) "no IME window (keyboard never opened yet?)"
                else if (ImeParser.windowOpen(win)) "keyboard OPEN" else "keyboard closed"
            ).append('\n')
            sb.append("touch stream bursts seen: ").append(touchBursts)
                .append(if (touchBursts == 0L) "  (0 = getevent not working, slow polling is used)\n" else "\n")
            if (!ImeParser.hasImeWindow(win)) {
                val ins = Root.exec(CMD_INS)
                sb.append("insets query: ").append(if (ImeParser.insetsOpen(ins)) "keyboard OPEN" else "keyboard closed")
                    .append("\n--- insets raw ---\n").append(ins.take(600)).append('\n')
            }
            sb.append("--- window raw ---\n").append(win.take(900))
            if (win.isBlank()) sb.append("(empty: is root granted?)")
            return sb.toString()
        }
    }

    private val thread = HandlerThread("qe-ime", Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
    private val h = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    private var session: RootSession? = null
    private var touchProc: java.lang.Process? = null
    @Volatile private var running = false
    @Volatile private var fallback = false
    private var lastPoll = 0L
    private var startedAt = 0L

    private val settleRun = Runnable { settle() }
    private val followRun = Runnable { poll() }
    private val safetyRun = object : Runnable {
        override fun run() {
            if (!running) return
            if (!fallback && touchBursts == 0L && SystemClock.uptimeMillis() - startedAt > 30_000) fallback = true
            poll()
            h.postDelayed(this, if (fallback) FALLBACK_MS else SAFETY_MS)
        }
    }

    fun start() {
        running = true
        startedAt = SystemClock.uptimeMillis()
        startTouchStream()
        h.post(safetyRun)
    }

    fun stop() {
        running = false
        h.removeCallbacksAndMessages(null)
        try { touchProc?.destroy() } catch (_: Exception) {}
        touchProc = null
        session?.close()
        session = null
        thread.quitSafely()
        Geometry.imeTop = -1
    }

    /** Silent getevent stream: we never parse it, any data just means "the user touched something". */
    private fun startTouchStream() {
        try {
            val p = ProcessBuilder("su").redirectErrorStream(true).start()
            touchProc = p
            p.outputStream.apply {
                // listen to the touchscreen only (the other input devices would just add noise); all devices if none found
                write(
                    ("D=\$(for d in /dev/input/event*; do getevent -lp \$d 2>/dev/null | grep -q ABS_MT_POSITION_X && echo \$d; done); " +
                        "N=; command -v nice >/dev/null && N='nice -n 19'; exec \$N getevent -q \$D\n").toByteArray()
                )
                flush()
            }
            Thread {
                try {
                    val buf = ByteArray(4096)
                    val ins = p.inputStream
                    while (running) {
                        if (ins.read(buf) < 0) break
                        onTouch()
                        // events pile up in the pipe meanwhile: waking up 40 times a second is plenty
                        Thread.sleep(25)
                    }
                } catch (_: Exception) {}
                if (running) { fallback = true; h.removeCallbacks(safetyRun); h.post(safetyRun) }
            }.apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
        } catch (_: Exception) {
            fallback = true
        }
    }

    private fun onTouch() {
        touchBursts++
        h.removeCallbacks(settleRun)
        h.postDelayed(settleRun, if (Geometry.imeTop > 0) SETTLE_OPEN_MS else SETTLE_CLOSED_MS)
    }

    private fun settle() {
        if (!running) return
        val wait = MIN_GAP_MS - (SystemClock.uptimeMillis() - lastPoll)
        if (wait > 0) { h.postDelayed(settleRun, wait); return }
        poll()
        if (Geometry.imeTop <= 0) {
            h.removeCallbacks(followRun)
            h.postDelayed(followRun, FOLLOW_UP_MS)
        }
    }

    private fun poll() {
        val pm = ctx.getSystemService(PowerManager::class.java)
        if (!pm.isInteractive || !Privileges.root) return
        lastPoll = SystemClock.uptimeMillis()
        val open = try {
            val s = session ?: RootSession().also { session = it }
            ImeParser.windowOpen(s.query(CMD_WIN))
        } catch (_: Exception) {
            return // the query failed or timed out: keep the last known state instead of guessing "closed"
        }
        val top = if (open) 1 else -1 // only "open or not" matters: the strip shrinks to a fixed height
        if (top != Geometry.imeTop) {
            Geometry.imeTop = top
            main.post(onChange)
        }
    }
}

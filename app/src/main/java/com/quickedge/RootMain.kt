package com.quickedge

/**
 * Tiny helper that runs as root through app_process.
 *  - "night 0|1": calls UiModeManager.setNightModeActivated(), the same call the system Dark theme tile uses:
 *    it switches dark/light WITHOUT changing the mode, so the "Schedule" option stays enabled.
 *  - "daemon": a resident process that injects taps and key presses (see RootDaemon); it ends itself when idle.
 */
object RootMain {
    @JvmStatic
    fun main(args: Array<String>) {
        try {
            when (args.getOrNull(0)) {
                "night" -> if (!setNight(args.getOrNull(1) == "1")) System.exit(4)
                "daemon" -> daemon()
                else -> System.exit(2)
            }
            System.exit(0)
        } catch (t: Throwable) {
            System.err.println(t.toString())
            System.exit(3)
        }
    }

    private fun setNight(on: Boolean): Boolean {
        val sm = Class.forName("android.os.ServiceManager")
        val binder = sm.getMethod("getService", String::class.java).invoke(null, "uimode") as android.os.IBinder
        val stub = Class.forName("android.app.IUiModeManager\$Stub")
        val svc = stub.getMethod("asInterface", android.os.IBinder::class.java).invoke(null, binder)
        val iface = Class.forName("android.app.IUiModeManager")
        val m = iface.getMethod("setNightModeActivated", Boolean::class.javaPrimitiveType)
        return (m.invoke(svc, on) as? Boolean) ?: true
    }

    /** The daemon exits by itself after this long without a command (the app starts it again when needed). */
    private const val IDLE_MS = 120_000L
    @Volatile private var lastCmd = 0L

    /**
     * Reads one command per line from stdin and injects it straight into the input system:
     *   "tap x y"      a touch tap
     *   "key code"     a key press (down + up)
     * It prints "ready" once started and "ok" after every command, so the app knows when it was executed.
     */
    private fun daemon() {
        val inj = Injector()
        lastCmd = System.nanoTime()
        val watchdog = Thread {
            while (true) {
                try { Thread.sleep(10_000) } catch (_: InterruptedException) {}
                if (System.nanoTime() - lastCmd > IDLE_MS * 1_000_000L) System.exit(0)
            }
        }
        watchdog.isDaemon = true
        watchdog.start()
        reply("ready")
        val br = System.`in`.bufferedReader()
        while (true) {
            val line = br.readLine() ?: return
            lastCmd = System.nanoTime()
            val p = line.trim().split(' ')
            when (p.getOrNull(0)) {
                "tap" -> {
                    val x = p.getOrNull(1)?.toFloatOrNull()
                    val y = p.getOrNull(2)?.toFloatOrNull()
                    if (x != null && y != null) inj.tap(x, y)
                }
                "key" -> p.getOrNull(1)?.toIntOrNull()?.let { inj.key(it) }
            }
            reply("ok")
            lastCmd = System.nanoTime()
        }
    }

    private fun reply(s: String) {
        println(s)
        System.out.flush()
    }

    private class Injector {
        private var target: Any? = null
        private var method: java.lang.reflect.Method? = null

        init {
            for (cn in arrayOf("android.hardware.input.InputManagerGlobal", "android.hardware.input.InputManager")) {
                try {
                    val c = Class.forName(cn)
                    val inst = c.getMethod("getInstance").invoke(null)
                    val m = c.getMethod("injectInputEvent", android.view.InputEvent::class.java, Int::class.javaPrimitiveType)
                    target = inst
                    method = m
                    break
                } catch (_: Throwable) {}
            }
        }

        fun tap(x: Float, y: Float) {
            val m = method
            if (m == null) { shellTap(x, y); return }
            try {
                val t = android.os.SystemClock.uptimeMillis()
                val down = android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x, y, 0)
                down.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                m.invoke(target, down, 0)
                Thread.sleep(30)
                val up = android.view.MotionEvent.obtain(t, android.os.SystemClock.uptimeMillis(), android.view.MotionEvent.ACTION_UP, x, y, 0)
                up.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                m.invoke(target, up, 0)
                down.recycle()
                up.recycle()
            } catch (_: Throwable) {
                method = null // reflection failed on this Android version: use the slow but sure way from now on
                shellTap(x, y)
            }
        }

        /** Same event `input keyevent` sends (virtual keyboard device), without starting a Java process. */
        fun key(code: Int) {
            val m = method
            if (m == null) { shellKey(code); return }
            try {
                val t = android.os.SystemClock.uptimeMillis()
                val down = android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_DOWN, code, 0, 0, -1, 0, 0,
                    android.view.InputDevice.SOURCE_KEYBOARD)
                m.invoke(target, down, 0)
                val up = android.view.KeyEvent(t, android.os.SystemClock.uptimeMillis(), android.view.KeyEvent.ACTION_UP,
                    code, 0, 0, -1, 0, 0, android.view.InputDevice.SOURCE_KEYBOARD)
                m.invoke(target, up, 0)
            } catch (_: Throwable) {
                method = null
                shellKey(code)
            }
        }

        private fun shellKey(code: Int) {
            try {
                Runtime.getRuntime().exec(arrayOf("input", "keyevent", code.toString())).waitFor()
            } catch (_: Throwable) {}
        }

        private fun shellTap(x: Float, y: Float) {
            try {
                Runtime.getRuntime().exec(arrayOf("input", "tap", x.toInt().toString(), y.toInt().toString())).waitFor()
            } catch (_: Throwable) {}
        }
    }
}

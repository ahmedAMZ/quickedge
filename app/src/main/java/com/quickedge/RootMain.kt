package com.quickedge

/**
 * Tiny helper that runs as root through app_process (see Actions.DARK_MODE).
 * It calls UiModeManager.setNightModeActivated(), the same call the system Dark theme tile uses:
 * it switches dark/light WITHOUT changing the mode, so the "Schedule" option stays enabled.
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

    /** Reads "tap x y" lines from stdin and injects them straight into the input system. */
    private fun daemon() {
        val inj = Injector()
        val br = System.`in`.bufferedReader()
        while (true) {
            val line = br.readLine() ?: return
            val p = line.trim().split(' ')
            if (p.size >= 3 && p[0] == "tap") {
                val x = p[1].toFloatOrNull() ?: continue
                val y = p[2].toFloatOrNull() ?: continue
                inj.tap(x, y)
            }
        }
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

        private fun shellTap(x: Float, y: Float) {
            try {
                Runtime.getRuntime().exec(arrayOf("input", "tap", x.toInt().toString(), y.toInt().toString())).waitFor()
            } catch (_: Throwable) {}
        }
    }
}

package com.quickedge

/** Same gamma curve the system brightness slider uses, so dragging feels proportional. */
object Brightness {
    private const val R = 0.5f
    private const val A = 0.17883277f
    private const val B = 0.28466892f
    private const val C = 0.55991073f
    private val rx = Regex("""mScreenBrightness=([0-9]*\.?[0-9]+)""")

    /** slider position 0..1 -> linear brightness 0..1 */
    fun gammaToLinear(s: Float): Float {
        val n = s.coerceIn(0f, 1f)
        val ret = if (n <= R) (n / R) * (n / R) else kotlin.math.exp((n - C) / A) + B
        return (ret / 12f).coerceIn(0f, 1f)
    }

    /** linear brightness 0..1 -> slider position 0..1 */
    fun linearToGamma(f: Float): Float {
        val x = f.coerceIn(0f, 1f) * 12f
        val ret = if (x <= 1f) kotlin.math.sqrt(x) * R else A * kotlin.math.ln(x - B) + C
        return ret.coerceIn(0f, 1f)
    }

    private var session: RootSession? = null

    /**
     * Real current brightness (also correct while auto-brightness is on). Blocking, needs root, call off the
     * main thread. Uses one persistent root shell instead of starting a new `su` process for every read.
     */
    @Synchronized
    fun actual(): Float? {
        val cmd = "dumpsys display | grep -E 'mScreenBrightness=' | head -n 8"
        val out = try {
            val s = session ?: RootSession().also { session = it }
            s.query(cmd)
        } catch (_: Exception) {
            session?.close()
            session = null
            Root.exec(cmd)
        }
        for (m in rx.findAll(out)) {
            val v = m.groupValues[1].toFloatOrNull() ?: continue
            if (v > 0f) return if (v > 1f) (v / 255f).coerceIn(0f, 1f) else v
        }
        return null
    }

    /** Closes the root shell (called when the brightness slider leaves the screen). */
    @Synchronized
    fun release() {
        session?.close()
        session = null
    }
}

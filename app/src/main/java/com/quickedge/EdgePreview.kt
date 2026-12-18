package com.quickedge

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.WindowManager

/** Green, non-touchable preview of the edge strips shown while the user adjusts geometry. */
object EdgePreview {
    private val handler = Handler(Looper.getMainLooper())
    private val views = HashMap<Int, View>()
    private var wm: WindowManager? = null
    private var active = false
    private val hideRun = Runnable { hide() }

    fun show(ctx: Context, kb: Boolean = false) {
        Geometry.forceKb = kb
        val app = ctx.applicationContext
        if (!Settings.canDrawOverlays(app)) return
        handler.removeCallbacks(hideRun)
        val m = app.getSystemService(WindowManager::class.java)
        wm = m
        if (!active) {
            active = true
            EdgeService.suspend(true) // hide the real strips so they don't sit under the preview
        }
        var sides = (0..1).filter { Prefs.raw().getBoolean(Prefs.sideOn(it), true) }
        if (sides.isEmpty()) sides = listOf(0, 1)
        views.keys.filter { it !in sides }.toList().forEach { removeSide(it) }
        val d = app.resources.displayMetrics.density
        for (side in sides) {
            val lp = Geometry.layout(app, m, side, false)
            val existing = views[side]
            if (existing == null) {
                val v = View(app)
                v.background = GradientDrawable().apply {
                    setColor(0x6600C853)
                    setStroke((2 * d).toInt(), 0xFF00C853.toInt())
                    cornerRadius = 10 * d
                }
                try { m.addView(v, lp); views[side] = v } catch (_: Exception) {}
            } else {
                try { m.updateViewLayout(existing, lp) } catch (_: Exception) {}
            }
        }
    }

    fun hideLater(ms: Long = 1200) {
        handler.removeCallbacks(hideRun)
        handler.postDelayed(hideRun, ms)
    }

    fun hide() {
        Geometry.forceKb = false
        handler.removeCallbacks(hideRun)
        views.keys.toList().forEach { removeSide(it) }
        if (active) {
            active = false
            EdgeService.suspend(false)
        }
    }

    private fun removeSide(side: Int) {
        views.remove(side)?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
    }
}

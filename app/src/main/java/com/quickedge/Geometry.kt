package com.quickedge

import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager

/** Single source of truth for where an edge strip sits; used by the real strip and the green preview. */
object Geometry {
    /** > 0 while the keyboard is open, -1 when closed (kept up to date by ImeWatcher). */
    @Volatile var imeTop = -1

    /** Used by the settings preview to show the shortened strip. */
    @Volatile var forceKb = false

    fun layout(ctx: Context, wm: WindowManager, side: Int, touchable: Boolean): WindowManager.LayoutParams {
        val d = ctx.resources.displayMetrics.density
        val screenH = wm.currentWindowMetrics.bounds.height()
        val w = (Prefs.int(Prefs.WIDTH, 22) * d).toInt()
        var h = (screenH * Prefs.int(Prefs.HEIGHT, 60) / 100f).toInt()
        var center = screenH / 2 + (screenH * Prefs.int(Prefs.OFFSET, 0) / 100f).toInt()
        val inset = (Prefs.int(Prefs.INSET, 0) * d).toInt()

        // keyboard open: shorten the strip to the height the user chose (top stays, bottom retreats)
        if (forceKb || (imeTop > 0 && Prefs.raw().getBoolean(Prefs.ABOVE_KEYBOARD, true))) {
            val target = (screenH * Prefs.int(Prefs.KB_HEIGHT, 30) / 100f).toInt()
            if (target < h) {
                val top = center - h / 2
                h = target
                center = top + h / 2
            }
        }

        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        if (!touchable) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        return WindowManager.LayoutParams(
            w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT
        ).apply {
            gravity = (if (side == 0) Gravity.LEFT else Gravity.RIGHT) or Gravity.CENTER_VERTICAL
            x = inset
            y = center - screenH / 2
            if (!touchable) alpha = 0.79f // <= 0.8 so touches pass through untouched
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            title = (if (touchable) "QuickEdge-" else "QuickEdgePreview-") + side
        }
    }

    /**
     * Invisible, non-touchable window that draws gesture arrows and tap dots. It is only as wide as the
     * feedback needs (a strip along ONE edge, full height) instead of covering the whole screen, which keeps
     * its buffer and the compositor work about three times smaller.
     */
    fun hud(ctx: Context, side: Int): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            (HUD_WIDTH_DP * ctx.resources.displayMetrics.density).toInt(), WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = (if (side == 0) Gravity.LEFT else Gravity.RIGHT) or Gravity.TOP
            x = 0
            y = 0
            alpha = 0.79f
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            title = "QuickEdgeHud-$side"
        }

    /** Bubble centre is 58dp from the edge (radius up to ~36dp); tap rings reach ~45dp around the touch point. */
    const val HUD_WIDTH_DP = 170
}

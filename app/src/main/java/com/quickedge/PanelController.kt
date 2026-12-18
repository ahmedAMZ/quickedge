package com.quickedge

import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * The quick panel is an overlay window, not an Activity: the app underneath never loses focus or
 * gets onPause(), so videos and music keep playing.
 */
object PanelController {
    const val MODE_PANEL = 0
    const val MODE_LAUNCHER = 1

    private var mode = MODE_PANEL
    private val handler = Handler(Looper.getMainLooper())
    private var view: ComposeView? = null
    private var owner: OverlayOwner? = null
    private var wm: WindowManager? = null
    val visible = mutableStateOf(false)
    private val removeRun = Runnable { remove() }

    fun show(ctx: Context, side: Int, anchorY: Float = -1f, newMode: Int = MODE_PANEL) {
        if (view != null) {
            if (mode == newMode) {
                handler.removeCallbacks(removeRun)
                visible.value = true
                return
            }
            handler.removeCallbacks(removeRun)
            remove() // a different window (panel <-> launcher) was still closing
        }
        mode = newMode
        val app = ctx.applicationContext
        if (!Settings.canDrawOverlays(app)) return
        val m = app.getSystemService(WindowManager::class.java)
        wm = m
        val o = OverlayOwner()
        owner = o
        val screenH = m.currentWindowMetrics.bounds.height()
        val imeBottom = 0 // the panel no longer reacts to the keyboard

        val cv = ComposeView(app).apply {
            setViewTreeLifecycleOwner(o)
            setViewTreeSavedStateRegistryOwner(o)
            setViewTreeViewModelStoreOwner(o)
            setContent { QuickEdgeTheme { PanelScreen(side, anchorY, imeBottom, newMode) { hide() } } }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            title = "QuickEdgePanel"
        }
        o.resume()
        visible.value = true
        try {
            m.addView(cv, lp)
            view = cv
        } catch (_: Exception) {
            o.destroy(); owner = null
        }
    }

    /** Plays the exit animation, then removes the window. */
    fun hide() {
        if (view == null) return
        visible.value = false
        handler.removeCallbacks(removeRun)
        handler.postDelayed(removeRun, 320)
    }

    private fun remove() {
        view?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        view = null
        owner?.destroy()
        owner = null
    }
}

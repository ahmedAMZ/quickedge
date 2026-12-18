package com.quickedge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat

/**
 * Like the "Caffeine" quick tile: keeps the screen on until the user turns it off (the tile again,
 * or the power button). Implemented with an invisible 1px overlay window that has FLAG_KEEP_SCREEN_ON,
 * so nothing is changed in system settings and it can never get stuck if the app dies.
 */
object KeepAwake {
    var on by mutableStateOf(false)
        private set

    private var view: View? = null
    private var receiver: BroadcastReceiver? = null

    fun toggle(ctx: Context) { if (on) disable(ctx) else enable(ctx) }

    fun enable(ctx: Context) {
        if (on) return
        val app = ctx.applicationContext
        if (!Settings.canDrawOverlays(app)) {
            Toast.makeText(app, R.string.overlay_banner, Toast.LENGTH_SHORT).show()
            return
        }
        val wm = app.getSystemService(WindowManager::class.java)
        val v = View(app)
        val lp = WindowManager.LayoutParams(
            1, 1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        try { wm.addView(v, lp) } catch (_: Exception) { return }
        view = v
        // the user switching the screen off ends the mode
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { disable(c) }
        }
        ContextCompat.registerReceiver(app, r, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        receiver = r
        on = true
    }

    fun disable(ctx: Context) {
        val app = ctx.applicationContext
        view?.let { try { app.getSystemService(WindowManager::class.java).removeView(it) } catch (_: Exception) {} }
        view = null
        receiver?.let { try { app.unregisterReceiver(it) } catch (_: Exception) {} }
        receiver = null
        on = false
    }
}

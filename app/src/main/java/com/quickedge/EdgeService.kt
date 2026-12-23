package com.quickedge

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.WindowManager

class EdgeService : Service() {

    private lateinit var wm: WindowManager
    private val edgeViews = HashMap<Int, EdgeView>()
    private var hudHost: HudHost? = null
    private var watcher: ImeWatcher? = null
    private val handler = Handler(Looper.getMainLooper())
    private val rebuild = Runnable { build() }
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        // haptics, quick panel and launcher settings are read live: they must not tear down the windows
        if (key == null || key !in NO_REBUILD) {
            handler.removeCallbacks(rebuild)
            handler.postDelayed(rebuild, 150)
        }
    }

    companion object {
        /** Settings that do not change the strips, so changing them needs no rebuild. */
        private val NO_REBUILD = setOf(
            Prefs.HAPTIC, Prefs.HAPTIC_STRENGTH, Prefs.PANEL_SCALE, Prefs.PANEL_ITEMS,
            Prefs.LAUNCHER_ITEMS, Prefs.LAUNCHER_ROWS, Prefs.LAUNCHER_COLS, "panel_sliders_items"
        )

        @Volatile private var inst: EdgeService? = null
        @Volatile private var suspended = false

        /** Temporarily remove the real strips (used while the green preview is shown). */
        fun refreshLayout() {
            inst?.let { it.handler.post { it.relayout() } }
        }

        fun suspend(s: Boolean) {
            suspended = s
            inst?.let { it.handler.post { it.build() } }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        inst = this
        wm = getSystemService(WindowManager::class.java)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("svc", getString(R.string.notif_channel), NotificationManager.IMPORTANCE_MIN)
        )
        val n = Notification.Builder(this, "svc")
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(getString(R.string.notif_title))
            .setOngoing(true)
            .setContentIntent(
                PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            )
            .build()
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        Prefs.raw().registerOnSharedPreferenceChangeListener(listener)
        // lets the mobile-data tile read the real data state; `pm` is a whole Java process, so only when missing
        if (checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            Root.run("pm grant $packageName android.permission.READ_PHONE_STATE")
        }
        build()
        Apps.preload(this, Prefs.launcherItems() + Prefs.panelItems())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        handler.removeCallbacks(rebuild)
        handler.postDelayed(rebuild, 200)
    }

    override fun onDestroy() {
        KeepAwake.disable(this)
        inst = null
        Prefs.raw().unregisterOnSharedPreferenceChangeListener(listener)
        handler.removeCallbacksAndMessages(null)
        watcher?.stop(); watcher = null
        // runs after any queued start/tap, so no root helper is left behind
        tapExec.execute { injector?.stop(); injector = null }
        tapExec.shutdown()
        clear()
        super.onDestroy()
    }

    private fun clear() {
        edgeViews.values.forEach { try { wm.removeView(it) } catch (_: Exception) {} }
        hudHost?.destroy()
        hudHost = null
        edgeViews.clear()
    }

    private fun syncWatcher() {
        // poll only if it can change something: a strip exists and is taller than its keyboard height
        val want = Prefs.raw().getBoolean(Prefs.ABOVE_KEYBOARD, true) &&
            Prefs.int(Prefs.KB_HEIGHT, 30) < Prefs.int(Prefs.HEIGHT, 60) &&
            (0..1).any { side ->
                Prefs.bool(Prefs.sideOn(side), true) &&
                    Gesture.entries.any { Prefs.action(side, it) != Action.NONE }
            }
        if (want && watcher == null) {
            watcher = ImeWatcher(this) { relayout() }.also { it.start() }
        } else if (!want && watcher != null) {
            watcher?.stop(); watcher = null
        }
    }

    private var injector: TapInjector? = null
    private val tapExec = java.util.concurrent.Executors.newSingleThreadExecutor()
    @Volatile private var forwarding = false

    private fun setStripsTouchable(touchable: Boolean) {
        edgeViews.forEach { (side, v) ->
            try { wm.updateViewLayout(v, Geometry.layout(this, wm, side, touchable)) } catch (_: Exception) {}
        }
    }

    private fun tapInjector(): TapInjector = injector ?: TapInjector(this).also { injector = it }

    /**
     * Single tap on a strip: the app ignores it and the system executes it. Android never lets a window
     * "unconsume" a touch it already received, so the tap is re-delivered right away: the strips turn
     * non-touchable for a moment and the same tap is injected by a persistent root helper.
     */
    private fun forwardTap(x: Float, y: Float) {
        if (!Privileges.root || forwarding) return
        forwarding = true
        setStripsTouchable(false)
        handler.postDelayed({
            tapExec.execute {
                val ok = tapInjector().tap(x.toInt(), y.toInt())
                if (!ok) Root.exec("input tap ${x.toInt()} ${y.toInt()}")
                handler.postDelayed({ setStripsTouchable(true); forwarding = false }, if (ok) 120L else 40L)
            }
        }, 40)
    }

    private fun place(view: EdgeView, side: Int, add: Boolean) {
        val lp = Geometry.layout(this, wm, side, true)
        view.visibility = if (lp.height <= 1) View.GONE else View.VISIBLE
        if (add) wm.addView(view, lp) else wm.updateViewLayout(view, lp)
    }

    /** Called when the keyboard appears/disappears: move strips without recreating them. */
    private fun relayout() {
        if (suspended) return
        edgeViews.forEach { (side, v) ->
            try { place(v, side, false) } catch (_: Exception) {}
        }
    }

    private fun build() {
        clear()
        if (!Prefs.raw().getBoolean(Prefs.ENABLED, false)) {
            watcher?.stop(); watcher = null
            stopSelf(); return
        }
        syncWatcher()
        if (Privileges.root) tapExec.execute { tapInjector().start() }
        if (suspended || !Settings.canDrawOverlays(this)) return

        val d = resources.displayMetrics.density
        val thr = Prefs.int(Prefs.SENS, 56) * d
        val longThr = maxOf(Prefs.int(Prefs.LONG_SENS, 150) * d, thr * 1.5f)
        val handle = Prefs.bool(Prefs.HANDLE, true)

        // the HUD window is attached lazily (only while a touch on a strip is being shown)
        var hud: HudHost? = null
        if (Prefs.bool(Prefs.FEEDBACK, true)) {
            hud = HudHost(this, wm)
            hudHost = hud
        }

        for (side in 0..1) {
            if (!Prefs.bool(Prefs.sideOn(side), true)) continue
            // nothing assigned on this side: no strip at all, the system/app gets every touch
            if (Gesture.entries.all { Prefs.action(side, it) == Action.NONE }) continue
            val view = EdgeView(this, side, thr, longThr, handle, hud, { g, y ->
                Actions.run(this, Prefs.action(side, g), side, anchorY = y)
            }, { x, y -> forwardTap(x, y) })
            try {
                place(view, side, true)
                edgeViews[side] = view
            } catch (_: Exception) {}
        }
    }
}

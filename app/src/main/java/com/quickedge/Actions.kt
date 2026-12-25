package com.quickedge

import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.provider.MediaStore
import android.view.KeyEvent
import android.widget.Toast
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.provider.Settings
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class Action(@StringRes val label: Int, @DrawableRes val icon: Int, @DrawableRes val iconOff: Int = 0) {
    NONE(R.string.a_none, R.drawable.ic_block),
    QUICK_PANEL(R.string.a_quick_panel, R.drawable.ic_dashboard),
    LAUNCHER(R.string.a_launcher, R.drawable.ic_apps),
    BACK(R.string.a_back, R.drawable.ic_arrow_back),
    HOME(R.string.a_home, R.drawable.ic_home),
    RECENTS(R.string.a_recents, R.drawable.ic_layers),
    PREV_APP(R.string.a_prev_app, R.drawable.ic_swap_horiz),
    NOTIFICATIONS(R.string.a_notifications, R.drawable.ic_notifications),
    QUICK_SETTINGS(R.string.a_quick_settings, R.drawable.ic_tune),
    SCREENSHOT(R.string.a_screenshot, R.drawable.ic_screenshot),
    SCREEN_OFF(R.string.a_screen_off, R.drawable.ic_lock),
    POWER_MENU(R.string.a_power_menu, R.drawable.ic_power_settings_new),
    VOL_UP(R.string.a_vol_up, R.drawable.ic_volume_up),
    VOL_DOWN(R.string.a_vol_down, R.drawable.ic_volume_down),
    MUTE(R.string.a_mute, R.drawable.ic_volume_off),
    PLAY_PAUSE(R.string.a_play_pause, R.drawable.ic_play_pause),
    NEXT(R.string.a_next, R.drawable.ic_skip_next),
    PREV(R.string.a_prev, R.drawable.ic_skip_previous),
    TORCH(R.string.a_torch, R.drawable.ic_flashlight_on, R.drawable.ic_flashlight_off),
    ROTATION(R.string.a_rotation, R.drawable.ic_screen_rotation, R.drawable.ic_screen_lock_rotation),
    ASSISTANT(R.string.a_assistant, R.drawable.ic_mic),
    CAMERA(R.string.a_camera, R.drawable.ic_photo_camera),
    WIFI(R.string.a_wifi, R.drawable.ic_wifi, R.drawable.ic_wifi_off),
    DATA(R.string.a_data, R.drawable.ic_signal_cellular_alt),
    BLUETOOTH(R.string.a_bluetooth, R.drawable.ic_bluetooth, R.drawable.ic_bluetooth_disabled),
    AIRPLANE(R.string.a_airplane, R.drawable.ic_airplanemode_active),
    DND(R.string.a_dnd, R.drawable.ic_do_not_disturb_on),
    DARK_MODE(R.string.a_dark_mode, R.drawable.ic_contrast),
    KEEP_AWAKE(R.string.a_keep_awake, R.drawable.ic_coffee),
    VIBRATE(R.string.a_vibrate, R.drawable.ic_vibration),
    SILENT(R.string.a_silent, R.drawable.ic_notifications_off),
    VOLUME_PANEL(R.string.a_volume_panel, R.drawable.ic_graphic_eq),
    BRIGHT_UP(R.string.a_bright_up, R.drawable.ic_brightness_high),
    BRIGHT_DOWN(R.string.a_bright_down, R.drawable.ic_brightness_low),
    AUTO_BRIGHTNESS(R.string.a_auto_brightness, R.drawable.ic_brightness_auto),
    NIGHT_LIGHT(R.string.a_night_light, R.drawable.ic_nightlight),
    EXTRA_DIM(R.string.a_extra_dim, R.drawable.ic_brightness_medium),
    BATTERY_SAVER(R.string.a_battery_saver, R.drawable.ic_battery_saver),
    NFC(R.string.a_nfc, R.drawable.ic_nfc),
    LOCATION(R.string.a_location, R.drawable.ic_location_on, R.drawable.ic_location_off),
    SYNC(R.string.a_sync, R.drawable.ic_sync),
    DATA_SAVER(R.string.a_data_saver, R.drawable.ic_data_saver_on),
    SETTINGS(R.string.a_settings, R.drawable.ic_settings),
    CLOSE_APP(R.string.a_close_app, R.drawable.ic_close),
    RESTART_UI(R.string.a_restart_ui, R.drawable.ic_restart_alt),

    /** Full-width sliders of the quick panel (panel only: not offered for gestures). */
    VOLUME_SLIDER(R.string.a_volume_slider, R.drawable.ic_volume_up),
    BRIGHTNESS_SLIDER(R.string.a_brightness_slider, R.drawable.ic_brightness_medium);

    companion object {
        private val byName: Map<String, Action> = entries.associateBy { it.name }
        fun from(name: String): Action = byName[name] ?: NONE
    }
}

object Actions {
    /** Section titles for the action pickers, so the long list stays easy to scan. */
    val GROUPS: List<Pair<Int, List<Action>>> = listOf(
        R.string.g_panels to listOf(Action.QUICK_PANEL, Action.LAUNCHER),
        R.string.g_nav to listOf(
            Action.BACK, Action.HOME, Action.RECENTS, Action.PREV_APP, Action.NOTIFICATIONS,
            Action.QUICK_SETTINGS, Action.SETTINGS, Action.SCREENSHOT, Action.SCREEN_OFF,
            Action.POWER_MENU, Action.ASSISTANT, Action.CAMERA, Action.CLOSE_APP, Action.RESTART_UI
        ),
        R.string.g_sound to listOf(
            Action.VOL_UP, Action.VOL_DOWN, Action.MUTE, Action.VOLUME_PANEL, Action.VIBRATE, Action.SILENT,
            Action.DND, Action.PLAY_PAUSE, Action.NEXT, Action.PREV
        ),
        R.string.g_connect to listOf(
            Action.WIFI, Action.DATA, Action.BLUETOOTH, Action.AIRPLANE, Action.NFC, Action.LOCATION,
            Action.SYNC, Action.DATA_SAVER
        ),
        R.string.g_display to listOf(
            Action.BRIGHT_UP, Action.BRIGHT_DOWN, Action.AUTO_BRIGHTNESS, Action.DARK_MODE, Action.NIGHT_LIGHT,
            Action.EXTRA_DIM, Action.ROTATION, Action.KEEP_AWAKE
        ),
        R.string.g_util to listOf(Action.TORCH, Action.BATTERY_SAVER)
    )

    /** Items that exist only in the quick panel (they are rows, not tiles, and have no gesture action). */
    val PANEL_ONLY: List<Action> = listOf(Action.VOLUME_SLIDER, Action.BRIGHTNESS_SLIDER)
    val SLIDER_IDS: Set<String> = PANEL_ONLY.map { it.name }.toSet()

    val PANEL_STAY = setOf(
        Action.VIBRATE, Action.SILENT, Action.BRIGHT_UP, Action.BRIGHT_DOWN, Action.AUTO_BRIGHTNESS,
        Action.NIGHT_LIGHT, Action.EXTRA_DIM, Action.BATTERY_SAVER, Action.NFC, Action.LOCATION,
        Action.SYNC, Action.DATA_SAVER,
        Action.WIFI, Action.DATA, Action.BLUETOOTH, Action.AIRPLANE, Action.ROTATION,
        Action.TORCH, Action.DND, Action.DARK_MODE, Action.KEEP_AWAKE, Action.VOL_UP, Action.VOL_DOWN, Action.MUTE,
        Action.PLAY_PAUSE, Action.NEXT, Action.PREV
    )

    fun run(ctx: Context, a: Action, side: Int = 0, delayed: Boolean = false, anchorY: Float = -1f) {
        val app = ctx.applicationContext
        val root = Privileges.root
        // system actions need root; without it the user is told so
        fun sh(c: String) {
            if (root) Root.run(if (delayed) "sleep 0.35; $c" else c) else toast(app, R.string.needs_root)
        }
        // key presses go through the resident root helper (no Java process per gesture); `input` is the fallback
        fun keys(codes: IntArray, gapMs: Long, fallback: String) {
            if (!root) { toast(app, R.string.needs_root); return }
            // the delay is applied before the job runs, so the fallback must not sleep again
            RootDaemon.keys(app, codes, gapMs, if (delayed) 350L else 0L, fallback)
        }
        fun key(code: Int) = keys(intArrayOf(code), 0L, "input keyevent $code")
        when (a) {
            Action.NONE, Action.VOLUME_SLIDER, Action.BRIGHTNESS_SLIDER -> {}
            Action.QUICK_PANEL -> PanelController.show(ctx, side, anchorY)
            Action.LAUNCHER -> PanelController.show(ctx, side, anchorY, PanelController.MODE_LAUNCHER)
            Action.BACK -> key(4)
            Action.HOME ->
                if (root) key(3)
                else start(app, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
            Action.RECENTS -> key(187)
            Action.PREV_APP -> keys(intArrayOf(187, 187), 250L, "input keyevent 187; sleep 0.25; input keyevent 187")
            Action.NOTIFICATIONS -> sh("cmd statusbar expand-notifications")
            Action.QUICK_SETTINGS -> sh("cmd statusbar expand-settings")
            Action.SCREENSHOT -> key(120)
            // not through RootDaemon: after 2 idle minutes it needs a cold start (1-2 s) before the key is sent
            Action.SCREEN_OFF -> sh("input keyevent 223")
            Action.POWER_MENU -> sh("input keyevent --longpress 26")
            Action.VOL_UP -> audio(ctx).adjustStreamVolume(
                AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            Action.VOL_DOWN -> audio(ctx).adjustStreamVolume(
                AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            Action.MUTE -> audio(ctx).adjustStreamVolume(
                AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)
            Action.PLAY_PAUSE -> if (root) key(85) else mediaKey(app, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            Action.NEXT -> if (root) key(87) else mediaKey(app, KeyEvent.KEYCODE_MEDIA_NEXT)
            Action.PREV -> if (root) key(88) else mediaKey(app, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            Action.ASSISTANT -> if (root) key(219) else start(app, Intent(Intent.ACTION_VOICE_COMMAND))
            Action.CAMERA -> start(app, Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
            Action.TORCH -> Torch.toggle(ctx)
            Action.ROTATION, Action.WIFI, Action.DATA, Action.BLUETOOTH,
            Action.AIRPLANE, Action.DND, Action.DARK_MODE -> toggle(ctx, a)
            Action.KEEP_AWAKE -> KeepAwake.toggle(ctx)
            Action.VIBRATE, Action.SILENT, Action.AUTO_BRIGHTNESS, Action.NIGHT_LIGHT, Action.EXTRA_DIM,
            Action.BATTERY_SAVER, Action.NFC, Action.LOCATION, Action.SYNC, Action.DATA_SAVER -> toggle(ctx, a)
            Action.BRIGHT_UP -> stepBrightness(ctx, 0.1f)
            Action.BRIGHT_DOWN -> stepBrightness(ctx, -0.1f)
            Action.VOLUME_PANEL -> audio(ctx).adjustStreamVolume(
                AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
            Action.SETTINGS -> start(app, Intent(Settings.ACTION_SETTINGS))
            // force-stops the app in front (never the launcher / SystemUI / this app)
            Action.CLOSE_APP -> sh(
                "p=$(dumpsys window | grep -m1 mCurrentFocus | sed -E 's/.* ([A-Za-z0-9_.]+)\\/.*/\\1/'); " +
                    "if [ -n \"\$p\" ] && ! echo \"\$p\" | grep -qiE 'launcher|systemui|quickedge|home'; " +
                    "then am force-stop \"\$p\"; fi"
            )
            Action.RESTART_UI -> sh("killall com.android.systemui || pkill -f com.android.systemui")
        }
    }

    /** Toggles flipped by the user a moment ago: shown immediately, before the system reports the change. */
    private val pending = java.util.concurrent.ConcurrentHashMap<Action, Pair<Boolean, Long>>()

    /** Mobile data of the default data SIM (multi-SIM phones keep it in "mobile_data<subId>"). */
    private fun dataOn(ctx: Context): Boolean {
        val sub = try { SubscriptionManager.getDefaultDataSubscriptionId() } catch (_: Exception) { -1 }
        try {
            if (ctx.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
                val tm = ctx.getSystemService(TelephonyManager::class.java)
                val t = if (sub != SubscriptionManager.INVALID_SUBSCRIPTION_ID) tm.createForSubscriptionId(sub) else tm
                return t.isDataEnabled
            }
        } catch (_: Exception) {}
        val cr = ctx.contentResolver
        val v = Settings.Global.getInt(cr, "mobile_data$sub", -1)
        return if (v != -1) v == 1 else Settings.Global.getInt(cr, "mobile_data", 0) == 1
    }

    /** Current on/off state of a toggle tile (read from the system; no extra permissions needed). */
    fun state(ctx: Context, a: Action): Boolean {
        val real = realState(ctx, a)
        val p = pending[a] ?: return real
        // the system caught up (or the toggle failed / took too long): the real state wins again
        if (real == p.first || SystemClock.uptimeMillis() - p.second > 2500L) { pending.remove(a); return real }
        return p.first
    }

    private fun wifiOn(ctx: Context): Boolean = try {
        ctx.applicationContext.getSystemService(WifiManager::class.java).isWifiEnabled
    } catch (_: Exception) {
        // wifi_on: 0 off, 1 on, 2 off (airplane mode), 3 on (airplane override)
        val v = Settings.Global.getInt(ctx.contentResolver, "wifi_on", 0)
        v == 1 || v == 3
    }

    private fun bluetoothOn(ctx: Context): Boolean = try {
        ctx.getSystemService(BluetoothManager::class.java).adapter?.isEnabled == true
    } catch (_: Exception) {
        Settings.Global.getInt(ctx.contentResolver, "bluetooth_on", 0) == 1
    }

    private fun realState(ctx: Context, a: Action): Boolean {
        return try {
            val cr = ctx.contentResolver
            when (a) {
                Action.WIFI -> wifiOn(ctx)
                Action.DATA -> dataOn(ctx)
                Action.BLUETOOTH -> bluetoothOn(ctx)
                Action.AIRPLANE -> Settings.Global.getInt(cr, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
                Action.ROTATION -> Settings.System.getInt(cr, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
                Action.TORCH -> Torch.on
                Action.DND -> ctx.getSystemService(NotificationManager::class.java).currentInterruptionFilter.let {
                    it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
                }
                Action.DARK_MODE ->
                    (ctx.applicationContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                        Configuration.UI_MODE_NIGHT_YES
                Action.KEEP_AWAKE -> KeepAwake.on
                Action.VIBRATE -> audio(ctx).ringerMode == AudioManager.RINGER_MODE_VIBRATE
                Action.SILENT -> audio(ctx).ringerMode == AudioManager.RINGER_MODE_SILENT
                Action.AUTO_BRIGHTNESS -> Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) == 1
                Action.NIGHT_LIGHT -> Settings.Secure.getInt(cr, "night_display_activated", 0) == 1
                Action.EXTRA_DIM -> Settings.Secure.getInt(cr, "reduce_bright_colors_activated", 0) == 1
                Action.BATTERY_SAVER -> ctx.getSystemService(PowerManager::class.java).isPowerSaveMode
                Action.NFC -> NfcAdapter.getDefaultAdapter(ctx)?.isEnabled == true
                Action.LOCATION -> ctx.getSystemService(LocationManager::class.java).isLocationEnabled
                Action.SYNC -> ContentResolver.getMasterSyncAutomatically()
                Action.DATA_SAVER -> ctx.getSystemService(ConnectivityManager::class.java).restrictBackgroundStatus !=
                    ConnectivityManager.RESTRICT_BACKGROUND_STATUS_DISABLED
                Action.MUTE -> audio(ctx).getStreamVolume(AudioManager.STREAM_MUSIC) == 0
                else -> false
            }
        } catch (_: Exception) { false }
    }

    private fun toast(ctx: Context, res: Int) =
        Toast.makeText(ctx.applicationContext, res, Toast.LENGTH_SHORT).show()

    private fun start(ctx: Context, i: Intent) {
        try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
    }

    private fun mediaKey(ctx: Context, code: Int) {
        val am = audio(ctx)
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private fun audio(ctx: Context) = ctx.getSystemService(AudioManager::class.java)

    /** Toggles the app can do itself, without root. Returns false when root / a settings screen is needed. */
    private fun toggleDirect(ctx: Context, a: Action, on: Boolean): Boolean {
        when (a) {
            Action.SYNC -> {
                try { ContentResolver.setMasterSyncAutomatically(on) } catch (_: Exception) {}
                return true
            }
            Action.VIBRATE -> { setRinger(ctx, if (on) AudioManager.RINGER_MODE_VIBRATE else AudioManager.RINGER_MODE_NORMAL); return true }
            Action.SILENT -> { setRinger(ctx, if (on) AudioManager.RINGER_MODE_SILENT else AudioManager.RINGER_MODE_NORMAL); return true }
            Action.AUTO_BRIGHTNESS -> if (Settings.System.canWrite(ctx)) {
                try { Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, if (on) 1 else 0) } catch (_: Exception) {}
                return true
            }
            else -> {}
        }
        return false
    }

    /** Ringer mode changes may need Do-Not-Disturb access; root can grant it to this app silently. */
    private fun setRinger(ctx: Context, mode: Int) {
        val am = audio(ctx)
        try {
            am.ringerMode = mode
        } catch (_: SecurityException) {
            if (Privileges.root) {
                Root.run("cmd notification allow_dnd ${ctx.packageName}")
                Handler(Looper.getMainLooper()).postDelayed({ try { am.ringerMode = mode } catch (_: Exception) {} }, 500)
            } else {
                start(ctx, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            }
        }
    }

    /** Ringer mode cycle for the panel's sound button: normal -> vibrate -> silent -> normal. */
    fun cycleRinger(ctx: Context) {
        val next = when (audio(ctx).ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
            AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
            else -> AudioManager.RINGER_MODE_NORMAL
        }
        setRinger(ctx, next)
    }

    /** Long-press on a tile: opens the matching system settings page. Returns false if there is none. */
    fun openSettings(ctx: Context, a: Action): Boolean {
        val action = when (a) {
            Action.WIFI -> Settings.ACTION_WIFI_SETTINGS
            Action.DATA -> Settings.ACTION_NETWORK_OPERATOR_SETTINGS
            Action.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS
            Action.AIRPLANE -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            Action.ROTATION, Action.DARK_MODE, Action.KEEP_AWAKE, Action.AUTO_BRIGHTNESS,
            Action.BRIGHT_UP, Action.BRIGHT_DOWN -> Settings.ACTION_DISPLAY_SETTINGS
            Action.NIGHT_LIGHT -> Settings.ACTION_NIGHT_DISPLAY_SETTINGS
            Action.EXTRA_DIM -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            Action.BATTERY_SAVER -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            Action.NFC -> Settings.ACTION_NFC_SETTINGS
            Action.LOCATION -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            Action.SYNC -> Settings.ACTION_SYNC_SETTINGS
            Action.DATA_SAVER -> Settings.ACTION_DATA_USAGE_SETTINGS
            Action.DND, Action.VIBRATE, Action.SILENT, Action.MUTE, Action.VOL_UP, Action.VOL_DOWN,
            Action.VOLUME_PANEL -> Settings.ACTION_SOUND_SETTINGS
            else -> return false
        }
        start(ctx, Intent(action))
        return true
    }

    private fun stepBrightness(ctx: Context, delta: Float) {
        val pos = (Brightness.linearToGamma(currentBrightness(ctx)) + delta).coerceIn(0f, 1f)
        setBrightness(ctx, Brightness.gammaToLinear(pos))
    }

    /** Without root the system only lets apps open the matching settings screen (or write a few settings). */
    private fun toggleNoRoot(ctx: Context, a: Action, on: Boolean) {
        when (a) {
            Action.WIFI, Action.DATA -> start(ctx, Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
            Action.BLUETOOTH -> start(ctx, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            Action.AIRPLANE -> start(ctx, Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS))
            Action.DARK_MODE -> start(ctx, Intent(Settings.ACTION_DISPLAY_SETTINGS))
            Action.NIGHT_LIGHT -> start(ctx, Intent(Settings.ACTION_NIGHT_DISPLAY_SETTINGS))
            Action.EXTRA_DIM -> start(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Action.BATTERY_SAVER -> start(ctx, Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
            Action.NFC -> start(ctx, Intent(Settings.ACTION_NFC_SETTINGS))
            Action.LOCATION -> start(ctx, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            Action.DATA_SAVER -> start(ctx, Intent(Settings.ACTION_DATA_USAGE_SETTINGS))
            Action.AUTO_BRIGHTNESS ->
                start(ctx, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:${ctx.packageName}")))
            Action.ROTATION ->
                if (Settings.System.canWrite(ctx)) {
                    try { Settings.System.putInt(ctx.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (on) 1 else 0) } catch (_: Exception) {}
                } else start(ctx, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:${ctx.packageName}")))
            Action.DND -> {
                val nm = ctx.getSystemService(NotificationManager::class.java)
                if (nm.isNotificationPolicyAccessGranted) {
                    nm.setInterruptionFilter(
                        if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL
                    )
                } else start(ctx, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            }
            else -> {}
        }
    }

    internal fun toggle(ctx: Context, a: Action) {
        val on = !state(ctx, a)
        if (toggleDirect(ctx, a, on)) { pending[a] = on to SystemClock.uptimeMillis(); return }
        if (!Privileges.root) { toggleNoRoot(ctx, a, on); return }
        pending[a] = on to SystemClock.uptimeMillis()
        val en = if (on) "enable" else "disable"
        val v = if (on) 1 else 0
        when (a) {
            Action.WIFI -> Root.run("svc wifi $en")
            Action.DATA -> Root.run("svc data $en")
            Action.BLUETOOTH -> Root.run("cmd bluetooth_manager $en || svc bluetooth $en")
            Action.AIRPLANE -> Root.run("cmd connectivity airplane-mode $en")
            Action.ROTATION -> Root.run("settings put system accelerometer_rotation ${if (on) 1 else 0}")
            Action.DND -> Root.run("cmd notification set_dnd ${if (on) "priority" else "off"}")
            // keeps the system Dark theme "Schedule"; falls back to the plain command only if the helper fails
            Action.DARK_MODE -> Root.run(
                "CP=\$(pm path ${ctx.packageName} | head -n 1 | cut -d: -f2); " +
                    "CLASSPATH=\$CP app_process /system/bin com.quickedge.RootMain night $v || " +
                    "cmd uimode night ${if (on) "yes" else "no"}"
            )
            Action.AUTO_BRIGHTNESS -> Root.run("settings put system screen_brightness_mode $v")
            Action.NIGHT_LIGHT -> Root.run("settings put secure night_display_activated $v")
            Action.EXTRA_DIM -> Root.run("settings put secure reduce_bright_colors_activated $v")
            Action.BATTERY_SAVER -> Root.run("settings put global low_power $v")
            Action.NFC -> Root.run("svc nfc $en")
            Action.LOCATION -> Root.run("cmd location set-location-enabled $on")
            Action.DATA_SAVER -> Root.run("cmd netpolicy set restrict-background $on")
            else -> {}
        }
    }
}

object Torch {
    var on by mutableStateOf(false)
    @Volatile private var camId: String? = null

    /** Safe to call from a background thread (enumerating cameras is slow). */
    fun init(ctx: Context) {
        val cm = ctx.getSystemService(CameraManager::class.java)
        try {
            camId = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (_: Exception) {}
        try {
            cm.registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                    if (cameraId == camId) on = enabled
                }
            }, android.os.Handler(android.os.Looper.getMainLooper()))
        } catch (_: Exception) {}
    }

    fun toggle(ctx: Context) {
        val id = camId ?: return
        try {
            ctx.getSystemService(CameraManager::class.java).setTorchMode(id, !on)
        } catch (_: Exception) {}
    }
}

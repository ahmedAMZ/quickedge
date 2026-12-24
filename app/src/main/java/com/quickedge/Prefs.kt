package com.quickedge

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

enum class Gesture(@StringRes val label: Int, val def: Action) {
    DOUBLE_TAP(R.string.g_double_tap, Action.RECENTS),
    LONG_PRESS(R.string.g_long_press, Action.QUICK_PANEL),
    SWIPE_UP(R.string.g_swipe_up, Action.HOME),
    SWIPE_DOWN(R.string.g_swipe_down, Action.NOTIFICATIONS),
    DIAG_UP(R.string.g_diag_up, Action.SCREENSHOT),
    DIAG_DOWN(R.string.g_diag_down, Action.SCREEN_OFF),
    LONG_SWIPE_UP(R.string.g_long_swipe_up, Action.NONE),
    LONG_SWIPE_DOWN(R.string.g_long_swipe_down, Action.NONE),
    LONG_DIAG_UP(R.string.g_long_diag_up, Action.NONE),
    LONG_DIAG_DOWN(R.string.g_long_diag_down, Action.NONE)
}

object Prefs {
    const val ENABLED = "enabled"
    const val UPDATE_AUTO = "update_auto"   // check for updates when the app opens (at most once a day)
    const val UPDATE_LAST = "update_last"   // time of the last successful check (millis, as text)
    const val WIDTH = "width_dp"
    const val HEIGHT = "height_pct"
    const val OFFSET = "offset_pct"
    const val INSET = "inset_dp"
    const val SENS = "sens_dp"
    const val LONG_SENS = "long_sens_dp"
    const val HANDLE = "show_handle"
    const val HAPTIC = "haptic"
    const val HAPTIC_STRENGTH = "haptic_strength"
    const val FEEDBACK = "visual_feedback"
    const val BACK_FALLBACK = "back_fallback"
    const val ABOVE_KEYBOARD = "above_keyboard"
    const val KB_HEIGHT = "kb_height_pct"
    const val PANEL_SCALE = "panel_scale"
    const val PANEL_ITEMS = "panel_items"
    const val ANGLE_STRAIGHT = "angle_straight"
    const val ANGLE_DIAG = "angle_diag"
    const val LAUNCHER_ITEMS = "launcher_items"
    const val LAUNCHER_ROWS = "launcher_rows"
    const val LAUNCHER_COLS = "launcher_cols"
    const val DEFAULT_PANEL =
        "VOLUME_SLIDER,BRIGHTNESS_SLIDER,WIFI,DATA,BLUETOOTH,AIRPLANE,ROTATION,TORCH,DND,CAMERA,SCREENSHOT,SCREEN_OFF,POWER_MENU,RECENTS"

    private lateinit var sp: SharedPreferences
    private var tick by mutableIntStateOf(0)

    fun init(c: Context) {
        sp = c.getSharedPreferences("quick_edge", Context.MODE_PRIVATE)
        migrateSliders()
    }

    fun raw(): SharedPreferences = sp

    /**
     * Before 1.31 the volume and brightness sliders were always shown at the top of the quick panel.
     * They are now list items; a saved list gets them added once at the top so nothing changes for the user.
     */
    private fun migrateSliders() {
        if (sp.getBoolean("panel_sliders_items", false)) return
        val e = sp.edit().putBoolean("panel_sliders_items", true)
        sp.getString(PANEL_ITEMS, null)?.let { saved ->
            val ids = saved.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            e.putString(PANEL_ITEMS, (listOf("VOLUME_SLIDER", "BRIGHTNESS_SLIDER") + ids).distinct().joinToString(","))
        }
        e.apply()
    }

    /** Makes every Compose reader of a setting refresh (after a restore from backup). */
    fun bump() { tick++ }

    /**
     * Values of sliders that are still being dragged (settings preview). Readers such as Geometry see them
     * immediately, but nothing is written to disk, no listener fires and no screen recomposes until the
     * user lets go and the final value is saved with put().
     */
    private val live = java.util.concurrent.ConcurrentHashMap<String, Int>()
    fun setLive(k: String, v: Int) { live[k] = v }
    fun clearLive(k: String) { live.remove(k) }

    fun bool(k: String, d: Boolean): Boolean { tick; return sp.getBoolean(k, d) }
    fun int(k: String, d: Int): Int { tick; return live[k] ?: sp.getInt(k, d) }
    fun str(k: String, d: String): String { tick; return sp.getString(k, d) ?: d }

    fun put(k: String, v: Any) {
        val e = sp.edit()
        when (v) {
            is Boolean -> e.putBoolean(k, v)
            is Int -> e.putInt(k, v)
            is String -> e.putString(k, v)
        }
        e.apply()
        tick++
    }

    /** Item ids are an Action name (e.g. "WIFI") or "app:<package>". appsOnly keeps only apps (launcher). */
    fun items(key: String, def: String, appsOnly: Boolean): List<String> =
        str(key, def).split(",").map { it.trim() }
            .filter { it.startsWith("app:") || (!appsOnly && it.isNotEmpty() && Action.from(it) != Action.NONE) }
            .distinct()

    fun setItems(key: String, l: List<String>) = put(key, l.joinToString(","))

    fun panelItems(): List<String> = items(PANEL_ITEMS, DEFAULT_PANEL, false)
    fun setPanelItems(l: List<String>) = setItems(PANEL_ITEMS, l)
    fun launcherItems(): List<String> = items(LAUNCHER_ITEMS, "", true)

    fun sideOn(side: Int) = "side_${side}_on"
    fun gkey(side: Int, g: Gesture) = "g_${side}_${g.name}"
    fun action(side: Int, g: Gesture): Action = Action.from(str(gkey(side, g), g.def.name))
}

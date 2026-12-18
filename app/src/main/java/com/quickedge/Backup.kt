package com.quickedge

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Settings backup: every preference is written to a small JSON file the user can store anywhere
 * (the system file picker is used, so Drive / Downloads / SD card all work) and read back later.
 */
object Backup {
    private const val APP = "QuickEdge"
    private const val FORMAT = 1

    /** The on/off state of the service is not restored: importing must not switch Quick Edge off or on. */
    private val SKIP_ON_IMPORT = setOf(Prefs.ENABLED)

    fun suggestedName(): String =
        "QuickEdge-settings-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".json"

    fun export(ctx: Context, uri: Uri): Boolean = try {
        val prefs = JSONObject()
        for ((k, v) in Prefs.raw().all) {
            val e = JSONObject()
            when (v) {
                is Boolean -> e.put("t", "b").put("v", v)
                is Int -> e.put("t", "i").put("v", v)
                is Long -> e.put("t", "l").put("v", v)
                is Float -> e.put("t", "f").put("v", v.toDouble())
                is String -> e.put("t", "s").put("v", v)
                else -> continue
            }
            prefs.put(k, e)
        }
        val ver = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (_: Exception) { "" }
        val root = JSONObject()
            .put("app", APP)
            .put("format", FORMAT)
            .put("appVersion", ver)
            .put("exported", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(Date()))
            .put("prefs", prefs)
        ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(root.toString(2).toByteArray(Charsets.UTF_8)) }
        true
    } catch (_: Exception) { false }

    /** Returns the number of restored settings, or -1 if the file is not a Quick Edge backup. */
    fun import(ctx: Context, uri: Uri): Int {
        return try {
        val text = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
        val root = JSONObject(text)
        if (root.optString("app") != APP) return -1
        val prefs = root.getJSONObject("prefs")
        val ed = Prefs.raw().edit()
        var n = 0
        val keys = prefs.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (k in SKIP_ON_IMPORT) continue
            val e = prefs.getJSONObject(k)
            when (e.getString("t")) {
                "b" -> ed.putBoolean(k, e.getBoolean("v"))
                "i" -> ed.putInt(k, e.getInt("v"))
                "l" -> ed.putLong(k, e.getLong("v"))
                "f" -> ed.putFloat(k, e.getDouble("v").toFloat())
                "s" -> ed.putString(k, e.getString("v"))
                else -> continue
            }
            n++
        }
        ed.apply()
        Prefs.bump() // refresh every screen that reads a setting
        n
        } catch (_: Exception) { -1 }
    }
}

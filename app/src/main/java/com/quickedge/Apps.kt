package com.quickedge

import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

data class AppEntry(val pkg: String, val label: String)

object Apps {
    // decoding an app icon is slow; keyed by update time so an updated app gets its new icon
    private val icons = android.util.LruCache<String, ImageBitmap>(128)
    // update time per package, so a cached icon needs no PackageManager (binder) call; cleared by watchPackages()
    private val stamps = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Forgets the cached update time of a package when it is installed, updated or removed. */
    fun watchPackages(ctx: Context) {
        val app = ctx.applicationContext
        val rcv = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                i.data?.schemeSpecificPart?.let { stamps.remove(it) }
            }
        }
        val f = android.content.IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        androidx.core.content.ContextCompat.registerReceiver(app, rcv, f, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    @Suppress("DEPRECATION")
    fun list(ctx: Context): List<AppEntry> {
        val pm = ctx.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(i, 0)
            .map { AppEntry(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
    }

    fun label(ctx: Context, pkg: String): String? = try {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) { null }

    fun icon(ctx: Context, pkg: String): ImageBitmap? = try {
        val pm = ctx.packageManager
        val key = "$pkg:${stamps.getOrPut(pkg) { pm.getPackageInfo(pkg, 0).lastUpdateTime }}"
        icons.get(key)
            ?: pm.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap().also { icons.put(key, it) }
    } catch (_: Exception) { null }

    /** Fills the icon cache off the main thread, so the first panel / launcher opening is smooth. */
    fun preload(ctx: Context, ids: List<String>) {
        val app = ctx.applicationContext
        Thread {
            ids.filter { it.startsWith("app:") }.forEach { icon(app, it.removePrefix("app:")) }
        }.apply { priority = Thread.MIN_PRIORITY }.start()
    }
}

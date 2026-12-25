package com.quickedge

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

/**
 * In-app updates from the project's GitHub Releases (the workflow publishes every build there).
 * The repository is not typed anywhere: the CI build bakes `GITHUB_REPOSITORY` into the app (string `update_repo`).
 * Android itself refuses an APK that is not signed with the same key as the installed app.
 */
object Updater {
    data class Release(
        val title: String,
        val versionName: String?,
        val code: Long?,
        val apkUrl: String?,
        val apkSize: Long,
        val pageUrl: String,
        val notes: String
    )

    enum class Reason { NO_REPO, NOT_FOUND, NETWORK }

    sealed class Check {
        data class Newer(val release: Release) : Check()
        data class Latest(val release: Release?) : Check()
        data class Error(val reason: Reason) : Check()
    }

    class InstallResult(val ok: Boolean, val needsPermission: Boolean = false, val message: String? = null)

    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** True when the automatic check has not run for a day. */
    fun due(): Boolean {
        val last = Prefs.str(Prefs.UPDATE_LAST, "0").toLongOrNull() ?: 0L
        return System.currentTimeMillis() - last > DAY_MS
    }

    fun installedVersion(ctx: Context): Pair<String, Long> {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        return (pi.versionName ?: "") to pi.longVersionCode
    }

    suspend fun check(ctx: Context): Check = withContext(Dispatchers.IO) {
        val repo = ctx.getString(R.string.update_repo).trim()
        if (!Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+").matches(repo)) return@withContext Check.Error(Reason.NO_REPO)
        try {
            val c = open("https://api.github.com/repos/$repo/releases/latest")
            c.setRequestProperty("Accept", "application/vnd.github+json")
            when (c.responseCode) {
                200 -> {}
                404 -> return@withContext Check.Error(Reason.NOT_FOUND)
                else -> return@withContext Check.Error(Reason.NETWORK)
            }
            val json = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            c.disconnect()
            Prefs.put(Prefs.UPDATE_LAST, System.currentTimeMillis().toString())
            val r = parse(json)
            if (isNewer(ctx, r)) Check.Newer(r) else Check.Latest(r)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            Check.Error(Reason.NETWORK)
        }
    }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "QuickEdge-Updater")
        }

    private fun parse(j: JSONObject): Release {
        var apkUrl: String? = null
        var apkSize = 0L
        var apkName = ""
        val assets = j.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                val n = a.optString("name")
                if (n.endsWith(".apk", ignoreCase = true) && (apkUrl == null || n.startsWith("QuickEdge"))) {
                    apkUrl = a.optString("browser_download_url").ifEmpty { null }
                    apkSize = a.optLong("size")
                    apkName = n
                }
            }
        }
        val title = j.optString("name").ifEmpty { j.optString("tag_name") }
        val ver = Regex("""(\d+(?:\.\d+)+)""").find(apkName.ifEmpty { title })?.value
        val body = j.optString("body").trim()
        // old releases are tagged `build-<code>`; newer ones `v<version>` and carry "(code N)" in the notes
        val code = Regex("""build-(\d+)""").find(j.optString("tag_name"))?.groupValues?.get(1)?.toLongOrNull()
            ?: Regex("""\(code (\d+)\)""").find(body)?.groupValues?.get(1)?.toLongOrNull()
        return Release(title, ver, code, apkUrl, apkSize, j.optString("html_url"), body)
    }

    /** CI builds carry a growing version code (old tags are `build-<code>`, newer ones keep the code in the notes); local builds (code 1) compare names. */
    private fun isNewer(ctx: Context, r: Release): Boolean {
        val (name, code) = installedVersion(ctx)
        if (r.code != null && code > 1) return r.code > code
        return compareVersions(r.versionName, name) > 0
    }

    private fun compareVersions(a: String?, b: String?): Int {
        val x = (a ?: "").split('.').map { it.toIntOrNull() ?: 0 }
        val y = (b ?: "").split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }

    private fun trusted(u: URL): Boolean =
        u.protocol == "https" && (u.host == "github.com" || u.host.endsWith(".github.com") ||
            u.host.endsWith(".githubusercontent.com"))

    /** Downloads the APK into the app cache. Cancelling the coroutine stops the download and deletes the file. */
    suspend fun download(ctx: Context, r: Release, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val url = r.apkUrl ?: throw IllegalStateException("no apk")
        if (!trusted(URL(url))) throw SecurityException("untrusted download host")
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val f = File(dir, "QuickEdge-update.apk")
        var ok = false
        try {
            val c = open(url)
            if (c.responseCode != 200) throw java.io.IOException("HTTP ${c.responseCode}")
            if (!trusted(c.url)) throw SecurityException("untrusted redirect")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: r.apkSize
            c.inputStream.use { input ->
                f.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastPct = -1
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val pct = (done * 100 / total).toInt()
                            if (pct != lastPct) { lastPct = pct; onProgress(pct / 100f) }
                        }
                    }
                }
            }
            if (total > 0 && f.length() != total) throw java.io.IOException("incomplete download")
            ok = true
            f
        } finally {
            if (!ok) f.delete()
        }
    }

    /**
     * With root the APK is installed silently (`pm install -r`) and the app is opened again afterwards;
     * without root the system installer is opened. Blocking: call from a background thread.
     */
    fun install(ctx: Context, apk: File): InstallResult {
        val pkg = ctx.packageName
        if (Privileges.root) {
            val tmp = "/data/local/tmp/quickedge-update.apk"
            val out = Root.exec(
                "cp '${apk.absolutePath}' $tmp && chmod 644 $tmp && pm install -r $tmp 2>&1; " +
                    "rm -f $tmp; am start -n $pkg/.MainActivity >/dev/null 2>&1",
                120_000L
            )
            // when the install succeeds this very process is replaced, so reaching this line usually means failure
            return if (out.contains("Success")) InstallResult(true)
            else InstallResult(false, message = out.lines().firstOrNull { it.isNotBlank() }?.trim())
        }
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$pkg"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return InstallResult(false, needsPermission = true)
        }
        val uri = FileProvider.getUriForFile(ctx, "$pkg.fileprovider", apk)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return InstallResult(true)
    }
}

package com.amir.chalachal

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.pm.PackageInfoCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * অনলাইন কন্ট্রোল + আপডেট।
 * - control.json (GitHub রিপোজিটরির মূল ফোল্ডারে): enabled, message, min_version_code
 * - নতুন সংস্করণ: GitHub Releases-এর সর্বশেষ ট্যাগ (v7 => ৭)
 * ইন্টারনেট না থাকলে/ফাইল না পেলে আগের অবস্থাই থাকে (কখনো ভুল করে বন্ধ হয় না)।
 */
object Remote {
    private const val CONTROL_URL = "https://raw.githubusercontent.com/AmirHamzamms/Motolog/main/control.json"
    private const val RELEASE_URL = "https://api.github.com/repos/AmirHamzamms/Motolog/releases/latest"

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences("remote", Context.MODE_PRIVATE)

    fun enabled(ctx: Context) = sp(ctx).getBoolean("enabled", true)
    fun message(ctx: Context): String = sp(ctx).getString("message", "") ?: ""
    private fun minVersion(ctx: Context) = sp(ctx).getLong("min_version", 0L)
    private fun latest(ctx: Context) = sp(ctx).getLong("latest", 0L)
    fun updateUrl(ctx: Context): String = sp(ctx).getString("update_url", "") ?: ""

    fun currentVersion(ctx: Context): Long =
        PackageInfoCompat.getLongVersionCode(ctx.packageManager.getPackageInfo(ctx.packageName, 0))

    fun updateAvailable(ctx: Context) = latest(ctx) > currentVersion(ctx)
    fun forcedUpdate(ctx: Context) = minVersion(ctx) > currentVersion(ctx)
    fun blocked(ctx: Context) = !enabled(ctx) || forcedUpdate(ctx)

    fun openUpdate(ctx: Context) {
        val u = updateUrl(ctx)
        if (u.isBlank()) return
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
        }
    }

    private fun get(u: String): String? {
        val c = URL(u).openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 8000
            c.readTimeout = 8000
            c.useCaches = false
            c.setRequestProperty("User-Agent", "ChalachalKhata")
            if (c.responseCode != 200) null else c.inputStream.bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            null
        } finally {
            c.disconnect()
        }
    }

    /** ব্যাকগ্রাউন্ড থ্রেড থেকে ডাকতে হবে। */
    fun refresh(ctx: Context) {
        val app = ctx.applicationContext
        try {
            get("$CONTROL_URL?t=${System.currentTimeMillis()}")?.let { body ->
                val j = JSONObject(body)
                sp(app).edit()
                    .putBoolean("enabled", j.optBoolean("enabled", true))
                    .putString("message", j.optString("message", ""))
                    .putLong("min_version", j.optLong("min_version_code", 0L))
                    .apply()
            }
        } catch (e: Exception) {
        }
        try {
            get(RELEASE_URL)?.let { body ->
                val j = JSONObject(body)
                val code = j.optString("tag_name", "").trim().removePrefix("v").toLongOrNull()
                if (code != null) {
                    var url = j.optString("html_url", "")
                    val assets = j.optJSONArray("assets")
                    if (assets != null && assets.length() > 0) {
                        url = assets.getJSONObject(0).optString("browser_download_url", url)
                    }
                    sp(app).edit().putLong("latest", code).putString("update_url", url).apply()
                }
            }
        } catch (e: Exception) {
        }
        if (blocked(app)) {
            TrackingService.stop(app)
        } else if (Prefs.enabled(app)) {
            TrackingService.start(app)
        }
        _version.update { it + 1 }
    }
}

class ControlWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        Store.init(applicationContext)
        Remote.refresh(applicationContext)
        return Result.success()
    }
}

object RemoteWork {
    fun schedule(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<ControlWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx.applicationContext)
            .enqueueUniquePeriodicWork("control", ExistingPeriodicWorkPolicy.KEEP, req)
    }
}

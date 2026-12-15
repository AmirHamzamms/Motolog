package com.amir.chalachal

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** phase: 0 = অপেক্ষা, 1 = ডাউনলোড হচ্ছে, 2 = ডাউনলোড শেষ (ইনস্টলের জন্য তৈরি), 3 = ত্রুটি */
data class UState(val phase: Int = 0, val pct: Int = 0, val err: String = "")

/**
 * অ্যাপের ভেতরেই নতুন APK নামিয়ে ইনস্টলের স্ক্রিন খোলে।
 * শুধু আপনার নিজের GitHub রিপোজিটরির লিংক থেকেই ডাউনলোড করে।
 */
object Updater {
    private const val ALLOWED_PREFIX = "https://github.com/AmirHamzamms/Motolog/"

    private val _state = MutableStateFlow(UState())
    val state: StateFlow<UState> = _state

    private fun apkFile(ctx: Context): File {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        return File(dir, "update.apk")
    }

    fun start(ctx: Context) {
        val app = ctx.applicationContext
        if (_state.value.phase == 1) return
        val url = Remote.updateUrl(app)
        if (!url.startsWith(ALLOWED_PREFIX) || !url.endsWith(".apk")) {
            _state.value = UState(3, 0, "ডাউনলোড লিংক পাওয়া যায়নি। ইন্টারনেট চালু করে আবার চেষ্টা করুন।")
            return
        }
        _state.value = UState(1, 0)
        Thread {
            var conn: HttpURLConnection? = null
            try {
                val out = apkFile(app)
                val part = File(out.path + ".part")
                part.delete()
                out.delete()
                conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 15_000
                conn.readTimeout = 30_000
                conn.setRequestProperty("User-Agent", "ChalachalKhata")
                if (conn.responseCode != 200) throw RuntimeException("HTTP ${conn.responseCode}")
                val total = conn.contentLengthLong
                conn.inputStream.use { input ->
                    part.outputStream().use { output ->
                        val buf = ByteArray(32 * 1024)
                        var done = 0L
                        var lastPct = -1
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            done += n
                            if (total > 0) {
                                val p = (done * 100 / total).toInt()
                                if (p != lastPct) {
                                    lastPct = p
                                    _state.value = UState(1, p)
                                }
                            }
                        }
                    }
                }
                if (part.length() < 500_000L || (total > 0 && part.length() != total)) {
                    throw RuntimeException("incomplete")
                }
                part.renameTo(out)
                _state.value = UState(2, 100)
                install(app)
            } catch (e: Exception) {
                _state.value = UState(3, 0, "ডাউনলোড হয়নি। ইন্টারনেট যাচাই করে আবার চেষ্টা করুন।")
            } finally {
                conn?.disconnect()
            }
        }.start()
    }

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val f = apkFile(app)
        if (!f.exists()) {
            _state.value = UState()
            return
        }
        try {
            if (!app.packageManager.canRequestPackageInstalls()) {
                // প্রথমবার: "এই অ্যাপকে ইনস্টলের অনুমতি দিন" সেটিংস খোলে
                app.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                return
            }
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.files", f)
            app.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            _state.value = UState(3, 0, "ইনস্টল স্ক্রিন খোলা যায়নি।")
        }
    }
}

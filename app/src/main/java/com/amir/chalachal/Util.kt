package com.amir.chalachal

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object U {
    private val months = listOf(
        "জানুয়ারি", "ফেব্রুয়ারি", "মার্চ", "এপ্রিল", "মে", "জুন",
        "জুলাই", "আগস্ট", "সেপ্টেম্বর", "অক্টোবর", "নভেম্বর", "ডিসেম্বর"
    )
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

    fun haversineM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return r * 2 * atan2(sqrt(a), sqrt(1 - a))
    }

    fun dateKey(ms: Long): String =
        Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().toString()

    fun bn(s: String): String = buildString {
        for (ch in s) append(if (ch in '0'..'9') ('০' + (ch - '0')) else ch)
    }

    fun km(meters: Double): String = bn(String.format(Locale.US, "%.1f", meters / 1000.0))

    fun time(ms: Long): String =
        bn(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(timeFmt))

    fun monthName(m: Int): String = months[m - 1]

    fun dateBn(d: LocalDate): String = bn(d.dayOfMonth.toString()) + " " + months[d.monthValue - 1] + " " + bn(d.year.toString())

    fun weekdayBn(d: LocalDate): String = when (d.dayOfWeek) {
        DayOfWeek.MONDAY -> "সোমবার"
        DayOfWeek.TUESDAY -> "মঙ্গলবার"
        DayOfWeek.WEDNESDAY -> "বুধবার"
        DayOfWeek.THURSDAY -> "বৃহস্পতিবার"
        DayOfWeek.FRIDAY -> "শুক্রবার"
        DayOfWeek.SATURDAY -> "শনিবার"
        DayOfWeek.SUNDAY -> "রবিবার"
        else -> ""
    }

    fun placeText(p: String?, lat: Double, lon: Double): String =
        p ?: (bn(String.format(Locale.US, "%.4f", lat)) + ", " + bn(String.format(Locale.US, "%.4f", lon)))
}

object Prefs {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE)
    fun enabled(ctx: Context): Boolean = sp(ctx).getBoolean("enabled", true)
    fun setEnabled(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("enabled", v).apply()
    }
}

object Perm {
    private fun granted(ctx: Context, p: String) =
        ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    fun fine(ctx: Context) = granted(ctx, Manifest.permission.ACCESS_FINE_LOCATION)
    fun background(ctx: Context) =
        if (Build.VERSION.SDK_INT >= 29) granted(ctx, Manifest.permission.ACCESS_BACKGROUND_LOCATION) else true
    fun notif(ctx: Context) =
        if (Build.VERSION.SDK_INT >= 33) granted(ctx, Manifest.permission.POST_NOTIFICATIONS) else true
    fun battery(ctx: Context): Boolean {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(ctx.packageName)
    }
    fun allOk(ctx: Context) = fine(ctx) && background(ctx) && notif(ctx) && battery(ctx)
}

object Geo {
    @Suppress("DEPRECATION")
    fun name(ctx: Context, lat: Double, lon: Double): String? {
        return try {
            if (!Geocoder.isPresent()) return null
            val a = Geocoder(ctx, Locale("bn", "BD")).getFromLocation(lat, lon, 1)?.firstOrNull()
                ?: return null
            val parts = listOfNotNull(
                a.thoroughfare ?: a.featureName?.takeIf { f -> f.any { it.isLetter() } },
                a.subLocality,
                a.locality,
            ).distinct().take(2)
            if (parts.isEmpty()) null else parts.joinToString(", ")
        } catch (e: Exception) {
            null
        }
    }

    /** নেট না থাকলে নাম খালি থাকে; পরে নেট পেলে এখান থেকেই ভরে যায়। */
    fun fillMissing(ctx: Context) {
        for (t in Store.missingPlaces()) {
            val s = if (t.startPlace == null) name(ctx, t.startLat, t.startLon) else null
            val e = if (t.endPlace == null) name(ctx, t.endLat, t.endLon) else null
            Store.updatePlaces(t.id, s, e)
        }
    }
}

object Export {
    private fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""

    /** Excel-এ সরাসরি খোলার উপযোগী UTF-8 (BOM সহ) CSV। */
    fun csv(ctx: Context, ym: String) {
        val trips = Store.tripsForMonth(ym)
        val sb = StringBuilder("\uFEFF")
        sb.append("তারিখ,শুরু,শেষ,কিমি,কোথা থেকে,কোথায়,ধরন,নোট\n")
        val fmt = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
        val zone = ZoneId.systemDefault()
        for (t in trips) {
            val st = Instant.ofEpochMilli(t.startMs).atZone(zone).format(fmt)
            val en = Instant.ofEpochMilli(t.endMs).atZone(zone).format(fmt)
            sb.append(t.date).append(',')
                .append(st).append(',')
                .append(en).append(',')
                .append(String.format(Locale.US, "%.2f", t.distanceM / 1000.0)).append(',')
                .append(q(t.startPlace ?: "${t.startLat},${t.startLon}")).append(',')
                .append(q(t.endPlace ?: "${t.endLat},${t.endLon}")).append(',')
                .append(q(t.category)).append(',')
                .append(q(t.note)).append('\n')
        }
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        val f = File(dir, "chalachal_$ym.csv")
        f.writeText(sb.toString(), Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, "এক্সপোর্ট").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

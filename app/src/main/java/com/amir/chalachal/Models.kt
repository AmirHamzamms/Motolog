package com.amir.chalachal

data class Trip(
    val id: Long,
    val date: String,
    val startMs: Long,
    val endMs: Long,
    val distanceM: Double,
    val startLat: Double,
    val startLon: Double,
    val endLat: Double,
    val endLon: Double,
    val startPlace: String?,
    val endPlace: String?,
    val note: String,
    val category: String,
    val status: String,
) {
    val isActive: Boolean get() = status == "active"
}

data class Pt(val lat: Double, val lon: Double)

/** ট্র্যাকিংয়ের সব সীমা এক জায়গায় — দরকারে এখান থেকেই বদলানো যাবে। */
object Cfg {
    val categories = listOf("অফিস", "শাখা ভিজিট", "ব্যক্তিগত", "অন্যান্য")
    const val IDLE_INTERVAL_MS = 30_000L      // বসে থাকলে কম ব্যাটারি খরচের মোড
    const val MOVE_INTERVAL_MS = 5_000L       // চলার সময় নিখুঁত GPS
    const val START_DIST_M = 60.0             // এত মিটার সরলে ট্রিপ শুরুর বিবেচনা
    const val START_SPEED_MS = 2.5            // কমপক্ষে ~৯ কিমি/ঘণ্টা গতি
    const val MAX_ACCURACY_M = 35f            // এর চেয়ে খারাপ GPS পয়েন্ট বাদ
    const val IDLE_MAX_ACCURACY_M = 200f
    const val MAX_SPEED_MS = 45.0             // অসম্ভব লাফ (১৬২ কিমি/ঘণ্টা+) বাদ
    const val MIN_STEP_M = 8.0                // GPS কাঁপুনি ফিল্টার
    const val STOP_AFTER_MS = 4 * 60_000L     // ৪ মিনিট থেমে থাকলে ট্রিপ শেষ
    const val MIN_TRIP_M = 150.0              // এর চেয়ে ছোট ট্রিপ মুছে যাবে
}

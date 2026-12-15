package com.amir.chalachal

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import java.util.concurrent.Executors

/**
 * ব্যাকগ্রাউন্ড ট্র্যাকিং সার্ভিস।
 * - বসে থাকলে: কম ব্যাটারির লোকেশন মোড (৩০ সেকেন্ড পরপর)
 * - চলা শুরু হলে: নিখুঁত GPS (৫ সেকেন্ড পরপর), ট্রিপ রেকর্ড শুরু
 * - ৪ মিনিট থেমে থাকলে: ট্রিপ সেভ, আবার কম ব্যাটারি মোড
 */
class TrackingService : Service() {

    companion object {
        private const val CH = "tracking"
        private const val NID = 11

        @Volatile
        var running = false

        fun start(ctx: Context) {
            if (!Perm.fine(ctx) || Remote.blocked(ctx)) return
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, TrackingService::class.java))
            } catch (e: Exception) {
                // ব্যাকগ্রাউন্ড থেকে চালু করতে না দিলে অ্যাপ খুললে আবার চালু হবে
            }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, TrackingService::class.java))
        }
    }

    private lateinit var client: FusedLocationProviderClient
    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()

    private var started = false
    private var destroyed = false
    private var moving = false
    private var anchor: Location? = null
    private var last: Location? = null
    private var tripId = -1L
    private var distM = 0.0
    private var lastMoveMs = 0L
    private var lastRemoteCheck = 0L

    private val netCb = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            val now = System.currentTimeMillis()
            if (now - lastRemoteCheck < 5 * 60_000L) return
            lastRemoteCheck = now
            try {
                io.execute { Remote.refresh(applicationContext) }
            } catch (e: Exception) {
            }
        }
    }

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            for (l in result.locations) {
                if (moving) onMoving(l) else onIdle(l)
            }
        }
    }

    private val idleCheck = object : Runnable {
        override fun run() {
            if (!moving) return
            if (System.currentTimeMillis() - lastMoveMs >= Cfg.STOP_AFTER_MS) {
                finishTrip(resume = true)
            } else {
                handler.postDelayed(this, 30_000L)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        client = LocationServices.getFusedLocationProviderClient(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "ট্র্যাকিং", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            val n = notification(statusText())
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(NID, n)
            }
        } catch (e: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!started) {
            started = true
            running = true
            recoverActive()
            requestUpdates(moveMode = false)
            try {
                getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(netCb)
            } catch (e: Exception) {
            }
        }
        return START_STICKY
    }

    // ---------- লোকেশন ----------

    @SuppressLint("MissingPermission")
    private fun requestUpdates(moveMode: Boolean) {
        val req = if (moveMode) {
            LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, Cfg.MOVE_INTERVAL_MS)
                .setMinUpdateIntervalMillis(3_000L)
                .build()
        } else {
            LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, Cfg.IDLE_INTERVAL_MS)
                .setMinUpdateIntervalMillis(15_000L)
                .setMinUpdateDistanceMeters(20f)
                .build()
        }
        try {
            client.removeLocationUpdates(callback).addOnCompleteListener {
                if (!destroyed) {
                    try {
                        client.requestLocationUpdates(req, callback, Looper.getMainLooper())
                    } catch (e: SecurityException) {
                        stopSelf()
                    }
                }
            }
        } catch (e: SecurityException) {
            stopSelf()
        }
    }

    private fun onIdle(l: Location) {
        if (l.hasAccuracy() && l.accuracy > Cfg.IDLE_MAX_ACCURACY_M) return
        val a = anchor
        if (a == null) {
            anchor = l
            return
        }
        val d = U.haversineM(a.latitude, a.longitude, l.latitude, l.longitude)
        val dt = (l.time - a.time) / 1000.0
        if (dt > 0 && d >= Cfg.START_DIST_M && d / dt >= Cfg.START_SPEED_MS) {
            startTrip(a, l, d)
        } else {
            anchor = l
        }
    }

    private fun startTrip(a: Location, l: Location, d: Double) {
        val now = System.currentTimeMillis()
        moving = true
        distM = d
        last = l
        lastMoveMs = now
        val startMs = minOf(a.time, now)
        tripId = Store.createTrip(startMs, a.latitude, a.longitude)
        Store.addPoint(tripId, a.latitude, a.longitude, a.time)
        Store.addPoint(tripId, l.latitude, l.longitude, l.time)
        Store.updateProgress(tripId, distM, l.time, l.latitude, l.longitude)
        requestUpdates(moveMode = true)
        handler.removeCallbacks(idleCheck)
        handler.postDelayed(idleCheck, 30_000L)
        updateNotification()
    }

    private fun onMoving(l: Location) {
        if (l.hasAccuracy() && l.accuracy > Cfg.MAX_ACCURACY_M) return
        val p = last ?: return
        val d = U.haversineM(p.latitude, p.longitude, l.latitude, l.longitude)
        val dt = maxOf((l.time - p.time) / 1000.0, 1.0)
        if (d / dt > Cfg.MAX_SPEED_MS) return // GPS লাফ
        val now = System.currentTimeMillis()
        if (d >= Cfg.MIN_STEP_M) {
            distM += d
            last = l
            lastMoveMs = now
            Store.addPoint(tripId, l.latitude, l.longitude, l.time)
            Store.updateProgress(tripId, distM, l.time, l.latitude, l.longitude)
            updateNotification()
        } else if (l.hasSpeed() && l.speed > 1.5f) {
            lastMoveMs = now
        }
    }

    private fun finishTrip(resume: Boolean) {
        handler.removeCallbacks(idleCheck)
        val l = last
        if (tripId >= 0) {
            if (l == null || distM < Cfg.MIN_TRIP_M) {
                Store.deleteTrip(tripId)
            } else {
                Store.finishTrip(tripId, l.time, distM, l.latitude, l.longitude)
                fillPlaces()
            }
        }
        moving = false
        tripId = -1L
        anchor = l
        last = null
        distM = 0.0
        if (resume) {
            requestUpdates(moveMode = false)
            updateNotification()
        }
    }

    /** সার্ভিস আগে হঠাৎ বন্ধ হলে অসমাপ্ত ট্রিপ সেভ করে নেয়। */
    private fun recoverActive() {
        for (t in Store.activeTrips()) {
            if (t.distanceM < Cfg.MIN_TRIP_M) {
                Store.deleteTrip(t.id)
            } else {
                Store.finishTrip(t.id, t.endMs, t.distanceM, t.endLat, t.endLon)
            }
        }
        fillPlaces()
    }

    private fun fillPlaces() {
        try {
            io.execute { Geo.fillMissing(applicationContext) }
        } catch (e: Exception) {
        }
    }

    // ---------- নোটিফিকেশন ----------

    private fun statusText(): String {
        val today = Store.distanceForDate(U.dateKey(System.currentTimeMillis()))
        val s = if (moving) "ট্রিপ চলছে" else "অপেক্ষায়"
        return "$s • আজ ${U.km(today)} কিমি"
    }

    private fun notification(text: String): Notification {
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("চলাচল খাতা")
            .setContentText(text)
            .setContentIntent(pi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun updateNotification() {
        getSystemService(NotificationManager::class.java).notify(NID, notification(statusText()))
    }

    override fun onDestroy() {
        destroyed = true
        handler.removeCallbacksAndMessages(null)
        if (moving) finishTrip(resume = false)
        try {
            client.removeLocationUpdates(callback)
        } catch (e: Exception) {
        }
        try {
            getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(netCb)
        } catch (e: Exception) {
        }
        running = false
        io.shutdown()
        super.onDestroy()
    }
}

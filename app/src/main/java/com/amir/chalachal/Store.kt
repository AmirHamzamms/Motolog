package com.amir.chalachal

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

internal class DbHelper(ctx: Context) : SQLiteOpenHelper(ctx, "chalachal.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE trips(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                date TEXT NOT NULL,
                start_ms INTEGER NOT NULL,
                end_ms INTEGER NOT NULL,
                distance_m REAL NOT NULL,
                start_lat REAL, start_lon REAL, end_lat REAL, end_lon REAL,
                start_place TEXT, end_place TEXT,
                note TEXT NOT NULL DEFAULT '',
                category TEXT NOT NULL DEFAULT 'অফিস',
                status TEXT NOT NULL
            )"""
        )
        db.execSQL("CREATE TABLE points(id INTEGER PRIMARY KEY AUTOINCREMENT, trip_id INTEGER NOT NULL, lat REAL NOT NULL, lon REAL NOT NULL, t INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX idx_points_trip ON points(trip_id)")
        db.execSQL("CREATE INDEX idx_trips_date ON trips(date)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
}

object Store {
    private const val COLS =
        "id,date,start_ms,end_ms,distance_m,start_lat,start_lon,end_lat,end_lon,start_place,end_place,note,category,status"

    private var helper: DbHelper? = null
    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes

    @Synchronized
    fun init(ctx: Context) {
        if (helper == null) helper = DbHelper(ctx.applicationContext)
    }

    private val db: SQLiteDatabase get() = helper!!.writableDatabase

    private fun bump() {
        _changes.update { it + 1 }
    }

    private fun toTrip(c: Cursor) = Trip(
        id = c.getLong(0),
        date = c.getString(1),
        startMs = c.getLong(2),
        endMs = c.getLong(3),
        distanceM = c.getDouble(4),
        startLat = c.getDouble(5),
        startLon = c.getDouble(6),
        endLat = c.getDouble(7),
        endLon = c.getDouble(8),
        startPlace = if (c.isNull(9)) null else c.getString(9),
        endPlace = if (c.isNull(10)) null else c.getString(10),
        note = c.getString(11) ?: "",
        category = c.getString(12) ?: Cfg.categories[0],
        status = c.getString(13),
    )

    private fun queryTrips(sql: String, args: Array<String> = emptyArray()): List<Trip> {
        val out = ArrayList<Trip>()
        db.rawQuery(sql, args).use { c -> while (c.moveToNext()) out.add(toTrip(c)) }
        return out
    }

    fun createTrip(startMs: Long, lat: Double, lon: Double): Long {
        val v = ContentValues().apply {
            put("date", U.dateKey(startMs))
            put("start_ms", startMs)
            put("end_ms", startMs)
            put("distance_m", 0.0)
            put("start_lat", lat)
            put("start_lon", lon)
            put("end_lat", lat)
            put("end_lon", lon)
            put("note", "")
            put("category", Cfg.categories[0])
            put("status", "active")
        }
        val id = db.insert("trips", null, v)
        bump()
        return id
    }

    fun addPoint(tripId: Long, lat: Double, lon: Double, t: Long) {
        val v = ContentValues().apply {
            put("trip_id", tripId)
            put("lat", lat)
            put("lon", lon)
            put("t", t)
        }
        db.insert("points", null, v)
    }

    fun updateProgress(id: Long, distM: Double, endMs: Long, lat: Double, lon: Double) {
        db.execSQL(
            "UPDATE trips SET distance_m=?, end_ms=?, end_lat=?, end_lon=? WHERE id=?",
            arrayOf<Any>(distM, endMs, lat, lon, id)
        )
        bump()
    }

    fun finishTrip(id: Long, endMs: Long, distM: Double, lat: Double, lon: Double) {
        db.execSQL(
            "UPDATE trips SET distance_m=?, end_ms=?, end_lat=?, end_lon=?, status='done' WHERE id=?",
            arrayOf<Any>(distM, endMs, lat, lon, id)
        )
        bump()
    }

    fun deleteTrip(id: Long) {
        db.delete("points", "trip_id=?", arrayOf(id.toString()))
        db.delete("trips", "id=?", arrayOf(id.toString()))
        bump()
    }

    fun updateNote(id: Long, note: String, category: String) {
        val v = ContentValues().apply {
            put("note", note)
            put("category", category)
        }
        db.update("trips", v, "id=?", arrayOf(id.toString()))
        bump()
    }

    fun updatePlaces(id: Long, startPlace: String?, endPlace: String?) {
        if (startPlace == null && endPlace == null) return
        val v = ContentValues()
        if (startPlace != null) v.put("start_place", startPlace)
        if (endPlace != null) v.put("end_place", endPlace)
        db.update("trips", v, "id=?", arrayOf(id.toString()))
        bump()
    }

    fun activeTrips(): List<Trip> =
        queryTrips("SELECT $COLS FROM trips WHERE status='active' ORDER BY id DESC")

    fun tripsForDate(date: String): List<Trip> =
        queryTrips("SELECT $COLS FROM trips WHERE date=? ORDER BY start_ms DESC", arrayOf(date))

    fun tripsForMonth(ym: String): List<Trip> =
        queryTrips("SELECT $COLS FROM trips WHERE date LIKE ? ORDER BY start_ms ASC", arrayOf("$ym-%"))

    fun missingPlaces(): List<Trip> = queryTrips(
        "SELECT $COLS FROM trips WHERE status='done' AND (start_place IS NULL OR end_place IS NULL) ORDER BY id DESC LIMIT 20"
    )

    fun distanceForDate(date: String): Double {
        db.rawQuery("SELECT COALESCE(SUM(distance_m),0) FROM trips WHERE date=?", arrayOf(date)).use { c ->
            return if (c.moveToFirst()) c.getDouble(0) else 0.0
        }
    }

    fun dailyTotals(ym: String): List<Pair<String, Double>> {
        val out = ArrayList<Pair<String, Double>>()
        db.rawQuery(
            "SELECT date, SUM(distance_m) FROM trips WHERE date LIKE ? GROUP BY date ORDER BY date DESC",
            arrayOf("$ym-%")
        ).use { c -> while (c.moveToNext()) out.add(c.getString(0) to c.getDouble(1)) }
        return out
    }

    fun categoryTotals(ym: String): List<Pair<String, Double>> {
        val out = ArrayList<Pair<String, Double>>()
        db.rawQuery(
            "SELECT category, SUM(distance_m) FROM trips WHERE date LIKE ? GROUP BY category ORDER BY 2 DESC",
            arrayOf("$ym-%")
        ).use { c -> while (c.moveToNext()) out.add(c.getString(0) to c.getDouble(1)) }
        return out
    }

    fun points(tripId: Long): List<Pt> {
        val out = ArrayList<Pt>()
        db.rawQuery("SELECT lat, lon FROM points WHERE trip_id=? ORDER BY id", arrayOf(tripId.toString()))
            .use { c -> while (c.moveToNext()) out.add(Pt(c.getDouble(0), c.getDouble(1))) }
        return out
    }
}

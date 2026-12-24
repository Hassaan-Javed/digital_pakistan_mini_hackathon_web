package com.hxh.besafe.util

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.Location
import android.os.BatteryManager

object GeoUtils {
    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val out = FloatArray(1)
        Location.distanceBetween(lat1, lon1, lat2, lon2, out)
        return out[0]
    }
}

object BatteryReader {
    fun readPercent(context: Context): Int? {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return null
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return null
        return ((level * 100f) / scale).toInt().coerceIn(0, 100)
    }
}

/**
 * Pure D11 location write throttle:
 * - First fix writes immediately.
 * - Subsequent fixes write after 5 s if moved >= 3 m, otherwise after 30 s.
 */
class LocationThrottle(
    private val minMoveIntervalMs: Long = 5_000L,
    private val stationaryIntervalMs: Long = 30_000L,
    private val minMoveMeters: Double = 3.0,
) {
    private var lastWriteMs: Long = -1L
    private var lastLat: Double = Double.NaN
    private var lastLon: Double = Double.NaN

    fun shouldWrite(lat: Double, lon: Double, nowMs: Long): Boolean {
        if (lastWriteMs < 0L || lastLat.isNaN()) {
            record(lat, lon, nowMs)
            return true
        }
        val elapsed = nowMs - lastWriteMs
        if (elapsed >= stationaryIntervalMs) {
            record(lat, lon, nowMs)
            return true
        }
        if (elapsed >= minMoveIntervalMs && haversineMeters(lastLat, lastLon, lat, lon) >= minMoveMeters) {
            record(lat, lon, nowMs)
            return true
        }
        return false
    }

    fun reset() {
        lastWriteMs = -1L
        lastLat = Double.NaN
        lastLon = Double.NaN
    }

    private fun record(lat: Double, lon: Double, nowMs: Long) {
        lastWriteMs = nowMs
        lastLat = lat
        lastLon = lon
    }

    companion object {
        fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6_371_000.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
                Math.sin(dLon / 2) * Math.sin(dLon / 2)
            val c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
            return r * c
        }
    }
}

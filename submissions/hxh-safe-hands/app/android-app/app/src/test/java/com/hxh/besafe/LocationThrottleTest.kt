package com.hxh.besafe

import com.hxh.besafe.util.LocationThrottle
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationThrottleTest {
    @Test
    fun followsD11MoveAndStationaryIntervals() {
        val t = LocationThrottle(minMoveIntervalMs = 5_000L, stationaryIntervalMs = 30_000L, minMoveMeters = 3.0)
        // First fix writes immediately
        assertTrue(t.shouldWrite(31.5204, 74.3587, nowMs = 0L))
        // Too soon (< 5 s) even if moved
        assertFalse(t.shouldWrite(31.5210, 74.3590, nowMs = 2_000L))
        // Stationary after 5 s -> skip
        assertFalse(t.shouldWrite(31.5204, 74.3587, nowMs = 6_000L))
        // Moved >= 3 m after 5 s -> write
        assertTrue(t.shouldWrite(31.5205, 74.3588, nowMs = 6_000L))
        // Stationary for >= 30 s -> heartbeat write
        assertTrue(t.shouldWrite(31.5205, 74.3588, nowMs = 36_000L))
    }
}

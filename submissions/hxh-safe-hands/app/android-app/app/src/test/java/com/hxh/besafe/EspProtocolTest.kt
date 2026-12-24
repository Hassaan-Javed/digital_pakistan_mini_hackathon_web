package com.hxh.besafe

import com.hxh.besafe.ble.EspProtocol
import com.hxh.besafe.data.model.IncidentLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EspProtocolTest {
    @Test
    fun parseValidPayload() {
        val frame = EspProtocol.parseButtonPayload(byteArrayOf(0x02, 0x0A))
        assertNotNull(frame)
        assertEquals(IncidentLevel.DANGER, frame!!.level)
        assertEquals(10, frame.sequence)
    }

    @Test
    fun parseRejectsInvalidLevelAndShortPayload() {
        assertNull(EspProtocol.parseButtonPayload(byteArrayOf(0x01)))
        assertNull(EspProtocol.parseButtonPayload(byteArrayOf(0x00, 0x01)))
        assertNull(EspProtocol.parseButtonPayload(byteArrayOf(0x04, 0x01)))
        assertNull(EspProtocol.parseButtonPayload(null))
    }

    @Test
    fun deduplicatorDropsExactRepeatWithinWindow() {
        val d = EspProtocol.FrameDeduplicator(rebootWindowMs = 2_000L)
        val f1 = EspProtocol.ButtonFrame(IncidentLevel.WARNING, 1)
        assertTrue(d.accept(f1, nowMs = 1_000L))
        assertFalse(d.accept(f1, nowMs = 1_500L))
    }

    @Test
    fun deduplicatorAcceptsSequenceWrapAround() {
        val d = EspProtocol.FrameDeduplicator(rebootWindowMs = 2_000L)
        assertTrue(d.accept(EspProtocol.ButtonFrame(IncidentLevel.WARNING, 255), nowMs = 1_000L))
        assertTrue(d.accept(EspProtocol.ButtonFrame(IncidentLevel.DANGER, 0), nowMs = 1_500L))
    }

    @Test
    fun deduplicatorAcceptsRebootResetAfterWindow() {
        val d = EspProtocol.FrameDeduplicator(rebootWindowMs = 2_000L)
        assertTrue(d.accept(EspProtocol.ButtonFrame(IncidentLevel.WARNING, 1), nowMs = 1_000L))
        assertTrue(d.accept(EspProtocol.ButtonFrame(IncidentLevel.WARNING, 1), nowMs = 4_000L))
    }
}

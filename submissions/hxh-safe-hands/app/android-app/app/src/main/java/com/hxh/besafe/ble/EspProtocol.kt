package com.hxh.besafe.ble

import com.hxh.besafe.data.model.IncidentLevel
import java.util.UUID

object EspProtocol {
    val SERVICE_UUID: UUID = UUID.fromString("7a1e0001-5afe-4a8d-9c3b-5afe4a9d0001")
    val BUTTON_CHAR_UUID: UUID = UUID.fromString("7a1e0002-5afe-4a8d-9c3b-5afe4a9d0001")
    val CONTROL_CHAR_UUID: UUID = UUID.fromString("7a1e0003-5afe-4a8d-9c3b-5afe4a9d0001")
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    val BATTERY_SERVICE_UUID: UUID = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
    val BATTERY_LEVEL_CHAR_UUID: UUID = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")

    const val CMD_OFF: Byte = 0x00
    const val CMD_CONFIRM: Byte = 0x01
    const val CMD_ERROR: Byte = 0x02

    const val DEVICE_NAME_PREFIX = "SafeHands-"

    data class ButtonFrame(
        val level: IncidentLevel,
        val sequence: Int,
    )

    fun parseButtonPayload(bytes: ByteArray?): ButtonFrame? {
        if (bytes == null || bytes.size < 2) return null
        val levelByte = bytes[0].toInt() and 0xFF
        val seq = bytes[1].toInt() and 0xFF
        val level = IncidentLevel.fromCode(levelByte) ?: return null
        return ButtonFrame(level = level, sequence = seq)
    }

    /**
     * Drops duplicate BLE retransmits of the exact same (level, seq).
     * Treats a sequence drop back to a small value as an ESP32 reboot if > 2 s elapsed.
     */
    class FrameDeduplicator(private val rebootWindowMs: Long = 2_000L) {
        private var lastLevel: Int = -1
        private var lastSeq: Int = -1
        private var lastTimeMs: Long = -1L

        fun accept(frame: ButtonFrame, nowMs: Long): Boolean {
            if (lastTimeMs < 0L) {
                record(frame, nowMs)
                return true
            }
            val elapsed = nowMs - lastTimeMs
            if (frame.level.code == lastLevel && frame.sequence == lastSeq) {
                // Allow exact repeat after reboot window ONLY when seq is small (fresh boot).
                if (frame.sequence <= 3 && elapsed > rebootWindowMs) {
                    record(frame, nowMs)
                    return true
                }
                return false
            }
            // Reboot heuristic: seq dropped steeply after > 2 s (and not normal 255 -> 0 wrap).
            val normalWrap = lastSeq >= 250 && frame.sequence <= 5
            if (frame.sequence < lastSeq && !normalWrap && elapsed <= rebootWindowMs) {
                return false
            }
            record(frame, nowMs)
            return true
        }

        fun reset() {
            lastLevel = -1
            lastSeq = -1
            lastTimeMs = -1L
        }

        private fun record(frame: ButtonFrame, nowMs: Long) {
            lastLevel = frame.level.code
            lastSeq = frame.sequence
            lastTimeMs = nowMs
        }
    }
}

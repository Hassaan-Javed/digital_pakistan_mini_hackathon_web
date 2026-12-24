package com.hxh.besafe

import com.hxh.besafe.data.local.ContactJsonCodec
import com.hxh.besafe.data.model.Contact
import com.hxh.besafe.util.PhoneUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneAndContactTest {
    @Test
    fun blocksEmergencyNumbers() {
        assertTrue(PhoneUtils.isBlockedEmergencyNumber("15"))
        assertTrue(PhoneUtils.isBlockedEmergencyNumber("1122"))
        assertTrue(PhoneUtils.isBlockedEmergencyNumber("911"))
        assertTrue(PhoneUtils.isBlockedEmergencyNumber("112"))
        assertFalse(PhoneUtils.isBlockedEmergencyNumber("+923001234567"))
    }

    @Test
    fun normalizesPakistanNumbers() {
        assertEquals("+923001234567", PhoneUtils.normalizeToE164("0300-1234567", "PK"))
        assertEquals("+923001234567", PhoneUtils.normalizeToE164("+92 300 1234567", "PK"))
    }

    @Test
    fun contactJsonRoundTripEnforcesMaxFiveAndOrder() {
        val list = (1..7).map { i ->
            Contact(id = "id_$i", name = "Friend $i", phone = "+92300000000$i", relation = "Friend", order = i)
        }
        val encoded = ContactJsonCodec.encode(list)
        val decoded = ContactJsonCodec.decode(encoded)
        assertEquals(5, decoded.size)
        assertEquals("Friend 1", decoded[0].name)
        assertEquals(0, decoded[0].order)
        assertEquals("Friend 5", decoded[4].name)
        assertEquals(4, decoded[4].order)
    }
}

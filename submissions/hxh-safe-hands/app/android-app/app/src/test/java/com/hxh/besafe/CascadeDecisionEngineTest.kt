package com.hxh.besafe

import com.hxh.besafe.data.model.Contact
import com.hxh.besafe.engine.CascadeDecisionEngine
import com.hxh.besafe.engine.CascadeStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CascadeDecisionEngineTest {
    private val contacts = listOf(
        Contact(id = "1", name = "Maya", phone = "+923001112233", order = 0),
        Contact(id = "2", name = "Priya", phone = "+923004445566", order = 1),
    )

    @Test
    fun callsInOrderAndStopsAfterTwoRounds() {
        val engine = CascadeDecisionEngine(contacts, maxRounds = 2)
        val s1 = engine.nextStep(null, hasRescuerAck = false, isCancelled = false) as CascadeStep.Dial
        assertEquals("Maya", s1.contact.name)
        assertEquals(1, s1.round)

        val s2 = engine.nextStep(0L, hasRescuerAck = false, isCancelled = false) as CascadeStep.Dial
        assertEquals("Priya", s2.contact.name)
        assertEquals(1, s2.round)

        val s3 = engine.nextStep(0L, hasRescuerAck = false, isCancelled = false) as CascadeStep.Dial
        assertEquals("Maya", s3.contact.name)
        assertEquals(2, s3.round)

        val s4 = engine.nextStep(0L, hasRescuerAck = false, isCancelled = false) as CascadeStep.Dial
        assertEquals("Priya", s4.contact.name)
        assertEquals(2, s4.round)

        val end = engine.nextStep(0L, hasRescuerAck = false, isCancelled = false)
        assertTrue(end is CascadeStep.StopExhausted)
    }

    @Test
    fun stopsWhenAnsweredOrAcknowledged() {
        val e1 = CascadeDecisionEngine(contacts)
        e1.nextStep(null, hasRescuerAck = false, isCancelled = false)
        assertTrue(e1.nextStep(12L, hasRescuerAck = false, isCancelled = false) is CascadeStep.StopAnswered)

        val e2 = CascadeDecisionEngine(contacts)
        assertTrue(e2.nextStep(null, hasRescuerAck = true, isCancelled = false) is CascadeStep.StopAcknowledged)

        val e3 = CascadeDecisionEngine(contacts)
        assertTrue(e3.nextStep(null, hasRescuerAck = false, isCancelled = true) is CascadeStep.StopCancelled)
    }
}

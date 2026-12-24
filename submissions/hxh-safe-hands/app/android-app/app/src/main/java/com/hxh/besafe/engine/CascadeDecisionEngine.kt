package com.hxh.besafe.engine

import com.hxh.besafe.data.model.Contact

sealed interface CascadeStep {
    data class Dial(val contact: Contact, val contactIndex: Int, val round: Int) : CascadeStep
    data object StopAnswered : CascadeStep
    data object StopAcknowledged : CascadeStep
    data object StopCancelled : CascadeStep
    data object StopExhausted : CascadeStep
}

/**
 * Pure call-cascade decision engine (PRD FR-13 rules):
 * - Sequential calls in contact order (max 5).
 * - Duration 0 -> call next contact; duration > 0 -> stop.
 * - Stop immediately if any rescuer acknowledges or user cancels.
 * - Repeat the list at most 2 rounds.
 */
class CascadeDecisionEngine(
    private val contacts: List<Contact>,
    private val maxRounds: Int = 2,
) {
    private var nextIndex = 0
    private var round = 1

    fun nextStep(
        lastCallDurationSec: Long?,
        hasRescuerAck: Boolean,
        isCancelled: Boolean,
    ): CascadeStep {
        if (isCancelled) return CascadeStep.StopCancelled
        if (hasRescuerAck) return CascadeStep.StopAcknowledged
        if (contacts.isEmpty()) return CascadeStep.StopExhausted
        if (lastCallDurationSec != null && lastCallDurationSec > 0L) return CascadeStep.StopAnswered

        if (nextIndex >= contacts.size) {
            if (round >= maxRounds) return CascadeStep.StopExhausted
            round += 1
            nextIndex = 0
        }
        val contact = contacts[nextIndex]
        val step = CascadeStep.Dial(contact = contact, contactIndex = nextIndex, round = round)
        nextIndex += 1
        return step
    }
}

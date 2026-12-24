package com.hxh.besafe

import com.hxh.besafe.data.model.IncidentLevel
import com.hxh.besafe.engine.ActiveIncidentSnapshot
import com.hxh.besafe.engine.CoordinatorState
import com.hxh.besafe.engine.IncidentActionHandler
import com.hxh.besafe.engine.IncidentCoordinator
import com.hxh.besafe.engine.TriggerResult
import com.hxh.besafe.engine.TriggerSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IncidentCoordinatorTest {

    private class FakeHandler : IncidentActionHandler {
        val started = mutableListOf<ActiveIncidentSnapshot>()
        val upgraded = mutableListOf<Pair<IncidentLevel, IncidentLevel>>()
        val resolved = mutableListOf<String>()

        override fun onIncidentStarted(snapshot: ActiveIncidentSnapshot) {
            started.add(snapshot)
        }

        override fun onIncidentUpgraded(snapshot: ActiveIncidentSnapshot, from: IncidentLevel) {
            upgraded.add(from to snapshot.level)
        }

        override fun onIncidentResolved(incidentId: String) {
            resolved.add(incidentId)
        }
    }

    @Test
    fun startsUpgradesIgnoresLowerAndResolves() = runTest {
        val handler = FakeHandler()
        val coordinator = IncidentCoordinator(handler, idGenerator = { "inc_1" }, clock = { 1000L })

        val r1 = coordinator.onTrigger(IncidentLevel.WARNING, TriggerSource.WearableBle)
        assertTrue(r1 is TriggerResult.Started)
        assertEquals(1, handler.started.size)
        assertTrue(handler.started.first().fakeCallScheduled)

        val rDup = coordinator.onTrigger(IncidentLevel.WARNING, TriggerSource.Screen)
        assertTrue(rDup is TriggerResult.IgnoredLowerOrEqual)

        val r2 = coordinator.onTrigger(IncidentLevel.DANGER, TriggerSource.WearableBle)
        assertTrue(r2 is TriggerResult.Upgraded)
        val active = (coordinator.state.value as CoordinatorState.Active).incident
        assertEquals(IncidentLevel.DANGER, active.level)
        assertFalse(active.fakeCallScheduled)
        assertTrue(active.isRecording)

        val rLower = coordinator.onTrigger(IncidentLevel.WARNING, TriggerSource.Screen)
        assertTrue(rLower is TriggerResult.IgnoredLowerOrEqual)

        val r3 = coordinator.onTrigger(IncidentLevel.CATASTROPHE, TriggerSource.Screen)
        assertTrue(r3 is TriggerResult.Upgraded)
        assertEquals(2, handler.upgraded.size)

        assertTrue(coordinator.resolveCurrent())
        assertEquals(CoordinatorState.Idle, coordinator.state.value)
        assertEquals(listOf("inc_1"), handler.resolved)
        assertFalse(coordinator.resolveCurrent())
    }
}

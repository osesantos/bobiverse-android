package com.osesantos.bobiverse.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertsTest {
    private val vessel = Device("36D4711F", "heaven_vessel", host = true)
    private val drone = Device("75A74A59", "transport_drone", capacity = 0.2)
    private val snap = Snapshot(
        replicants = listOf(Replicant("R", "Tom-1", devices = listOf(vessel, drone))),
        events = listOf(
            Event("5", "message.new", summary = "Completed your first location event"),
            Event("4", "travel.arrived", deviceCode = "36D4711F", summary = "arrived at KENUEL"),
            Event("3", "travel.arrived", deviceCode = "75A74A59", summary = "arrived at CORJORYX-5"),
            Event("2", "event.completed", summary = "electronics shortage completed"),
            Event("1", "mining.started", summary = "mining carbon"),
        ),
    )

    @Test
    fun theChosenEventsAlertAndOnlyVesselArrivalsCount() {
        val a = alerts(snap)
        assertEquals(listOf(AlertKind.DEVICE, AlertKind.MESSAGE, AlertKind.ARRIVED, AlertKind.MISSION), a.map { it.kind })
        assertEquals("transport drone 75A74A59 hull 20%", a[0].text)
        assertNull("a drone's arrival is not an alert", alertOf(snap.events[2], setOf("36D4711F")))
        assertEquals(AlertKind.IMPACT, alertOf(Event("9", "system.impact_warning"), emptySet())!!.kind)
        assertEquals(AlertKind.DEPLETED, alertOf(Event("9", "mining.resource_depleted"), emptySet())!!.kind)
    }

    @Test
    fun onlyNewEventsRaiseABannerAndNeverOnTheFirstRefresh() {
        assertTrue("opening the app does not replay old events", newAlerts(null, snap).isEmpty())
        val fresh = snap.copy(events = listOf(Event("6", "system.impact_warning", summary = "impact warning at KENUEL-2")) + snap.events)
        assertEquals(listOf("6"), newAlerts(snap.events.map { it.id }.toSet(), fresh).map { it.eventId })
    }
}

package com.osesantos.bobiverse.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class NotificationsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val me = json.parseToJsonElement("""{"replicants":[{"replicant_code":"46B758F7","hosted_device_code":"36D4711F"}]}""").obj()
    private val events = listOf(
        Event("4", "system.impact_warning", summary = "impact warning at HELKLEUS-2"),
        Event("3", "travel.arrived", deviceCode = "36D4711F", summary = "arrived at KENUEL"),
        Event("2", "travel.arrived", deviceCode = "75A74A59", summary = "arrived at HELKLEUS-1"),
        Event("1", "mining.started", summary = "mining carbon"),
    )

    @Test
    fun newAlertingEventsAreNotifiedOnceAndOnlyVesselArrivalsCount() {
        val got = toNotify(me, events, setOf("1"))
        assertEquals(listOf("4", "3"), got.map { it.eventId })
        assertTrue("already notified ones are skipped", toNotify(me, events, setOf("4", "3")).isEmpty())
    }

    @Test
    fun theFirstCheckNotifiesNothing() {
        assertTrue(toNotify(me, events, null).isEmpty())
    }

    @Test
    fun theStoreRemembersAndStaysBounded() {
        val s = NotifiedStore(File(tmp.root, "notified.txt"), max = 3)
        assertNull("no store yet means the first check", s.all())
        s.add(listOf("1", "2"))
        s.add(listOf("2", "3", "4"))
        assertEquals(setOf("2", "3", "4"), s.all())
    }
}

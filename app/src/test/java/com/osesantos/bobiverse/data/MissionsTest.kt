package com.osesantos.bobiverse.data

import com.osesantos.bobiverse.ui.missionMenu
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.ZoneOffset

/** bobctl's mission tests, on the payloads rebuilt from José's live screens on 2026-12-29. */
class MissionsTest {
    private val discovered = json.parseToJsonElement(
        """{"category": "resource_trade", "designation": "CORJORYX-5-EVT-001", "event_type": "electronics_shortage", "tier": 1,
  "location": "CORJORYX-5", "title": "Electronics Shortage",
  "description": "A civilisation's conductive material reserves are exhausted. Communications infrastructure is failing.",
  "criteria": [{"devices": [], "name": "default", "resources": {"conductive": 250, "silicates": 100}}],
  "rewards": {"civilisation_points": 1, "completion_achievement": "electronics_shortage_completed", "resources": {"rares": 350}, "xp": 500}}""",
    ).obj()

    private val scan = json.parseToJsonElement(
        """{"scan_target": "CORJORYX-5", "scan_type": "planet", "report": {"life_detected": true, "location_event": {
  "broadcast_message": "...our communication networks are degrading.", "category": "resource_trade",
  "criteria": [{"devices": [], "name": "default", "resources": {"conductive": 250, "silicates": 100}}],
  "description": "A civilisation's conductive material reserves are exhausted.", "designation": "CORJORYX-5-EVT-001",
  "discovered_at": "2026-12-29T01:08:19.274053Z", "event_type": "electronics_shortage", "location": "CORJORYX-5", "location_name": null,
  "title": "Electronics Shortage", "tier": 1,
  "progress": {"met": false, "met_option": null, "options": [{"devices": [], "met": false, "name": "default",
    "resources": [{"resource_type": "conductive", "current": 40, "required": 250}, {"resource_type": "silicates", "current": 0, "required": 100}]}]}}}}""",
    ).obj()

    @Test
    fun aMissionFromADiscoveredEvent() {
        val m = mission(discovered)!!
        assertEquals("Electronics Shortage", m.title)
        assertEquals(listOf(Need("conductive", 0, 250), Need("silicates", 0, 100)), m.needs)
        assertEquals(500, m.rewardXp)
        assertEquals(350, m.rewardResources["rares"])
        assertEquals("event found at CORJORYX-5: Electronics Shortage", eventSummary("event.discovered", discovered, ZoneOffset.UTC))
    }

    @Test
    fun aMissionFromAScanReportWithProgress() {
        val m = mission(scan)!!
        assertTrue(m.broadcast.startsWith("...our communication"))
        assertEquals(40, m.needs[0].have)
        val e = eventFrom(json.parseToJsonElement("""{"id":"1","event":"scan.completed","payload":$scan}""").obj(), ZoneOffset.UTC)
        assertEquals("planet CORJORYX-5 scanned · event found: Electronics Shortage", e.summary)
        assertNotNull(e.mission)
        assertFalse("the detail leaves the mission part to the card", "location_event" in e.detail || "\"" in e.detail)
        assertTrue(e.detail, "life detected: true" in e.detail)
    }

    @Test
    fun nestedValuesReadAsBobctlsTree() {
        val got = tree(json.parseToJsonElement("""{"legs":[{"leg":1,"to":"SOL-4-L4"}],"empty":[],"note":"line one\nline two"}"""), 0)
        assertEquals("legs:\n  - leg: 1\n    to: SOL-4-L4\nnote:\n  line one\n  line two", got)
    }

    @Test
    fun theMissionMenuSaysWhyAndPrefillsWhatIsMissing() {
        val cat = Catalogue.parse(File("src/main/assets/commands.json").readText())
        val m = mission(discovered)!!
        val drone = Device("7FE981A0", "transport_drone", location = "CORJORYX-BELT-1", cargoUsed = 5, cargoCap = 20, commands = listOf("collect_resources", "deposit_resources"))
        val s = Snapshot(
            replicants = listOf(Replicant("46B758F7", "Tom-1", location = "CORJORYX-BELT-1", devices = listOf(drone))),
            localInventory = mapOf("CORJORYX-BELT-1" to mapOf("conductive" to 285, "silicates" to 125)),
        )
        val menu = missionMenu(cat, s, m)
        assertEquals(listOf("resolve", "collect_resources", "deposit_resources"), menu.entries.map { it.spec.name })
        assertEquals("missing 250 conductive, 100 silicates · no replicant at CORJORYX-5", menu.entries[0].note)
        assertEquals("CORJORYX-5/CORJORYX-5-EVT-001", menu.entries[0].target)
        assertEquals("collect is capped by the 15 free cargo", "15 conductive", menu.entries[1].prefill["resources"])
    }
}

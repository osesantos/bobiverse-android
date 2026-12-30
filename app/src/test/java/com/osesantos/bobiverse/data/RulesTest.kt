package com.osesantos.bobiverse.data

import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.ZoneOffset

/** The pure helpers, with the cases bobctl's tests pin. */
class RulesTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun obj(s: String): JsonObject = json.parseToJsonElement(s).obj()

    @Test
    fun devicesSortHostFirstThenByTypeThenCode() {
        val ds = listOf(Device("C", "transport_drone"), Device("B", "mining_drone"), Device("V", "heaven_vessel", host = true), Device("A", "mining_drone"), Device("D", "compute_core"))
        assertEquals(listOf("V", "D", "A", "B", "C"), sortDevices(ds).map { it.code })
    }

    @Test
    fun repairingStatusBecomesAnActivity() {
        assertEquals(Activity.REPAIRING to "36D4711F", statusActivity("repairing (36D4711F)"))
        assertEquals(Activity.IDLE to "", statusActivity("idle"))
    }

    @Test
    fun theNewestDigestNamesTheDirectiveAndTheManagedDevices() {
        val events = obj(
            """{"events":[
            {"event":"ami.mining.digest","device_code":"MC91FF22","created_at":"2026-12-29T12:00:10Z","payload":{"directive":"gather_evenly","devices":[{"device_code":"4EC618A9"}]}},
            {"event":"ami.mining.digest","device_code":"MC91FF22","created_at":"2026-12-29T12:00:00Z","payload":{"directive":"deplete_smallest","devices":[{"device_code":"OLD00000"}]}}]}""",
        ).objs("events")
        val d = applyDigests(listOf(Replicant("R", "r", devices = listOf(Device("MC91FF22", "c"), Device("4EC618A9", "m"), Device("OLD00000", "m")))), events)[0].devices
        assertEquals("gather_evenly", d[0].directiveName)
        assertEquals("MC91FF22", d[1].manager)
        assertEquals("", d[2].manager)
    }

    @Test
    fun midSurgeOriginFallsBackToTheVesselsLastDeparture() {
        val reps = listOf(Replicant("46B758F7", "Tom-1", activity = Activity.TRAVELING, devices = listOf(Device("36D4711F", "heaven_vessel", host = true))))
        val events = listOf( // as the API sends them: arrivals carry no star, departures the star left
            Event("1", "travel.departed", deviceCode = "F36948C7", star = "CORJORYX"),
            Event("2", "travel.departed", deviceCode = "36D4711F", star = "ALQUELIA"),
            Event("3", "travel.arrived", deviceCode = "36D4711F"),
            Event("4", "travel.departed", deviceCode = "36D4711F", star = "HELKLEUS"),
        )
        assertEquals("ALQUELIA", originFromEvents(reps, events)[0].from)
    }

    @Test
    fun onlyScanRewardsMarkAStarExplored() {
        val events = obj(
            """{"events":[
            {"event":"experience.gained","star":"KENUEL","payload":{"amount":500,"source":"scan"}},
            {"event":"experience.gained","star":"HELKLEUS","payload":{"amount":200,"source":"achievement"}}]}""",
        ).objs("events")
        assertEquals(setOf("KENUEL"), scannedStars(events))
    }

    @Test
    fun rememberedStarsGrowAndSurviveARestart() {
        val file = File(tmp.root, "stars.json")
        StarMemory(file).merge(listOf(KnownStar("SOL", 1.0, 2.0), KnownStar("KENUEL", 3.0, 4.0)))
        StarMemory(file).merge(listOf(KnownStar("TAPELEX", 9.0, 9.0), KnownStar("KENUEL", 3.0, 4.0, explored = true)))
        val again = StarMemory(file).merge(emptyList())
        assertEquals(3, again.size)
        assertTrue(again.first { it.designation == "KENUEL" }.explored)
        StarMemory(file).merge(listOf(KnownStar("KENUEL", 3.0, 4.0, explored = false)))
        assertTrue("explored sticks", StarMemory(file).merge(emptyList()).first { it.designation == "KENUEL" }.explored)
    }

    @Test
    fun everyCatalogueEventReadsAsASentence() {
        val c = obj(javaClass.classLoader!!.getResource("catalogue.json")!!.readText())
        for (name in c.keys.sorted()) {
            val s = eventSummary(name, c.o(name), ZoneOffset.UTC)
            assertTrue("$name reads as \"$s\"", s.isNotEmpty() && "=" !in s && "{" !in s)
        }
    }

    @Test
    fun catalogueSentencesMatchBobctl() {
        val c = obj(javaClass.classLoader!!.getResource("catalogue.json")!!.readText())
        mapOf(
            "transport.delivered" to "delivered 200 structural",
            "transport.collected" to "collected 200 structural, 50 volatiles",
            "mining.relocated" to "moved from SOL-BELT-1-SITE-0 to SOL-BELT-1-SITE-3",
            "ami.adopted" to "adopted 2 devices",
            "directive.paused" to "mine belt directive paused",
            "device.decommissioned" to "decommissioned · recovered 50 structural",
            "salvage.discovered" to "salvage found at SOL-4: Wrecked Relay",
            "trade.completed" to "Structural for Volatiles traded as buyer · 9 left",
            "teleport.started" to "teleporting from SOL to CHAMAKUY",
            "triangulation.failed" to "triangulation of a3f7c2e8b1d94f06 failed: signature not found",
            "multiplayer.replicant_left" to "Bob-1 left the system",
        ).forEach { (name, want) -> assertEquals(name, want, eventSummary(name, c.o(name), ZoneOffset.UTC)) }
    }

    @Test
    fun eventsDropTheCachedPlacesTheyChanged() {
        val seen = setOf("1")
        val events = listOf(
            Event("1", "mining.started", location = "OLD-1"),
            // as the API sends arrivals: no location, the place is only in the payload
            Event("2", "travel.arrived", fields = listOf("destination" to "HELKLEUS-3", "origin" to "HELKLEUS-BELT-1")),
            Event("3", "mining.resource_depleted", location = "HELKLEUS-BELT-1"),
            Event("4", "experience.gained", star = "HELKLEUS", fields = listOf("source" to "scan")),
            Event("5", "scan.completed", star = "KENUEL", location = "KENUEL-2"),
            Event("6", "message.new"),
        )
        assertEquals(
            setOf("locations/HELKLEUS-3", "locations/HELKLEUS-BELT-1", "systems/HELKLEUS", "locations/KENUEL-2", "systems/KENUEL", "messages"),
            staleKeys(seen, events),
        )
        assertTrue("nothing on the first refresh: the cache is fresh then", staleKeys(null, events).isEmpty())
    }

    @Test
    fun shortfallIsWhatTheStockLacks() {
        assertEquals(mapOf("structural" to 20), shortfall(mapOf("carbon" to 25, "structural" to 100), mapOf("carbon" to 30, "structural" to 80)))
        assertTrue(shortfall(mapOf("carbon" to 25), mapOf("carbon" to 25)).isEmpty())
        assertEquals(setOf("blueprints"), staleKeys(emptySet(), listOf(Event("9", "blueprint.unlocked"))))
    }

    @Test
    fun theAccountReadsAsTheOpenApiSchemaSaysIt() {
        val a = accountFrom(obj("""{"name":"Tom","experience_points_total":4200,"replicant_cooperation":"individual",
            "events":{"ami_digest_interval":5,"muted":["experience.*"]},"messages":{"email":true,"subscribed":["alert","progression"]},
            "replicants":[{"replicant_code":"46B758F7","experience_points":4200}]}"""))
        assertEquals(4200, a.xp)
        assertEquals(4200, a.replicantXp["46B758F7"])
        assertEquals(listOf("experience.*"), a.muted)
        assertEquals(listOf("alert", "progression"), a.subscribed)
        assertEquals(5, a.digestInterval)
        assertEquals("individual", a.cooperation)
    }
}

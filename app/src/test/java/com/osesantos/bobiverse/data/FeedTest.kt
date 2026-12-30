package com.osesantos.bobiverse.data

import com.osesantos.bobiverse.guardedClient
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.abs

/** The same fixtures and expectations as bobctl's live tests, so both clients read the API alike. */
class FeedTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var server: MockWebServer
    private var now = Instant.parse("2026-12-28T12:00:30Z").toEpochMilli()
    private var status = 200
    private var events: String? = null
    private var override: Pair<String, String>? = null
    private val asked = mutableListOf<String>()

    private val fixtures: JsonObject = json.parseToJsonElement(javaClass.classLoader!!.getResource("fixtures/bobctl-live.json")!!.readText()).obj()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(asked) { asked += request.url.encodedPath }
                if (status != 200) return MockResponse(code = status, body = """{"error":"nope"}""")
                if (request.url.encodedPath == "/v1/events") events?.let { return MockResponse(body = it) }
                override?.takeIf { it.first == request.url.encodedPath }?.let { return MockResponse(body = it.second) }
                return fixtures[request.url.encodedPath]?.let { MockResponse(body = it.toString()) } ?: MockResponse(code = 404)
            }
        }
        server.start()
    }

    @After
    fun tearDown() = server.close()

    private fun feed(stars: StarMemory? = StarMemory(File(tmp.root, "stars.json")), cache: String = "cache") =
        Feed(Api(server.url("/").toString(), guardedClient(), { "tok" }, Budget({ now }, sleep = { now += it }), JsonCache(File(tmp.root, cache), { now })), stars, ZoneOffset.UTC, clock = { Instant.ofEpochMilli(now) })

    @Test
    fun mapsTheApiIntoASnapshot() = runTest {
        val s = feed().refresh()
        assertTrue(s.sync.lastError, s.sync.connected)
        val r = s.replicants.single()
        assertEquals("57F0F6C8", r.code)
        assertEquals(Activity.TRAVELING, r.activity)
        assertEquals(0.8, r.hull, 1e-9)
        assertEquals(0.5, r.task!!.progress(Instant.ofEpochMilli(now)), 1e-9)
        assertEquals("the host vessel comes first, then the drones", listOf("F54FA154", "A1B2C3D4"), r.devices.map { it.code })
        assertTrue(r.devices[0].host)
        assertEquals(Activity.MINING, r.devices[1].activity)
        assertEquals("carbon", r.devices[1].resource)
        assertNull("a missing capacity is unknown", r.devices[1].capacity)
        assertEquals(listOf("retarget", "deactivate"), r.devices[1].commands)
        assertNull("absent available_commands stays unknown", r.devices[0].commands)
        assertEquals(30, s.inventory["carbon"])
        assertEquals(100, s.inventory["structural"])
        assertEquals(25, s.localInventory["SOL-BELT-1"]!!["carbon"])
        assertEquals(5, s.localInventory["SOL-4"]!!["carbon"])
        assertEquals("2-0", s.events[0].id)
        assertEquals("mining carbon at SOL-BELT-1-SITE-3", s.events[1].summary)
        assertTrue("site" to "SOL-BELT-1-SITE-3" in s.events[1].fields)
        val near = { a: Double, b: Double -> abs(a - b) < 1e-9 }
        assertEquals(2, s.stars.size)
        val sol = s.stars.first { it.designation == "SOL" }
        val porrama = s.stars.first { it.designation == "PORRAMA" }
        assertTrue(sol.visited && near(sol.x, 0.05) && near(porrama.x, 0.95) && near(sol.y, 0.95))
        assertEquals("blueprints map and sort by name", listOf("mining_drone", "survey_drone"), s.blueprints.map { it.deviceType })
        assertEquals(600L, s.blueprints[0].printSeconds)
        assertEquals(100, s.blueprints[0].cost["structural"])
        assertEquals("Mines a belt.", s.blueprints[0].short)
    }

    @Test
    fun errorsKeepTheLastKnownState() = runTest {
        val f = feed()
        f.refresh()
        status = 500
        now += 3_600_000
        val s = f.refresh()
        assertFalse(s.sync.connected)
        assertEquals("stale data stays on screen", 1, s.replicants.size)
        assertEquals(30, s.inventory["carbon"])
    }

    @Test
    fun aFailedInventoryReadKeepsTheLastStock() = runTest {
        val f = feed()
        val before = f.refresh().localInventory
        File(tmp.root, "cache/inventory.json").delete()
        status = 500
        assertEquals(before, f.refresh().localInventory)
    }

    @Test
    fun starsFromEarlierSectorsStayOnTheMap() = runTest {
        val memory = StarMemory(File(tmp.root, "stars.json"))
        memory.merge(listOf(KnownStar("CORJORYX", -373.0, 13.0, explored = true)))
        val s = feed(memory).refresh()
        val c = s.stars.first { it.designation == "CORJORYX" }
        assertTrue(c.explored && c.lx == -373.0 && s.stars.size == 3)
    }

    @Test
    fun midSurgeTheOriginIsTheLastStarSeen() {
        val f = feed()
        assertEquals("", f.origin("46B758F7", "CORJORYX"))
        assertEquals("CORJORYX", f.origin("46B758F7", ""))
        f.origin("46B758F7", "KENUEL")
        assertEquals("KENUEL", f.origin("46B758F7", ""))
    }

    @Test
    fun aNewDeviceEventReadsTheDevicesAgainBeforeTheirCacheRunsOut() = runTest {
        val f = feed()
        fun reads() = synchronized(asked) { asked.count { it == "/v1/devices" } }
        events = """{"events":[]}"""
        f.refresh()
        now += 16_000
        f.refresh()
        assertEquals("no new events: the device list comes from the cache", 1, reads())
        now += 16_000
        events = """{"events":[{"id":"e9","event":"travel.arrived","device_code":"A1B2C3D4","created_at":"2026-12-28T12:01:00Z","payload":{"destination":"SOL-3"}}]}"""
        f.refresh()
        assertEquals("an arrival reads the devices again", 2, reads())
    }

    @Test
    fun aTravelThatShouldHaveEndedReadsTheFleetAgain() = runTest {
        events = """{"events":[]}"""
        val s = feed(cache = "first").refresh()
        val end = s.replicants.flatMap { listOfNotNull(it.task) + it.devices.mapNotNull { d -> d.task } }.minOf { it.end }
        val f = feed(cache = "second")
        now = end.toEpochMilli() - 5_000
        f.refresh()
        fun reads() = synchronized(asked) { asked.count { it == "/v1/devices" } }
        val before = reads()
        now = end.toEpochMilli() + 1_000
        f.refresh()
        assertEquals("6 s later the cache is fresh, but the travel is over", before + 1, reads())
    }

    @Test
    fun aRelayInAnotherSystemIsKeptWhateverItsOwnerField() = runTest {
        val devices = deviceFrom(json.parseToJsonElement("""{"device_code":"SR9023C1","device_type":"ftl_relay","status":"relaying","location":"MUROPE-2-L4",
            "in_control_range":false,"owner_replicant_code":"57F0F6C8"}""").obj())
        assertEquals("57F0F6C8", devices.second)
        val f = feed()
        events = """{"events":[]}"""
        val list = fixtures["/v1/devices"]!!.obj()
        val stray = json.parseToJsonElement("""{"device_code":"SR1","device_type":"ftl_relay","status":"relaying","location":"MUROPE-2-L4"}""")
        val patched = kotlinx.serialization.json.JsonObject(list + ("devices" to kotlinx.serialization.json.JsonArray(list["devices"]!!.let { it as kotlinx.serialization.json.JsonArray } + stray)))
        override = "/v1/devices" to patched.toString()
        val s = f.refresh()
        assertTrue("a device without an owner code still shows", s.replicants.first().devices.any { it.code == "SR1" })
    }
}

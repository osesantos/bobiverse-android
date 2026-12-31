package com.osesantos.bobiverse.ui

import com.osesantos.bobiverse.data.Api
import com.osesantos.bobiverse.data.Budget
import com.osesantos.bobiverse.data.Catalogue
import com.osesantos.bobiverse.data.actionBudget
import com.osesantos.bobiverse.data.Feed
import com.osesantos.bobiverse.data.JsonCache
import com.osesantos.bobiverse.data.MemoryTokenStore
import com.osesantos.bobiverse.data.StarMemory
import com.osesantos.bobiverse.data.json
import com.osesantos.bobiverse.data.obj
import com.osesantos.bobiverse.guardedClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Collections

class MainViewModelTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var server: MockWebServer
    private val paths: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private var events = mutableListOf<JsonObject>()
    private val posts: MutableList<Pair<String, String>> = Collections.synchronizedList(mutableListOf())
    private var postStatus = 200

    private fun res(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()
    private val fixtures = json.parseToJsonElement(res("fixtures/bobctl-live.json")).obj()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                if (request.method == "POST") {
                    posts += path to request.body!!.utf8()
                    return MockResponse(code = postStatus, body = if (postStatus == 200) """{"status":"ok"}""" else """{"error":"Insufficient conductive resource"}""")
                }
                paths += path
                val body = when {
                    path == "/v1/events" -> JsonObject(mapOf("events" to JsonArray(events))).toString()
                    path == "/v1/locations/CORJORYX" -> res("fixtures/scan-corjoryx.json")
                    path.startsWith("/v1/locations/") -> """{"location":"${path.substringAfterLast('/')}"}"""
                    path.endsWith("/logs") -> res("fixtures/docs-logs.json").also { check(request.url.queryParameter("latest") == "true" && request.url.queryParameter("limit") == "20") }
                    else -> fixtures[path]?.toString() ?: return MockResponse(code = 404)
                }
                return MockResponse(body = body)
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
        Dispatchers.resetMain()
    }

    private fun vm(): MainViewModel {
        // Budgets that never wait: the test main dispatcher runs delay() on virtual time nothing advances here.
        val api = Api(server.url("/").toString(), guardedClient(), { "tok" }, Budget(System::currentTimeMillis, burst = 1_000), JsonCache(File(tmp.root, "cache"), System::currentTimeMillis))
        return MainViewModel(Feed(api, StarMemory(File(tmp.root, "stars.json"))), api, MemoryTokenStore("tok"), Catalogue.parse(File("src/main/assets/commands.json").readText()), Budget(System::currentTimeMillis, burst = 1_000))
    }

    private fun event(id: String, name: String, payload: String = "{}") =
        JsonObject(mapOf("id" to JsonPrimitive(id), "event" to JsonPrimitive(name), "created_at" to JsonPrimitive(java.time.Instant.now().minusSeconds(60L - id.toLong()).toString()), "payload" to json.parseToJsonElement(payload)))

    @Test
    fun openingASystemReadsEveryBodyOnce() = runBlocking {
        val v = vm()
        v.openSystem("CORJORYX").join()
        val s = v.state.value.system!!
        assertEquals(5, s.system!!.bodies.size)
        assertEquals("every body's details should be there without waiting", 5, s.details.size)
        assertTrue(s.reading.isEmpty())
        val reads = paths.filter { it.startsWith("/v1/locations/CORJORYX-") }
        assertEquals(reads.size, reads.toSet().size)
        v.openSystem("CORJORYX").join()
        assertEquals("reopening comes from the cache", reads.size, paths.count { it.startsWith("/v1/locations/CORJORYX-") })
    }

    @Test
    fun aBackgroundedAppMakesNoRequests() = runBlocking {
        val v = vm()
        val job = launch(Dispatchers.Default) { v.live(periodMs = 20) }
        delay(400)
        job.cancelAndJoin()
        val before = paths.size
        assertTrue("the loop should have read while visible", before > 0)
        delay(300)
        assertEquals("no request after the loop is stopped", before, paths.size)
    }

    @Test
    fun onlyANewAlertRaisesTheBanner() = runBlocking {
        events += event("1", "message.new", """{"title":"old news"}""")
        val v = vm()
        v.refreshOnce()
        assertNull("old events never pop up on opening", v.state.value.banner)
        assertEquals(1, v.state.value.alerts.size)
        events.add(0, event("2", "system.impact_warning", """{"destination":"CORJORYX-2"}"""))
        File(tmp.root, "cache/events.json").delete()
        v.refreshOnce()
        assertEquals("impact warning at CORJORYX-2", v.state.value.banner!!.text)
        v.dismissBanner()
        assertNull(v.state.value.banner)
    }

    private suspend fun ready(): MainViewModel = vm().also { it.refreshOnce() }

    private fun MainViewModel.cmd() = state.value.cmd!!

    @Test
    fun aSafeCommandIsSentOnceAndRefreshesWhatItChanged() = runBlocking {
        val v = ready()
        v.openCommands(deviceMenu(v.catalogue, v.state.value.snapshot, "A1B2C3D4"))
        assertEquals("the menu offers only what the device can do", listOf("retarget", "deactivate"), v.cmd().entries.map { it.spec.name })
        v.pick(v.cmd().entries.first { it.spec.name == "deactivate" }).join()
        assertEquals(Stage.REVIEW, v.cmd().stage)
        assertTrue(v.cmd().canSend)
        assertTrue("the cached device list is there before the send", File(tmp.root, "cache/devices.json").exists())
        v.send().join()
        assertEquals(listOf("/v1/devices/A1B2C3D4" to """{"command":"deactivate"}"""), posts.toList())
        assertEquals(Stage.DONE, v.cmd().stage)
        assertEquals("deactivate sent to mining drone A1B2C3D4", v.state.value.flash)
        assertTrue("the send drops and re-reads the device list", paths.count { it == "/v1/devices" } >= 2)
    }

    @Test
    fun aCostlyCommandShowsItsDryRunBeforeItCanBeSent() = runBlocking {
        val v = ready()
        v.openCommands(travelMenu(v.catalogue, v.state.value.snapshot, "SOL-4"))
        val vessel = v.cmd().entries.first { it.spec.scope == "replicant" }
        v.pick(vessel).join()
        assertEquals("SOL-4", v.cmd().args["destination"])
        v.toReview().join()
        assertEquals("the dry run goes first", listOf("/v1/replicants/57F0F6C8/travel" to """{"destination":"SOL-4","dry_run":true}"""), posts.toList())
        assertTrue(v.cmd().preview.contains("ok"))
        v.send().join()
        assertEquals("""{"destination":"SOL-4"}""", posts.last().second)
        assertEquals(2, posts.size)
    }

    @Test
    fun aDoubleTapSendsOnce() = runBlocking {
        val v = ready()
        v.openCommands(deviceMenu(v.catalogue, v.state.value.snapshot, "A1B2C3D4"))
        v.pick(v.cmd().entries.first { it.spec.name == "deactivate" }).join()
        val a = v.send()
        val b = v.send()
        a.join()
        b.join()
        assertEquals(1, posts.size)
    }

    @Test
    fun anIrreversibleCommandNeedsTheTargetTyped() = runBlocking {
        val v = ready()
        val menu = deviceMenu(v.catalogue, v.state.value.snapshot, "A1B2C3D4")!!
        val risky = menu.entries.first { it.spec.name == "deactivate" }.let { it.copy(spec = it.spec.copy(tier = "irreversible")) }
        v.openCommands(menu.copy(entries = listOf(risky)))
        v.pick(risky).join()
        v.send("A1B2").join()
        assertTrue(posts.isEmpty())
        assertEquals("type A1B2C3D4 to confirm", v.cmd().error)
        v.send("A1B2C3D4").join()
        assertEquals(1, posts.size)
    }

    @Test
    fun aFailedSendShowsTheReasonAndIsNotRetried() = runBlocking {
        val v = ready()
        postStatus = 500
        v.openCommands(deviceMenu(v.catalogue, v.state.value.snapshot, "A1B2C3D4"))
        v.pick(v.cmd().entries.first { it.spec.name == "deactivate" }).join()
        v.send().join()
        assertEquals(1, posts.size)
        assertEquals("500 Insufficient conductive resource", v.cmd().error)
        assertEquals("", v.state.value.flash)
    }

    @Test
    fun badAmountsStayInTheForm() = runBlocking {
        val v = ready()
        v.openCommands(deviceMenu(v.catalogue, v.state.value.snapshot, "A1B2C3D4"))
        v.pick(v.cmd().entries.first { it.spec.name == "retarget" }).join()
        assertEquals("resources are offered as choices, the first picked", "structural", v.cmd().args["resource_type"])
        v.setArg("resource_type", "gold")
        v.toReview().join()
        assertEquals(Stage.FORM, v.cmd().stage)
        assertEquals("unknown resource \"gold\"", v.cmd().error)
        assertTrue(posts.isEmpty())
    }

    @Test
    fun logsAreReadOnlyWhenTheLogsTabOpens() = runBlocking {
        val v = ready()
        v.openDevice("A1B2C3D4").join() // it reads the device's full status; let that finish before counting
        v.deviceTab(false).join()
        assertTrue("DETAILS reads nothing", paths.none { it.endsWith("/logs") })
        v.deviceTab(true).join()
        assertEquals(listOf("/v1/devices/A1B2C3D4/logs"), paths.filter { it.endsWith("/logs") })
        assertEquals("Arrived at object MUROPE-OBJ-1", v.state.value.device!!.logs!!.first().summary)
        v.deviceTab(true).join()
        assertEquals("reopening within 15 s comes from the cache", 1, paths.count { it.endsWith("/logs") })
        v.deviceTab(true, refresh = true).join()
        assertEquals("REFRESH reads again", 2, paths.count { it.endsWith("/logs") })
    }

    @Test
    fun anArrivalReReadsThatBodyWhileItsSystemIsOpen() = runBlocking {
        val v = ready()
        v.openSystem("CORJORYX").join()
        val before = paths.count { it == "/v1/locations/CORJORYX-1" }
        events.add(0, event("7", "travel.arrived", """{"destination":"CORJORYX-1","origin":"CORJORYX-BELT-1"}"""))
        File(tmp.root, "cache/events.json").delete()
        v.refreshOnce()
        assertEquals("the arrival should re-read the body it arrived at", before + 1, paths.count { it == "/v1/locations/CORJORYX-1" })
        assertTrue(!v.state.value.system!!.refreshing)
        assertEquals("the other bodies stay cached", 1, paths.count { it == "/v1/locations/CORJORYX-2" })
    }

    @Test
    fun refreshReadsTheSystemAndEveryBodyAgainKeepingThemOnScreen() = runBlocking {
        val v = ready()
        v.openSystem("CORJORYX").join()
        v.refreshSystem().join()
        assertEquals(2, paths.count { it == "/v1/locations/CORJORYX" })
        assertEquals(2, paths.count { it == "/v1/locations/CORJORYX-BELT-1" })
        assertEquals(5, v.state.value.system!!.details.size)
    }

    @Test
    fun aSystemTravelPicksALocationInTheCurrentSystemAtL4() = runBlocking {
        val v = ready()
        val e = CmdEntry(v.catalogue.find("device", "travel"), "A1B2C3D4", "drone", star = "CORJORYX")
        v.openCommands(CmdState("x", listOf(e)))
        v.pick(e).join()
        val p = v.cmd().places.getValue("destination")
        assertEquals(listOf("CORJORYX"), p.systems.map { it.value })
        assertTrue(p.planets.isNotEmpty() && p.locations.none { "-L" in it.value })
        assertEquals(p.initial(""), v.cmd().args["destination"])
        val planet = p.planets.first()
        v.setArg("destination", "$planet-L4")
        v.stepPlace("destination", "lagrange", 1).join()
        assertEquals("$planet-L5", v.cmd().args["destination"])
    }

    @Test
    fun aFerryStartsInTheSystemTheDeviceIsIn() = runBlocking {
        val v = ready()
        val snap = v.state.value.snapshot
        val r = snap.replicants.first()
        val other = snap.stars.first { it.designation != r.star }.designation
        val ferry = v.catalogue.commands.first { it.directive == "ferry" }
        val e = CmdEntry(ferry, "TC1", "transport controller", r.code, location = "$other-1", star = r.star)
        v.openCommands(CmdState("x", listOf(e)))
        v.pick(e).join()
        val p = v.cmd().places.getValue("collect")
        assertEquals(other, p.system)
        assertEquals(other, p.systems.first().value)
    }

    @Test
    fun aReplicantTravelStepsThroughTheGalaxyNearestFirst() = runBlocking {
        val v = ready()
        val r = v.state.value.snapshot.replicants.first()
        val e = CmdEntry(v.catalogue.find("replicant", "travel"), r.code, r.name, r.code, location = r.location, star = r.star)
        v.openCommands(CmdState("x", listOf(e)))
        v.pick(e).join()
        val p = v.cmd().places.getValue("destination")
        assertTrue(p.galaxy)
        assertEquals(r.star, p.system)
        assertEquals(r.star, p.systems.first().value)
        if (p.systems.size > 1) {
            v.stepPlace("destination", "system", 1).join()
            assertEquals(p.systems[1].value, v.cmd().places.getValue("destination").system)
            assertTrue(v.cmd().args["destination"].orEmpty().startsWith(p.systems[1].value))
        }
    }

    @Test
    fun teleportOffersSlingshotsHereAndMatricesElsewhere() = runBlocking {
        val v = ready()
        val snap = v.state.value.snapshot
        val r = snap.replicants.first()
        val here = r.location
        val withKit = snap.copy(replicants = listOf(r.copy(devices = r.devices + listOf(
            com.osesantos.bobiverse.data.Device("SL1", "ftl_slingshot", location = here, capacity = 0.05),
            com.osesantos.bobiverse.data.Device("M1", "empty_replicant_matrix", location = "KENUEL-1"),
            com.osesantos.bobiverse.data.Device("M2", "empty_replicant_matrix", location = here),
        ))))
        val e = CmdEntry(v.catalogue.find("replicant", "teleport"), r.code, r.name, r.code, location = here)
        assertEquals(listOf("SL1" to "slingshot here · 5% ✘ needs 80%", "M1" to "empty matrix · KENUEL-1"), teleportTargets(withKit, e).map { it.value to it.label })
        val t = e.copy(spec = v.catalogue.find("replicant", "transfer"))
        assertEquals(listOf("M2"), teleportTargets(withKit, t).map { it.value })
    }

    @Test
    fun afterASendTheEventsAreReadAgainEachRefresh() = runBlocking {
        val v = ready()
        v.openCommands(deviceMenu(v.catalogue, v.state.value.snapshot, "A1B2C3D4"))
        v.pick(v.cmd().entries.first { it.spec.name == "deactivate" }).join()
        v.send().join()
        val before = paths.count { it == "/v1/events" }
        v.refreshOnce()
        v.refreshOnce()
        assertEquals("each follow-up refresh reads events past the cache", before + 2, paths.count { it == "/v1/events" })
    }

    @Test
    fun sayingOnBobNetGoesThroughTheMessageCommand() = runBlocking {
        val v = ready()
        v.say("#general", "hey bob")!!.join()
        assertEquals("hey bob", v.cmd().args["text"])
        v.toReview().join()
        v.send().join()
        assertEquals(1, posts.size)
        assertTrue(posts.single().toString(), "/message" in posts.single().toString() && "hey bob" in posts.single().toString())
    }
}

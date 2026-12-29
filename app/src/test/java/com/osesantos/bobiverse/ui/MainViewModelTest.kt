package com.osesantos.bobiverse.ui

import com.osesantos.bobiverse.data.Api
import com.osesantos.bobiverse.data.Budget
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

    private fun res(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()
    private val fixtures = json.parseToJsonElement(res("fixtures/bobctl-live.json")).obj()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                paths += path
                val body = when {
                    path == "/v1/events" -> JsonObject(mapOf("events" to JsonArray(events))).toString()
                    path == "/v1/locations/CORJORYX" -> res("fixtures/scan-corjoryx.json")
                    path.startsWith("/v1/locations/") -> """{"location":"${path.substringAfterLast('/')}"}"""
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
        val api = Api(server.url("/").toString(), guardedClient(), { "tok" }, Budget(System::currentTimeMillis), JsonCache(File(tmp.root, "cache"), System::currentTimeMillis))
        return MainViewModel(Feed(api, StarMemory(File(tmp.root, "stars.json"))), api, MemoryTokenStore("tok"))
    }

    private fun event(id: String, name: String, payload: String = "{}") =
        JsonObject(mapOf("id" to JsonPrimitive(id), "event" to JsonPrimitive(name), "created_at" to JsonPrimitive("2026-12-29T12:00:0${id}Z"), "payload" to json.parseToJsonElement(payload)))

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
}

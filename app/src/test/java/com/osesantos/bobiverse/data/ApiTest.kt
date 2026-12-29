package com.osesantos.bobiverse.data

import com.osesantos.bobiverse.guardedClient
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ApiTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var server: MockWebServer
    private var now = 1_000_000L

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() = server.close()

    private fun api(budget: Budget = Budget({ now }, sleep = { now += it })) =
        Api(server.url("/").toString(), guardedClient(), { "tok" }, budget, JsonCache(tmp.root, { now }))

    @Test
    fun readsAreCachedWithinTheirLifetime() = runTest {
        server.enqueue(MockResponse(body = """{"name":"Tom"}"""))
        val a = api()
        assertEquals("Tom", a.get("accounts/me", "/v1/accounts/me", ttlMs = Ttl.ME).data.obj().str("name"))
        now += 30_000
        assertEquals("Tom", a.get("accounts/me", "/v1/accounts/me", ttlMs = Ttl.ME).data.obj().str("name"))
        assertEquals(1, server.requestCount)
        assertEquals("Bearer tok", server.takeRequest().headers["Authorization"])
    }

    @Test
    fun aFailedReadKeepsTheLastGoodData() = runTest {
        server.enqueue(MockResponse(body = """{"name":"Tom"}"""))
        server.enqueue(MockResponse(code = 500, body = """{"error":"boom"}"""))
        val a = api()
        a.get("accounts/me", "/v1/accounts/me", ttlMs = Ttl.ME)
        now += Ttl.ME + 1
        val f = a.get("accounts/me", "/v1/accounts/me", ttlMs = Ttl.ME)
        assertEquals("Tom", f.data.obj().str("name"))
        assertEquals("500 boom", f.error)
    }

    @Test
    fun a429PausesEveryReadUntilRetryAfter() = runTest {
        server.enqueue(MockResponse.Builder().code(429).addHeader("Retry-After", "30").body("{}").build())
        val a = api()
        assertTrue(a.get("devices", "/v1/devices", ttlMs = Ttl.DEVICES).error!!.contains("rate limited"))
        now += 10_000
        val paused = a.get("inventory", "/v1/inventory", ttlMs = Ttl.INVENTORY)
        assertTrue(paused.error!!.contains("rate limited"))
        assertEquals("no request may be sent while paused", 1, server.requestCount)
        now += 21_000
        server.enqueue(MockResponse(body = "{}"))
        assertNull(a.get("inventory", "/v1/inventory", ttlMs = Ttl.INVENTORY).error)
    }

    @Test
    fun theBudgetLetsTenReadsBurstThenSpacesThem() = runTest {
        val slept = mutableListOf<Long>()
        val b = Budget({ now }, sleep = { slept += it; now += it })
        repeat(10) { b.acquire() }
        assertTrue("a whole system loads at once", slept.isEmpty())
        b.acquire()
        assertEquals(listOf(600L), slept)
        repeat(100) { b.acquire() }
        assertTrue("100 more reads take about a minute", slept.sum() in 59_000L..61_000L)
    }
}

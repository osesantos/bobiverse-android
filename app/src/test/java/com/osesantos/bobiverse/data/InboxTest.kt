package com.osesantos.bobiverse.data

import com.osesantos.bobiverse.guardedClient
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The inbox in the OpenAPI shape (MessageListResponseSchema), and the unread header every response carries. */
class InboxTest {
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

    private fun api() = Api(server.url("/").toString(), guardedClient(), { "tok" }, Budget({ now }, burst = 100), JsonCache(tmp.root, { now }))

    @Test
    fun anyResponseUpdatesTheUnreadCount() = runTest {
        val a = api()
        assertEquals(-1, a.unread.get())
        server.enqueue(MockResponse.Builder().addHeader("X-Replicant-Space-Unread-Count", "3").body("{}").build())
        a.get("devices", "/v1/devices", ttlMs = Ttl.DEVICES)
        assertEquals(3, a.unread.get())
    }

    @Test
    fun messagesPageInTheDocumentedShape() = runTest {
        server.enqueue(
            MockResponse(
                body = """{"messages":[{"id":1426800,"message_type":"achievement","category":"progression","subcategory":"","title":"Electronics Shortage solved",
                "body":"The civilisation at CORJORYX-5 has received your assistance.","is_read":false,"created_at":"2026-12-29T14:01:52+00:00"}],
                "next_cursor":1426799,"unread_message_count":2}""",
            ),
        )
        server.enqueue(MockResponse(body = """{"messages":[],"next_cursor":null,"unread_message_count":2}"""))
        val f = Feed(api(), null)
        val (page, next, error) = f.messages()
        assertNull(error)
        assertEquals("Electronics Shortage solved", page.single().title)
        assertFalse(page.single().read)
        assertEquals(1426799L, next)
        val (_, end, _) = f.messages(next)
        assertNull("the last page has no cursor", end)
        assertEquals("1426799", server.takeRequest().let { server.takeRequest().url.queryParameter("cursor") })
    }

    @Test
    fun theInboxShowsTheNewestFirst() = runTest {
        server.enqueue(
            MockResponse(
                body = """{"messages":[
                {"id":1,"title":"old","is_read":true,"created_at":"2026-12-28T10:00:00+00:00"},
                {"id":3,"title":"newest","is_read":false,"created_at":"2026-12-30T10:00:00+00:00"},
                {"id":2,"title":"middle","is_read":true,"created_at":"2026-12-29T10:00:00+00:00"}],"next_cursor":null}""",
            ),
        )
        val (page, _, _) = Feed(api(), null).messages()
        assertEquals(listOf("newest", "middle", "old"), page.map { it.title })
        assertEquals("the first page asks for the latest messages", "true", server.takeRequest().url.queryParameter("latest"))
    }

    @Test
    fun markingReadSendsTheIdsOnce() = runTest {
        server.enqueue(MockResponse(body = """{"status":"ok"}"""))
        val f = api().markRead(listOf(1426800L), Budget({ now }, burst = 10))
        assertNull(f.error)
        val r = server.takeRequest()
        assertEquals("POST", r.method)
        assertEquals("/v1/messages/read", r.url.encodedPath)
        assertEquals("""{"ids":[1426800]}""", r.body?.utf8())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun unreadMessagesCanBeAskedForWhereverTheyAre() = runTest {
        server.enqueue(MockResponse(body = """{"messages":[{"id":9,"title":"older but unread","is_read":false,"created_at":"2026-12-20T10:00:00+00:00"}],"next_cursor":null}"""))
        val (page, _, _) = Feed(api(), null).messages(unreadOnly = true)
        assertEquals("older but unread", page.single().title)
        val q = server.takeRequest().url
        assertEquals("true", q.queryParameter("unread_only"))
        assertEquals("true", q.queryParameter("latest"))
    }
}

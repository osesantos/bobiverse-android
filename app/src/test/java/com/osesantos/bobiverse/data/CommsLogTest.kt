package com.osesantos.bobiverse.data

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.ZoneOffset

/** bobctl's comms log rules: every event once, oldest first; on the phone also capped. */
class CommsLogTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun ev(id: String) = json.parseToJsonElement("""{"id":"$id","event":"mining.started","payload":{"resource_type":"carbon"}}""").obj()

    @Test
    fun everyEventIsKeptOnceOldestFirst() {
        val f = File(tmp.root, "comms.jsonl")
        CommsLog(f).append(listOf(ev("2"), ev("1")))
        CommsLog(f).append(listOf(ev("3"), ev("2")))
        assertEquals(listOf("1", "2", "3"), f.readLines().map { json.parseToJsonElement(it).obj().str("id") })
    }

    @Test
    fun pagesReadNewestFirstAndTheFileIsCapped() {
        val f = File(tmp.root, "comms.jsonl")
        val log = CommsLog(f, max = 4)
        log.append((6 downTo 1).map { ev("$it") })
        assertEquals("trimmed oldest first", listOf("3", "4", "5", "6"), f.readLines().map { json.parseToJsonElement(it).obj().str("id") })
        assertEquals(listOf("5", "4"), log.page(skip = 1, limit = 2, ZoneOffset.UTC).map { it.id })
        assertEquals("mining carbon", log.page(0, 1, ZoneOffset.UTC).single().summary)
    }
}

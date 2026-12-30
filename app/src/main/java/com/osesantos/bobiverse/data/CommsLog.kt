package com.osesantos.bobiverse.data

import kotlinx.serialization.json.JsonObject
import java.io.File
import java.time.ZoneId

/**
 * Every event ever received, one raw JSON object per line, oldest first (bobctl's comms.jsonl): the API only returns
 * the latest page. On a phone the file is capped at [max] events, trimmed oldest first.
 */
class CommsLog(private val file: File, private val max: Int = 5_000) {
    private var seen: MutableSet<String>? = null

    private fun lines() = if (file.exists()) file.readLines().filter { it.isNotBlank() } else emptyList()

    /** Writes the events not logged yet; [newestFirst] is in the API's order, so the file stays oldest first. */
    @Synchronized
    fun append(newestFirst: List<JsonObject>) {
        val known = seen ?: lines().mapNotNull { runCatching { json.parseToJsonElement(it).obj().str("id") }.getOrNull() }.toMutableSet().also { seen = it }
        val fresh = newestFirst.asReversed().filter { it.str("id").isNotEmpty() && known.add(it.str("id")) }
        if (fresh.isEmpty()) return
        file.parentFile?.mkdirs()
        file.appendText(fresh.joinToString("") { "$it\n" })
        val all = lines()
        if (all.size > max) file.writeText(all.takeLast(max).joinToString("") { "$it\n" })
    }

    /** Up to [limit] logged events older than the newest [skip], newest first, read as COMMS shows them. */
    @Synchronized
    fun page(skip: Int, limit: Int, zone: ZoneId = ZoneId.systemDefault()): List<Event> =
        lines().asReversed().drop(skip).take(limit).mapNotNull { runCatching { eventFrom(json.parseToJsonElement(it).obj(), zone) }.getOrNull() }
}

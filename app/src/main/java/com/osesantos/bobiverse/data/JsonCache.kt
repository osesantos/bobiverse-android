package com.osesantos.bobiverse.data

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.long
import java.io.File

/**
 * API responses kept as one JSON file per key in [dir], with the time they go stale. Stale entries are
 * still returned, so a failed read keeps showing the last good data.
 */
class JsonCache(private val dir: File, private val now: () -> Long) {
    data class Entry(val data: JsonElement, val fresh: Boolean)

    private fun file(key: String) = File(dir, key.replace("/", "__") + ".json")

    fun put(key: String, data: JsonElement, ttlMs: Long) {
        dir.mkdirs()
        val t = now()
        val entry = JsonObject(mapOf("stored_at" to JsonPrimitive(t), "expires_at" to JsonPrimitive(t + ttlMs), "data" to data))
        file(key).writeText(entry.toString())
    }

    fun get(key: String): Entry? = runCatching {
        val o = json.parseToJsonElement(file(key).readText()).obj()
        Entry(o["data"]!!, now() < (o["expires_at"] as JsonPrimitive).long)
    }.getOrNull()

    fun delete(key: String) {
        file(key).delete()
    }
}

package com.osesantos.bobiverse.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

/** The one JSON parser: lenient, because the API adds fields and the docs are not always exact. */
val json = Json { ignoreUnknownKeys = true; isLenient = true }

val EMPTY = JsonObject(emptyMap())

fun JsonElement?.obj(): JsonObject = this as? JsonObject ?: EMPTY

fun JsonObject.o(key: String): JsonObject = this[key].obj()

fun JsonObject.arr(key: String): List<JsonElement> = this[key] as? JsonArray ?: emptyList()

fun JsonObject.objs(key: String): List<JsonObject> = arr(key).mapNotNull { it as? JsonObject }

/** A string field, trimmed; empty when missing, null or not text. */
fun JsonObject.str(key: String): String = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()

fun JsonObject.num(key: String): Double? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull

fun JsonObject.bool(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull ?: false

fun JsonObject.strings(key: String): List<String>? =
    (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }

/** A field read case-insensitively, for the star positions the API sends as "X" while docs say "x". */
fun JsonObject.numAnyCase(key: String): Double? =
    entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value?.let { (it as? JsonPrimitive)?.doubleOrNull }

/**
 * A JSON value on one line, null for objects and arrays. Numbers print as written, without exponents,
 * and whole numbers without decimals, the way bobctl's scalar() does.
 */
fun scalar(v: JsonElement?): String? = when (v) {
    null, JsonNull -> ""
    is JsonObject, is JsonArray -> null
    is JsonPrimitive -> when {
        v.isString -> v.content.trim()
        v.booleanOrNull != null -> v.content
        else -> runCatching { BigDecimal(v.content).stripTrailingZeros().toPlainString() }.getOrDefault(v.content)
    }
}

/** RFC 3339 and the naive ISO form some endpoints return (read as UTC); null when empty or unknown. */
fun parseTime(v: String): Instant? =
    runCatching { Instant.parse(v) }.getOrNull()
        ?: runCatching { LocalDateTime.parse(v).toInstant(ZoneOffset.UTC) }.getOrNull()

val RESOURCES = listOf("structural", "conductive", "silicates", "carbon", "volatiles", "rares")

/** The known resources first, in the usual order, then any others alphabetically. */
fun resourceOrder(keys: Collection<String>): List<String> =
    RESOURCES.filter { it in keys } + keys.filter { it !in RESOURCES }.sorted()

/** "3m 20s", "1h 5m", "40s": the same short durations bobctl prints. */
fun duration(seconds: Long): String {
    val h = seconds / 3600
    val m = seconds / 60 % 60
    val s = seconds % 60
    return when {
        h > 0 && m > 0 -> "${h}h ${m}m"
        h > 0 -> "${h}h"
        m > 0 && s > 0 -> "${m}m ${s}s"
        m > 0 -> "${m}m"
        else -> "${s}s"
    }
}

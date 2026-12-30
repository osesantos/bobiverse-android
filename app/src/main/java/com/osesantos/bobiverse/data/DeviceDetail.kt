package com.osesantos.bobiverse.data

import kotlinx.serialization.json.JsonObject

/**
 * What GET /v1/devices/{code} adds to the device list (OpenAPI DeviceStatusSchema). The shapes of the queue,
 * upkeep and system status items are undocumented, so they are kept as readable text.
 */
data class DeviceDetail(
    val queue: List<String> = emptyList(),
    val queueSize: Int = 0,
    val upkeep: List<String> = emptyList(),
    val graceSeconds: Long? = null,
    val systemStatus: String = "",
    val welcome: String = "",
    val settings: String = "",
    val attached: List<String> = emptyList(),
    val attachUsed: Int = 0,
    val attachCap: Int = 0,
    val linked: String = "",
    val inControlRange: Boolean? = null,
    val taxi: String = "",
    val controlled: List<String> = emptyList(),
)

/** One list item as a line: a scalar as itself, an object as "key value · key value". */
private fun line(e: kotlinx.serialization.json.JsonElement): String =
    scalar(e) ?: (e as? JsonObject)?.entries?.mapNotNull { (k, v) -> scalar(v)?.takeIf { it.isNotEmpty() }?.let { "${k.replace('_', ' ')} $it" } }
        ?.joinToString(" · ").orEmpty()

fun deviceDetailFrom(d: JsonObject) = DeviceDetail(
    queue = d.arr("print_queue").map(::line).filter { it.isNotEmpty() },
    queueSize = d.num("queue_size")?.toInt() ?: 0,
    upkeep = d.arr("upkeep_requirements").map(::line).filter { it.isNotEmpty() },
    graceSeconds = d.num("grace_period_remaining")?.toLong(),
    systemStatus = (d["system_status"] as? JsonObject)?.let { tree(it, 0) }.orEmpty(),
    welcome = d.str("welcome_message"),
    settings = (d["settings"] as? JsonObject)?.let { tree(it, 0) }.orEmpty(),
    attached = d.arr("attached_devices").map(::line).filter { it.isNotEmpty() },
    attachUsed = d.num("attach_used")?.toInt() ?: 0,
    attachCap = d.num("attach_capacity")?.toInt() ?: 0,
    linked = d.str("linked_device"),
    inControlRange = (d["in_control_range"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toBooleanStrictOrNull(),
    taxi = d.str("taxi_mode"),
    controlled = d.arr("controlled_devices").map(::line).filter { it.isNotEmpty() },
)

/** A relay's reach (OpenAPI DeviceNetworkSchema). */
data class Network(val status: String, val rangeLy: Double, val connections: List<Triple<String, String, Double>>)

fun networkFrom(r: JsonObject) = Network(
    r.str("status"), r.num("range_ly") ?: 0.0,
    r.objs("connections").map { Triple(it.str("device_code"), it.str("star"), it.num("distance_ly") ?: 0.0) },
)

/** One beacon traffic entry (OpenAPI BeaconAuditEntrySchema). */
data class Traffic(val deviceType: String, val replicant: String, val travelType: String, val location: String, val vector: String, val at: java.time.Instant?)

fun trafficFrom(r: JsonObject) = r.objs("audit").map {
    Traffic(it.str("device_type"), it.str("replicant_code"), it.str("travel_type"), it.str("location"), it.str("vector"), parseTime(it.str("logged_at")))
}

/** A research topic at an interface (OpenAPI ResearchTopicSchema). */
data class Topic(val topic: String, val title: String, val description: String, val completed: Boolean)

fun topicsFrom(r: JsonObject) = r.objs("research").map { Topic(it.str("topic"), it.str("title"), it.str("description"), it.bool("completed")) }

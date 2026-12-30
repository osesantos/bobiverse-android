package com.osesantos.bobiverse.data

import java.time.Duration
import java.time.Instant

enum class Activity(val word: String, val glyph: String) {
    IDLE("idle", "·"),
    TRAVELING("traveling", "➜"),
    MINING("mining", "⛏"),
    PRINTING("printing", "⚙"),
    SCANNING("scanning", "◎"),
    REPAIRING("repairing", "⚒"),
}

/** A timed job with a known end, as travel, print and scan responses report. */
data class Task(val label: String, val start: Instant, val end: Instant) {
    fun progress(now: Instant): Double {
        val total = Duration.between(start, end).toMillis()
        if (total <= 0) return 1.0
        return (Duration.between(start, now).toMillis().toDouble() / total).coerceIn(0.0, 1.0)
    }
}

data class Device(
    val code: String,
    val type: String,
    val location: String = "",
    val activity: Activity = Activity.IDLE,
    val resource: String = "",
    val status: String = "",
    /** 0..1, null when the API did not say. */
    val capacity: Double? = null,
    val features: List<String> = emptyList(),
    val commands: List<String>? = null,
    val cargoUsed: Int = 0,
    val cargoCap: Int = 0,
    val host: Boolean = false,
    val task: Task? = null,
    /** The API's directive status word, such as "active". */
    val directive: String = "",
    /** The running directive, from AMI digests. */
    val directiveName: String = "",
    /** The controller that adopted this device, from AMI digests. */
    val manager: String = "",
    /** Units mined in the current run. */
    val mined: Int = 0,
    val stowUsed: Int = 0,
    val stowCap: Int = 0,
    val tags: List<String> = emptyList(),
    val description: String = "",
)

data class Replicant(
    val code: String,
    val name: String,
    val location: String = "",
    /** Empty mid-surge: the API reports a surging replicant in no star. */
    val star: String = "",
    val activity: Activity = Activity.IDLE,
    val hull: Double = 1.0,
    val task: Task? = null,
    val devices: List<Device> = emptyList(),
    /** Where a travelling replicant is heading: a star or any location in one. */
    val destination: String = "",
    /** The star a replicant left, while mid-surge. */
    val from: String = "",
)

data class Event(
    val id: String,
    val name: String,
    val category: String = "",
    val deviceCode: String = "",
    val star: String = "",
    val location: String = "",
    val summary: String = "",
    val detail: String = "",
    val fields: List<Pair<String, String>> = emptyList(),
    val messageId: Long = 0,
    val createdAt: Instant? = null,
    /** The location event this event found or finished, if any. */
    val mission: Mission? = null,
    /** A terraform monitor's reading, for terraform.status events. */
    val terraform: Terraform? = null,
)

/** One terraform.status reading (docs: terraforming, "Reading the status event"). */
data class Terraform(
    val body: String,
    /** Attribute, value and per-tick delta, in the docs' order. */
    val attributes: List<Triple<String, Double, Double>> = emptyList(),
    /** Attribute to its +6, +12, +24 tick projections. */
    val projections: Map<String, List<Pair<String, Double>>> = emptyMap(),
    val warnings: List<String> = emptyList(),
    val anomaly: String = "",
    /** "device code: attribute ↑ strength" lines, then cascade and equilibrium ones. */
    val drivers: List<String> = emptyList(),
)

data class Star(
    val designation: String,
    /** Projected onto the map, 0..1. */
    val x: Double = 0.5,
    val y: Double = 0.5,
    /** Galactic position in light years. */
    val lx: Double = 0.0,
    val ly: Double = 0.0,
    val explored: Boolean = false,
    val visited: Boolean = false,
)

/** What a device type costs and can do, from /v1/blueprints. */
data class Blueprint(
    val deviceType: String,
    val short: String = "",
    val description: String = "",
    val features: List<String> = emptyList(),
    val directives: List<String> = emptyList(),
    val printSeconds: Long = 0,
    val cost: Map<String, Int> = emptyMap(),
    val cargo: Int = 0,
    val stow: Int = 0,
    val attach: Int = 0,
)

/** What [inv] lacks to pay [cost], by resource; empty means printable. */
fun shortfall(cost: Map<String, Int>, inv: Map<String, Int>): Map<String, Int> =
    cost.mapNotNull { (r, need) -> (need - (inv[r] ?: 0)).takeIf { it > 0 }?.let { r to it } }.toMap()

data class Sync(
    val connected: Boolean = false,
    val lastError: String = "",
    val apiCalls: Int = 0,
    val cacheHits: Int = 0,
    val rateLimited: Boolean = false,
    /** Unread inbox messages; -1 when not known yet. */
    val unread: Int = -1,
)

/** One inbox message (OpenAPI MessageSchema). */
data class Message(
    val id: Long,
    val title: String,
    val body: String = "",
    val category: String = "",
    val type: String = "",
    val read: Boolean = false,
    val createdAt: Instant? = null,
)

/** The account as /v1/accounts/me reports it: XP, and the settings shown on BRIDGE (read-only for now). */
data class Account(
    val xp: Int = 0,
    val replicantXp: Map<String, Int> = emptyMap(),
    val cooperation: String = "",
    val muted: List<String> = emptyList(),
    val subscribed: List<String> = emptyList(),
    val email: Boolean = false,
    val digestInterval: Int = 0,
)

data class Snapshot(
    val account: String = "",
    val home: Account = Account(),
    val replicants: List<Replicant> = emptyList(),
    val inventory: Map<String, Int> = emptyMap(),
    val localInventory: Map<String, Map<String, Int>> = emptyMap(),
    val events: List<Event> = emptyList(),
    val stars: List<Star> = emptyList(),
    val blueprints: List<Blueprint> = emptyList(),
    val sync: Sync = Sync(),
)

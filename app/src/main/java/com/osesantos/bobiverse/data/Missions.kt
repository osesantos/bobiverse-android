package com.osesantos.bobiverse.data

import kotlinx.serialization.json.JsonObject

data class Need(val resource: String, val have: Int, val required: Int)

/** A location event: a civilisation's request with requirements and rewards. */
data class Mission(
    val designation: String,
    val location: String,
    val title: String,
    val type: String = "",
    val status: String = "",
    val tier: Int = 0,
    val description: String = "",
    val broadcast: String = "",
    val met: Boolean = false,
    val needs: List<Need> = emptyList(),
    val rewardXp: Int = 0,
    val rewardResources: Map<String, Int> = emptyMap(),
    val rewardItems: List<String> = emptyList(),
)

/** The location event in a payload: the payload itself (event.discovered) or report.location_event (scan.completed). */
private fun missionPayload(p: JsonObject): JsonObject? {
    (p.o("report")["location_event"] as? JsonObject)?.let { return it }
    return p.takeIf { it.str("designation").isNotEmpty() && it["criteria"] is kotlinx.serialization.json.JsonArray }
}

/**
 * A mission from an event payload or a location's events list, as bobctl reads it: required amounts from the first
 * criteria, delivered amounts from progress, read leniently because that shape is undocumented. Null when none.
 */
fun mission(p: JsonObject): Mission? {
    val ev = missionPayload(p) ?: return null
    val prog = ev.o("progress")
    val have = prog.objs("options").firstOrNull()?.objs("resources").orEmpty().associate { r ->
        listOf("resource_type", "resource", "name", "type").map(r::str).firstOrNull { it.isNotEmpty() }.orEmpty() to (r.num("current")?.toInt() ?: 0)
    }
    val crit = ev.objs("criteria").firstOrNull()?.o("resources") ?: EMPTY
    val rw = ev.o("rewards")
    return Mission(
        designation = ev.str("designation"), location = ev.str("location"), title = ev.str("title").ifEmpty { ev.str("event_type") },
        type = ev.str("event_type"), status = ev.str("status"), tier = ev.num("tier")?.toInt() ?: 0,
        description = ev.str("description"), broadcast = ev.str("broadcast_message"), met = prog.bool("met"),
        needs = resourceOrder(crit.keys).map { Need(it, have[it] ?: 0, crit.num(it)?.toInt() ?: 0) },
        rewardXp = rw.num("xp")?.toInt() ?: 0,
        rewardResources = rw.o("resources").keys.associateWith { rw.o("resources").num(it)?.toInt() ?: 0 },
        rewardItems = listOf("blueprints", "devices").flatMap { k -> rw.arr(k).mapNotNull { scalar(it) } },
    )
}

/** Payload keys the mission card already shows, kept out of the event's fields and detail. */
private val MISSION_KEYS = setOf(
    "designation", "event_type", "tier", "status", "title", "description", "broadcast_message",
    "category", "criteria", "rewards", "progress", "discovered_at", "completed_at", "location_name",
)

/** The payload without what the mission card shows: report.location_event, or the mission keys themselves. */
fun withoutMission(p: JsonObject): JsonObject {
    (p["report"] as? JsonObject)?.let { r -> return JsonObject(p + ("report" to JsonObject(r - "location_event"))) }
    return JsonObject(p - MISSION_KEYS)
}

/** What a mission still needs at its location, by resource. */
fun missingAt(m: Mission, inv: Map<String, Map<String, Int>>): Map<String, Int> =
    m.needs.mapNotNull { n -> (n.required - maxOf(n.have, inv[m.location]?.get(n.resource) ?: 0)).takeIf { it > 0 }?.let { n.resource to it } }.toMap()

/** Amounts the way the forms read them: "250 conductive, 100 silicates". */
fun amounts(m: Map<String, Int>): String = resourceOrder(m.keys).filter { (m[it] ?: 0) > 0 }.joinToString(", ") { "${m[it]} $it" }

/** [want] limited to the stock and to the device's free cargo, filling in resource order. */
fun fitCargo(want: Map<String, Int>, stock: Map<String, Int>, d: Device): Map<String, Int> {
    var free = d.cargoCap - d.cargoUsed
    val load = linkedMapOf<String, Int>()
    for (res in resourceOrder(want.keys)) {
        var n = minOf(want[res] ?: 0, stock[res] ?: 0)
        if (d.cargoCap > 0) {
            n = minOf(n, free)
            free -= n
        }
        if (n > 0) load[res] = n
    }
    return load
}

/** A replicant is at the location or one of its points, such as a Lagrange point. */
fun replicantAt(s: Snapshot, loc: String) = s.replicants.any { it.location == loc || it.location.startsWith("$loc-L") }

/** The location holding the most of a resource, for "where is it?" on the mission card. */
fun richest(inv: Map<String, Map<String, Int>>, resource: String): Pair<String, Int>? =
    inv.mapNotNull { (loc, st) -> st[resource]?.takeIf { it > 0 }?.let { loc to it } }.maxByOrNull { it.second }

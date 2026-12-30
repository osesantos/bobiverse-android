package com.osesantos.bobiverse.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** COMMS sentences, the same templates as bobctl's; the first whose fields are all present wins. */
val SENTENCES: Map<String, List<String>> = mapOf(
    "ami.adopted" to listOf("adopted {devices|count} devices"),
    "ami.assembling" to listOf("assembling {assembling_count} devices at {destination}"),
    "ami.launched" to listOf("launched {devices_deployed} devices · directive {directive_status}", "launched {devices_deployed} devices"),
    "ami.released" to listOf("released {devices|count} devices"),
    "ami.withdrawn" to listOf("recalled {devices_recalled} devices"),
    "blueprint.unlocked" to listOf("{device_type} blueprint unlocked ({source})", "{device_type} blueprint unlocked"),
    "device.attached" to listOf("attached to {target_type|words} {target_code}"),
    "device.commented" to listOf("{replicant_name} commented at {location}: {comment}"),
    "device.compacting" to listOf("compacting, ready at {completes_at|clock}", "compacting"),
    "device.decommissioned" to listOf("decommissioned · recovered {resources_recovered|res}", "decommissioned"),
    "device.deployed" to listOf("deployed from {deployed_from}", "deployed"),
    "device.detached" to listOf("detached from {target_type|words} {target_code}"),
    "device.discovered" to listOf("found a {device_type|words} ({device_code})"),
    "device.stowed" to listOf("stowed in {stowed_in}", "stowed"),
    "device.unfurling" to listOf("unfurling, ready at {completes_at|clock}", "unfurling"),
    "directive.cleared" to listOf("{previous_directive|words} directive cleared", "directive cleared"),
    "directive.completed" to listOf("{directive|words} directive completed"),
    "directive.paused" to listOf("{directive|words} directive paused"),
    "directive.resumed" to listOf("{directive|words} directive resumed"),
    "directive.set" to listOf("{directive|words} directive set"),
    "diversion.activated" to listOf("propulsor locked onto {object_designation} ({size_class})", "propulsor locked onto {object_designation}"),
    "diversion.deactivated" to listOf("propulsor {device_code} deactivated", "propulsor deactivated"),
    "diversion.diverted" to listOf("{object_designation} {outcome}"),
    "diversion.impacted" to listOf("{object_designation} impacted"),
    "event.completed" to listOf("{event_type|words} at {location} completed · tier {tier}", "{event_type|words} completed"),
    "event.discovered" to listOf("event found at {location}: {title}", "event found: {title}"),
    "experience.gained" to listOf("+{amount} XP from {source}", "+{amount} XP"),
    "hub.activated" to listOf("system hub active at {location}"),
    "hub.destroyed" to listOf("system hub at {location} destroyed"),
    "hub.maintained" to listOf("hub repaired to {capacity}% · used {resources_consumed|res}", "hub repaired to {capacity}%"),
    "megastructure.contributed" to listOf("{accepted_count} devices contributed to {megastructure_designation}"),
    "mining.relocated" to listOf("moved from {old_site} to {new_site}", "moved to {new_site}"),
    "mining.resource_depleted" to listOf("{resource_type} ran out at {site} after {quantity_mined} mined", "{resource_type} ran out at {site}"),
    "mining.retargeted" to listOf("switched from {old_resource} to {new_resource}", "now mining {new_resource}"),
    "mining.started" to listOf("mining {resource_type} at {site}", "mining {resource_type}"),
    "mining.stopped" to listOf("stopped mining {resource_type} after {quantity_mined} mined", "stopped mining {resource_type}"),
    "multiplayer.replicant_entered" to listOf("{replicant_name} entered the system"),
    "multiplayer.replicant_left" to listOf("{replicant_name} left the system"),
    "print.completed" to listOf("{device_type} printed"),
    "print.started" to listOf("printing {device_type}"),
    "prospect.completed" to listOf("prospect from {origin} found {stars_generated} stars"),
    "relay.activated" to listOf("FTL relay active at {location}"),
    "replicant.transferred" to listOf("matrix moved from {old_host} to {new_host}"),
    "salvage.depleted" to listOf("salvage {site} is depleted", "salvage at {location} is depleted"),
    "salvage.discovered" to listOf("salvage found at {location}: {name}", "salvage found at {location}"),
    "scan.completed" to listOf("{scan_type} {scan_target} scanned", "{scan_target} scanned", "scan complete"),
    "scan.started" to listOf("scanning {scan_type} {scan_target}, done in {eta_seconds|dur}", "scanning {scan_type} {scan_target}", "scanning {scan_target}"),
    "search.completed" to listOf("search of {search_target} complete"),
    "search.started" to listOf("searching {search_target}, done in {eta_seconds|dur}", "searching {search_target}"),
    "simulation.abandoned" to listOf("simulation {scenario_code|words} abandoned"),
    "simulation.completed" to listOf("simulation {scenario_code|words} completed in {score_seconds|dur}", "simulation {scenario_code|words} completed"),
    "simulation.expired" to listOf("simulation {scenario_code|words} expired"),
    "simulation.started" to listOf("simulation {scenario_code|words} started at {starting_star}", "simulation {scenario_code|words} started"),
    "site.depleted" to listOf("{site} is depleted"),
    "story.awakened" to listOf("{new_replicant_name} awakened ({new_replicant_code})"),
    "story.hint" to listOf("hint: {hint|words} at {planet}", "hint: {hint|words}"),
    "system.body_renamed" to listOf("{designation} renamed {new_name}"),
    "system.devices_halted" to listOf("{devices_halted} devices halted in {star}"),
    "system.entry_point_set" to listOf("entry point of {star} set to {entry_point}"),
    "system.impact_warning" to listOf("impact warning: object heading for {destination}, impact at {impact_eta|clock}", "impact warning at {destination}"),
    "system.object_diverted" to listOf("{object_designation} diverted away from {impact_target}"),
    "system.object_off_target" to listOf("{object_designation} pushed off course from {impact_target}"),
    "teleport.completed" to listOf("teleported to {destination_star}"),
    "teleport.failed" to listOf("teleport failed: {reason}"),
    "teleport.started" to listOf("teleporting from {source_star} to {destination_star}"),
    "trade.completed" to listOf("{trade_name} traded as {role} · {remaining_stock} left", "{trade_name} traded as {role}"),
    "trade.created" to listOf("{name} listed · {stock} in stock", "{name} listed"),
    "trade.deleted" to listOf("{name} removed · {remaining_stock} returned", "{name} removed"),
    "transport.collected" to listOf("collected {resources|res}", "collected {total}"),
    "transport.delivered" to listOf("delivered {resources|res}", "delivered {total}"),
    "travel.arrived" to listOf("arrived at {destination} from {origin}", "arrived at {destination}"),
    "travel.cancelled" to listOf("travel to {destination} cancelled", "travel cancelled"),
    "travel.departed" to listOf("{travel_type} to {destination}, arriving in {travel_time_seconds|dur}", "{travel_type} to {destination}"),
    "triangulation.complete" to listOf("triangulation of {signature} complete"),
    "triangulation.failed" to listOf("triangulation of {signature} failed: {reason|words}"),
    "triangulation.started" to listOf("triangulating {signature}, done at {completes_at|clock}", "triangulating {signature}"),
)

private val HEADING = listOf("title", "subject")
private val BODY = listOf("body", "message", "text", "content", "description", "short_description")

fun sentence(name: String, p: JsonObject, zone: ZoneId = ZoneId.systemDefault()): String? =
    SENTENCES[name].orEmpty().firstNotNullOfOrNull { fill(it, p, zone) }

/** The COMMS line: the event's sentence, else a heading or first body line, else key=value pairs. */
fun eventSummary(name: String, p: JsonObject, zone: ZoneId = ZoneId.systemDefault()): String =
    sentence(name, p, zone) ?: summary(p)

/** The detail body: prose and nested values, else the sentence; simple values are already in the fields. */
fun eventDetail(name: String, p: JsonObject, zone: ZoneId = ZoneId.systemDefault()): String =
    detail(p).ifEmpty { sentence(name, p, zone).orEmpty() }

/** Replaces {key} or {key|kind}; null when any key is missing or empty, so the next template is tried. */
fun fill(template: String, p: JsonObject, zone: ZoneId = ZoneId.systemDefault()): String? {
    val out = StringBuilder()
    var rest = template
    while (true) {
        val open = rest.indexOf('{')
        if (open < 0) return out.append(rest).toString()
        val end = rest.indexOf('}', open)
        val (key, kind) = rest.substring(open + 1, end).split("|").let { it[0] to it.getOrElse(1) { "" } }
        val raw = p[key]
        var v = if (kind == "count" || kind == "res") "" else scalar(raw)
        if (kind == "count" || kind == "res") {
            if (raw == null) return null
        } else if (v.isNullOrEmpty() && kind == "") return null
        v = format(raw, v.orEmpty(), kind, zone) ?: return null
        if (key == "travel_type") v = v.replace("_", " ")
        out.append(rest, 0, open).append(v)
        rest = rest.substring(end + 1)
    }
}

private fun format(raw: JsonElement?, v: String, kind: String, zone: ZoneId): String? = when (kind) {
    "" -> v
    "dur" -> (raw as? JsonPrimitive)?.doubleOrNull?.let { duration((it + 0.5).toLong()) }
    "clock" -> parseTime(v)?.atZone(zone)?.format(DateTimeFormatter.ofPattern("HH:mm"))
    "words" -> v.replace("_", " ").ifEmpty { null }
    "count" -> when (raw) {
        is JsonArray -> raw.size.takeIf { it > 0 }?.toString()
        is JsonObject -> raw.size.takeIf { it > 0 }?.toString()
        else -> null
    }
    "res" -> raw.obj().let { m ->
        resourceOrder(m.keys).mapNotNull { r -> scalar(m[r])?.takeIf { it.isNotEmpty() && it != "0" }?.let { "$it $r" } }
            .joinToString(", ").ifEmpty { null }
    }
    else -> null
}

private fun textField(p: JsonObject, keys: List<String>) = keys.firstNotNullOfOrNull { p.str(it).ifEmpty { null } }.orEmpty()

private fun summary(p: JsonObject): String =
    textField(p, HEADING).ifEmpty { textField(p, BODY).substringBefore('\n') }.ifEmpty {
        p.keys.sorted().mapNotNull { k -> scalar(p[k])?.takeIf { it.isNotEmpty() }?.let { "$k=$it" } }.joinToString(" ")
    }

/** Where the event happened, then every simple payload value, for the detail header. */
fun eventFields(replicant: String, star: String, location: String, p: JsonObject): List<Pair<String, String>> {
    val out = listOf("replicant" to replicant, "star" to star, "location" to location).filter { it.second.isNotBlank() }.toMutableList()
    val seen = out.map { it.first }.toMutableSet()
    for (k in p.keys.sorted()) {
        val label = k.replace("_", " ").let { if (it in setOf("id", "device", "category")) "payload $it" else it }
        val prose = (p[k] as? JsonPrimitive)?.isString == true && p.str(k).isNotEmpty() && (k in HEADING || k in BODY)
        if (prose || label in seen) continue
        scalar(p[k])?.takeIf { it.isNotEmpty() }?.let { out += label to it; seen += label }
    }
    return out
}

private fun detail(p: JsonObject): String {
    val nested = JsonObject(p.filterValues { scalar(it) == null })
    return listOf(textField(p, HEADING), textField(p, BODY), tree(nested, 0)).filter { it.isNotEmpty() }.joinToString("\n\n")
}

internal fun tree(v: JsonElement, indent: Int): String {
    val pad = "  ".repeat(indent)
    val lines = mutableListOf<String>()
    when (v) {
        is JsonObject -> for (k in v.keys.sorted()) {
            val label = pad + k.replace("_", " ") + ":"
            when (val child = v[k]!!) {
                is JsonObject, is JsonArray -> tree(child, indent + 1).takeIf { it.isNotEmpty() }?.let { lines += label; lines += it }
                else -> scalar(child)?.takeIf { it.isNotEmpty() }?.let { s ->
                    if ('\n' in s) { lines += label; lines += s.lines().joinToString("\n") { "$pad  $it" } } else lines += "$label $s"
                }
            }
        }
        is JsonArray -> v.forEach { item ->
            // bobctl's list form: "- " on the first line, the rest aligned under it.
            val sub = scalar(item)?.let { "$pad  $it" } ?: tree(item, indent + 1)
            if (sub.isEmpty() || sub.isBlank()) return@forEach
            lines += "$pad- " + sub.lines().joinToString("\n$pad  ") { it.removePrefix("$pad  ") }
        }
        else -> {}
    }
    return lines.joinToString("\n")
}

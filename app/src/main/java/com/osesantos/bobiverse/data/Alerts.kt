package com.osesantos.bobiverse.data

enum class AlertKind(val label: String) {
    IMPACT("Impact"),
    DEVICE("Device"),
    MISSION("Mission"),
    ARRIVED("Arrived"),
    DEPLETED("Depleted"),
    MESSAGE("Message"),
}

data class Alert(val kind: AlertKind, val text: String, val eventId: String = "")

private val BY_EVENT = mapOf(
    "system.impact_warning" to AlertKind.IMPACT,
    "diversion.impacted" to AlertKind.IMPACT,
    "hub.destroyed" to AlertKind.DEVICE,
    "system.devices_halted" to AlertKind.DEVICE,
    "teleport.failed" to AlertKind.DEVICE,
    "event.completed" to AlertKind.MISSION,
    "event.discovered" to AlertKind.MISSION,
    "site.depleted" to AlertKind.DEPLETED,
    "salvage.depleted" to AlertKind.DEPLETED,
    "mining.resource_depleted" to AlertKind.DEPLETED,
    "message.new" to AlertKind.MESSAGE,
)

/** Below this a hull is critical, as in bobctl. */
const val CRITICAL_HULL = 0.35

/** The alert an event raises, or null. Arrivals count only for a replicant's vessel, not its drones. */
fun alertOf(e: Event, vessels: Set<String>): Alert? {
    val kind = BY_EVENT[e.name] ?: AlertKind.ARRIVED.takeIf { e.name == "travel.arrived" && e.deviceCode in vessels } ?: return null
    return Alert(kind, e.summary.ifEmpty { e.name }, e.id)
}

/** The alerts in a snapshot: critical hulls first, then every alerting event, newest first. */
fun alerts(s: Snapshot): List<Alert> {
    val vessels = s.replicants.flatMap { r -> r.devices.filter { it.host }.map { it.code } }.toSet()
    val hulls = s.replicants.flatMap { r ->
        listOfNotNull(Alert(AlertKind.DEVICE, "${r.name} hull critical").takeIf { r.hull < CRITICAL_HULL }) +
            r.devices.filter { !it.host && (it.capacity ?: 1.0) < CRITICAL_HULL }
                .map { Alert(AlertKind.DEVICE, "${it.type.replace('_', ' ')} ${it.code} hull ${(it.capacity!! * 100).toInt()}%") }
    }
    return hulls + s.events.mapNotNull { alertOf(it, vessels) }
}

/**
 * The alerts to show as a banner: events that alert and were not in the previous refresh. Nothing on the
 * first refresh ([seen] null), so opening the app does not replay old events.
 */
fun newAlerts(seen: Set<String>?, s: Snapshot): List<Alert> =
    if (seen == null) emptyList() else alerts(s).filter { it.eventId.isNotEmpty() && it.eventId !in seen }

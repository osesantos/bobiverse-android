package com.osesantos.bobiverse.ui

import com.osesantos.bobiverse.data.CommandError
import com.osesantos.bobiverse.data.CommandRequest
import com.osesantos.bobiverse.data.CommandSpec
import com.osesantos.bobiverse.data.Catalogue
import com.osesantos.bobiverse.data.Device
import com.osesantos.bobiverse.data.Snapshot
import com.osesantos.bobiverse.data.build
import com.osesantos.bobiverse.data.buildPreview
import com.osesantos.bobiverse.data.destStar

/** One line of a command menu: a command aimed at one target. */
data class CmdEntry(
    val spec: CommandSpec,
    val target: String,
    val label: String,
    /** The owning replicant, for cache invalidation. */
    val replicant: String = "",
    val note: String = "",
    /** The target's location and star, for the Place and Site pickers. */
    val location: String = "",
    val star: String = "",
    val prefill: Map<String, String> = emptyMap(),
)

enum class Stage { PICK, FORM, REVIEW, DONE }

/** A choice for an arg: the value sent and the label shown. */
data class Choice(val value: String, val label: String = value)

data class CmdState(
    val heading: String,
    val entries: List<CmdEntry>,
    val stage: Stage = Stage.PICK,
    val entry: CmdEntry? = null,
    val args: Map<String, String> = emptyMap(),
    /** Pickable values per arg; an arg without choices is typed. */
    val choices: Map<String, List<Choice>> = emptyMap(),
    val request: CommandRequest? = null,
    /** The dry-run result costly commands show before the confirm. */
    val preview: String = "",
    val busy: Boolean = false,
    val error: String = "",
    val result: String = "",
    /** Collect: the stock where the device is, chosen per resource instead of typed. */
    val stock: Map<String, Int> = emptyMap(),
    /** Free cargo for collect, or -1 when the hold has no known capacity. */
    val free: Int = -1,
    /** Collect: why the rows are not capped by stock, such as "no stock known at HELKLEUS-1 · stock is at …". */
    val stockNote: String = "",
    /** Place args picked as system / location / lagrange steppers instead of typed. */
    val places: Map<String, PlacePick> = emptyMap(),
) {
    /** The most of [res] that can be loaded: what is stocked, and what still fits beside the other rows. */
    fun maxFor(res: String, load: Map<String, Int>): Int {
        var limit = stock[res] ?: 0
        if (free >= 0) limit = minOf(limit, free - load.filterKeys { it != res }.values.sum())
        return maxOf(limit, 0)
    }

    val tier get() = entry?.spec?.tier.orEmpty()

    /** True when the confirm may be pressed: a costly command needs its dry run back first. */
    val canSend get() = stage == Stage.REVIEW && !busy && request != null && (entry?.spec?.preview != true || preview.isNotEmpty())

    fun build(): CommandRequest = entry!!.spec.build(entry.target, args)

    fun buildPreview(): CommandRequest? = entry!!.spec.buildPreview(entry.target, args)
}

/** Device commands for one device, the way bobctl's FLEET menu offers them. */
fun deviceMenu(cat: Catalogue, s: Snapshot, deviceCode: String): CmdState? {
    val r = s.replicants.firstOrNull { rep -> rep.devices.any { it.code == deviceCode } } ?: return null
    val d = r.devices.first { it.code == deviceCode }
    if (d.host) return replicantMenu(cat, s, r.code)
    val label = "${d.type.replace('_', ' ')} ${d.code}"
    val entries = cat.forDevice(d.type, d.commands)
        .map { CmdEntry(it, d.code, label, r.code, location = d.location, star = r.star) }
    return CmdState("Target  $label", entries)
}

/**
 * Commands on another player's or an NPC device here, offered by its type (a replicant interface's research and
 * upload, an equipment locker's retrieve). [replicant] is yours, at that location.
 */
fun nearbyMenu(cat: Catalogue, s: Snapshot, d: Device, owner: String): CmdState {
    val r = s.replicants.firstOrNull { it.location == d.location } ?: s.replicants.firstOrNull()
    val label = "${d.type.replace('_', ' ')} ${d.code}" + if (owner.isNotEmpty()) " · $owner" else ""
    return CmdState("Target  $label", cat.forDevice(d.type, emptyList()).map { CmdEntry(it, d.code, label, r?.code.orEmpty(), "at ${d.location}", d.location, r?.star.orEmpty()) })
}

/** Replicant commands (travel, scan) for one replicant. */
fun replicantMenu(cat: Catalogue, s: Snapshot, code: String): CmdState? {
    val r = s.replicants.firstOrNull { it.code == code } ?: return null
    val own = cat.forReplicant()
    // The host vessel's own device commands too (start_mining, deploy…), as in bobctl; travel and scan stay the replicant's.
    val host = r.devices.firstOrNull { it.host }
    val vessel = host?.let { h -> cat.forDevice(h.type, h.commands).filter { c -> own.none { it.name == c.name } } }.orEmpty()
    val entries = own.map { CmdEntry(it, r.code, "${r.name} $code", r.code, location = r.location, star = r.star) } +
        vessel.map { CmdEntry(it, host!!.code, "${host.type.replace('_', ' ')} ${host.code}", r.code, location = host.location.ifEmpty { r.location }, star = r.star) }
    return CmdState("Target  ${r.name} $code", entries)
}

/**
 * Travel to [dest] for every unit that can get there, the units already in its star first; between systems only
 * replicants and surge-capable devices. [scanStar] adds a scan by a replicant there when that system is unscanned.
 */
fun travelMenu(cat: Catalogue, s: Snapshot, dest: String, note: String = "", scanStar: String = ""): CmdState {
    val star = destStar(s.stars, dest).ifEmpty { dest.substringBefore('-') }
    val vesselTravel = cat.find("replicant", "travel")
    val deviceTravel = cat.find("device", "travel")
    val entries = s.replicants.flatMap { r ->
        val vessel = r.devices.firstOrNull { it.host }?.type?.replace('_', ' ') ?: "vessel"
        val here = r.star == star
        listOf(CmdEntry(vesselTravel, r.code, "${r.name} · $vessel", r.code, r.location, r.location, r.star, mapOf("destination" to dest))) +
            r.devices.filter { d -> !d.host && (here || "surge" in d.features) && (d.commands == null || "travel" in d.commands) }
                .map { d -> CmdEntry(deviceTravel, d.code, "${d.type.replace('_', ' ')} ${d.code}", r.code, d.location, d.location, r.star, mapOf("destination" to dest)) }
    }.sortedBy { if (it.star == star) 0 else 1 }
    val scan = if (scanStar.isEmpty()) emptyList() else s.replicants.filter { it.star == scanStar }
        .map { CmdEntry(cat.find("replicant", "scan"), it.code, "${it.name} (system not scanned)", it.code, star = it.star) }
    return CmdState("Destination  $dest" + if (note.isNotEmpty()) " · $note" else "", entries + scan)
}

/**
 * Collect as a list of resources, like bobctl: the stock where the transport is, prefilled with the entry's amounts
 * (or everything) limited to what fits. Where no stock is known every resource is listed, capped only by free cargo,
 * with a note saying where the stock is.
 */
fun collectForm(s: Snapshot, entry: CmdEntry): CmdState {
    val d = s.replicants.flatMap { it.devices }.first { it.code == entry.target }
    val here = s.localInventory[d.location].orEmpty().filterValues { it > 0 }
    val free = if (d.cargoCap > 0) d.cargoCap - d.cargoUsed else -1
    val stock = here.ifEmpty { com.osesantos.bobiverse.data.RESOURCES.associateWith { if (free >= 0) free else 9_999 } }
    val note = if (here.isNotEmpty()) "" else "no stock known at ${d.location}" +
        s.localInventory.filterValues { st -> st.values.any { it > 0 } }.keys.sorted().takeIf { it.isNotEmpty() }?.let { " · stock is at " + it.joinToString(", ") }.orEmpty()
    val want = runCatching { com.osesantos.bobiverse.data.parseResources(entry.prefill["resources"].orEmpty()) }.getOrDefault(emptyMap())
        .ifEmpty { here }
    val load = com.osesantos.bobiverse.data.fitCargo(want, stock, d)
    return CmdState("Target  ${entry.label}", listOf(entry), Stage.FORM, entry, entry.prefill + ("resources" to com.osesantos.bobiverse.data.amounts(load)), stock = stock, free = free, stockNote = note)
}

/** The device types each controller kind runs, as bobctl. */
private val WORKER_TYPES = mapOf("mining" to listOf("mining"), "transport" to listOf("transport", "hauler", "freighter"), "survey" to listOf("survey"))

/**
 * The devices adopt or release on [ctl] can name, as bobctl's fleetChoices: adopt offers other non-AMI devices in
 * the system except host vessels, the controller's own kind first and ticked when nothing manages them; release
 * offers the devices digests say it manages, or every candidate unticked when no digest says.
 */
fun fleetChoices(s: Snapshot, star: String, ctl: Device, release: Boolean): Pair<List<Device>, Set<String>> {
    val workers = WORKER_TYPES.entries.firstOrNull { it.key in ctl.type }?.value.orEmpty()
    fun runs(d: Device) = workers.any { it in d.type }
    val inStar = s.replicants.filter { it.star == star }.flatMap { it.devices }.filter { it.code != ctl.code }
    if (release) {
        val managed = inStar.filter { it.manager == ctl.code }
        if (managed.isNotEmpty()) return managed to emptySet()
        return fleetChoices(s, star, ctl, false).first to emptySet()
    }
    val out = inStar.filter { !it.host && "ami" !in it.features && "controller" !in it.type && it.manager != ctl.code }.sortedBy { if (runs(it)) 0 else 1 }
    return out to out.filter { runs(it) && it.manager.isEmpty() }.map { it.code }.toSet()
}

/**
 * A place arg's steppers: the [systems] it can reach (only the current one unless [galaxy]), the chosen [system]'s
 * [locations], and which of them are planets with Lagrange points. The arg's value is "LOCATION" or "LOCATION-L4".
 */
data class PlacePick(
    val systems: List<Choice>,
    val system: String,
    val locations: List<Choice> = emptyList(),
    val planets: Set<String> = emptySet(),
    val galaxy: Boolean = false,
    /** False for rename, which names the body itself. */
    val lagrange: Boolean = true,
    /** Salvage sites per location, as points such as "SAL-1". */
    val salvage: Map<String, List<String>> = emptyMap(),
) {
    /** [location] at [lagrange], which only a planet or a body with salvage has. */
    fun at(location: String, lagrange: String) = if (onPlanet(location) && lagrange.isNotEmpty()) "$location-$lagrange" else location

    fun onPlanet(location: String) = this.lagrange && (location in planets || !salvage[location].isNullOrEmpty())

    /** The lagrange stepper's values at [location]: L4…L3, its salvage sites, then the body itself. */
    fun points(location: String) = LAGRANGES.dropLast(1) + salvage[location].orEmpty() + ""

    /** The prefill when there is one, else the first location at its L4. */
    fun initial(prefill: String) = prefill.ifEmpty { locations.firstOrNull()?.let { at(it.value, "L4") }.orEmpty() }

    /** Offers a prefilled location (one picked on the map) first when the list does not have it. */
    fun withPrefill(prefill: String): PlacePick {
        val loc = splitPlace(prefill).first
        return if (loc.isEmpty() || locations.any { it.value == loc }) this else copy(locations = listOf(Choice(loc)) + locations)
    }
}

/** Galaxy-wide place args: a replicant's travel and the ferry route, typed in the catalogue. */
fun isPlaceArg(a: com.osesantos.bobiverse.data.ArgSpec) = a.kind == "place" || (a.kind == "text" && a.name in setOf("destination", "collect", "deliver"))

/** Rename names a body, so its place never takes a Lagrange point. */
fun lagrangeFor(a: com.osesantos.bobiverse.data.ArgSpec) = a.name != "designation"

/** The Lagrange stepper's order: L4 first, none last. */
val LAGRANGES = listOf("L4", "L5", "L1", "L2", "L3", "")

/** "SOL-3-L4" → ("SOL-3", "L4") and "SOL-4-SAL-1" → ("SOL-4", "SAL-1"); a place with no point keeps an empty one. */
fun splitPlace(v: String): Pair<String, String> =
    Regex("^(.+?)-(L[1-5]|SAL-\\d+)$").matchEntire(v)?.destructured?.let { (loc, lag) -> loc to lag } ?: (v to "")

/** The item [dir] steps from [cur], wrapping around. */
fun <T> List<T>.step(cur: T, dir: Int): T = if (isEmpty()) cur else this[((indexOf(cur).coerceAtLeast(0) + dir) % size + size) % size]

/** Steps a place arg's location or lagrange; a new planet keeps the chosen point, or L4. */
fun CmdState.stepPlace(arg: String, part: String, dir: Int): CmdState {
    val p = places[arg] ?: return this
    val (loc, lag) = splitPlace(args[arg].orEmpty())
    val v = when (part) {
        "location" -> p.at(p.locations.map { it.value }.step(loc, dir), lag.ifEmpty { "L4" })
        "lagrange" -> p.at(loc, p.points(loc).step(lag, dir))
        else -> return this
    }
    return copy(args = args + (arg to v), error = "")
}

/** Validates the args and moves to review, or keeps the form with the reason. */
fun CmdState.review(): CmdState = try {
    copy(stage = Stage.REVIEW, request = build(), error = "", preview = "")
} catch (e: CommandError) {
    copy(error = e.message.orEmpty())
}

/**
 * One market or station command with its target filled in: buy a trade, take or hand in a job, contribute to a
 * megastructure. The replicant is the one at [location] when there is one, for cache invalidation.
 */
fun marketMenu(cat: Catalogue, s: Snapshot, scope: String, name: String, target: String, label: String, location: String = "", prefill: Map<String, String> = emptyMap()): CmdState {
    val r = s.replicants.firstOrNull { it.location == location } ?: s.replicants.firstOrNull()
    val spec = cat.find(scope, name)
    return CmdState("Target  $label", listOf(CmdEntry(spec, target, label, r?.code.orEmpty(), if (location.isEmpty()) "" else "at $location", location, r?.star.orEmpty(), prefill)))
}

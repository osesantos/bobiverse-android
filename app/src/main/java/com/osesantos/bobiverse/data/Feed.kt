package com.osesantos.bobiverse.data

import kotlinx.serialization.json.JsonObject
import java.time.Instant
import java.time.ZoneId

/**
 * Builds the fleet snapshot from the API, the way bobctl's live feed does: every part that loads is kept,
 * failed parts keep the last good data, and the first error is reported in [Sync].
 */
class Feed(
    private val api: Api,
    private val stars: StarMemory?,
    private val zone: ZoneId = ZoneId.systemDefault(),
    /** Keeps every event received; null keeps none. */
    val comms: CommsLog? = null,
    private val clock: () -> Instant = Instant::now,
) {
    private val lastStar = mutableMapOf<String, String>()
    private var seenEvents: Set<String>? = null

    /** The cache keys the last refresh dropped because new events changed those places. */
    var stale: Set<String> = emptySet()
        private set

    var snapshot = Snapshot()
        private set

    suspend fun refresh(): Snapshot {
        val errors = mutableListOf<String>()
        fun keep(f: Fetched) = f.also { f.error?.let(errors::add) }.data.obj()

        // Events first: a new device event, or a travel or print the last read says is over, means the cached
        // device and replicant reads are out of date, so they are read again now instead of when their TTL runs out.
        val rawEvents = keep(api.get("events", "/v1/events", mapOf("limit" to "50"), Ttl.EVENTS)).objs("events")
        val moved = seenEvents?.let { seen -> rawEvents.any { scalar(it["id"]) !in seen && it.str("device_code").isNotEmpty() } } == true
        if (moved || snapshot.replicants.any { r -> overdue(r.task) || r.devices.any { overdue(it.task) } }) {
            api.invalidate("devices", *snapshot.replicants.map { "replicants/${it.code}" }.toTypedArray())
        }

        val me = keep(api.get("accounts/me", "/v1/accounts/me", ttlMs = Ttl.ME))
        val devices = keep(api.get("devices", "/v1/devices", mapOf("limit" to "100"), Ttl.DEVICES)).objs("devices")
        val byReplicant = devices.map(::deviceFrom).groupBy { it.second }

        val replicants = me.objs("replicants").map { mr ->
            val code = mr.str("replicant_code")
            val r = keep(api.get("replicants/$code", "/v1/replicants/$code", ttlMs = Ttl.REPLICANT))
            // A device with no owner code (out of range, or a shape the docs don't show) stays on the first replicant, not lost.
            val unowned = if (code == me.objs("replicants").first().str("replicant_code")) byReplicant[""].orEmpty() else emptyList()
            replicantFrom(mr, r, (byReplicant[code].orEmpty() + unowned).map { it.first }, origin(code, mr.str("current_star")))
        }

        val inventory = api.get("inventory", "/v1/inventory", ttlMs = Ttl.INVENTORY).also { f -> f.error?.let(errors::add) }
        val local: Map<String, Map<String, Int>> = if (inventory.data == null) snapshot.localInventory else
            inventory.data.obj().objs("locations").groupBy { it.str("location") }.mapValues { (_, ls) ->
                ls.flatMap { it.objs("items") }.groupBy { it.str("resource_type") }.mapValues { (_, items) -> items.sumOf { i -> i.num("quantity")?.toInt() ?: 0 } }
            }
        val total = local.values.flatMap { it.entries }.groupBy { it.key }.mapValues { (_, es) -> es.sumOf { it.value } }

        runCatching { comms?.append(rawEvents) }
        val events = rawEvents.map { eventFrom(it, zone) }.sortedByDescending { it.createdAt ?: Instant.MIN }
        val withDigests = applyDigests(replicants, rawEvents).let { originFromEvents(it, events) }
        stale = staleKeys(seenEvents, events)
        api.invalidate(*stale.toTypedArray())
        if (rawEvents.isNotEmpty() || inventory.data != null) seenEvents = events.map { it.id }.toSet()

        var starList = snapshot.stars
        me.objs("replicants").firstOrNull()?.str("replicant_code")?.let { code ->
            val st = api.get("stars/$code", "/v1/replicants/$code/stars", mapOf("per_page" to "100"), Ttl.STARS)
            st.error?.let(errors::add)
            if (st.data != null || stars != null) {
                val listed = st.data.obj().objs("stars").map {
                    val pos = it.o("position")
                    KnownStar(it.str("designation"), pos.numAnyCase("x") ?: 0.0, pos.numAnyCase("y") ?: 0.0, it.bool("explored"))
                }
                val all = remember(listed, scannedStars(rawEvents))
                starList = project(all, withDigests.map { it.star }.toSet())
            }
        }

        val bp = api.get("blueprints", "/v1/blueprints", ttlMs = Ttl.BLUEPRINTS).also { f -> f.error?.let(errors::add) }
        val blueprints = bp.data?.let { blueprintsFrom(it.obj()) } ?: snapshot.blueprints

        val failedHard = withDigests.isEmpty() && errors.isNotEmpty()
        snapshot = Snapshot(
            account = me.str("name").ifEmpty { snapshot.account },
            home = if (me.isEmpty()) snapshot.home else accountFrom(me),
            replicants = if (failedHard) snapshot.replicants else withDigests,
            inventory = total,
            localInventory = local,
            events = if (failedHard) snapshot.events else events,
            stars = starList,
            blueprints = blueprints,
            sync = Sync(
                connected = errors.isEmpty(),
                lastError = errors.firstOrNull().orEmpty(),
                apiCalls = api.calls.get(),
                cacheHits = api.hits.get(),
                rateLimited = errors.any { "rate limited" in it },
                unread = api.unread.get().takeIf { it >= 0 } ?: me.num("unread_message_count")?.toInt() ?: -1,
            ),
        )
        return snapshot
    }

    private fun overdue(t: Task?) = t != null && t.end.isBefore(clock())

    /** One star system, cached like bobctl's (systems change only through scans). */
    suspend fun system(star: String): Pair<StarSystem?, String?> {
        val f = api.get("systems/$star", "/v1/locations/$star", ttlMs = Ttl.SYSTEM)
        return f.data?.let { systemFrom(star, it.obj()) } to f.error
    }

    /** One body's details, read when its system opens. */
    suspend fun details(code: String): Pair<BodyDetails?, String?> {
        val f = api.get("locations/$code", "/v1/locations/$code", ttlMs = Ttl.SYSTEM)
        return f.data?.let { detailsFrom(code, it.obj()) } to f.error
    }

    /** The inbox, newest first: one page and the cursor for the next (null at the end). */
    suspend fun messages(cursor: Long? = null, unreadOnly: Boolean = false): Triple<List<Message>, Long?, String?> {
        // The first page asks for the latest messages; "latest" cannot be combined with a cursor.
        val q = mapOf("limit" to "20") + (cursor?.let { mapOf("cursor" to it.toString()) } ?: mapOf("latest" to "true")) +
            (if (unreadOnly) mapOf("unread_only" to "true") else emptyMap())
        val key = (if (unreadOnly) "messages-unread" else "messages") + (cursor?.let { "/$it" } ?: "")
        val f = api.get(key, "/v1/messages", q, Ttl.MESSAGES)
        val r = f.data.obj()
        val list = r.objs("messages").map {
            Message(
                it.num("id")?.toLong() ?: 0, it.str("title"), it.str("body"), it.str("category"), it.str("message_type"),
                it.bool("is_read"), parseTime(it.str("created_at")),
            )
        }
        return Triple(list.sortedWith(compareByDescending<Message> { it.createdAt }.thenByDescending { it.id }), r.num("next_cursor")?.toLong(), f.error)
    }

    /** Other players' and NPC devices in the replicant's system, such as replicant interfaces and lockers. */
    suspend fun nearby(replicant: String): Pair<List<Pair<Device, String>>?, String?> {
        val f = api.get("nearby/$replicant", "/v1/replicants/$replicant/scan/devices", mapOf("limit" to "200"), Ttl.SYSTEM)
        return f.data?.obj()?.objs("devices")?.map { Device(it.str("device_code"), it.str("device_type"), it.str("location")) to it.str("owner_name") } to f.error
    }

    /** The shop directory over the relay network, asked through one of your replicants. */
    suspend fun shops(replicant: String) = api.get("traders/$replicant", "/v1/replicants/$replicant/traders", ttlMs = Ttl.DEVICES).let { f -> f.data?.let { shopsFrom(it.obj()) } to f.error }

    suspend fun trades(controller: String) = api.get("trades/$controller", "/v1/devices/$controller/trades", ttlMs = Ttl.INVENTORY).let { f -> f.data?.let { tradesFrom(it.obj()) } to f.error }

    suspend fun stations() = api.get("stations", "/v1/stations", ttlMs = Ttl.DEVICES).let { f -> f.data?.let { stationsFrom(it.obj()) } to f.error }

    suspend fun station(slug: String) = api.get("station/$slug", "/v1/stations/$slug", ttlMs = Ttl.DEVICES).let { f -> f.data?.let { stationDetailFrom(it.obj()) } to f.error }

    suspend fun board(slug: String) = api.get("board/$slug", "/v1/stations/$slug/jobs", ttlMs = Ttl.INVENTORY).let { f -> f.data?.let { boardFrom(it.obj()) } to f.error }

    suspend fun myJobs() = api.get("jobs", "/v1/jobs", ttlMs = Ttl.INVENTORY).let { f -> f.data?.let { myJobsFrom(it.obj()) } to f.error }

    suspend fun leaderboard() = api.get("leaderboard/mega", "/v1/leaderboards/megastructure", ttlMs = Ttl.SYSTEM).let { f -> f.data?.let { leaderboardFrom(it.obj()) } to f.error }

    suspend fun scenarios(iface: String) = api.get("sims/$iface", "/v1/devices/$iface/simulate", ttlMs = Ttl.SYSTEM).let { f -> f.data?.let { scenariosFrom(it.obj()) } to f.error }

    suspend fun activeSims(iface: String) = api.get("sims-active/$iface", "/v1/devices/$iface/simulate/active", ttlMs = Ttl.EVENTS).let { f -> f.data?.let { activeSimsFrom(it.obj()) } to f.error }

    suspend fun simHistory() = api.get("sim-history", "/v1/accounts/simulations", ttlMs = Ttl.INVENTORY).let { f -> f.data?.let { simHistoryFrom(it.obj()) } to f.error }

    suspend fun simBoards() = api.get("sim-boards", "/v1/leaderboards/simulations", ttlMs = Ttl.SYSTEM).let { f -> f.data?.let { simBoardsFrom(it.obj()) } to f.error }

    suspend fun simTop(code: String) = api.get("sim-top/$code", "/v1/leaderboards/simulations/$code", ttlMs = Ttl.SYSTEM).let { f -> f.data?.let { simTopFrom(it.obj()) } to f.error }

    suspend fun achievements(): Pair<List<Achievement>?, String?> {
        val all = api.get("achievements", "/v1/achievements", ttlMs = Ttl.SYSTEM)
        val mine = api.get("achievements-mine", "/v1/accounts/achievements", ttlMs = Ttl.SYSTEM)
        return all.data?.let { achievementsFrom(it.obj(), mine.data?.obj()) } to (all.error ?: mine.error)
    }

    /** Your standing with the species you help; the shape is undocumented, so it is kept as readable text. */
    suspend fun reputation() = api.get("reputation", "/v1/accounts/reputation", ttlMs = Ttl.SYSTEM).let { f -> f.data?.obj()?.let { tree(it, 0) } to f.error }

    suspend fun people(name: String) = api.get("people/$name", "/v1/replicants", mapOf("latest" to "true", "limit" to "30") + (if (name.isNotBlank()) mapOf("name" to name.trim()) else emptyMap()), Ttl.DEVICES)
        .let { f -> f.data?.let { peopleFrom(it.obj()) } to f.error }

    suspend fun profile(code: String) = api.get("replicants/$code", "/v1/replicants/$code", ttlMs = Ttl.REPLICANT).let { f -> f.data?.let { profileFrom(it.obj()) } to f.error }

    /** The BobNet log a relay or hub keeps, newest first. */
    suspend fun bobnet(relay: String) = api.get("bobnet/$relay", "/v1/devices/$relay/messages", mapOf("latest" to "true", "limit" to "50"), Ttl.EVENTS)
        .let { f -> f.data?.let { chatFrom(it.obj()) } to f.error }

    suspend fun channels(relay: String) = api.get("channels/$relay", "/v1/devices/$relay/channels", ttlMs = Ttl.DEVICES).let { f -> f.data?.let { channelsFrom(it.obj()) } to f.error }

    /** One device's full status, read when its popup opens. */
    suspend fun deviceDetail(code: String): Pair<DeviceDetail?, String?> {
        val f = api.get("device/$code", "/v1/devices/$code", ttlMs = Ttl.REPLICANT)
        return f.data?.let { deviceDetailFrom(it.obj()) } to f.error
    }

    suspend fun network(code: String) = api.get("network/$code", "/v1/devices/$code/network", ttlMs = Ttl.DEVICES).let { f -> f.data?.let { networkFrom(it.obj()) } to f.error }

    suspend fun traffic(code: String) =
        api.get("audit/$code", "/v1/devices/$code/audit", mapOf("latest" to "true", "limit" to "20"), Ttl.LOGS).let { f -> f.data?.let { trafficFrom(it.obj()) } to f.error }

    suspend fun research(code: String) = api.get("research/$code", "/v1/devices/$code/research", ttlMs = Ttl.SYSTEM).let { f -> f.data?.let { topicsFrom(it.obj()) } to f.error }

    /** The missions discovered at one body. */
    suspend fun locationEvents(code: String): Pair<List<Mission>, String?> {
        val f = api.get("location-events/$code", "/v1/locations/$code/events", ttlMs = Ttl.SYSTEM)
        return f.data.obj().objs("events").mapNotNull { mission(JsonObject(mapOf("report" to JsonObject(mapOf("location_event" to it))))) } to f.error
    }

    /** The latest 20 log entries of one device, newest first; read only while its LOGS tab is open. */
    suspend fun deviceLogs(code: String): Pair<List<Event>, String?> {
        val f = api.get("logs/$code", "/v1/devices/$code/logs", mapOf("latest" to "true", "limit" to "20"), Ttl.LOGS)
        return f.data.obj().objs("events").map(::logEvent) to f.error
    }

    /** The last star each replicant was in. Mid-surge the API reports no star, so the one it left is the origin. */
    @Synchronized
    fun origin(code: String, star: String): String {
        if (star.isNotEmpty()) {
            lastStar[code] = star
            return ""
        }
        return lastStar[code].orEmpty()
    }

    private fun remember(listed: List<KnownStar>, scanned: Set<String>): List<KnownStar> {
        val marked = listed.map { if (it.designation in scanned) it.copy(explored = true) else it }
        return stars?.merge(marked) ?: marked
    }
}

/** A device and the replicant that owns it. */
fun deviceFrom(d: JsonObject): Pair<Device, String> {
    var activity = Activity.IDLE
    var resource = ""
    var task: Task? = null
    var mined = 0
    when {
        d["mining"] is JsonObject -> d.o("mining").let { activity = Activity.MINING; resource = it.str("resource_type"); mined = it.num("quantity_mined")?.toInt() ?: 0 }
        d["travel"] is JsonObject -> d.o("travel").let {
            activity = Activity.TRAVELING
            task = task("travel → " + it.str("destination"), it.str("departed_at").ifEmpty { it.str("started_at") }, it.str("arrives_at"))
        }
        d["printing"] is JsonObject -> d.o("printing").let { activity = Activity.PRINTING; task = task("print " + it.str("device_type"), it.str("started_at"), it.str("completes_at")) }
        d["scan"] is JsonObject -> d.o("scan").let { activity = Activity.SCANNING; task = task("scan " + it.str("target"), it.str("started_at"), it.str("completes_at")) }
        else -> statusActivity(d.str("status")).let { (a, target) ->
            activity = a
            if (target.isNotEmpty()) resource = "→ $target"
        }
    }
    return Device(
        code = d.str("device_code"), type = d.str("device_type"), location = d.str("location"), activity = activity,
        resource = resource, status = d.str("status"), capacity = d.num("operational_capacity")?.let(::normalise),
        features = d.strings("features").orEmpty(), commands = d.strings("available_commands"),
        cargoUsed = d.num("cargo_used")?.toInt() ?: 0, cargoCap = d.num("cargo_capacity")?.toInt() ?: 0,
        task = task, directive = d.str("ami_directive_status"), mined = mined,
        stowUsed = d.num("stow_used")?.toInt() ?: 0, stowCap = d.num("stow_capacity")?.toInt() ?: 0,
        tags = d.strings("tags").orEmpty(), description = d.str("short_description"),
    ) to d.str("replicant_code").ifEmpty { d.str("owner_replicant_code") }
}

fun replicantFrom(me: JsonObject, r: JsonObject, devices: List<Device>, from: String): Replicant {
    val hosted = r.str("hosted_device_code")
    val sorted = sortDevices(devices.map { if (it.code == hosted) it.copy(host = true) else it })
    val travel = r["travel"] as? JsonObject
    val printing = r["printing"] as? JsonObject
    return Replicant(
        code = me.str("replicant_code"), name = r.str("name").ifEmpty { me.str("name") }, location = r.str("location"),
        star = me.str("current_star"), hull = sorted.firstOrNull { it.host }?.capacity ?: 1.0, devices = sorted, from = from,
        activity = when {
            travel != null -> Activity.TRAVELING
            printing != null -> Activity.PRINTING
            r["mining"] is JsonObject -> Activity.MINING
            else -> Activity.IDLE
        },
        destination = travel?.str("destination").orEmpty(),
        task = travel?.let { task("travel → " + it.str("destination"), it.str("departed_at").ifEmpty { it.str("started_at") }, it.str("arrives_at")) }
            ?: printing?.let { task("print " + it.str("device_type"), it.str("started_at"), it.str("completes_at")) },
    )
}

fun eventFrom(e: JsonObject, zone: ZoneId = ZoneId.systemDefault()): Event {
    val raw = e.o("payload")
    val m = mission(raw)
    val p = if (m != null) withoutMission(raw) else raw
    val name = e.str("event")
    var summary = eventSummary(name, p, zone)
    if (m != null && name != "event.discovered") summary += " · event found: ${m.title}"
    return Event(
        id = e.str("id"), name = name, category = e.str("category"), deviceCode = e.str("device_code"),
        star = e.str("star"), location = e.str("location"), summary = summary,
        detail = eventDetail(name, p, zone), fields = eventFields(e.str("replicant_code"), e.str("star"), e.str("location"), p),
        messageId = raw.num("message_id")?.toLong()?.takeIf { it > 0 } ?: 0, createdAt = parseTime(e.str("created_at")), mission = m,
        terraform = if (name.startsWith("terraform") && name.endsWith(".status")) terraformFrom(p) else null,
    )
}

private val ATTRIBUTES = listOf("temperature", "pressure", "oxygen", "toxicity", "hydrosphere", "tectonic", "biosphere")

fun terraformFrom(p: JsonObject): Terraform {
    val attrs = p.o("attributes")
    fun effect(label: String, x: JsonObject) =
        "$label${x.str("attribute")} ${if (x.str("direction") == "decrease") "↓" else "↑"} ${x.str("strength")}"
    val fx = p.o("effects")
    return Terraform(
        body = p.str("body"),
        attributes = (ATTRIBUTES.filter { it in attrs } + attrs.keys.filter { it !in ATTRIBUTES })
            .map { Triple(it, attrs.o(it).num("value") ?: 0.0, attrs.o(it).num("delta") ?: 0.0) },
        projections = p.o("projections").mapValues { (_, v) -> (v as? JsonObject)?.mapNotNull { (k, n) -> scalar(n)?.toDoubleOrNull()?.let { k to it } }.orEmpty() },
        warnings = p.strings("warnings").orEmpty(),
        anomaly = p.o("anomaly").takeIf { it.isNotEmpty() }?.let { a -> "${a.str("severity")} ${a.str("type").replace('_', ' ')} in ${a.num("ticks_until")?.toInt() ?: 0} ticks".trim() }.orEmpty(),
        drivers = fx.o("devices").flatMap { (code, d) -> (d as? JsonObject)?.objs("effects").orEmpty().map { effect("${(d as JsonObject).str("device_type").replace('_', ' ')} $code: ", it) } } +
            fx.objs("cascade").map { effect("cascade: ", it) } + fx.objs("equilibrium").map { effect("drift: ", it) },
    )
}

fun accountFrom(me: JsonObject) = Account(
    xp = me.num("experience_points_total")?.toInt() ?: 0,
    replicantXp = me.objs("replicants").associate { it.str("replicant_code") to (it.num("experience_points")?.toInt() ?: 0) },
    cooperation = me.str("replicant_cooperation"),
    muted = me.o("events").strings("muted").orEmpty(),
    subscribed = me.o("messages").strings("subscribed").orEmpty(),
    email = me.o("messages").bool("email"),
    digestInterval = me.o("events").num("ami_digest_interval")?.toInt() ?: 0,
)

/** Blueprints sorted by device type. */
fun blueprintsFrom(r: JsonObject): List<Blueprint> = r.objs("blueprints").map { b ->
    Blueprint(
        deviceType = b.str("device_type"), short = b.str("short_description"), description = b.str("description"),
        features = b.strings("features").orEmpty(), directives = b.strings("directives").orEmpty(),
        printSeconds = b.num("print_time")?.toLong() ?: 0,
        cost = b.o("resources").mapNotNull { (k, v) -> (v as? kotlinx.serialization.json.JsonPrimitive)?.content?.toDoubleOrNull()?.toInt()?.let { k to it } }.toMap(),
        cargo = b.num("cargo_capacity")?.toInt() ?: 0, stow = b.num("stow_capacity")?.toInt() ?: 0, attach = b.num("attach_capacity")?.toInt() ?: 0,
    )
}.sortedBy { it.deviceType }

/** A device log entry as an event: its message is the summary and heads the detail. */
fun logEvent(e: JsonObject): Event {
    val p = e.o("payload")
    val d = eventDetail("", p)
    val msg = e.str("message")
    return Event(
        id = scalar(e["id"]).orEmpty(), name = e.str("event_type"), category = "device", deviceCode = e.str("device_code"),
        summary = msg.ifEmpty { eventSummary("", p) }, detail = listOf(msg, d).filter { it.isNotEmpty() }.joinToString("\n\n"),
        fields = eventFields("", "", "", p), createdAt = parseTime(e.str("created_at")),
    )
}

/** Events that change a place: its details (devices, stock, sites) must be read again. */
private val PLACE_EVENTS = setOf(
    "travel.arrived", "travel.departed", "device.deployed", "device.stowed", "mining.started", "mining.stopped",
    "mining.resource_depleted", "mining.relocated", "site.depleted", "salvage.depleted", "transport.delivered", "transport.collected",
)

/** Events that also change what the system map shows. */
private val SYSTEM_EVENTS = setOf("scan.completed", "search.completed", "salvage.discovered", "event.discovered", "event.completed")

/**
 * The cached places new events changed, as bobctl's watchEvents does. Travel events carry their places only in
 * the payload (destination, origin), so those count too. Nothing on the first refresh ([seen] null).
 */
fun staleKeys(seen: Set<String>?, events: List<Event>): Set<String> {
    if (seen == null) return emptySet()
    return events.filter { it.id !in seen }.flatMap { e ->
        val payload = e.fields.toMap()
        val places = listOf(e.location, payload["location"], payload["destination"], payload["origin"]).filter { !it.isNullOrEmpty() }.map { "locations/$it" }
        val missions = if (e.name.startsWith("event.")) listOfNotNull(e.location.ifEmpty { e.mission?.location.orEmpty() }.takeIf { it.isNotEmpty() }?.let { "location-events/$it" }) else emptyList()
        when {
            e.name in SYSTEM_EVENTS -> places + missions + listOfNotNull(e.star.takeIf { it.isNotEmpty() }?.let { "systems/$it" })
            e.name in PLACE_EVENTS -> places
            e.name == "experience.gained" && payload["source"] == "scan" && e.star.isNotEmpty() -> listOf("systems/${e.star}")
            e.name == "blueprint.unlocked" -> listOf("blueprints")
            e.name == "message.new" -> listOf("messages")
            else -> emptyList()
        }
    }.toSet()
}

/** Activities the API reports only in the status text, such as "repairing (36D4711F)", with the target. */
fun statusActivity(status: String): Pair<Activity, String> =
    if (status.startsWith("repairing")) Activity.REPAIRING to status.removePrefix("repairing").trim(' ', '(', ')') else Activity.IDLE to ""

/** The host vessel first, then devices grouped by type, by code within a type. */
fun sortDevices(ds: List<Device>): List<Device> = ds.sortedWith(compareBy({ !it.host }, { it.type }, { it.code }))

/** Capacity as 0..1 whether the API reports a fraction or a percentage. */
fun normalise(v: Double) = (if (v > 1) v / 100 else v).coerceIn(0.0, 1.0)

fun task(label: String, start: String, end: String): Task? {
    val e = parseTime(end) ?: return null
    return Task(label, parseTime(start) ?: e, e)
}

/**
 * Names each controller's directive and marks the devices it manages, from the newest ami.*.digest per
 * controller; the device list only says whether a directive is active.
 */
fun applyDigests(reps: List<Replicant>, events: List<JsonObject>): List<Replicant> {
    val latest = events.filter { it.str("event").let { n -> n.startsWith("ami.") && n.endsWith(".digest") } }
        .groupBy { it.str("device_code") }
        .mapValues { (_, ds) -> ds.maxBy { parseTime(it.str("created_at")) ?: Instant.MIN }.o("payload") }
    val manager = latest.flatMap { (ctl, p) -> p.objs("devices").map { it.str("device_code") to ctl } }.toMap()
    return reps.map { r ->
        r.copy(devices = r.devices.map { d -> d.copy(directiveName = latest[d.code]?.str("directive").orEmpty(), manager = manager[d.code].orEmpty()) })
    }
}

/**
 * The origin of replicants mid-surge that this app did not see leave: the star its vessel's newest
 * travel.departed left from (travel.arrived carries no star). [events] are newest first.
 */
fun originFromEvents(reps: List<Replicant>, events: List<Event>): List<Replicant> = reps.map { r ->
    val host = r.devices.firstOrNull { it.host }
    if (r.star.isNotEmpty() || r.from.isNotEmpty() || r.activity != Activity.TRAVELING || host == null) r
    else r.copy(from = events.firstOrNull { it.name == "travel.departed" && it.deviceCode == host.code && it.star.isNotEmpty() }?.star.orEmpty())
}

/** Stars a scan rewarded: no scan-completed event reaches the feed, but the scan's XP does, with its star. */
fun scannedStars(events: List<JsonObject>): Set<String> = events
    .filter { it.str("event") == "experience.gained" && it.o("payload").str("source") == "scan" && it.str("star").isNotEmpty() }
    .map { it.str("star") }.toSet()

/** Scales galactic positions into the unit square the map draws, keeping light-year positions too. */
fun project(stars: List<KnownStar>, visited: Set<String>): List<Star> {
    if (stars.isEmpty()) return emptyList()
    val (minX, maxX) = stars.minOf { it.x } to stars.maxOf { it.x }
    val (minY, maxY) = stars.minOf { it.y } to stars.maxOf { it.y }
    fun scale(v: Double, lo: Double, hi: Double) = if (hi == lo) 0.5 else 0.05 + 0.9 * (v - lo) / (hi - lo)
    return stars.map {
        Star(it.designation, scale(it.x, minX, maxX), scale(it.y, minY, maxY), it.x, it.y, it.explored || it.designation in visited, it.designation in visited)
    }
}

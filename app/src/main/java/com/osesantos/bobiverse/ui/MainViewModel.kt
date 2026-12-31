package com.osesantos.bobiverse.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.osesantos.bobiverse.data.Alert
import com.osesantos.bobiverse.data.Api
import com.osesantos.bobiverse.data.Budget
import com.osesantos.bobiverse.data.Catalogue
import kotlinx.serialization.json.JsonElement
import com.osesantos.bobiverse.data.BodyDetails
import com.osesantos.bobiverse.data.Feed
import com.osesantos.bobiverse.data.Snapshot
import com.osesantos.bobiverse.data.StarSystem
import com.osesantos.bobiverse.data.Ttl
import com.osesantos.bobiverse.data.TokenStore
import com.osesantos.bobiverse.data.alerts
import com.osesantos.bobiverse.data.newAlerts
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SystemState(
    val star: String,
    val loading: Boolean = true,
    val system: StarSystem? = null,
    val error: String = "",
    val details: Map<String, BodyDetails> = emptyMap(),
    val reading: Set<String> = emptySet(),
    /** Other players' and NPC devices here, with their owner; null until read. */
    val nearby: List<Pair<com.osesantos.bobiverse.data.Device, String>>? = null,
    /** Reloading in the background while the last data stays on screen. */
    val refreshing: Boolean = false,
)

/** COMMS → BOBNET: the relay it reads through, the channel shown ("" for all), and the log. */
data class BobnetState(
    val relay: String = "",
    val channel: String = "",
    val messages: List<com.osesantos.bobiverse.data.Chat>? = null,
    val channels: List<String> = listOf("#general", "#trade"),
    val error: String = "",
)

/** TRADE: the open section (SHOPS, STATIONS, MEGA) and what it has read; a shop or station is open when set. */
data class TradeState(
    val tab: String = "SHOPS",
    val loading: Boolean = true,
    val error: String = "",
    val shops: List<com.osesantos.bobiverse.data.Shop>? = null,
    val shop: com.osesantos.bobiverse.data.Shop? = null,
    val trades: List<com.osesantos.bobiverse.data.Trade>? = null,
    val stations: List<com.osesantos.bobiverse.data.Station>? = null,
    val mine: com.osesantos.bobiverse.data.MyJobs? = null,
    val station: com.osesantos.bobiverse.data.StationDetail? = null,
    val board: List<com.osesantos.bobiverse.data.Job>? = null,
    val leaders: List<String>? = null,
    val sims: List<com.osesantos.bobiverse.data.SimRun>? = null,
    val simBoards: List<com.osesantos.bobiverse.data.SimBoard>? = null,
    /** The open scenario leaderboard: its code and top ten. */
    val simTop: Pair<String, List<String>?>? = null,
    val awards: List<com.osesantos.bobiverse.data.Achievement>? = null,
    val reputation: String = "",
    val query: String = "",
    val people: List<com.osesantos.bobiverse.data.Person>? = null,
    val person: com.osesantos.bobiverse.data.Person? = null,
)

/** The device popup: which device, which tab, and its logs once the LOGS tab is opened. */
data class DeviceView(
    val code: String,
    val logsTab: Boolean = false,
    val logs: List<com.osesantos.bobiverse.data.Event>? = null,
    val error: String = "",
    /** The open tab: DETAILS, LOGS, NETWORK, TRAFFIC or RESEARCH. */
    val tab: String = if (logsTab) "LOGS" else "DETAILS",
    val detail: com.osesantos.bobiverse.data.DeviceDetail? = null,
    val network: com.osesantos.bobiverse.data.Network? = null,
    val traffic: List<com.osesantos.bobiverse.data.Traffic>? = null,
    val topics: List<com.osesantos.bobiverse.data.Topic>? = null,
)

/** The inbox as loaded so far: pages are appended as you scroll for more. */
data class InboxState(
    val messages: List<com.osesantos.bobiverse.data.Message> = emptyList(),
    val next: Long? = null,
    val loading: Boolean = true,
    val error: String = "",
    /** Only unread messages, asked of the game wherever they are in the history. */
    val unreadOnly: Boolean = false,
)

data class UiState(
    val hasToken: Boolean,
    val checking: Boolean = false,
    val tokenError: String = "",
    val snapshot: Snapshot = Snapshot(),
    val alerts: List<Alert> = emptyList(),
    val banner: Alert? = null,
    val system: SystemState? = null,
    val cmd: CmdState? = null,
    val device: DeviceView? = null,
    val inbox: InboxState? = null,
    /** Events older than the API's latest page, read from the phone's history as you ask for more. */
    val older: List<com.osesantos.bobiverse.data.Event> = emptyList(),
    /** The missions sheet: the body and its missions, null while they load. */
    val missions: Pair<String, List<com.osesantos.bobiverse.data.Mission>?>? = null,
    val trade: TradeState? = null,
    val bobnet: BobnetState? = null,
    /** A one-line note after a send, such as "stow sent to mining drone A1B2C3D4". */
    val flash: String = "",
    /** A station asked for from outside, such as a tapped notification; AppRoot opens it once. */
    val goTo: String = "",
)

/**
 * Where a matrix can go (docs: cloning, FTL slingshots): transfer to an empty matrix at this location; teleport to an
 * empty matrix in another system (over the relay network) or through a slingshot here, which needs 80% capacity.
 */
fun teleportTargets(s: com.osesantos.bobiverse.data.Snapshot, e: CmdEntry): List<Choice> {
    val all = s.replicants.flatMap { it.devices }
    val here = s.replicants.firstOrNull { it.code == e.target }?.location ?: e.location
    val matrices = all.filter { it.type == "empty_replicant_matrix" && (it.location == here) == (e.spec.name == "transfer") }
        .map { Choice(it.code, "empty matrix · ${it.location}") }
    val slings = if (e.spec.name == "teleport") all.filter { it.type == "ftl_slingshot" && it.location == here }.map {
        val cap = it.capacity?.let { c -> (c * 100).toInt() }
        Choice(it.code, "slingshot here" + (cap?.let { c -> " · $c%" + if (c < 80) " ✘ needs 80%" else "" } ?: ""))
    } else emptyList()
    return slings + matrices
}

/** Refreshes every 3 s for 45 s after a send, reading events past their cache. */
private const val FOLLOW_REFRESHES = 15

/** What each Lagrange point is, shown under the lagrange stepper. */
val LAGRANGE_NOTES = mapOf("L4" to "stable, ahead of the planet", "L5" to "stable, behind the planet", "L1" to "towards the star", "L2" to "behind the planet, in shade", "L3" to "opposite side of the orbit", "" to "the planet itself")

class MainViewModel(
    private val feed: Feed,
    private val api: Api,
    private val tokens: TokenStore,
    val catalogue: Catalogue,
    private val actions: Budget,
    /** Events shown in the app are recorded, so the background check never notifies them again. */
    private val notified: com.osesantos.bobiverse.data.NotifiedStore? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(UiState(hasToken = tokens.get() != null))
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** Event ids of the previous refresh; null until the first, so old events never pop up as new. */
    private var seen: Set<String>? = null

    /**
     * Refreshes every [periodMs] for as long as the caller runs. The screen runs it only while the app is
     * visible, so a backgrounded app makes no requests.
     */
    suspend fun live(periodMs: Long = 15_000, followMs: Long = 3_000) {
        while (true) {
            if (_state.value.hasToken) refreshOnce()
            delay(if (following > 0) followMs else periodMs)
        }
    }

    /** Fast refreshes left after a send: the action's events arrive within seconds, and the lists follow them. */
    private var following = 0

    suspend fun refreshOnce() {
        if (following > 0) {
            following--
            api.invalidate("events")
        }
        val s = feed.refresh()
        val fresh = newAlerts(seen, s)
        seen = s.events.map { it.id }.toSet()
        runCatching { notified?.add(seen.orEmpty()) }
        _state.update { it.copy(snapshot = s, alerts = com.osesantos.bobiverse.data.recentAlerts(s, java.time.Instant.now()), banner = fresh.firstOrNull() ?: it.banner) }
        _state.value.bobnet?.takeIf { it.relay.isNotEmpty() }?.let { openBobnet() }
        _state.value.system?.let { sys ->
            val mine = setOf("systems/${sys.star}") + sys.system?.bodies.orEmpty().map { "locations/${it.designation}" }
            if (feed.stale.any { it in mine }) reloadSystem(sys.star)
        }
    }

    /** The REFRESH button: reads the open system and every body again, keeping them on screen meanwhile. */
    fun refreshSystem() = viewModelScope.launch {
        val sys = _state.value.system ?: return@launch
        api.invalidate("systems/${sys.star}", *sys.system?.bodies.orEmpty().map { "locations/${it.designation}" }.toTypedArray())
        reloadSystem(sys.star)
    }

    private suspend fun reloadSystem(star: String) {
        _state.update { it.copy(system = it.system?.copy(refreshing = true)) }
        val (system, error) = feed.system(star)
        val details = system?.bodies.orEmpty().map { b -> viewModelScope.async { b.designation to feed.details(b.designation).first } }.awaitAll()
        _state.update { st ->
            st.copy(
                system = st.system?.takeIf { it.star == star }?.let { s ->
                    s.copy(
                        system = system ?: s.system, error = error.orEmpty(), refreshing = false,
                        details = s.details + details.mapNotNull { (k, v) -> v?.let { k to it } },
                    )
                },
            )
        }
    }

    fun dismissBanner() = _state.update { it.copy(banner = null) }

    /** Stores the token, then checks it with /v1/accounts/me; a rejected token is removed again. */
    fun saveToken(token: String) = viewModelScope.launch {
        _state.update { it.copy(checking = true, tokenError = "") }
        tokens.set(token.trim())
        api.invalidate("accounts/me")
        val me = api.get("accounts/me", "/v1/accounts/me", ttlMs = Ttl.ME)
        if (me.error != null) {
            tokens.clear()
            _state.update { it.copy(checking = false, tokenError = me.error) }
            return@launch
        }
        _state.update { it.copy(checking = false, hasToken = true) }
        refreshOnce()
    }

    fun signOut() {
        tokens.clear()
        seen = null
        _state.update { UiState(hasToken = false) }
    }

    /** Opens a system and reads every body's details at once (cached), so moving between bodies never waits. */
    fun openSystem(star: String) = viewModelScope.launch {
        _state.update { it.copy(system = SystemState(star)) }
        val (system, error) = feed.system(star)
        _state.update { it.copy(system = it.system?.takeIf { s -> s.star == star }?.copy(loading = false, system = system, error = error.orEmpty())) }
        _state.value.snapshot.replicants.firstOrNull { it.star == star }?.let { r ->
            launch { feed.nearby(r.code).first.let { list -> _state.update { st -> st.copy(system = st.system?.takeIf { it.star == star }?.copy(nearby = list.orEmpty())) } } }
        }
        val bodies = system?.bodies.orEmpty().map { it.designation }
        _state.update { it.copy(system = it.system?.copy(reading = bodies.toSet())) }
        bodies.map { code ->
            async {
                val (d, _) = feed.details(code)
                _state.update { st ->
                    st.copy(system = st.system?.takeIf { it.star == star }?.let { s -> s.copy(details = d?.let { s.details + (code to it) } ?: s.details, reading = s.reading - code) })
                }
            }
        }.awaitAll()
    }

    fun closeSystem() = _state.update { it.copy(system = null) }

    // ── inbox ──────────────────────────────────────────────────────────────────

    /** Loads the first inbox page, or the next one when [more]. */
    fun loadInbox(more: Boolean = false, unreadOnly: Boolean = _state.value.inbox?.unreadOnly ?: false) = viewModelScope.launch {
        val cur = _state.value.inbox
        if (more && (cur?.next == null || cur.loading)) return@launch
        _state.update { it.copy(inbox = (if (more) cur else InboxState(unreadOnly = unreadOnly))?.copy(loading = true)) }
        val (page, next, error) = feed.messages(if (more) cur?.next else null, unreadOnly)
        _state.update { st ->
            val base = if (more) st.inbox?.messages.orEmpty() else emptyList()
            val all = (base + page).distinctBy { it.id }.sortedWith(compareByDescending<com.osesantos.bobiverse.data.Message> { it.createdAt }.thenByDescending { it.id })
            st.copy(inbox = InboxState(all, next, false, error.orEmpty(), unreadOnly))
        }
    }

    /** Appends the next page of history, skipping what the latest page already shows. */
    fun loadOlder() = viewModelScope.launch {
        val st = _state.value
        val shown = st.snapshot.events.map { it.id }.toSet()
        val page = withContext(kotlinx.coroutines.Dispatchers.IO) {
            feed.comms?.page(st.snapshot.events.size + st.older.size, 50).orEmpty().filter { it.id !in shown }
        }
        _state.update { it.copy(older = it.older + page) }
    }

    /** Marks one message read: at once on screen, then in the game; put back with the reason if the game refuses. */
    fun markRead(id: Long) = viewModelScope.launch {
        val msg = _state.value.inbox?.messages?.firstOrNull { it.id == id } ?: return@launch
        if (msg.read) return@launch
        fun set(read: Boolean, note: String = "") = _state.update { st ->
            st.copy(
                inbox = st.inbox?.copy(messages = st.inbox.messages.map { if (it.id == id) it.copy(read = read) else it }, error = note),
                snapshot = st.snapshot.copy(sync = st.snapshot.sync.copy(unread = (st.snapshot.sync.unread + if (read) -1 else 1).coerceAtLeast(0))),
            )
        }
        set(true)
        val f = api.markRead(listOf(id), actions)
        if (f.error != null) set(false, "could not mark it read: ${f.error}")
    }

    // ── missions ───────────────────────────────────────────────────────────────

    fun openMissions(location: String) = viewModelScope.launch {
        _state.update { it.copy(missions = location to null) }
        val (list, _) = feed.locationEvents(location)
        _state.update { st -> st.copy(missions = st.missions?.takeIf { it.first == location }?.let { location to list }) }
    }

    fun closeMissions() = _state.update { it.copy(missions = null) }

    // ── device popup ───────────────────────────────────────────────────────────

    /** Opens a device's popup and reads its full status (queue, upkeep, hub status…) for DETAILS. */
    fun openDevice(code: String) = viewModelScope.launch {
        _state.update { it.copy(device = DeviceView(code)) }
        val (detail, _) = feed.deviceDetail(code)
        _state.update { st -> st.copy(device = st.device?.takeIf { it.code == code }?.copy(detail = detail)) }
    }

    /** Opens a type's extra tab and reads it: a relay's network, a beacon's traffic, an interface's research topics. */
    fun showTab(name: String) = viewModelScope.launch {
        val code = _state.value.device?.code ?: return@launch
        _state.update { it.copy(device = it.device?.copy(tab = name, logsTab = name == "LOGS")) }
        when (name) {
            "LOGS" -> deviceTab(true).join()
            "NETWORK" -> feed.network(code).let { (n, e) -> _state.update { st -> st.copy(device = st.device?.copy(network = n, error = e.orEmpty())) } }
            "TRAFFIC" -> feed.traffic(code).let { (t, e) -> _state.update { st -> st.copy(device = st.device?.copy(traffic = t, error = e.orEmpty())) } }
            "RESEARCH" -> feed.research(code).let { (t, e) -> _state.update { st -> st.copy(device = st.device?.copy(topics = t, error = e.orEmpty())) } }
        }
    }

    fun closeDevice() = _state.update { it.copy(device = null) }

    /** Switches tabs; the logs are read only when LOGS opens, and again on [refresh]. */
    fun deviceTab(logs: Boolean, refresh: Boolean = false) = viewModelScope.launch {
        val code = _state.value.device?.code ?: return@launch
        _state.update { it.copy(device = it.device?.copy(logsTab = logs, tab = if (logs) "LOGS" else "DETAILS")) }
        if (!logs) return@launch
        if (refresh) api.invalidate("logs/$code")
        val (entries, error) = feed.deviceLogs(code)
        _state.update { st -> st.copy(device = st.device?.takeIf { it.code == code }?.copy(logs = entries, error = error.orEmpty())) }
    }

    // ── commands ────────────────────────────────────────────────────────────────

    fun openCommands(menu: CmdState?) = _state.update { it.copy(cmd = menu) }

    private fun trade(f: (TradeState) -> TradeState) = _state.update { st -> st.copy(trade = st.trade?.let(f)) }

    /** Opens a TRADE section and reads it: the shop directory, the stations with your jobs, or the megastructure leaderboard. */
    fun openTrade(tab: String = _state.value.trade?.tab ?: "SHOPS") = viewModelScope.launch {
        _state.update { it.copy(trade = TradeState(tab)) }
        when (tab) {
            "SHOPS" -> _state.value.snapshot.replicants.firstOrNull()?.let { r ->
                val (list, e) = feed.shops(r.code)
                trade { it.copy(shops = list, error = e.orEmpty(), loading = false) }
            } ?: trade { it.copy(loading = false, error = "no replicant to ask the relay network") }
            "STATIONS" -> {
                val (list, e) = feed.stations()
                val (mine, _) = feed.myJobs()
                trade { it.copy(stations = list, mine = mine, error = e.orEmpty(), loading = false) }
            }
            "SIMS" -> {
                val (runs, e) = feed.simHistory()
                val (boards, be) = feed.simBoards()
                trade { it.copy(sims = runs, simBoards = boards, error = (e ?: be).orEmpty(), loading = false) }
            }
            "AWARDS" -> {
                val (list, e) = feed.achievements()
                val (rep, _) = feed.reputation()
                trade { it.copy(awards = list, reputation = rep.orEmpty(), error = e.orEmpty(), loading = false) }
            }
            "PEOPLE" -> searchPeople("").join()
            else -> feed.leaderboard().let { (l, e) -> trade { it.copy(leaders = l, error = e.orEmpty(), loading = false) } }
        }
    }

    /** Reads BobNet through your first deployed relay or hub; [channel] filters the log ("" for all). */
    fun openBobnet(channel: String = _state.value.bobnet?.channel.orEmpty()) = viewModelScope.launch {
        val relay = relayed(_state.value.snapshot).map { it.first }.firstOrNull { it.location.isNotEmpty() }
        if (relay == null) {
            _state.update { it.copy(bobnet = BobnetState(error = "BobNet needs an active FTL relay or system hub; FLEET shows what yours still needs")) }
            return@launch
        }
        _state.update { it.copy(bobnet = (it.bobnet ?: BobnetState()).copy(relay = relay.code, channel = channel)) }
        val (log, e) = feed.bobnet(relay.code)
        val (chans, _) = feed.channels(relay.code)
        _state.update { st ->
            st.copy(bobnet = st.bobnet?.copy(messages = log ?: st.bobnet.messages, channels = (listOf("#general", "#trade") + chans.orEmpty()).distinct(), error = e.orEmpty()))
        }
    }

    /** Opens the message command filled in, so it goes through the usual review, budget and send-once. */
    fun say(channel: String, text: String): kotlinx.coroutines.Job? {
        val r = _state.value.snapshot.replicants.firstOrNull() ?: return null
        val e = CmdEntry(catalogue.find("replicant", "message"), r.code, "BobNet $channel", r.code, prefill = mapOf("channel" to channel, "text" to text))
        openCommands(CmdState("Say on $channel", listOf(e)))
        return pick(e)
    }

    /** Opens or closes one scenario's top ten. */
    fun openSimTop(code: String?) = viewModelScope.launch {
        trade { it.copy(simTop = code?.let { c -> c to null }) }
        code ?: return@launch
        val (top, e) = feed.simTop(code)
        trade { if (it.simTop?.first == code) it.copy(simTop = code to top.orEmpty(), error = e.orEmpty()) else it }
    }

    /** The replicant directory, newest first, filtered by name when [name] is set. */
    fun searchPeople(name: String) = viewModelScope.launch {
        trade { it.copy(query = name, person = null) }
        val (list, e) = feed.people(name)
        trade { if (it.query == name) it.copy(people = list, error = e.orEmpty(), loading = false) else it }
    }

    fun openPerson(code: String?) = viewModelScope.launch {
        trade { it.copy(person = null) }
        code ?: return@launch
        val (p, e) = feed.profile(code)
        trade { it.copy(person = p, error = e.orEmpty()) }
    }

    /** Opens a shop's trades; the game answers only with a replicant there, or a beacon or relay in its system. */
    fun openShop(shop: com.osesantos.bobiverse.data.Shop?) = viewModelScope.launch {
        trade { it.copy(shop = shop, trades = null, error = "") }
        shop ?: return@launch
        val (list, e) = feed.trades(shop.controller)
        trade { if (it.shop == shop) it.copy(trades = list.orEmpty(), error = e.orEmpty()) else it }
    }

    /** Opens a station: reputation and contributors, and its job board (which needs a replicant on site). */
    fun openStation(slug: String?) = viewModelScope.launch {
        trade { it.copy(station = null, board = null, error = "") }
        slug ?: return@launch
        val (d, e) = feed.station(slug)
        val (board, be) = feed.board(slug)
        trade { it.copy(station = d, board = board.orEmpty(), error = (e ?: be).orEmpty()) }
    }

    fun closeCommands() = _state.update { it.copy(cmd = null) }

    private fun cmd(f: (CmdState) -> CmdState) = _state.update { st -> st.copy(cmd = st.cmd?.let(f)) }

    /** Opens a command's form with its prefill and loads the values its args can take. */
    fun pick(entry: CmdEntry) = viewModelScope.launch {
        val s = _state.value.snapshot
        val device = s.replicants.flatMap { it.devices }.firstOrNull { it.code == entry.target }
        var args = entry.prefill
        val collect = if (entry.spec.name == "collect_resources" && device != null) collectForm(s, entry) else null
        collect?.let { args = it.args }
        if (device != null && entry.spec.args.any { it.kind == "device_list" }) {
            val star = s.replicants.first { r -> r.devices.any { it.code == device.code } }.star
            val (_, ticked) = fleetChoices(s, star, device, entry.spec.name == "release")
            args = args + entry.spec.args.filter { it.kind == "device_list" }.associate { it.name to ticked.sorted().joinToString(", ") }
        }
        cmd {
            it.copy(
                stage = Stage.FORM, entry = entry, args = args, choices = emptyMap(), error = "", preview = "", result = "", request = null,
                stock = collect?.stock.orEmpty(), free = collect?.free ?: -1, stockNote = collect?.stockNote.orEmpty(), places = emptyMap(),
            )
        }
        if (entry.spec.args.isEmpty()) {
            toReview()
            return@launch
        }
        val choices = choicesFor(entry)
        val places = entry.spec.args.filter(::isPlaceArg).mapNotNull { a -> placePick(entry, a)?.let { a.name to it } }.toMap()
        cmd { c ->
            if (c.entry != entry) return@cmd c
            val args = c.args.toMutableMap()
            choices.forEach { (name, opts) -> if (args[name].isNullOrEmpty() && entry.spec.args.first { it.name == name }.required) opts.firstOrNull()?.let { args[name] = it.value } }
            places.forEach { (name, p) -> args[name] = p.initial(args[name].orEmpty()) }
            c.copy(choices = choices, args = args, places = places)
        }
    }

    /** One tap on a place stepper; a new system loads its locations and lands on the first one at L4. */
    fun stepPlace(arg: String, part: String, dir: Int) = viewModelScope.launch {
        if (part != "system") return@launch cmd { it.stepPlace(arg, part, dir) }
        val c = _state.value.cmd ?: return@launch
        val p = c.places[arg] ?: return@launch
        val star = p.systems.map { it.value }.step(p.system, dir)
        cmd { it.copy(places = it.places + (arg to p.copy(system = star, locations = emptyList(), planets = emptySet())), args = it.args + (arg to star)) }
        val loaded = withLocations(p.copy(system = star), c.entry?.location.orEmpty())
        cmd { it.takeIf { x -> x.places[arg]?.system != star } ?: it.copy(places = it.places + (arg to loaded), args = it.args + (arg to loaded.initial(""))) }
    }

    fun setArg(name: String, value: String) = cmd { it.copy(args = it.args + (name to value), error = "") }

    /** Validates the form; costly commands then run their dry run, which the review shows before the confirm. */
    fun toReview() = viewModelScope.launch {
        cmd { it.review() }
        val c = _state.value.cmd ?: return@launch
        if (c.stage != Stage.REVIEW) return@launch
        val preview = c.buildPreview() ?: return@launch
        cmd { it.copy(busy = true) }
        val f = api.post(preview, actions)
        cmd { it.copy(busy = false, preview = if (f.error == null) pretty(f.data) else "", error = f.error?.let { e -> "dry run failed: $e" }.orEmpty()) }
    }

    /**
     * Sends the reviewed command once. Irreversible commands need [typed] to equal the target code. A second tap
     * while the first is in flight does nothing.
     */
    fun send(typed: String = "") = viewModelScope.launch {
        val c = _state.value.cmd ?: return@launch
        if (!c.canSend) return@launch
        if (c.tier == "irreversible" && typed.trim() != c.entry!!.target) {
            cmd { it.copy(error = "type ${c.entry.target} to confirm") }
            return@launch
        }
        cmd { it.copy(busy = true, error = "") }
        val f = api.post(c.request!!, actions)
        cmd { it.copy(busy = false, stage = Stage.DONE, result = if (f.error == null) pretty(f.data) else "", error = f.error.orEmpty()) }
        if (f.error == null) {
            api.invalidate(*c.entry!!.spec.invalidates(c.entry.replicant).toTypedArray())
            if (c.entry.spec.name == "scan" && c.entry.star.isNotEmpty()) api.invalidate("systems/${c.entry.star}")
            _state.update { it.copy(flash = "${c.entry.spec.title} sent to ${c.entry.label}") }
            following = FOLLOW_REFRESHES
            if (c.entry.spec.name == "message") _state.value.bobnet?.let { b -> api.invalidate("bobnet/${b.relay}"); openBobnet() }
            refreshOnce()
        }
    }

    /** One step back: review → form → menu → closed. */
    fun back() = _state.update { st ->
        val c = st.cmd ?: return@update st
        st.copy(
            cmd = when {
                c.stage == Stage.REVIEW && c.entry!!.spec.args.isNotEmpty() -> c.copy(stage = Stage.FORM, preview = "", error = "")
                c.stage == Stage.PICK || c.stage == Stage.DONE -> null
                else -> c.copy(stage = Stage.PICK, entry = null, error = "", preview = "")
            },
        )
    }

    fun clearFlash() = _state.update { it.copy(flash = "") }

    fun goTo(station: String) = _state.update { it.copy(goTo = station, system = null) }

    fun wentTo() = _state.update { it.copy(goTo = "") }

    private suspend fun choicesFor(e: CmdEntry): Map<String, List<Choice>> {
        val s = _state.value.snapshot
        return e.spec.args.associate { a ->
            a.name to when {
                a.choices.isNotEmpty() -> a.choices.map { Choice(it) }
                a.kind == "resource" -> catalogue.resources.map { Choice(it) }
                e.spec.name == "detonate" && a.name == "target" -> feed.system(e.star).first?.bodies.orEmpty().filter { it.kind == com.osesantos.bobiverse.data.BodyKind.KUIPER }
                    .flatMap { feed.details(it.designation).first?.kuiper.orEmpty() }.map { Choice(it.designation, "${it.mass} ${it.composition}".trim()) }
                e.spec.name == "research" && a.name == "topic" -> feed.research(e.target).first.orEmpty()
                    .map { Choice(it.topic, (if (it.completed) "✓ done · " else "") + it.title) }
                // No known site keeps the field typed, as bobctl does, for a site the game has not listed.
                a.kind == "site" && e.location.isNotEmpty() -> feed.details(e.location).first?.sites.orEmpty().map { Choice(it.code, it.kind) }
                    .let { if (it.isEmpty()) it else listOf(Choice("", "any site")) + it }
                a.kind == "device_list" -> s.replicants.flatMap { it.devices }.firstOrNull { it.code == e.target }?.let { ctl ->
                    fleetChoices(s, e.star, ctl, e.spec.name == "release").first.map { d -> Choice(d.code, d.type.replace('_', ' ') + " · " + d.activity.word + if (d.manager.isNotEmpty()) " · ↳ ${d.manager}" else "") }
                }.orEmpty()
                e.spec.name in setOf("teleport", "transfer") && a.name == "target" -> teleportTargets(s, e)
                e.spec.name == "simulate" && a.name == "scenario" -> feed.scenarios(e.target).first.orEmpty()
                    .map { Choice(it.code, "${it.name} · costs ${it.cost} · ${it.hours}h") }
                e.spec.name == "simulate" && a.name == "replicant_code" -> s.replicants.filter { it.location == e.location }.map { Choice(it.code, "${it.name} · here") }
                e.spec.name == "abandon_simulation" -> feed.activeSims(e.target).first.orEmpty().filter { it.mine }
                    .map { Choice(it.id, "${it.scenario} · ${it.replicant}") }
                e.spec.name == "link_slingshot" -> s.replicants.flatMap { it.devices }.filter { it.type == "empty_replicant_matrix" && it.location == e.location }
                    .map { Choice(it.code, "empty matrix · here") }
                a.kind == "device_code" -> s.replicants.filter { it.star == e.star }.flatMap { it.devices }.filter { it.code != e.target }
                    // a carrier can only couple devices at its own location (docs: moving devices)
                    .filter { e.spec.name != "attach" || (it.location == e.location && !it.host) }
                    .sortedBy { it.capacity ?: 2.0 }
                    .map { d -> Choice(d.code, d.type.replace('_', ' ') + (d.capacity?.let { " · ${(it * 100).toInt()}%" } ?: "")) }
                else -> emptyList()
            }
        }.filterValues { it.isNotEmpty() }
    }

    /**
     * The steppers for a place arg: in a system travel only [e]'s star, in a galaxy one (a replicant's travel, a
     * ferry) every known star nearest first. The star of a prefilled destination is chosen. Null when no star is known.
     */
    private suspend fun placePick(e: CmdEntry, a: com.osesantos.bobiverse.data.ArgSpec): PlacePick? {
        val s = _state.value.snapshot
        val galaxy = a.kind != "place"
        val prefill = e.prefill[a.name].orEmpty()
        // A device may stand in another system than its owner.
        val here = com.osesantos.bobiverse.data.destStar(s.stars, e.location).ifEmpty { e.star }
        val known = if (!galaxy) emptyList()
        else com.osesantos.bobiverse.data.starList(s.stars, here).map { Choice(it.star.designation, if (it.star.designation == here) "here" else "%.1f ly".format(it.dist)) }
        val systems = listOf(known.firstOrNull { it.value == here } ?: Choice(here, "here")).filter { it.value.isNotEmpty() } + known.filter { it.value != here }
        val star = com.osesantos.bobiverse.data.destStar(s.stars, prefill).takeIf { galaxy && it.isNotEmpty() } ?: here.ifEmpty { systems.firstOrNull()?.value.orEmpty() }
        if (star.isEmpty()) return null
        val all = if (systems.none { it.value == star }) systems + Choice(star) else systems
        return withLocations(PlacePick(all, star, galaxy = galaxy, lagrange = lagrangeFor(a)), e.location).withPrefill(prefill)
    }

    /** The system's locations, outwards from the star; an unscanned one offers the star itself. */
    private suspend fun withLocations(p: PlacePick, here: String): PlacePick {
        val unscanned = p.copy(locations = listOf(Choice(p.system, "the star · not scanned")), planets = emptySet())
        val sys = feed.system(p.system).first?.takeIf { it.bodies.isNotEmpty() } ?: return unscanned
        val (entryAt, entryLag) = splitPlace(sys.entryPoint)
        val bodies = sys.bodies.map { b ->
            Choice(b.designation, b.type + (if (b.au > 0) " · %.2f AU".format(b.au) else "") + if (b.designation == entryAt) " · entry point" + (if (entryLag.isEmpty()) "" else " at $entryLag") else "")
        }
        val all = listOfNotNull(sys.entryPoint.takeIf { it.isNotEmpty() && bodies.none { b -> b.value == entryAt } }?.let { Choice(it, "entry point") }) + bodies
        val planets = sys.bodies.filter { it.kind == com.osesantos.bobiverse.data.BodyKind.PLANET }.map { it.designation }.toSet()
        val salvage = sys.bodies.associate { b -> b.designation to b.salvageSites.mapNotNull { it.removePrefix(b.designation + "-").takeIf { pt -> pt != it } } }.filterValues { it.isNotEmpty() }
        return p.copy(locations = all.map { if (it.value == here) it.copy(label = it.label + " · here") else it }, planets = planets, salvage = salvage)
    }
}

/** A response as indented JSON for the result panel; "ok" when empty. */
fun pretty(v: JsonElement?): String =
    if (v == null || v.toString() == "{}") "ok" else prettyJson.encodeToString(JsonElement.serializer(), v)

private val prettyJson = kotlinx.serialization.json.Json { prettyPrint = true }

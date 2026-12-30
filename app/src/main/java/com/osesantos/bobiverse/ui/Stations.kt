package com.osesantos.bobiverse.ui

import androidx.compose.foundation.rememberScrollState

import androidx.compose.foundation.horizontalScroll

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.osesantos.bobiverse.data.Activity
import com.osesantos.bobiverse.data.Device
import com.osesantos.bobiverse.data.Replicant
import com.osesantos.bobiverse.data.Snapshot
import com.osesantos.bobiverse.data.Task
import com.osesantos.bobiverse.data.duration
import com.osesantos.bobiverse.data.resourceOrder
import java.time.Duration
import java.time.Instant

fun activityColor(a: Activity) = when (a) {
    Activity.TRAVELING -> Pal.Blue
    Activity.MINING -> Pal.Green
    Activity.PRINTING -> Pal.Primary
    Activity.SCANNING -> Pal.Aqua
    Activity.REPAIRING -> Pal.Orange
    Activity.IDLE -> Pal.Muted
}

/** "travel → KENUEL  T-02:17" with a progress bar, as bobctl's task cell. */
@Composable
fun TaskLine(task: Task?, now: Instant) {
    if (task == null) return
    val left = Duration.between(now, task.end).seconds.coerceAtLeast(0)
    Column(Modifier.padding(top = 4.dp)) {
        Text("${task.label}  T-%02d:%02d".format(left / 60, left % 60), style = Mono.copy(color = Pal.Blue, fontSize = Small))
        LinearProgressIndicator(
            progress = { task.progress(now).toFloat() }, Modifier.fillMaxWidth().padding(top = 2.dp),
            color = Pal.Blue, trackColor = Pal.Panel, drawStopIndicator = {},
        )
    }
}

/** The ⋯ button that opens a unit's commands, bobctl's `a`. */
@Composable
fun Actions(tag: String, onClick: () -> Unit) =
    Text("⋯", Modifier.tap(tag, onClick), style = Mono.copy(color = Pal.Primary, fontWeight = FontWeight.Bold, fontSize = 22.sp))

fun ago(now: Instant, t: Instant?): String = t?.let { duration(Duration.between(it, now).seconds.coerceAtLeast(0)) }.orEmpty()

@Composable
fun BridgeScreen(state: UiState, now: Instant, onSignOut: () -> Unit, notifications: Boolean = false, onNotifications: (Boolean) -> Unit = {}) {
    val s = state.snapshot
    LazyColumn(Modifier.fillMaxSize().testTag("bridge")) {
        item {
            HudPanel("VESSELS", focused = true) {
                if (s.replicants.isEmpty()) Text("◐ waiting for the first sync…", style = Mono.copy(color = Pal.Muted))
                s.replicants.forEach { r -> VesselCard(r, s, now) }
            }
        }
        item {
            val h = s.home
            HudPanel("COMMANDER · ${s.account.uppercase()}") {
                Fact("experience", "${h.xp} XP", Pal.Primary)
                Fact("inbox", if (s.sync.unread > 0) "✉ ${s.sync.unread} unread" else "✓ all read", if (s.sync.unread > 0) Pal.Purple else Pal.Green)
                if (h.cooperation.isNotEmpty()) Fact("cooperation", h.cooperation)
                Fact("muted", h.muted.joinToString(", ").ifEmpty { "nothing" })
                Fact("email", if (h.email) "on · " + h.subscribed.joinToString(", ").ifEmpty { "no categories" } else "off")
                if (h.digestInterval > 0) Fact("AMI digests", "every ${h.digestInterval} ticks")
                Text("settings are edited in bobctl for now", Modifier.padding(top = 4.dp), style = Mono.copy(color = Pal.Muted, fontSize = Small))
            }
        }
        item {
            HudPanel("ALERTS") {
                if (state.alerts.isEmpty()) Text("✓ all quiet", style = Mono.copy(color = Pal.Green))
                state.alerts.take(12).forEach { a ->
                    Row(Modifier.padding(vertical = 2.dp)) {
                        Text("⚠ %-8s ".format(a.kind.label), style = Mono.copy(color = kindColor(a.kind)))
                        Text(a.text, style = Mono, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        item {
            HudPanel("STOCK") {
                if (s.inventory.isEmpty()) Text("—", style = Mono.copy(color = Pal.Muted))
                resourceOrder(s.inventory.keys).forEach { Fact(it, s.inventory[it].toString()) }
            }
        }
        item {
            HudPanel("LINK") {
                Fact("status", if (s.sync.connected) "✓ connected" else "✘ ${s.sync.lastError.ifEmpty { "offline" }}", if (s.sync.connected) Pal.Green else Pal.Red)
                Fact("api calls", s.sync.apiCalls.toString())
                Fact("cache hits", s.sync.cacheHits.toString())
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("background alerts", style = Mono)
                        Text(
                            if (notifications) "checks every 15 min while closed" else "off · nothing runs while closed",
                            style = Mono.copy(color = Pal.Muted, fontSize = Small),
                        )
                    }
                    androidx.compose.material3.Switch(
                        notifications, onNotifications, Modifier.testTag("notifications-switch"),
                        colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = Pal.Primary, checkedThumbColor = Pal.Bg),
                    )
                }
                Text("sign out", Modifier.padding(top = 8.dp).clickable(onClick = onSignOut), style = Mono.copy(color = Pal.Muted))
            }
        }
    }
}

@Composable
private fun VesselCard(r: Replicant, s: Snapshot, now: Instant) = Column(Modifier.padding(vertical = 4.dp)) {
    Row {
        Text("▲ ", style = Mono.copy(color = Pal.Blue))
        Text(r.name, style = Mono.copy(fontWeight = FontWeight.Bold))
        Spacer(Modifier.weight(1f))
        Text("${r.activity.glyph} ${r.activity.word}", style = Mono.copy(color = activityColor(r.activity)))
    }
    val where = when {
        r.star.isEmpty() && r.from.isNotEmpty() -> "surging ${r.from} → ${r.destination}"
        else -> listOf(r.star, r.location).filter { it.isNotEmpty() }.joinToString(" · ")
    }
    Fact("where", where.ifEmpty { "—" })
    Row(Modifier.padding(vertical = 1.dp)) {
        Text("hull", Modifier.width(LabelW), style = Mono.copy(color = Pal.Muted))
        Gauge(r.hull, 8)
    }
    Fact("devices", r.devices.size.toString())
    s.home.replicantXp[r.code]?.let { Fact("experience", "$it XP") }
    s.localInventory[r.location]?.takeIf { it.isNotEmpty() }?.let { st ->
        Fact("stock here", resourceOrder(st.keys).joinToString(" · ") { "$it ${st[it]}" })
    }
    TaskLine(r.task, now)
}

@Composable
fun FleetScreen(s: Snapshot, now: Instant, onReplicant: (String) -> Unit = {}, onDevice: (String) -> Unit = {}, onInfo: (String) -> Unit = {}) {
    var open by rememberSaveable { mutableStateOf(s.replicants.firstOrNull()?.code.orEmpty()) }
    LazyColumn(Modifier.fillMaxSize().testTag("fleet")) {
        s.replicants.forEach { r ->
            item(r.code) {
                HudPanel("${r.name.uppercase()} · ${r.code}", Modifier.clickable { open = if (open == r.code) "" else r.code }, focused = open == r.code) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("${r.activity.glyph} ${r.activity.word}", style = Mono.copy(color = activityColor(r.activity)))
                        Spacer(Modifier.weight(1f))
                        Gauge(r.hull)
                        Actions("vessel-${r.code}") { onReplicant(r.code) }
                    }
                    if (open == r.code) r.devices.forEach { d -> DeviceRow(d, now, { onInfo(d.code) }) { onDevice(d.code) } }
                    else Text("${r.devices.size} devices · tap to open", style = Mono.copy(color = Pal.Muted, fontSize = Tiny))
                }
            }
        }
        relayed(s).forEach { (relay, devices) ->
            val key = "relay-${relay.code}"
            item(key) {
                HudPanel("⟟ RELAY · ${relay.location.substringBefore('-').ifEmpty { "NOT DEPLOYED" }}", Modifier.clickable { open = if (open == key) "" else key }.testTag(key), focused = open == key) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("${relay.type.replace('_', ' ')} ${relay.code} · ${relay.location.ifEmpty { relay.status }}", Modifier.weight(1f), style = Mono.copy(color = Pal.Muted, fontSize = Small))
                        Actions("device-actions-${relay.code}") { onDevice(relay.code) }
                    }
                    relayHint(relay)?.let { Text(it, style = Mono.copy(color = Pal.Orange, fontSize = Small)) }
                    if (open == key) devices.forEach { d -> DeviceRow(d, now, { onInfo(d.code) }) { onDevice(d.code) } }
                    else Text("${devices.size} devices in reach · tap to open", style = Mono.copy(color = Pal.Muted, fontSize = Tiny))
                }
            }
        }
    }
}

/**
 * Your relays (and hubs, which carry one) with your devices in their system: a relay lets you command devices you
 * left behind (docs: FTL relays). One entry per star.
 */
fun relayed(s: Snapshot): List<Pair<com.osesantos.bobiverse.data.Device, List<com.osesantos.bobiverse.data.Device>>> {
    val all = s.replicants.flatMap { it.devices }
    fun star(d: com.osesantos.bobiverse.data.Device) = d.location.substringBefore('-')
    val relays = all.filter { "relay" in it.type || "relay" in it.features || it.type == "system_hub" }
    val deployed = relays.filter { it.location.isNotEmpty() }.distinctBy(::star)
        .map { relay -> relay to all.filter { star(it) == star(relay) && it.code != relay.code }.sortedBy { it.type } }
    return deployed + relays.filter { it.location.isEmpty() }.map { it to emptyList() }
}

/** What a relay still needs before it relays: deploying at an L4/L5 point, then activate (docs: FTL relays). */
fun relayHint(d: com.osesantos.bobiverse.data.Device): String? = when {
    d.type == "system_hub" -> null
    d.location.isEmpty() -> "stowed · travel to a planet's L4 or L5, deploy, then activate"
    !d.location.endsWith("-L4") && !d.location.endsWith("-L5") -> "needs an L4 or L5 point to work"
    d.status in setOf("idle", "deployed", "inactive") -> "deployed · activate it to start relaying"
    else -> null
}

@Composable
fun DeviceRow(d: Device, now: Instant, onInfo: () -> Unit = {}, onActions: () -> Unit = {}) = Column(Modifier.fillMaxWidth().clickable(onClick = onInfo).padding(vertical = 4.dp).testTag("device-${d.code}")) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text("${d.activity.glyph} ", style = Mono.copy(color = activityColor(d.activity)))
        Text(d.code, style = Mono.copy(fontWeight = FontWeight.Bold))
        Text("  ${d.type.replace('_', ' ')}", Modifier.weight(1f), style = Mono, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (d.host) Text("⬢ host", style = Mono.copy(color = Pal.Primary))
        Actions("device-actions-${d.code}", onActions)
    }
    Row(Modifier.padding(start = 18.dp)) {
        Text(d.location.ifEmpty { "—" }, Modifier.weight(1f), style = Mono.copy(color = Pal.Muted, fontSize = Small))
        Gauge(d.capacity)
    }
    val directive = when {
        d.directiveName.isNotEmpty() -> d.directiveName
        d.manager.isNotEmpty() -> "↳ ${d.manager}"
        else -> d.directive
    }
    val extra = listOf(d.resource, directive, if (d.cargoCap > 0) "cargo ${d.cargoUsed}/${d.cargoCap}" else "").filter { it.isNotEmpty() }
    if (extra.isNotEmpty()) Text(extra.joinToString(" · "), Modifier.padding(start = 18.dp), style = Mono.copy(color = Pal.Aqua, fontSize = Small))
    Row(Modifier.padding(start = 18.dp)) { TaskLine(d.task, now) }
}

@Composable
fun CommsScreen(
    s: Snapshot,
    inbox: InboxState? = null,
    onInbox: (more: Boolean) -> Unit = {},
    onUnreadOnly: (Boolean) -> Unit = {},
    onMission: (com.osesantos.bobiverse.data.Mission) -> Unit = {},
    older: List<com.osesantos.bobiverse.data.Event> = emptyList(),
    onOlder: () -> Unit = {},
    onRead: (Long) -> Unit = {},
    bobnet: BobnetState? = null,
    onBobnet: (channel: String) -> Unit = {},
    onSay: (channel: String, text: String) -> Unit = { _, _ -> },
) {
    var open by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableStateOf("EVENTS") }
    val inboxTab = tab == "INBOX"
    val now = rememberNow()
    Column(Modifier.fillMaxSize()) {
        Row {
            HudButton((if (tab == "EVENTS") "▸ " else "") + "EVENTS", "comms-events") { tab = "EVENTS" }
            val unread = s.sync.unread.takeIf { it > 0 }?.let { " ($it)" }.orEmpty()
            HudButton((if (inboxTab) "▸ " else "") + "INBOX$unread", "comms-inbox") {
                tab = "INBOX"
                if (inbox == null) onInbox(false)
            }
            HudButton((if (tab == "BOBNET") "▸ " else "") + "BOBNET", "comms-bobnet") {
                tab = "BOBNET"
                onBobnet(bobnet?.channel.orEmpty())
            }
        }
        if (tab == "BOBNET") BobnetChat(bobnet, now, onBobnet, onSay) else if (inboxTab) InboxList(inbox, now, onInbox, onRead, s.sync.unread, onUnreadOnly) else EventList(s.copy(events = s.events + older), now, open, { open = it }, onMission, onOlder)
    }
}

@Composable
private fun EventList(s: Snapshot, now: Instant, open: String, onOpen: (String) -> Unit, onMission: (com.osesantos.bobiverse.data.Mission) -> Unit, onOlder: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize().testTag("comms")) {
        item { Text("${s.events.size} recent events · tap for details", Modifier.padding(vertical = 6.dp), style = Mono.copy(color = Pal.Muted, fontSize = Tiny)) }
        items(s.events, key = { it.id }) { e ->
            Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onOpen(if (open == e.id) "" else e.id) }.padding(vertical = 8.dp)) {
                Row {
                    Text("%4s ".format(ago(now, e.createdAt)), style = Mono.copy(color = Pal.Muted, fontSize = Small))
                    Text("● ", style = Mono.copy(color = categoryColor(e.category)))
                    Text(e.name, style = Mono.copy(color = categoryColor(e.category), fontSize = Small))
                    Spacer(Modifier.weight(1f))
                    Text(e.deviceCode, style = Mono.copy(color = Pal.Muted, fontSize = Small))
                }
                Text(e.summary, Modifier.padding(start = 44.dp), style = Mono)
                if (open == e.id) {
                    HudPanel("TRANSMISSION", focused = true) {
                        e.fields.forEach { (k, v) -> Fact(k, v) }
                        if (e.detail.isNotEmpty()) Text(e.detail, Modifier.padding(top = 6.dp), style = Mono)
                    }
                    e.mission?.let { m -> MissionCard(m, s) { onMission(m) } }
                }
            }
        }
        item { HudButton("OLDER ›", "comms-older", onOlder) }
    }
}

@Composable
private fun InboxList(
    inbox: InboxState?,
    now: Instant,
    onLoad: (more: Boolean) -> Unit,
    onRead: (Long) -> Unit = {},
    unread: Int = -1,
    onUnreadOnly: (Boolean) -> Unit = {},
) {
    var open by rememberSaveable { mutableStateOf(-1L) }
    LazyColumn(Modifier.fillMaxSize().testTag("inbox")) {
        item {
            Row {
                HudButton((if (inbox?.unreadOnly == true) "" else "▸ ") + "ALL", "inbox-all") { onUnreadOnly(false) }
                HudButton((if (inbox?.unreadOnly == true) "▸ " else "") + "UNREAD" + if (unread > 0) " ($unread)" else "", "inbox-unread") { onUnreadOnly(true) }
            }
            // The count comes from the game; the list shows the newest page, so an older unread one may not be on it.
            if (inbox != null && !inbox.loading && !inbox.unreadOnly && unread > 0 && inbox.messages.none { !it.read }) {
                Text("your $unread unread ${if (unread == 1) "message is" else "messages are"} older than this page · tap UNREAD", Modifier.padding(vertical = 4.dp).testTag("unread-hint"), style = Mono.copy(color = Pal.Purple, fontSize = Small))
            }
        }
        when {
            inbox == null || inbox.loading && inbox.messages.isEmpty() -> item { Text("◐ reading the inbox…", style = Mono.copy(color = Pal.Muted)) }
            inbox.messages.isEmpty() -> item { Text(inbox.error.ifEmpty { "no messages" }, style = Mono.copy(color = Pal.Muted)) }
            inbox.error.isNotEmpty() -> item { Text("✘ ${inbox.error}", style = Mono.copy(color = Pal.Red, fontSize = Small)) }
        }
        items(inbox?.messages.orEmpty(), key = { it.id }) { m ->
            Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable {
                open = if (open == m.id) -1 else m.id
                if (!m.read) onRead(m.id)
            }.padding(vertical = 8.dp).testTag("message-${m.id}")) {
                Row {
                    Text("%4s ".format(ago(now, m.createdAt)), style = Mono.copy(color = Pal.Muted, fontSize = Small))
                    Text(if (m.read) "  " else "● ", style = Mono.copy(color = Pal.Purple))
                    Text(m.category.ifEmpty { m.type }, style = Mono.copy(color = Pal.Purple, fontSize = Small))
                }
                Text(m.title, Modifier.padding(start = 44.dp), style = Mono.copy(fontWeight = if (m.read) FontWeight.Normal else FontWeight.Bold))
                if (open == m.id && m.body.isNotEmpty()) HudPanel("MESSAGE", focused = true) { Text(m.body, style = Mono) }
            }
        }
        if (inbox?.next != null) item { HudButton(if (inbox.loading) "◐ …" else "OLDER ›", "inbox-more") { onLoad(true) } }
    }
}

fun categoryColor(c: String) = when (c) {
    "mining" -> Pal.Green
    "travel" -> Pal.Blue
    "message", "messages" -> Pal.Purple
    "system", "diversion" -> Pal.Red
    "scan", "survey" -> Pal.Aqua
    else -> Pal.Primary
}

/** BobNet: channel chips, the relay's log newest at the bottom, and a line to say something on the open channel. */
@Composable
fun BobnetChat(b: BobnetState?, now: Instant, onChannel: (String) -> Unit, onSay: (String, String) -> Unit) = Column(Modifier.fillMaxSize().testTag("bobnet")) {
    if (b == null) {
        Text("◐ tuning in…", style = Mono.copy(color = Pal.Muted))
        return@Column
    }
    if (b.relay.isEmpty()) {
        Text(b.error, Modifier.padding(vertical = 6.dp), style = Mono.copy(color = Pal.Orange))
        return@Column
    }
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        (listOf("") + b.channels).forEach { c -> HudButton((if (b.channel == c) "▸ " else "") + c.ifEmpty { "ALL" }, "channel-${c.ifEmpty { "all" }}") { onChannel(c) } }
    }
    if (b.error.isNotEmpty()) Text("✘ ${b.error}", style = Mono.copy(color = Pal.Red, fontSize = Small))
    val shown = b.messages.orEmpty().filter { b.channel.isEmpty() || it.channel == b.channel }.reversed()
    // Opens on the newest line, at the bottom, and follows new ones.
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(shown.size, b.channel) { if (shown.isNotEmpty()) list.scrollToItem(shown.size - 1) }
    LazyColumn(Modifier.weight(1f), state = list) {
        if (b.messages == null) item { Text("◐ reading the relay's log…", style = Mono.copy(color = Pal.Muted)) }
        else if (shown.isEmpty()) item { Text("quiet on ${b.channel.ifEmpty { "BobNet" }}", style = Mono.copy(color = Pal.Muted)) }
        items(shown.size) { i ->
            val m = shown[i]
            Column(Modifier.padding(vertical = 3.dp)) {
                Text("${m.from} · ${m.star}" + (if (b.channel.isEmpty()) " · ${m.channel}" else "") + " · ${ago(now, m.time)}", style = Mono.copy(color = Pal.Blue, fontSize = Small))
                Text(m.text, style = Mono)
            }
        }
    }
    var text by rememberSaveable { mutableStateOf("") }
    val channel = b.channel.ifEmpty { "#general" }
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        androidx.compose.material3.OutlinedTextField(text, { text = it }, Modifier.weight(1f).testTag("bobnet-text"), textStyle = Mono,
            placeholder = { Text("say on $channel", style = Mono.copy(color = Pal.Muted)) })
        HudButton("SEND ›", "bobnet-send") {
            if (text.isNotBlank()) {
                onSay(channel, text.trim())
                text = ""
            }
        }
    }
}

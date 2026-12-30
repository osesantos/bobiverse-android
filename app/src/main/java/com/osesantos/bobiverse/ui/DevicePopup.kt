package com.osesantos.bobiverse.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.osesantos.bobiverse.data.Blueprint
import com.osesantos.bobiverse.data.Catalogue
import com.osesantos.bobiverse.data.Device
import java.time.Instant

/** bobctl's device popup: DETAILS and LOGS tabs, with ACTIONS opening the device's commands. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevicePopup(view: DeviceView, d: Device, owner: String, catalogue: Catalogue, now: Instant, vm: MainViewModel, blueprint: Blueprint?, onActions: () -> Unit) {
    ModalBottomSheet(onDismissRequest = vm::closeDevice, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Pal.Bg) {
        DeviceBody(view, d, owner, catalogue, now, { vm.deviceTab(it) }, { vm.deviceTab(true, refresh = true) }, onActions, blueprint) { vm.showTab(it) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeviceBody(
    view: DeviceView,
    d: Device,
    owner: String,
    catalogue: Catalogue,
    now: Instant,
    onTab: (Boolean) -> Unit,
    onRefreshLogs: () -> Unit,
    onActions: () -> Unit,
    blueprint: Blueprint? = null,
    onShowTab: (String) -> Unit = { onTab(it == "LOGS") },
) = Column(Modifier.fillMaxWidth().heightIn(max = 680.dp).verticalScroll(rememberScrollState()).padding(16.dp).testTag("device-popup")) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("${d.activity.glyph} ", style = Mono.copy(color = activityColor(d.activity)))
        Text("${d.type.replace('_', ' ')} ${d.code}", Modifier.weight(1f), style = Mono.copy(color = Pal.Primary, fontWeight = FontWeight.Bold))
        if (d.host) Text("⬢ host", style = Mono.copy(color = Pal.Primary))
    }
    Text(owner, style = Mono.copy(color = Pal.Muted, fontSize = Small))
    Row(Modifier.padding(vertical = 8.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        tabsFor(d).forEach { name -> Tab(name, view.tab == name, "tab-${name.lowercase()}") { if (name == "DETAILS" || name == "LOGS") onTab(name == "LOGS") else onShowTab(name) } }
        if (!d.host) HudButton("ACTIONS ›", "device-actions", onActions)
    }
    when (view.tab) {
        "LOGS" -> Logs(view, now, onRefreshLogs)
        "NETWORK" -> NetworkTab(view)
        "TRAFFIC" -> TrafficTab(view, now)
        "RESEARCH" -> ResearchTab(view)
        else -> {
            Details(d, catalogue, now, blueprint)
            view.detail?.let { Status(it) }
        }
    }
}

@Composable
private fun Tab(label: String, on: Boolean, tag: String, onClick: () -> Unit) = Text(
    label, Modifier.tap(tag, onClick).padding(horizontal = 12.dp),
    style = Mono.copy(color = if (on) Pal.Bg else Pal.Muted, fontWeight = FontWeight.Bold).let { if (on) it.copy(background = Pal.Primary) else it },
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Details(d: Device, catalogue: Catalogue, now: Instant, b: Blueprint?) {
    DeviceModel(d)
    Fact("status", "${d.activity.glyph} ${d.status.ifEmpty { d.activity.word }}", activityColor(d.activity))
    Fact("location", d.location.ifEmpty { "—" }, Pal.Blue)
    Row(Modifier.padding(vertical = 2.dp)) {
        Text("condition", Modifier.width(LabelW), style = Mono.copy(color = Pal.Muted))
        Gauge(d.capacity, 10)
    }
    d.task?.takeIf { it.end.isAfter(now) }?.let { TaskLine(it, now) }
    if (d.activity == com.osesantos.bobiverse.data.Activity.MINING) Fact("mining", "${d.resource} · ${d.mined} mined this run")
    else if (d.resource.isNotEmpty()) Fact("working", d.resource)
    if (d.cargoCap > 0) Bar("cargo", d.cargoUsed, d.cargoCap, "")
    if (d.stowCap > 0) Bar("hold", d.stowUsed, d.stowCap, " devices")
    val directive = listOf(d.directiveName, d.directive).filter { it.isNotEmpty() }.joinToString(" · ")
    if (directive.isNotEmpty()) Fact("directive", directive)
    if (d.manager.isNotEmpty()) Fact("managed by", "↳ ${d.manager}", Pal.Blue)
    Chips("features", d.features) { Pal.Fg }
    d.commands?.let { cmds ->
        val sendable = catalogue.forDevice(d.type, cmds).map { it.name }.toSet()
        Chips("commands", cmds) { if (it in sendable) Pal.Fg else Pal.Muted }
        Text("bright ones are in ACTIONS", Modifier.padding(start = LabelW), style = Mono.copy(color = Pal.Muted, fontSize = Small))
    }
    Chips("tags", d.tags) { Pal.Primary }
    // The blueprint's characteristics, which the device list does not carry (bobctl 295e283).
    b?.let { bp ->
        Chips("directives", bp.directives) { Pal.Fg }
        if (bp.attach > 0) Fact("attach", "${bp.attach} devices")
        if (bp.printSeconds > 0) Fact("print time", com.osesantos.bobiverse.data.duration(bp.printSeconds))
    }
    d.description.ifEmpty { b?.short.orEmpty() }.takeIf { it.isNotEmpty() }?.let { Text(it, Modifier.padding(top = 8.dp), style = Mono) }
    b?.description?.takeIf { it.isNotEmpty() }?.let { Text(it, Modifier.padding(top = 8.dp).testTag("blueprint-description"), style = Mono.copy(color = Pal.Muted)) }
}

@Composable
private fun Bar(label: String, used: Int, cap: Int, unit: String) = Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.width(LabelW), style = Mono.copy(color = Pal.Muted))
    LinearProgressIndicator({ used.toFloat() / cap }, Modifier.width(120.dp), color = Pal.Aqua, trackColor = Pal.Panel, drawStopIndicator = {})
    Text("  $used/$cap$unit", style = Mono)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(label: String, items: List<String>, color: (String) -> androidx.compose.ui.graphics.Color) {
    if (items.isEmpty()) return
    Row(Modifier.padding(vertical = 2.dp)) {
        Text(label, Modifier.width(LabelW), style = Mono.copy(color = Pal.Muted))
        FlowRow(Modifier.weight(1f)) { items.forEach { Text("$it  ", style = Mono.copy(color = color(it))) } }
    }
}

@Composable
private fun Logs(view: DeviceView, now: Instant, onRefresh: () -> Unit) {
    var open by rememberSaveable { mutableStateOf("") }
    Row {
        Text(view.logs?.let { "${it.size} latest entries" } ?: "◐ reading logs…", Modifier.weight(1f).padding(top = 12.dp), style = Mono.copy(color = Pal.Muted))
        HudButton("REFRESH", "logs-refresh", onRefresh)
    }
    if (view.error.isNotEmpty()) Text("✘ ${view.error}", style = Mono.copy(color = Pal.Red))
    view.logs?.forEach { e ->
        Column(Modifier.fillMaxWidth().clickable { open = if (open == e.id) "" else e.id }.padding(vertical = 6.dp)) {
            Row {
                Text("%4s ".format(ago(now, e.createdAt)), style = Mono.copy(color = Pal.Muted, fontSize = Small))
                Text(e.name, style = Mono.copy(color = Pal.Primary, fontSize = Small))
            }
            Text(e.summary, Modifier.padding(start = 44.dp), style = Mono)
            if (open == e.id && e.detail.isNotEmpty()) Text(e.detail, Modifier.padding(start = 44.dp, top = 4.dp), style = Mono.copy(color = Pal.Muted, fontSize = Small))
        }
    }
}

/** DETAILS and LOGS for every device, plus the type's own: a relay's or hub's NETWORK, a beacon's TRAFFIC, an interface's RESEARCH. */
fun tabsFor(d: Device): List<String> = listOf("DETAILS", "LOGS") + listOfNotNull(
    "NETWORK".takeIf { "relay" in d.features || "relay" in d.type || d.type == "system_hub" },
    "TRAFFIC".takeIf { d.type == "ftl_beacon" },
    "RESEARCH".takeIf { d.type == "replicant_interface" },
)

/** What only the device's full status says: its queue, upkeep, hub state, welcome, settings, attachments, link. */
@Composable
private fun Status(x: com.osesantos.bobiverse.data.DeviceDetail) = Column(Modifier.padding(top = 8.dp)) {
    if (x.queueSize > 0 || x.queue.isNotEmpty()) {
        Fact("print queue", "${maxOf(x.queueSize, x.queue.size)} waiting")
        x.queue.forEachIndexed { i, q -> Text("$i · $q", Modifier.padding(start = LabelW), style = Mono.copy(fontSize = Small)) }
    }
    if (x.upkeep.isNotEmpty()) {
        Fact("upkeep", x.upkeep.first(), Pal.Orange)
        x.upkeep.drop(1).forEach { Text(it, Modifier.padding(start = LabelW), style = Mono.copy(color = Pal.Orange, fontSize = Small)) }
    }
    x.graceSeconds?.let { Fact("grace left", com.osesantos.bobiverse.data.duration(it), if (it < 86_400) Pal.Red else Pal.Fg) }
    if (x.attachCap > 0) Fact("attached", "${x.attachUsed}/${x.attachCap}" + if (x.attached.isNotEmpty()) " · " + x.attached.joinToString(", ") else "")
    if (x.linked.isNotEmpty()) Fact("linked to", x.linked)
    if (x.taxi.isNotEmpty()) Fact("taxi", x.taxi)
    if (x.controlled.isNotEmpty()) Fact("controls", x.controlled.joinToString(", "))
    x.inControlRange?.let { Fact("in control range", if (it) "✓" else "✘ out of relay range", if (it) Pal.Green else Pal.Red) }
    if (x.welcome.isNotEmpty()) Fact("welcome", x.welcome)
    if (x.systemStatus.isNotEmpty()) Text(x.systemStatus, Modifier.padding(top = 6.dp).testTag("system-status"), style = Mono.copy(fontSize = Small))
    if (x.settings.isNotEmpty()) Text(x.settings, Modifier.padding(top = 6.dp), style = Mono.copy(color = Pal.Muted, fontSize = Small))
}

@Composable
private fun NetworkTab(v: DeviceView) = Column {
    val n = v.network
    if (n == null) Text(v.error.ifEmpty { "◐ reading the network…" }, style = Mono.copy(color = Pal.Muted)) else {
        Fact("status", n.status.ifEmpty { "—" }, if (n.status == "relaying") Pal.Green else Pal.Orange)
        Fact("range", "%.1f ly".format(n.rangeLy))
        if (n.connections.isEmpty()) Text("no other relays in reach", style = Mono.copy(color = Pal.Muted))
        n.connections.forEach { (code, star, ly) -> Fact(star, "$code · %.1f ly".format(ly), Pal.Blue) }
    }
}

@Composable
private fun TrafficTab(v: DeviceView, now: Instant) = Column {
    val t = v.traffic
    if (t == null) Text(v.error.ifEmpty { "◐ reading the traffic log…" }, style = Mono.copy(color = Pal.Muted)) else {
        if (t.isEmpty()) Text("no traffic logged", style = Mono.copy(color = Pal.Muted))
        t.forEach { e ->
            Row(Modifier.padding(vertical = 3.dp)) {
                Text("%4s ".format(ago(now, e.at)), style = Mono.copy(color = Pal.Muted, fontSize = Small))
                Text(if (e.travelType == "arrival") "↘ " else "↗ ", style = Mono.copy(color = Pal.Blue))
                Column {
                    Text("${e.deviceType.replace('_', ' ')} · ${e.replicant}", style = Mono.copy(fontSize = Small))
                    Text(listOf(e.location, e.vector.takeIf { it.isNotEmpty() }?.let { "heading $it" }).filterNotNull().joinToString(" · "), style = Mono.copy(color = Pal.Muted, fontSize = Small))
                }
            }
        }
    }
}

@Composable
private fun ResearchTab(v: DeviceView) = Column {
    val t = v.topics
    if (t == null) Text(v.error.ifEmpty { "◐ reading research topics…" }, style = Mono.copy(color = Pal.Muted)) else {
        Text("research is once per account · use ACTIONS › research", style = Mono.copy(color = Pal.Muted, fontSize = Small))
        t.forEach { r ->
            Column(Modifier.padding(vertical = 4.dp)) {
                Text((if (r.completed) "✓ " else "· ") + r.title.ifEmpty { r.topic }, style = Mono.copy(color = if (r.completed) Pal.Green else Pal.Fg, fontWeight = FontWeight.Bold))
                Text("${r.topic} · ${r.description}", style = Mono.copy(color = Pal.Muted, fontSize = Small))
            }
        }
    }
}

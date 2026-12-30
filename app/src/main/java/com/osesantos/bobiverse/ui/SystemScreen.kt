package com.osesantos.bobiverse.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.osesantos.bobiverse.data.Body
import com.osesantos.bobiverse.data.BodyDetails
import com.osesantos.bobiverse.data.BodyKind
import com.osesantos.bobiverse.data.Snapshot
import com.osesantos.bobiverse.data.StarSystem
import com.osesantos.bobiverse.data.resourceOrder
import java.time.Instant
import kotlin.math.ln

@Composable
fun SystemScreen(
    state: SystemState,
    snap: Snapshot,
    now: Instant,
    onBack: () -> Unit,
    onRefresh: () -> Unit = {},
    onEvents: (String) -> Unit = {},
    onNearby: (com.osesantos.bobiverse.data.Device, String) -> Unit = { _, _ -> },
    onContribute: (location: String, devices: String) -> Unit = { _, _ -> },
    onTravel: (String, Boolean) -> Unit = { _, _ -> },
) {
    val sys = state.system
    var pick by rememberSaveable(state.star) { mutableStateOf(0) }
    Column(Modifier.fillMaxSize().testTag("system")) {
        Row(Modifier.padding(vertical = 2.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("‹ STARMAP", Modifier.tap("back", onBack).padding(end = 12.dp), style = Mono.copy(color = Pal.Primary, fontWeight = FontWeight.Bold))
            Text("SYSTEM · ${state.star}" + (sys?.spectral?.takeIf { it.isNotEmpty() }?.let { " · $it-type" } ?: ""), Modifier.weight(1f), style = Mono.copy(fontWeight = FontWeight.Bold))
            if (state.refreshing) Text("◐ ", style = Mono.copy(color = Pal.Muted))
            HudButton("⟳", "refresh-system", onRefresh)
        }
        when {
            state.loading -> Text("◐ reading ${state.star}…", style = Mono.copy(color = Pal.Muted))
            sys == null -> Text("✘ ${state.error.ifEmpty { "no data" }}", style = Mono.copy(color = Pal.Red))
            else -> {
                val i = pick.coerceIn(0, (sys.bodies.size - 1).coerceAtLeast(0))
                Orrery(sys, i, snap)
                LazyRow(Modifier.padding(vertical = 6.dp)) {
                    items(sys.bodies.size) { j ->
                        val b = sys.bodies[j]
                        Text(
                            short(b), Modifier.padding(end = 6.dp).border(1.dp, if (j == i) Pal.Primary else Pal.Border, RoundedCornerShape(4.dp))
                                .clickable { pick = j }.padding(horizontal = 12.dp, vertical = 12.dp).testTag("body-${b.designation}"),
                            style = Mono.copy(color = if (j == i) Pal.Primary else Pal.Fg, fontSize = Small),
                        )
                    }
                }
                LazyColumn(Modifier.weight(1f)) {
                    item {
                        sys.bodies.getOrNull(i)?.let {
                            BodyPanel(it, state.details[it.designation], it.designation in state.reading, snap, now)
                            Row(Modifier.padding(top = 8.dp)) {
                                HudButton("TRAVEL HERE ›", "travel-${it.designation}") { onTravel(it.designation, !sys.scanned) }
                                state.details[it.designation]?.mega?.let { m ->
                                    // Prefill your devices here of the types the structure still needs.
                                    val wanted = m.needs.filter { (_, got, need) -> got < need }.map { n -> n.first }.toSet()
                                    val here = snap.replicants.flatMap { r -> r.devices }.filter { d -> d.location == it.designation && d.type in wanted }
                                    HudButton("CONTRIBUTE ›", "contribute-${it.designation}") { onContribute(it.designation, here.joinToString(", ") { d -> d.code }) }
                                }
                                if (state.details[it.designation]?.mission?.isNotEmpty() == true) {
                                    HudButton("EVENTS HERE ›", "events-${it.designation}") { onEvents(it.designation) }
                                }
                            }
                        }
                    }
                    sys.bodies.getOrNull(i)?.let { b -> snap.events.firstOrNull { it.terraform?.body == b.designation } }?.let { e ->
                        item { TerraformPanel(e.terraform!!, e.createdAt, now) }
                    }
                    item { NearbyPanel(state.nearby, onNearby) }
                    item { SystemPanel(sys) }
                }
            }
        }
    }
}

private fun short(b: Body) = b.designation.substringAfterLast('-').let {
    when (b.kind) {
        BodyKind.BELT -> "BELT-$it"
        BodyKind.OBJECT -> "☄ OBJ-$it"
        else -> it
    }
}

/** The system on one log-scaled line: habitable zone, bodies, the selected one ringed, ▲ where replicants are. */
@Composable
private fun Orrery(sys: StarSystem, selected: Int, snap: Snapshot) {
    val maxAu = (sys.bodies.maxOfOrNull { maxOf(it.au, it.auOuter) } ?: 1.0).coerceAtLeast(1.0)
    val here = snap.replicants.flatMap { r -> listOf(r.location) + r.devices.map { it.location } }.toSet()
    Canvas(Modifier.fillMaxWidth().height(56.dp).testTag("orrery")) {
        val left = 24f
        val w = size.width - left - 12f
        fun x(au: Double) = left + w * (ln(1 + au * 50) / ln(1 + maxAu * 50)).toFloat()
        val mid = size.height / 2
        if (sys.habOuter > 0) drawRect(Pal.Green.copy(alpha = 0.15f), Offset(x(sys.habInner), mid - 14), Size(x(sys.habOuter) - x(sys.habInner), 28f))
        drawLine(Pal.Border, Offset(left, mid), Offset(size.width - 8f, mid), 2f)
        drawCircle(Pal.Primary, 9f, Offset(10f, mid))
        sys.bodies.forEachIndexed { j, b ->
            val c = Offset(x(b.au), mid)
            when (b.kind) {
                BodyKind.BELT -> drawLine(Pal.Muted, c, Offset(x(b.auOuter), mid), 8f)
                BodyKind.OBJECT -> drawCircle(Pal.Red, 4f, c)
                else -> drawCircle(if (b.habitable) Pal.Green else Pal.Fg, if (b.kind == BodyKind.PLANET) 5f else 3f, c)
            }
            if (j == selected) drawCircle(Pal.Primary, 11f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(2f))
            if (b.designation in here) drawCircle(Pal.Blue, 3f, c + Offset(0f, -16f))
        }
    }
}

@Composable
private fun BodyPanel(b: Body, d: BodyDetails?, reading: Boolean, snap: Snapshot, now: Instant) = HudPanel(b.kind.name, focused = true) {
    Text(b.designation + if (b.name.isNotEmpty()) "  ${b.name}" else "", style = Mono.copy(color = Pal.Primary, fontWeight = FontWeight.Bold))
    Fact("type", b.type + " · " + (if (b.kind == BodyKind.BELT) "%.2f–%.2f AU".format(b.au, b.auOuter) else "%.2f AU".format(b.au)))
    if (b.kind == BodyKind.PLANET) {
        Fact("habitable", if (b.habitable) "yes" else "no", if (b.habitable) Pal.Green else Pal.Fg)
        Fact("scanned", if (b.scanned) "✓" else "✘", if (b.scanned) Pal.Green else Pal.Muted)
        Fact("moons", b.moons.toString())
    }
    (d?.obj ?: b.obj)?.let { ObjectFacts(it, snap, now) }
    d?.kuiper?.takeIf { it.isNotEmpty() }?.let { KuiperList(it, now) }
    d?.mega?.let { m ->
        Fact("structure", "${m.name} · %.0f%% built".format(m.progress * 100), Pal.Primary)
        m.needs.forEach { (type, got, need) -> Fact(type.replace('_', ' '), "$got / $need", if (got >= need) Pal.Green else Pal.Fg) }
    }
    if (b.density.isNotEmpty()) Fact("density", b.density)
    // One resource list: the body's scarcity once read, the system scan's levels until then, in the same place.
    val levels = d?.scarcity?.takeIf { it.isNotEmpty() } ?: b.resources
    if (levels.isNotEmpty()) {
        Text(if (d?.scarcity?.isNotEmpty() == true) "resources · scarce → rich" else "resources", Modifier.padding(top = 6.dp), style = Mono.copy(color = Pal.Muted))
        levels.forEach { (r, level) -> LevelRow(r, level) }
    }
    if (d == null && reading && levels.isEmpty()) Text("◐ reading details…", style = Mono.copy(color = Pal.Muted))
    d?.let { det ->
        if (det.facts.isNotEmpty()) Spacer(Modifier.height(6.dp))
        det.facts.forEach { (k, v) -> Fact(k, v) }
        if (det.lifeStage.isNotEmpty()) Fact("life", det.lifeStage)
        if (det.tags.isNotEmpty()) Fact("tags", det.tags.joinToString(", "))
        if (det.moons.isNotEmpty()) Fact("moons", det.moons.joinToString(", "))
        if (det.sites.isNotEmpty()) Text("sites · left", Modifier.padding(top = 6.dp), style = Mono.copy(color = Pal.Muted))
        det.sites.forEach { site ->
            Text(site.code + if (site.kind.isNotEmpty()) " · ${site.kind}" else "", style = Mono.copy(fontSize = Small))
            site.resources.forEach { r ->
                Row {
                    Text(r.resource, Modifier.width(LabelW), style = Mono.copy(color = Pal.Muted))
                    r.left?.let { left ->
                        val n = kotlin.math.ceil(left * 5).toInt().coerceIn(0, 5)
                        Text("▰".repeat(n), style = Mono.copy(color = Pal.level(left)))
                        Text("▱".repeat(5 - n) + " ", style = Mono.copy(color = Pal.Muted))
                    }
                    Text(r.amount, style = Mono.copy(color = Pal.Muted))
                }
            }
        }
        if (det.mission.isNotEmpty()) Fact("event", "★ ${det.mission}", Pal.Primary)
        if (det.devices.isNotEmpty()) Spacer(Modifier.height(6.dp))
        det.devices.forEachIndexed { i, dev -> Fact(if (i == 0) "here" else "", "${dev.type} ${dev.code} · ${dev.status}") }
        val stock = snap.localInventory[b.designation].orEmpty().ifEmpty { det.stock }.filterValues { it > 0 }
        if (stock.isNotEmpty()) Fact("stock", resourceOrder(stock.keys).joinToString(" · ") { "$it ${stock[it]}" })
    }
}

private val LEVELS = listOf("scarce", "low", "moderate", "high", "rich")

@Composable
private fun LevelRow(resource: String, level: String) = Row {
    Text(resource, Modifier.width(LabelW), style = Mono.copy(color = Pal.Muted))
    val n = LEVELS.indexOf(level) + 1
    if (n > 0) {
        Text("▰".repeat(n), style = Mono.copy(color = Pal.level(n / 5.0)))
        Text("▱".repeat(5 - n) + " ", style = Mono.copy(color = Pal.Muted))
    }
    Text(level, style = Mono.copy(color = Pal.Muted))
}

@Composable
private fun SystemPanel(sys: StarSystem) = HudPanel("SYSTEM") {
    Fact("star", listOf(sys.spectral.takeIf { it.isNotEmpty() }?.let { "$it-type" }, sys.tempK.takeIf { it > 0 }?.let { "$it K" }).filterNotNull().joinToString(" · ").ifEmpty { "—" })
    if (sys.habOuter > 0) Fact("habitable", "%.2f–%.2f AU".format(sys.habInner, sys.habOuter))
    Fact("system", if (sys.scanned) "✓ scanned" else "✘ not scanned", if (sys.scanned) Pal.Green else Pal.Orange)
    Fact("planets", sys.bodies.count { it.kind == BodyKind.PLANET }.toString() + " (${sys.bodies.count { it.kind == BodyKind.PLANET && it.scanned }} surveyed)")
    if (sys.entryPoint.isNotEmpty()) Fact("entry point", sys.entryPoint)
    Fact("life", if (sys.life) "detected" else "none detected")
    Fact("mining", "+%.0f%% bonus".format(sys.miningBonus))
    if (sys.events.isNotEmpty()) Fact("events", sys.events.joinToString(", "), Pal.Primary)
}

/** Other players' and NPC devices in this system; those with something to do here (interfaces, lockers) open a menu. */
@Composable
private fun NearbyPanel(list: List<Pair<com.osesantos.bobiverse.data.Device, String>>?, onPick: (com.osesantos.bobiverse.data.Device, String) -> Unit) =
    HudPanel("NEARBY") {
        when {
            list == null -> Text("◐ scanning for other devices…", style = Mono.copy(color = Pal.Muted))
            list.isEmpty() -> Text("no other devices in this system", style = Mono.copy(color = Pal.Muted))
        }
        list.orEmpty().sortedBy { (d, _) -> if (d.type in setOf("replicant_interface", "equipment_locker")) 0 else 1 }.forEach { (d, owner) ->
            val actionable = d.type in setOf("replicant_interface", "equipment_locker")
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).let { if (actionable) it.clickable { onPick(d, owner) } else it }.testTag("nearby-${d.code}"),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${d.type.replace('_', ' ')} ${d.code}", style = Mono.copy(color = if (actionable) Pal.Primary else Pal.Fg, fontWeight = if (actionable) FontWeight.Bold else FontWeight.Normal))
                    Text(listOf(d.location, owner).filter { it.isNotEmpty() }.joinToString(" · "), style = Mono.copy(color = Pal.Muted, fontSize = Small))
                }
                if (actionable) Text("›", style = Mono.copy(color = Pal.Primary, fontWeight = FontWeight.Bold))
            }
        }
    }

/** An inbound rock: where and when it hits, how likely, the push against what is needed, and your devices it would take. */
@Composable
private fun ObjectFacts(o: com.osesantos.bobiverse.data.SpaceObject, snap: Snapshot, now: Instant) = Column(Modifier.testTag("object-${o.designation}")) {
    if (o.target.isNotEmpty()) Fact("impact on", o.target, Pal.Red)
    o.eta?.let { eta -> Fact("impact in", if (eta.isAfter(now)) com.osesantos.bobiverse.data.duration(java.time.Duration.between(now, eta).seconds) else "now", if (java.time.Duration.between(now, eta).toHours() < 1) Pal.Red else Pal.Orange) }
    o.likelihood?.let { Fact("likelihood", "%.0f%%".format(it), if (it > 50) Pal.Red else if (it > 0) Pal.Orange else Pal.Green) }
    if (o.required != null) Fact("thrust", "%.1f/h of %.0f needed · %d propulsor%s".format(o.thrustPerHour ?: 0.0, o.required, o.propulsors, if (o.propulsors == 1) "" else "s"))
    if (o.composition.isNotEmpty() || o.mass.isNotEmpty()) Fact("rock", listOf(o.mass, o.composition).filter { it.isNotEmpty() }.joinToString(" "))
    if (o.angle != null || o.speed != null) Fact("approach", listOfNotNull(o.angle?.let { "%.1f°".format(it) + if (it > 30) " steep" else " shallow" }, o.speed?.let { "speed %.2f".format(it) }).joinToString(" · "))
    if (o.status.isNotEmpty()) Fact("status", o.status.replace('_', ' '))
    val atRisk = snap.replicants.flatMap { it.devices }.filter { it.location == o.designation && "vessel" !in it.type }
    if (atRisk.isNotEmpty()) Fact("⚠ at risk", atRisk.joinToString(", ") { "${it.type.replace('_', ' ')} ${it.code}" }, Pal.Red)
}

/** Kuiper objects found by detect_object, with the time left before they drift out of reach. */
@Composable
private fun KuiperList(list: List<com.osesantos.bobiverse.data.KuiperObject>, now: Instant) = Column(Modifier.padding(vertical = 4.dp)) {
    Text("found · launch with a vector charge", style = Mono.copy(color = Pal.Muted))
    list.forEach { k ->
        val left = k.until?.let { java.time.Duration.between(now, it).seconds }
        Fact(k.designation, listOf(k.mass, k.composition).filter { it.isNotEmpty() }.joinToString(" ") +
            (left?.let { if (it > 0) " · ${com.osesantos.bobiverse.data.duration(it)} left" else " · gone" } ?: ""), if ((left ?: 1) <= 0) Pal.Muted else Pal.Fg)
    }
}

/** The latest terraform monitor reading for the body: attributes with their trend and +24 projection, warnings, what drives them. */
@Composable
fun TerraformPanel(t: com.osesantos.bobiverse.data.Terraform, at: Instant?, now: Instant) = HudPanel("TERRAFORM · ${t.body}", Modifier.testTag("terraform")) {
    at?.let { Text("monitor reading ${ago(now, it)} ago", style = Mono.copy(color = Pal.Muted, fontSize = Small)) }
    if (t.anomaly.isNotEmpty()) Fact("anomaly", "⚡ ${t.anomaly}", Pal.Red)
    t.attributes.forEach { (name, value, delta) ->
        val arrow = when { delta > 0.0005 -> "↑"; delta < -0.0005 -> "↓"; else -> "·" }
        val in24 = t.projections[name]?.firstOrNull { it.first == "+24" }?.second
        Fact(name, "%.2f %s%+.3f".format(value, arrow, delta) + (in24?.let { " → %.2f".format(it) } ?: ""), if (arrow == "·") Pal.Fg else Pal.Blue)
    }
    t.warnings.forEach { Text("⚠ $it", style = Mono.copy(color = Pal.Orange, fontSize = Small)) }
    if (t.drivers.isNotEmpty()) Text("drivers", Modifier.padding(top = 6.dp), style = Mono.copy(color = Pal.Muted))
    t.drivers.forEach { Text(it, style = Mono.copy(color = Pal.Muted, fontSize = Small)) }
}

/** The stars you have something in, replicants' first, with what is there: "Tom-1 · 4 devices". */
fun yourSystems(s: Snapshot): List<Pair<String, String>> {
    val devices = s.replicants.flatMap { it.devices }.filter { it.location.isNotEmpty() }.groupBy { it.location.substringBefore('-') }
    val stars = (s.replicants.map { it.star } + devices.keys).filter { it.isNotEmpty() }.distinct()
    return stars.map { star ->
        star to (s.replicants.filter { it.star == star }.map { it.name } + listOfNotNull(devices[star]?.size?.let { "$it device" + if (it == 1) "" else "s" })).joinToString(" · ")
    }
}

/** SYSTEM when no system is open: every star you have something in. */
@Composable
fun YourSystems(s: Snapshot, onOpen: (String) -> Unit) = LazyColumn(Modifier.fillMaxWidth().testTag("your-systems")) {
    val list = yourSystems(s)
    if (list.isEmpty()) item { Text("nothing of yours is in a system right now", style = Mono.copy(color = Pal.Muted)) }
    items(list.size) { i ->
        val (star, what) = list[i]
        HudPanel(star, Modifier.padding(vertical = 3.dp).tap("system-$star") { onOpen(star) }) {
            Text("$what ›", style = Mono.copy(color = Pal.Muted, fontSize = Small))
        }
    }
}

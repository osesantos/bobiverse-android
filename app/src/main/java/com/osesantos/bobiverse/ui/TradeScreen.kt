package com.osesantos.bobiverse.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.osesantos.bobiverse.data.Job
import com.osesantos.bobiverse.data.Shop
import com.osesantos.bobiverse.data.Snapshot
import com.osesantos.bobiverse.data.duration
import java.time.Duration
import java.time.Instant

/** A command the TRADE screen asks for: scope, name, target, label, location, prefill. */
typealias MarketAction = (scope: String, name: String, target: String, label: String, location: String, prefill: Map<String, String>) -> Unit

/** TRADE: the shop directory and a shop's trades, the colony stations with their job boards and your job, and the megastructure leaderboard. */
@Composable
fun TradeScreen(
    t: TradeState?,
    s: Snapshot,
    now: Instant,
    onTab: (String) -> Unit,
    onShop: (Shop?) -> Unit,
    onStation: (String?) -> Unit,
    onAction: MarketAction,
) = Column(Modifier.fillMaxSize().testTag("trade")) {
    Row(Modifier.padding(vertical = 6.dp)) {
        listOf("SHOPS", "STATIONS", "MEGA").forEach { name -> Tab(name, t?.tab == name, "trade-${name.lowercase()}") { onTab(name) } }
    }
    if (t?.shop != null) BackHandler { onShop(null) }
    if (t?.station != null) BackHandler { onStation(null) }
    LazyColumn(Modifier.fillMaxSize()) {
        if (t == null || t.loading) item { Text("◐ reading…", style = Mono.copy(color = Pal.Muted)) }
        if (t?.error?.isNotEmpty() == true) item { Text("✘ ${t.error}", Modifier.padding(vertical = 4.dp), style = Mono.copy(color = Pal.Red, fontSize = Small)) }
        when {
            t == null -> {}
            t.shop != null -> item { ShopPanel(t, s, onShop, onAction) }
            t.station != null -> item { StationPanel(t, now, onStation, onAction) }
            t.tab == "SHOPS" -> {
                if (t.shops?.isEmpty() == true) item { Text("no shops on the relay network", style = Mono.copy(color = Pal.Muted)) }
                items(t.shops.orEmpty()) { shop ->
                    HudPanel(shop.name.ifEmpty { shop.controller }, Modifier.padding(vertical = 3.dp).tap("shop-${shop.controller}") { onShop(shop) }) {
                        Text("${shop.owner} · ${shop.location.ifEmpty { shop.star.ifEmpty { "location hidden" } }}", style = Mono.copy(color = Pal.Muted, fontSize = Small))
                        if (shop.description.isNotEmpty()) Text(shop.description, style = Mono.copy(fontSize = Small))
                        Text("${shop.trades} trades · ${shop.stock} in stock ›", style = Mono.copy(color = Pal.Primary, fontSize = Small))
                    }
                }
            }
            t.tab == "STATIONS" -> {
                t.mine?.let { m -> item { MyJobsPanel(m, now, onAction) } }
                items(t.stations.orEmpty()) { st ->
                    HudPanel(st.name, Modifier.padding(vertical = 3.dp).tap("station-${st.slug}") { onStation(st.slug) }) {
                        Text("${st.location} · ${st.jobs} jobs ›", style = Mono.copy(color = Pal.Muted, fontSize = Small))
                        Text(st.factions.joinToString(" · ") { "${it.name} %.1f".format(it.influence) }, style = Mono.copy(fontSize = Small))
                    }
                }
            }
            else -> {
                item { Text("megastructure contributors · all time", style = Mono.copy(color = Pal.Muted)) }
                items(t.leaders.orEmpty()) { Text(it, Modifier.padding(vertical = 2.dp), style = Mono) }
                item { Text("contribute from SYSTEM, on the megastructure's body", Modifier.padding(top = 8.dp), style = Mono.copy(color = Pal.Muted, fontSize = Small)) }
            }
        }
    }
}

@Composable
private fun ShopPanel(t: TradeState, s: Snapshot, onShop: (Shop?) -> Unit, onAction: MarketAction) {
    val shop = t.shop ?: return
    val mine = s.replicants.any { r -> r.devices.any { it.code == shop.controller } }
    HudPanel(shop.name, focused = true) {
        HudButton("‹ SHOPS", "shop-back") { onShop(null) }
        Text("${shop.owner} · ${shop.location.ifEmpty { shop.star }}", style = Mono.copy(color = Pal.Muted, fontSize = Small))
        when {
            t.trades == null -> Text("◐ reading trades…", style = Mono.copy(color = Pal.Muted))
            t.trades.isEmpty() -> Text(if (t.error.isNotEmpty()) "trades need a replicant there, or a beacon or relay in its system" else "nothing for sale", style = Mono.copy(color = Pal.Muted))
        }
        t.trades.orEmpty().forEach { tr ->
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Text(tr.name, style = Mono.copy(color = Pal.Primary, fontWeight = FontWeight.Bold))
                Fact("pay", tr.pay)
                Fact("get", tr.get, Pal.Green)
                Fact("stock", "${tr.stock}/${tr.initial} · ${tr.code}")
                val label = "${tr.name} at ${shop.name}"
                if (mine) HudButton("REMOVE ›", "remove-${tr.code}") { onAction("device", "delete_trade", shop.controller, label, shop.location, mapOf("trade_code" to tr.code)) }
                else HudButton("BUY ›", "buy-${tr.code}") { onAction("device", "buy", shop.controller, label, shop.location, mapOf("trade_code" to tr.code)) }
            }
        }
    }
}

@Composable
private fun StationPanel(t: TradeState, now: Instant, onStation: (String?) -> Unit, onAction: MarketAction) {
    val d = t.station ?: return
    HudPanel(d.station.name, focused = true) {
        HudButton("‹ STATIONS", "station-back") { onStation(null) }
        Text(d.station.location, style = Mono.copy(color = Pal.Muted, fontSize = Small))
        d.station.factions.forEach { f ->
            val rep = d.reputation[f.key] ?: d.reputation[f.key.removeSuffix("s")]
            Fact(f.name, "influence %.1f".format(f.influence) + (rep?.let { " · rep %.0f".format(it) } ?: ""))
        }
        if (t.board == null) Text("◐ reading the job board…", style = Mono.copy(color = Pal.Muted))
        else if (t.board.isEmpty()) Text("the job board needs a replicant at ${d.station.location}", style = Mono.copy(color = Pal.Muted))
        t.board.orEmpty().forEach { j -> JobCard(j, now) { onAction("job", "accept_job", j.id, j.title, d.station.location, emptyMap()) } }
        if (d.contributors.isNotEmpty()) Text("contributors", Modifier.padding(top = 6.dp), style = Mono.copy(color = Pal.Muted))
        d.contributors.forEach { Text(it, style = Mono.copy(fontSize = Small)) }
    }
}

@Composable
private fun MyJobsPanel(m: com.osesantos.bobiverse.data.MyJobs, now: Instant, onAction: MarketAction) = HudPanel("MY JOB", focused = m.jobs.isNotEmpty()) {
    if (m.stats.isNotEmpty()) Text(m.stats, style = Mono.copy(color = Pal.Muted, fontSize = Small))
    m.nextAvailable?.takeIf { it.isAfter(now) }?.let { Fact("cooldown", duration(Duration.between(now, it).seconds) + " left", Pal.Orange) }
    if (m.jobs.isEmpty()) Text("no job · pick one on a station's board", style = Mono.copy(color = Pal.Muted))
    m.jobs.forEach { j ->
        JobCard(j, now, null)
        Row {
            HudButton("COMPLETE ›", "complete-${j.id}") { onAction("job", "complete_job", j.id, j.title, "", emptyMap()) }
            HudButton("ABANDON ›", "abandon-${j.id}") { onAction("job", "abandon_job", j.id, j.title, "", emptyMap()) }
        }
    }
}

@Composable
private fun JobCard(j: Job, now: Instant, onAccept: (() -> Unit)?) = Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("job-${j.id}")) {
    Text("T${j.tier} ${j.title}", style = Mono.copy(color = Pal.Primary, fontWeight = FontWeight.Bold))
    if (j.station.isNotEmpty() || j.faction.isNotEmpty()) Text(listOf(j.station, j.faction).filter { it.isNotEmpty() }.joinToString(" · "), style = Mono.copy(color = Pal.Muted, fontSize = Small))
    if (j.objectives.isNotEmpty()) Fact("do", j.objectives)
    if (j.rewards.isNotEmpty()) Fact("reward", j.rewards + if (j.reputation > 0) " · +%.0f rep".format(j.reputation) else "", Pal.Green)
    j.expires?.let { Fact("due in", if (it.isAfter(now)) duration(Duration.between(now, it).seconds) else "expired", Pal.Orange) }
        ?: if (j.deadlineHours > 0) Fact("deadline", "${j.deadlineHours}h") else Unit
    onAccept?.let { HudButton("ACCEPT ›", "accept-${j.id}", it) }
}

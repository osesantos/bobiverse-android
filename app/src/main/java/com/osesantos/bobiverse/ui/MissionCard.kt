package com.osesantos.bobiverse.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.osesantos.bobiverse.data.Catalogue
import com.osesantos.bobiverse.data.Mission
import com.osesantos.bobiverse.data.Snapshot
import com.osesantos.bobiverse.data.amounts
import com.osesantos.bobiverse.data.fitCargo
import com.osesantos.bobiverse.data.missingAt
import com.osesantos.bobiverse.data.replicantAt
import com.osesantos.bobiverse.data.richest

/** bobctl's mission card: what is needed against what is delivered and stocked there, where to find it, and the rewards. */
@Composable
fun MissionCard(m: Mission, s: Snapshot, onActions: () -> Unit) = HudPanel("★ MISSION", Modifier.testTag("mission-${m.designation}"), focused = true) {
    Text(m.title, style = Mono.copy(color = Pal.Primary, fontWeight = FontWeight.Bold))
    Text("${m.location} · tier ${m.tier}" + if (m.status.isNotEmpty()) " · ${m.status}" else "", style = Mono.copy(color = Pal.Muted, fontSize = Small))
    if (m.description.isNotEmpty()) Text(m.description, Modifier.padding(vertical = 6.dp), style = Mono)
    val here = s.localInventory[m.location].orEmpty()
    m.needs.forEach { n ->
        val got = maxOf(n.have, here[n.resource] ?: 0)
        Row(Modifier.padding(vertical = 2.dp)) {
            Text(n.resource, Modifier.width(LabelW), style = Mono.copy(color = Pal.Muted))
            Text("$got/${n.required}", style = Mono.copy(color = if (got >= n.required) Pal.Green else Pal.Orange, fontWeight = FontWeight.Bold))
        }
        if (got < n.required) richest(s.localInventory, n.resource)?.takeIf { it.first != m.location }?.let { (loc, qty) ->
            Text("most at $loc ($qty)", Modifier.padding(start = LabelW), style = Mono.copy(color = Pal.Blue, fontSize = Small))
        }
    }
    val rewards = listOfNotNull(
        m.rewardXp.takeIf { it > 0 }?.let { "+$it XP" },
        amounts(m.rewardResources).ifEmpty { null },
    ) + m.rewardItems
    if (rewards.isNotEmpty()) Fact("rewards", rewards.joinToString(" · "), Pal.Green)
    Row(Modifier.padding(top = 6.dp)) { HudButton("ACTIONS ›", "mission-actions-${m.designation}", onActions) }
}

/**
 * What moves a mission forward, as bobctl offers it: resolve (with why it is not ready yet), collect with every
 * transport prefilled with what is still missing (capped by the stock where it is and its free cargo), and deposit.
 */
fun missionMenu(cat: Catalogue, s: Snapshot, m: Mission): CmdState {
    val missing = missingAt(m, s.localInventory)
    val why = listOfNotNull(
        missing.takeIf { it.isNotEmpty() }?.let { "missing " + amounts(it) },
        "no replicant at ${m.location}".takeIf { !replicantAt(s, m.location) },
    )
    val resolve = CmdEntry(cat.find("event", "resolve"), "${m.location}/${m.designation}", m.title, note = why.joinToString(" · ").ifEmpty { "ready" })
    val transports = s.replicants.flatMap { r ->
        r.devices.flatMap { d ->
            val hold = " · cargo ${d.cargoUsed}/${d.cargoCap}"
            val label = "${d.type.replace('_', ' ')} ${d.code}"
            listOfNotNull(
                CmdEntry(cat.find("device", "collect_resources"), d.code, label, r.code, "at ${d.location}$hold", d.location, r.star,
                    mapOf("resources" to amounts(fitCargo(missing, s.localInventory[d.location].orEmpty(), d)))).takeIf { "collect_resources" in d.commands.orEmpty() },
                CmdEntry(cat.find("device", "deposit_resources"), d.code, label, r.code, "at ${d.location}$hold", d.location, r.star)
                    .takeIf { "deposit_resources" in d.commands.orEmpty() && d.cargoUsed > 0 },
            )
        }
    }
    return CmdState("Mission  ★ ${m.title} · ${m.location}", listOf(resolve) + transports)
}

/** The missions found at one body, each with its card. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MissionsSheet(location: String, missions: List<Mission>?, s: Snapshot, onClose: () -> Unit, onActions: (Mission) -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Pal.Bg) {
        Column(Modifier.fillMaxWidth().heightIn(max = 680.dp).verticalScroll(rememberScrollState()).padding(16.dp).testTag("missions")) {
            Text("EVENTS · $location", style = Mono.copy(fontWeight = FontWeight.Bold))
            when {
                missions == null -> Text("◐ reading events…", style = Mono.copy(color = Pal.Muted))
                missions.isEmpty() -> Text("no events here", style = Mono.copy(color = Pal.Muted))
            }
            missions?.forEach { m -> MissionCard(m, s) { onActions(m) } }
        }
    }
}

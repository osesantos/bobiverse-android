package com.osesantos.bobiverse.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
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
import com.osesantos.bobiverse.data.Snapshot
import com.osesantos.bobiverse.data.duration
import com.osesantos.bobiverse.data.resourceOrder
import com.osesantos.bobiverse.data.shortfall

/** BLUEPRINTS: what each device costs against the stock at the chosen replicant's printer, and print. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BlueprintsScreen(s: Snapshot, onPrint: (replicant: String, deviceType: String) -> Unit) {
    var who by rememberSaveable { mutableStateOf(s.replicants.firstOrNull()?.code.orEmpty()) }
    val r = s.replicants.firstOrNull { it.code == who } ?: s.replicants.firstOrNull()
    val stock = r?.let { s.localInventory[it.location] }.orEmpty()
    LazyColumn(Modifier.fillMaxSize().testTag("blueprints")) {
        item {
            if (s.replicants.size > 1) Row { s.replicants.forEach { rep -> HudButton(rep.name, "printer-${rep.code}") { who = rep.code } } }
            Text(
                "costs at ${r?.location?.ifEmpty { "—" } ?: "—"} · ${r?.name.orEmpty()}'s printer",
                Modifier.padding(vertical = 6.dp), style = Mono.copy(color = Pal.Muted, fontSize = Small),
            )
            if (s.blueprints.isEmpty()) Text("◐ reading blueprints…", style = Mono.copy(color = Pal.Muted))
        }
        items(s.blueprints, key = { it.deviceType }) { b -> BlueprintCard(b, stock) { r?.let { onPrint(it.code, b.deviceType) } } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BlueprintCard(b: Blueprint, stock: Map<String, Int>, onPrint: () -> Unit) {
    val missing = shortfall(b.cost, stock)
    HudPanel(b.deviceType.replace('_', ' ').uppercase(), focused = missing.isEmpty()) {
        if (b.short.isNotEmpty()) Text(b.short, style = Mono)
        FlowRow(Modifier.padding(top = 6.dp)) {
            resourceOrder(b.cost.keys).forEach { res ->
                Text("$res ${b.cost[res]}  ", style = Mono.copy(color = if (res in missing) Pal.Red else Pal.Green))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (b.printSeconds > 0) Text("prints in ${duration(b.printSeconds)}", style = Mono.copy(color = Pal.Muted, fontSize = Small))
                if (missing.isNotEmpty()) Text(
                    "missing " + resourceOrder(missing.keys).joinToString(", ") { "${missing[it]} $it" },
                    style = Mono.copy(color = Pal.Orange, fontSize = Small),
                ) else Text("✓ printable here", style = Mono.copy(color = Pal.Green, fontSize = Small, fontWeight = FontWeight.Bold))
            }
            HudButton("PRINT ›", "print-${b.deviceType}", onPrint)
        }
    }
}

/** The print command for one replicant, with the device type filled in. */
fun printMenu(cat: com.osesantos.bobiverse.data.Catalogue, s: Snapshot, replicant: String, deviceType: String): CmdState? {
    val r = s.replicants.firstOrNull { it.code == replicant } ?: return null
    val print = cat.find("replicant", "print")
    return CmdState("Print  ${deviceType.replace('_', ' ')}", listOf(CmdEntry(print, r.code, "${r.name} $replicant", r.code, r.location, r.location, r.star, mapOf("device_type" to deviceType))))
}

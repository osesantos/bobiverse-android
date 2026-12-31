package com.osesantos.bobiverse.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

fun tierColor(tier: String) = when (tier) {
    "costly" -> Pal.Orange
    "irreversible" -> Pal.Red
    else -> Pal.Green
}

/** bobctl's command popup as a bottom sheet: pick → form → review → done. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommandSheet(c: CmdState, vm: MainViewModel) {
    ModalBottomSheet(onDismissRequest = vm::closeCommands, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Pal.Bg) {
        CommandBody(c, vm::pick, vm::setArg, { vm.toReview() }, { vm.send(it) }, vm::back, vm::closeCommands) { a, p, d -> vm.stepPlace(a, p, d) }
    }
}

/** The sheet's content, split out so tests can drive it without the sheet's animation. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommandBody(
    c: CmdState,
    onPick: (CmdEntry) -> Unit,
    onArg: (String, String) -> Unit,
    onReview: () -> Unit,
    onSend: (String) -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onPlace: (String, String, Int) -> Unit = { _, _, _ -> },
) = Column(Modifier.fillMaxWidth().heightIn(max = 640.dp).verticalScroll(rememberScrollState()).padding(16.dp).testTag("command")) {
    Text(c.heading, style = Mono.copy(color = Pal.Muted))
    Spacer(Modifier.height(10.dp))
    val e = c.entry
    when (c.stage) {
        Stage.PICK -> {
            if (c.entries.isEmpty()) Text("nothing this unit can do from here yet", style = Mono.copy(color = Pal.Muted))
            c.entries.forEach { en ->
                Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onPick(en) }.padding(vertical = 10.dp).testTag("cmd-${en.spec.title}-${en.target}")) {
                    Row {
                        Text(en.spec.title, style = Mono.copy(fontWeight = FontWeight.Bold))
                        Spacer(Modifier.padding(horizontal = 4.dp))
                        Text(en.spec.tier, style = Mono.copy(color = tierColor(en.spec.tier), fontSize = Small))
                    }
                    Text(listOf(en.label, en.note).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { en.spec.summary }, style = Mono.copy(color = Pal.Muted, fontSize = Small))
                }
            }
        }
        Stage.FORM -> {
            Title(c)
            e!!.spec.args.forEach { a ->
                val opts = c.choices[a.name]
                val stepped = (if (a.kind == "site") "site" else STEP_LABELS[a.name] ?: a.name.replace('_', ' '))
                    .takeIf { opts != null && c.places[a.name] == null && a.kind != "device_list" && !(a.kind == "resource_list" && c.stock.isNotEmpty()) }
                if (stepped == null) Text(a.name + if (a.required) "" else "  (optional)", Modifier.padding(top = 10.dp, bottom = 4.dp), style = Mono.copy(color = Pal.Primary))
                val place = c.places[a.name]
                if (stepped != null) {
                    val cur = c.args[a.name].orEmpty()
                    val blank = opts!!.firstOrNull { it.value.isEmpty() }?.label?.removeSuffix(" site") ?: "—"
                    StepRow(stepped, "arg-${a.name}", cur.ifEmpty { blank }, opts.firstOrNull { it.value == cur }?.label?.takeIf { cur.isNotEmpty() && it != cur }.orEmpty()) { d ->
                        onArg(a.name, opts.map { it.value }.step(cur, d))
                    }
                } else if (place != null) PlaceRows(a.name, place, c.args[a.name].orEmpty(), onPlace)
                else if (a.kind == "resource_list" && c.stock.isNotEmpty()) StockRows(c, c.args[a.name].orEmpty()) { onArg(a.name, it) }
                else if (a.kind == "device_list" && opts != null) Checklist(opts, c.args[a.name].orEmpty()) { onArg(a.name, it) }
                else OutlinedTextField(
                    c.args[a.name].orEmpty(), { onArg(a.name, it) }, Modifier.fillMaxWidth().testTag("arg-${a.name}"), singleLine = true, textStyle = Mono,
                    placeholder = { Text(a.hint, style = Mono.copy(color = Pal.Muted)) },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Pal.Primary, unfocusedBorderColor = Pal.Border, cursorColor = Pal.Primary),
                )
            }
            Error(c.error)
            Buttons(onBack, "Review", enabled = true, onReview)
        }
        Stage.REVIEW -> {
            Title(c)
            Text("Request", style = Mono.copy(color = Pal.Muted))
            Text(c.request.toString(), Modifier.padding(vertical = 4.dp).testTag("request"), style = Mono)
            if (e!!.spec.preview) {
                Text("Dry run", Modifier.padding(top = 8.dp), style = Mono.copy(color = Pal.Muted))
                Text(c.preview.ifEmpty { if (c.busy) "◐ asking the game…" else "—" }, style = Mono.copy(color = Pal.Aqua, fontSize = Small))
            }
            var typed by remember { mutableStateOf("") }
            if (c.tier == "irreversible") OutlinedTextField(
                typed, { typed = it }, Modifier.fillMaxWidth().padding(top = 8.dp).testTag("confirm-code"), singleLine = true, textStyle = Mono,
                label = { Text("type ${e.target} to confirm", style = Mono.copy(color = Pal.Red)) },
            )
            Error(c.error)
            Buttons(onBack, if (c.busy) "◐ sending…" else "Send", enabled = c.canSend) { onSend(typed) }
        }
        Stage.DONE -> {
            Title(c)
            if (c.error.isEmpty()) Text("✔ ${e!!.spec.title} sent", style = Mono.copy(color = Pal.Green, fontWeight = FontWeight.Bold))
            Error(c.error)
            if (c.result.isNotEmpty()) Text(c.result, Modifier.padding(top = 6.dp), style = Mono.copy(fontSize = Small))
            TextButton(onClick = onClose, Modifier.testTag("close")) { Text("Close", style = Mono.copy(color = Pal.Primary)) }
        }
    }
}

@Composable
private fun Title(c: CmdState) = Column {
    val e = c.entry ?: return@Column
    Row {
        Text(e.spec.title, style = Mono.copy(fontWeight = FontWeight.Bold))
        Spacer(Modifier.padding(horizontal = 4.dp))
        Text(c.tier, style = Mono.copy(color = tierColor(c.tier), fontSize = Small))
    }
    Text(e.spec.summary, style = Mono.copy(color = Pal.Muted, fontSize = Small))
    Text("→ ${e.label}", Modifier.padding(bottom = 6.dp), style = Mono.copy(color = Pal.Muted, fontSize = Small))
}

@Composable
private fun Error(e: String) {
    if (e.isNotEmpty()) Text("✘ $e", Modifier.padding(top = 6.dp).testTag("error"), style = Mono.copy(color = Pal.Red))
}

@Composable
private fun Buttons(onBack: () -> Unit, label: String, enabled: Boolean, onGo: () -> Unit) = Row(Modifier.padding(top = 12.dp)) {
    TextButton(onClick = onBack) { Text("Back", style = Mono.copy(color = Pal.Muted)) }
    Spacer(Modifier.padding(horizontal = 8.dp))
    Button(onClick = onGo, enabled = enabled, modifier = Modifier.testTag("go"), colors = ButtonDefaults.buttonColors(containerColor = Pal.Primary, contentColor = Pal.Bg)) {
        Text(label, style = Mono.copy(color = Pal.Bg, fontWeight = FontWeight.Bold))
    }
}

/** Collect as one row per stocked resource: −/+ in tens and MAX, limited by the stock there and the free cargo. */
@Composable
private fun StockRows(c: CmdState, value: String, onChange: (String) -> Unit) = Column {
    val load = runCatching { com.osesantos.bobiverse.data.parseResources(value) }.getOrDefault(emptyMap())
    fun set(res: String, n: Int) = onChange(com.osesantos.bobiverse.data.amounts(load + (res to n.coerceIn(0, c.maxFor(res, load)))))
    com.osesantos.bobiverse.data.resourceOrder(c.stock.keys).forEach { res ->
        val n = load[res] ?: 0
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(res, Modifier.width(LabelW), style = Mono)
            Text("−", Modifier.tap("less-$res") { set(res, n - 10) }, style = Mono.copy(color = Pal.Primary, fontWeight = FontWeight.Bold))
            Text("%4d".format(n), Modifier.testTag("load-$res"), style = Mono.copy(fontWeight = FontWeight.Bold))
            Text("+", Modifier.tap("more-$res") { set(res, n + 10) }, style = Mono.copy(color = Pal.Primary, fontWeight = FontWeight.Bold))
            Text("MAX", Modifier.tap("max-$res") { set(res, Int.MAX_VALUE) }, style = Mono.copy(color = Pal.Primary, fontSize = Small))
            Text(if (c.stockNote.isEmpty()) " of ${c.stock[res]}" else " of ?", style = Mono.copy(color = Pal.Muted, fontSize = Small))
        }
    }
    if (c.stockNote.isNotEmpty()) Text("⚠ ${c.stockNote}", Modifier.padding(bottom = 6.dp).testTag("stock-note"), style = Mono.copy(color = Pal.Orange, fontSize = Small))
    val total = load.values.sum()
    Text("total $total" + if (c.free >= 0) " · ${c.free - total} free" else "", style = Mono.copy(color = Pal.Muted))
}

/** Short labels for choice args drawn as stepper rows ("resource: < carbon >"); others use their name. */
private val STEP_LABELS = mapOf("resource_type" to "resource", "replicant_code" to "replicant", "device_type" to "device")

/** One "label: < value >" row; [tag]-prev and [tag]-next step it. */
@Composable
private fun StepRow(label: String, tag: String, shown: String, note: String, onStep: (Int) -> Unit) = Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
    Text("$label:", Modifier.width(LabelW), style = Mono.copy(color = Pal.Muted))
    Text("<", Modifier.tap("$tag-prev") { onStep(-1) }, style = Mono.copy(color = Pal.Primary, fontWeight = FontWeight.Bold))
    Column(Modifier.weight(1f).testTag(tag), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
        Text(shown, style = Mono.copy(fontWeight = FontWeight.Bold))
        if (note.isNotEmpty()) Text(note, style = Mono.copy(color = Pal.Muted, fontSize = Tiny))
    }
    Text(">", Modifier.tap("$tag-next") { onStep(1) }, style = Mono.copy(color = Pal.Primary, fontWeight = FontWeight.Bold))
}

/** A place as steppers: system (galaxy only), location, and lagrange when the location is a planet. */
@Composable
private fun PlaceRows(arg: String, p: PlacePick, value: String, onStep: (String, String, Int) -> Unit) = Column {
    val (loc, lag) = splitPlace(value)
    @Composable
    fun row(part: String, shown: String, note: String) = StepRow(part, "place-$arg-$part", shown, note) { onStep(arg, part, it) }
    if (p.galaxy) row("system", p.system, p.systems.firstOrNull { it.value == p.system }?.label?.takeIf { it != p.system }.orEmpty())
    if (p.locations.isEmpty()) Text("◐ loading locations…", style = Mono.copy(color = Pal.Muted, fontSize = Small))
    else row("location", loc, p.locations.firstOrNull { it.value == loc }?.label?.takeIf { it != loc }.orEmpty())
    if (p.onPlanet(loc)) row("lagrange", lag.ifEmpty { "—" }, LAGRANGE_NOTES[lag] ?: "salvage site")
}

/** adopt/release: a tickable row per device; the value is the ticked codes. */
@Composable
private fun Checklist(opts: List<Choice>, value: String, onChange: (String) -> Unit) = Column {
    val ticked = value.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    if (opts.isEmpty()) Text("no devices to choose here", style = Mono.copy(color = Pal.Muted))
    opts.forEach { o ->
        val on = o.value in ticked
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable {
                onChange(opts.map { it.value }.filter { if (it == o.value) !on else it in ticked }.joinToString(", "))
            }.testTag("check-${o.value}"),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            Text(if (on) "[x] " else "[ ] ", style = Mono.copy(color = if (on) Pal.Green else Pal.Muted, fontWeight = FontWeight.Bold))
            Column {
                Text(o.value, style = Mono.copy(fontWeight = FontWeight.Bold))
                Text(o.label, style = Mono.copy(color = Pal.Muted, fontSize = Small))
            }
        }
    }
}

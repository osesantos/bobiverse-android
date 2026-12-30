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
        CommandBody(c, vm::pick, vm::setArg, { vm.toReview() }, { vm.send(it) }, vm::back, vm::closeCommands)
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
                Text(a.name + if (a.required) "" else "  (optional)", Modifier.padding(top = 10.dp, bottom = 4.dp), style = Mono.copy(color = Pal.Primary))
                val opts = c.choices[a.name]
                if (opts != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    opts.forEach { o ->
                        val on = c.args[a.name].orEmpty() == o.value
                        Column(
                            Modifier.border(1.dp, if (on) Pal.Primary else Pal.Border, RoundedCornerShape(6.dp)).clickable { onArg(a.name, o.value) }
                                .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp).testTag("choice-${a.name}-${o.value}"),
                        ) {
                            Text(o.value.ifEmpty { o.label }, style = Mono.copy(color = if (on) Pal.Primary else Pal.Fg, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal))
                            if (o.value.isNotEmpty() && o.label != o.value) Text(o.label, style = Mono.copy(color = Pal.Muted, fontSize = Tiny))
                        }
                    }
                } else OutlinedTextField(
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

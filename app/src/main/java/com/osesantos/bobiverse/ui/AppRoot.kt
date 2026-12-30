package com.osesantos.bobiverse.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.osesantos.bobiverse.data.AlertKind
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class Station(val label: String) { BRIDGE("BRIDGE"), FLEET("FLEET"), SYSTEM("SYSTEM"), STARMAP("STARMAP"), COMMS("COMMS"), BLUEPRINTS("BLUEPRINTS"), GALAXY("GALAXY") }

/** The clock the screens animate by: ticks every second while shown. */
@Composable
fun rememberNow(): Instant = produceState(Instant.now()) {
    while (true) {
        delay(1_000)
        value = Instant.now()
    }
}.value

@Composable
fun AppRoot(
    state: UiState,
    vm: MainViewModel,
    now: Instant = rememberNow(),
    notifications: Boolean = false,
    onNotifications: (Boolean) -> Unit = {},
) {
    Box(Modifier.fillMaxSize().background(Pal.Bg).safeDrawingPadding()) {
        if (!state.hasToken) {
            TokenScreen(state, vm::saveToken)
            return@Box
        }
        var station by rememberSaveable { mutableStateOf(Station.BRIDGE) }
        androidx.compose.runtime.LaunchedEffect(state.goTo) {
            Station.entries.firstOrNull { it.name == state.goTo }?.let { station = it }
            if (state.goTo.isNotEmpty()) vm.wentTo()
        }
        Column(Modifier.fillMaxSize()) {
            TitleBar(state, now)
            StationBar(station) {
                station = it
                vm.closeSystem()
                // SYSTEM goes straight to the system your first replicant is in; back lists the others.
                if (it == Station.SYSTEM) yourSystems(state.snapshot).firstOrNull()?.let { (star, _) -> vm.openSystem(star) }
            }
            Box(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                val sys = state.system
                if (sys != null) {
                    BackHandler(onBack = vm::closeSystem)
                    SystemScreen(
                        sys, state.snapshot, now, vm::closeSystem, { vm.refreshSystem() }, { vm.openMissions(it) },
                        { d, owner -> vm.openCommands(nearbyMenu(vm.catalogue, state.snapshot, d, owner)) },
                        onContribute = { loc, codes -> vm.openCommands(marketMenu(vm.catalogue, state.snapshot, "location", "contribute", loc, "megastructure $loc", loc, mapOf("devices" to codes))) },
                    ) { body, unscanned ->
                        vm.openCommands(travelMenu(vm.catalogue, state.snapshot, body, scanStar = if (unscanned) sys.star else ""))
                    }
                } else when (station) {
                    Station.BRIDGE -> BridgeScreen(state, now, vm::signOut, notifications, onNotifications)
                    Station.FLEET -> FleetScreen(
                        state.snapshot, now,
                        onReplicant = { vm.openCommands(replicantMenu(vm.catalogue, state.snapshot, it)) },
                        onDevice = { vm.openCommands(deviceMenu(vm.catalogue, state.snapshot, it)) },
                        onInfo = vm::openDevice,
                    )
                    Station.SYSTEM -> YourSystems(state.snapshot, vm::openSystem)
                    Station.STARMAP -> StarmapScreen(state.snapshot, now, vm::openSystem) { star, dist ->
                        vm.openCommands(travelMenu(vm.catalogue, state.snapshot, star, dist))
                    }
                    Station.COMMS -> CommsScreen(
                        state.snapshot, state.inbox, { vm.loadInbox(it) }, { vm.loadInbox(unreadOnly = it) },
                        { vm.openCommands(missionMenu(vm.catalogue, state.snapshot, it)) }, state.older, { vm.loadOlder() }, { vm.markRead(it) },
                        state.bobnet, { vm.openBobnet(it) }, { c, t -> vm.say(c, t) },
                    )
                    Station.BLUEPRINTS -> BlueprintsScreen(state.snapshot) { rep, type -> vm.openCommands(printMenu(vm.catalogue, state.snapshot, rep, type)) }
                    Station.GALAXY -> {
                        androidx.compose.runtime.LaunchedEffect(Unit) { if (state.trade == null) vm.openTrade() }
                        TradeScreen(
                            state.trade, state.snapshot, now, { vm.openTrade(it) }, { vm.openShop(it) }, { vm.openStation(it) },
                            social = Social({ vm.openSimTop(it) }, { vm.searchPeople(it) }, { vm.openPerson(it) }),
                        ) { scope, name, target, label, loc, prefill ->
                            vm.openCommands(marketMenu(vm.catalogue, state.snapshot, scope, name, target, label, loc, prefill))
                        }
                    }
                }
            }
        }
        state.device?.let { view ->
            val owner = state.snapshot.replicants.firstOrNull { r -> r.devices.any { it.code == view.code } }
            owner?.devices?.first { it.code == view.code }?.let { d ->
                DevicePopup(view, d, "${owner.name} · ${owner.star.ifEmpty { owner.from }}", vm.catalogue, now, vm, state.snapshot.blueprints.firstOrNull { it.deviceType == d.type }) {
                    vm.closeDevice()
                    vm.openCommands(deviceMenu(vm.catalogue, state.snapshot, d.code))
                }
            }
        }
        state.missions?.let { (loc, list) ->
            MissionsSheet(loc, list, state.snapshot, vm::closeMissions) { m ->
                vm.closeMissions()
                vm.openCommands(missionMenu(vm.catalogue, state.snapshot, m))
            }
        }
        state.cmd?.let { CommandSheet(it, vm) }
        if (state.flash.isNotEmpty()) {
            androidx.compose.runtime.LaunchedEffect(state.flash) {
                delay(3_000)
                vm.clearFlash()
            }
            Text(
                "✔ ${state.flash}", Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp).background(Pal.Panel, RoundedCornerShape(6.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp).testTag("flash"),
                style = Mono.copy(color = Pal.Green),
            )
        }
        state.banner?.let { a ->
            Row(
                Modifier.align(Alignment.TopCenter).padding(top = 104.dp, start = 12.dp, end = 12.dp).fillMaxWidth()
                    .background(Pal.Panel, RoundedCornerShape(8.dp)).border(1.dp, kindColor(a.kind), RoundedCornerShape(8.dp))
                    .clickable(onClick = vm::dismissBanner).padding(12.dp).testTag("banner"),
            ) {
                Text("⚠ ${a.kind.label.uppercase()}  ", style = Mono.copy(color = kindColor(a.kind), fontWeight = FontWeight.Bold))
                Text(a.text, style = Mono)
            }
        }
    }
}

fun kindColor(k: AlertKind) = when (k) {
    AlertKind.IMPACT, AlertKind.DEVICE -> Pal.Red
    AlertKind.DEPLETED -> Pal.Orange
    AlertKind.MISSION -> Pal.Primary
    AlertKind.ARRIVED -> Pal.Blue
    AlertKind.MESSAGE -> Pal.Purple
}

@Composable
private fun TitleBar(state: UiState, now: Instant) {
    val sync = state.snapshot.sync
    val stardate = "%d.%03d · %s".format(now.atZone(ZoneId.systemDefault()).year, now.atZone(ZoneId.systemDefault()).dayOfYear, DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault()).format(now))
    Row(Modifier.fillMaxWidth().background(Pal.Panel).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("⬢ BOB-NET", style = Mono.copy(color = Pal.Primary, fontWeight = FontWeight.Bold))
        Spacer(Modifier.weight(1f))
        Text(stardate, style = Mono.copy(color = Pal.Muted, fontSize = Tiny))
        Spacer(Modifier.padding(horizontal = 6.dp))
        val (glyph, color) = when {
            sync.rateLimited -> "◌ PAUSED" to Pal.Orange
            sync.connected -> "◉ LINK" to Pal.Green
            else -> "◎ LINK" to Pal.Red
        }
        Text(glyph, style = Mono.copy(color = color, fontSize = Tiny))
        if (sync.unread > 0) Text("  ✉ ${sync.unread}", style = Mono.copy(color = Pal.Purple, fontSize = Tiny))
        if (state.alerts.isNotEmpty()) Text("  ⚠ ${state.alerts.size}", style = Mono.copy(color = Pal.Red, fontSize = Tiny))
    }
}

@Composable
private fun StationBar(current: Station, onPick: (Station) -> Unit) {
    Row(Modifier.fillMaxWidth().background(Pal.Panel).horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        Station.entries.forEachIndexed { i, s ->
            val on = s == current
            Text(
                "${i + 1} ${s.label}",
                Modifier.tap("tab-${s.name}") { onPick(s) }.padding(horizontal = 8.dp, vertical = 6.dp),
                style = Mono.copy(color = if (on) Pal.Bg else Pal.Muted, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, fontSize = Small)
                    .let { if (on) it.copy(background = Pal.Primary) else it },
            )
        }
    }
}

@Composable
private fun TokenScreen(state: UiState, onSave: (String) -> Unit) {
    var token by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text("⬢ BOB-NET COMMAND", style = Mono.copy(color = Pal.Primary, fontSize = 20.sp, fontWeight = FontWeight.Bold))
        Spacer(Modifier.height(8.dp))
        Text("Paste your Replicant Space API key. It is encrypted with a key held by the Android Keystore and never leaves this phone except to talk to the game.", style = Mono.copy(color = Pal.Muted))
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            token, { token = it }, Modifier.fillMaxWidth().testTag("token"), singleLine = true,
            label = { Text("API key", style = Mono.copy(color = Pal.Muted)) }, visualTransformation = PasswordVisualTransformation(), textStyle = Mono,
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Pal.Primary, unfocusedBorderColor = Pal.Border, cursorColor = Pal.Primary),
        )
        if (state.tokenError.isNotEmpty()) Text("✘ ${state.tokenError}", Modifier.padding(top = 8.dp), style = Mono.copy(color = Pal.Red))
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { onSave(token) }, enabled = token.isNotBlank() && !state.checking,
            colors = ButtonDefaults.buttonColors(containerColor = Pal.Primary, contentColor = Pal.Bg),
        ) { Text(if (state.checking) "◐ checking…" else "Connect", style = Mono.copy(color = Pal.Bg, fontWeight = FontWeight.Bold)) }
    }
}

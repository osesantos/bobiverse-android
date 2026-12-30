package com.osesantos.bobiverse.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.osesantos.bobiverse.data.Catalogue
import com.osesantos.bobiverse.data.Device
import com.osesantos.bobiverse.data.DeviceDetail
import com.osesantos.bobiverse.data.Network
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class InfraTest {
    @get:Rule
    val compose = createComposeRule()

    private val cat = Catalogue.parse(File("src/main/assets/commands.json").readText())

    @Test
    fun eachTypeGetsItsOwnTabs() {
        assertEquals(listOf("DETAILS", "LOGS", "NETWORK"), tabsFor(Device("R", "ftl_relay", features = listOf("relay"))))
        assertEquals(listOf("DETAILS", "LOGS", "TRAFFIC"), tabsFor(Device("B", "ftl_beacon")))
        assertEquals(listOf("DETAILS", "LOGS", "RESEARCH"), tabsFor(Device("I", "replicant_interface")))
        assertEquals(listOf("DETAILS", "LOGS"), tabsFor(Device("M", "mining_drone")))
    }

    @Test
    fun detailsShowTheQueueAndTheHubsGrace() {
        val v = DeviceView("AF01", detail = DeviceDetail(queue = listOf("device type mining_drone · quantity 2"), queueSize = 1, graceSeconds = 3_600))
        compose.setContent { BobTheme { DeviceBody(v, Device("AF01", "autofactory"), "Tom-1", cat, Instant.now(), {}, {}, {}) } }
        compose.onNodeWithText("1 waiting").assertExists()
        compose.onNodeWithText("0 · device type mining_drone · quantity 2").assertExists()
        compose.onNodeWithText("1h").assertExists()
    }

    @Test
    fun aRelayShowsItsNetwork() {
        var asked = ""
        val v = DeviceView("R1", tab = "NETWORK", network = Network("relaying", 7.5, listOf(Triple("R2", "KENUEL", 1.4))))
        compose.setContent { BobTheme { DeviceBody(v, Device("R1", "ftl_relay", features = listOf("relay")), "Tom-1", cat, Instant.now(), {}, {}, {}, onShowTab = { asked = it }) } }
        compose.onNodeWithText("R2 · 1.4 ly").assertExists()
        compose.onNodeWithTag("tab-network").performClick()
        assertEquals("NETWORK", asked)
    }

    @Test
    fun nearbyInterfacesAndLockersOpenTheirCommands() {
        val snap = com.osesantos.bobiverse.data.Snapshot(replicants = listOf(com.osesantos.bobiverse.data.Replicant("R", "Tom-1", star = "MIRFAKA", location = "MIRFAKA-OBJ-1")))
        val iface = Device("IF01", "replicant_interface", location = "MIRFAKA-OBJ-1")
        val menu = nearbyMenu(cat, snap, iface, "Bill")
        assertEquals(listOf("research", "upload", "simulate", "abandon_simulation"), menu.entries.map { it.spec.name })
        assertEquals("IF01", menu.entries[0].target)
        assertEquals("irreversible", menu.entries[0].spec.tier)
        assertEquals(listOf("retrieve"), nearbyMenu(cat, snap, Device("L1", "equipment_locker"), "").entries.map { it.spec.name })
        val picked = mutableListOf<String>()
        val sys = SystemState("MIRFAKA", loading = false, system = com.osesantos.bobiverse.data.StarSystem("MIRFAKA"),
            nearby = listOf(iface to "Bill", Device("X9", "mining_drone", location = "MIRFAKA-1") to "Ann"))
        compose.setContent { BobTheme { SystemScreen(sys, snap, Instant.now(), onBack = {}, onNearby = { d, _ -> picked += d.code }) } }
        compose.onNodeWithTag("nearby-IF01").performClick()
        compose.onNodeWithTag("nearby-X9").performClick()
        assertEquals("only devices with something to do here open a menu", listOf("IF01"), picked)
    }

    @Test
    fun relaysListTheirSystemsDevicesAndSystemOpensYourStars() {
        val snap = com.osesantos.bobiverse.data.Snapshot(replicants = listOf(com.osesantos.bobiverse.data.Replicant("R", "Tom-1", star = "HELKLEUS", location = "HELKLEUS-1",
            devices = listOf(Device("RL1", "ftl_relay", location = "MUROPE-2-L4"), Device("MD1", "mining_drone", location = "MUROPE-BELT-1"), Device("H1", "transport_hauler", location = "HELKLEUS-1")))))
        assertEquals(listOf("RL1" to listOf("MD1")), relayed(snap).map { (r, ds) -> r.code to ds.map { it.code } })
        assertEquals(listOf("HELKLEUS" to "Tom-1 · 1 device", "MUROPE" to "2 devices"), yourSystems(snap))
        var opened = ""
        compose.setContent { BobTheme { FleetScreen(snap, Instant.now(), onInfo = { opened = it }) } }
        compose.onNodeWithTag("relay-RL1").performClick()
        compose.onNodeWithText("mining drone", substring = true).performClick()
        assertEquals("MD1", opened)
    }

    @Test
    fun theHostVesselOffersItsOwnDeviceCommandsToo() {
        val host = Device("V1", "heaven_vessel", location = "HELKLEUS-BELT-1", host = true, commands = listOf("travel", "start_mining", "deploy"))
        val snap = com.osesantos.bobiverse.data.Snapshot(replicants = listOf(com.osesantos.bobiverse.data.Replicant("R", "Tom-1", star = "HELKLEUS", location = "HELKLEUS-BELT-1", devices = listOf(host))))
        val menu = replicantMenu(cat, snap, "R")!!
        val mining = menu.entries.single { it.spec.name == "start_mining" }
        assertEquals("V1", mining.target)
        assertEquals("one travel: the replicant's", 1, menu.entries.count { it.spec.name == "travel" })
        assertEquals("R", menu.entries.single { it.spec.name == "travel" }.target)
        assertEquals(menu.entries.map { it.spec.name }, deviceMenu(cat, snap, "V1")!!.entries.map { it.spec.name })
    }

    @Test
    fun aStowedRelayIsListedWithWhatItNeeds() {
        val stowed = Device("RL9", "ftl_relay", status = "stowed")
        val snap = com.osesantos.bobiverse.data.Snapshot(replicants = listOf(com.osesantos.bobiverse.data.Replicant("R", "Tom-1", devices = listOf(stowed))))
        assertEquals(listOf("RL9"), relayed(snap).map { it.first.code })
        assertEquals("stowed · travel to a planet's L4 or L5, deploy, then activate", relayHint(stowed))
        assertEquals("deployed · activate it to start relaying", relayHint(Device("R", "ftl_relay", location = "X-4-L4", status = "idle")))
        assertEquals(null, relayHint(Device("R", "ftl_relay", location = "X-4-L4", status = "relaying")))
    }
}

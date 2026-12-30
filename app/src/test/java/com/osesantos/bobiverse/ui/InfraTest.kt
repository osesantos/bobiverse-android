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
}

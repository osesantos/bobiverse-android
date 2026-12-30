package com.osesantos.bobiverse.ui

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.osesantos.bobiverse.data.Activity
import com.osesantos.bobiverse.data.Catalogue
import com.osesantos.bobiverse.data.Device
import com.osesantos.bobiverse.data.Replicant
import com.osesantos.bobiverse.data.Snapshot
import com.osesantos.bobiverse.data.json
import com.osesantos.bobiverse.data.logEvent
import com.osesantos.bobiverse.data.obj
import com.osesantos.bobiverse.data.objs
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class DevicePopupTest {
    @get:Rule
    val compose = createComposeRule()

    private val cat = Catalogue.parse(File("src/main/assets/commands.json").readText())
    private val now = Instant.parse("2026-12-29T15:00:00Z")
    private val drone = Device(
        "BD4C4ADB", "transport_hauler", location = "CORJORYX-1", capacity = 0.92, cargoUsed = 57, cargoCap = 80,
        features = listOf("cruise", "transport"), commands = listOf("collect_resources", "travel", "recall"), tags = listOf("taxi"),
        description = "Hauls cargo between locations.", manager = "F36948C7",
    )
    private val miner = Device("08115975", "mining_drone", activity = Activity.MINING, resource = "silicates", mined = 42, commands = listOf("retarget"))

    @Test
    fun detailsShowWhatBobctlShows() {
        compose.setContent { BobTheme { DeviceBody(DeviceView("BD4C4ADB"), drone, "Tom-1 · CORJORYX", cat, now, {}, {}, {}) } }
        compose.onNodeWithText("transport hauler BD4C4ADB").assertExists()
        compose.onNodeWithText("  57/80").assertExists()
        compose.onNodeWithText("↳ F36948C7").assertExists()
        compose.onNodeWithText("travel  ").assertExists()
        compose.onNodeWithText("taxi  ").assertExists()
        compose.onNodeWithText("Hauls cargo between locations.").assertExists()
    }

    @Test
    fun aMinerShowsWhatItMinedThisRun() {
        compose.setContent { BobTheme { DeviceBody(DeviceView("08115975"), miner, "Tom-1", cat, now, {}, {}, {}) } }
        compose.onNodeWithText("silicates · 42 mined this run").assertExists()
    }

    @Test
    fun theLogsTabShowsTheDevicesLatestEntries() {
        val logs = json.parseToJsonElement(File("src/test/resources/fixtures/docs-logs.json").readText()).obj().objs("events").map(::logEvent)
        assertEquals("125836", logs[0].id)
        assertEquals("Arrived at object MUROPE-OBJ-1", logs[0].summary)
        assertEquals("device_cruise_arrived", logs[0].name)
        var tab: Boolean? = null
        compose.setContent { BobTheme { DeviceBody(DeviceView("8F748260", logsTab = true, logs = logs), drone, "Tom-1", cat, now, { tab = it }, {}, {}) } }
        compose.onNodeWithText("2 latest entries").assertExists()
        compose.onNodeWithText("Arrived at object MUROPE-OBJ-1").assertExists()
        compose.onNodeWithTag("tab-details").performClick()
        assertEquals(false, tab)
    }

    @Test
    fun tappingARowOpensTheDeviceAndDotsOpenItsCommands() {
        val opened = mutableListOf<String>()
        val snap = Snapshot(replicants = listOf(Replicant("R", "Tom-1", devices = listOf(drone))))
        compose.setContent { BobTheme { FleetScreen(snap, now, onDevice = { opened += "cmd:$it" }, onInfo = { opened += "info:$it" }) } }
        compose.onNodeWithText("BD4C4ADB").performClick()
        compose.onNodeWithTag("device-actions-BD4C4ADB").performClick()
        assertEquals(listOf("info:BD4C4ADB", "cmd:BD4C4ADB"), opened)
    }

    @Test
    fun everythingTappableIsAtLeastFortyEightDp() {
        val snap = Snapshot(replicants = listOf(Replicant("R", "Tom-1", devices = listOf(drone))))
        compose.setContent { BobTheme { FleetScreen(snap, now) } }
        for (tag in listOf("device-actions-BD4C4ADB", "vessel-R")) {
            compose.onNodeWithTag(tag).assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        }
    }

    @Test
    fun popupButtonsAndTabsAreAtLeastFortyEightDp() {
        compose.setContent { BobTheme { DeviceBody(DeviceView("BD4C4ADB"), drone, "Tom-1", cat, now, {}, {}, {}) } }
        for (tag in listOf("tab-details", "tab-logs", "device-actions")) {
            compose.onNodeWithTag(tag).assertHeightIsAtLeast(48.dp)
        }
    }
}

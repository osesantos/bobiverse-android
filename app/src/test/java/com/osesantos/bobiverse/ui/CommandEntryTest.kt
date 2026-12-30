package com.osesantos.bobiverse.ui

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.osesantos.bobiverse.data.Body
import com.osesantos.bobiverse.data.BodyKind
import com.osesantos.bobiverse.data.Catalogue
import com.osesantos.bobiverse.data.Device
import com.osesantos.bobiverse.data.Replicant
import com.osesantos.bobiverse.data.Snapshot
import com.osesantos.bobiverse.data.Star
import com.osesantos.bobiverse.data.StarSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class CommandEntryTest {
    @get:Rule
    val compose = createComposeRule()

    private val cat = Catalogue.parse(File("src/main/assets/commands.json").readText())
    private val now = Instant.parse("2026-12-29T15:00:00Z")
    private val snap = Snapshot(
        replicants = listOf(
            Replicant(
                "46B758F7", "Tom-1", star = "SOL", location = "SOL-BELT-1",
                devices = listOf(
                    Device("36D4711F", "heaven_vessel", host = true),
                    Device("08115975", "mining_drone", location = "SOL-BELT-1", commands = listOf("travel", "retarget", "stow")),
                    Device("BD4C4ADB", "cargo_freighter", location = "SOL-4", features = listOf("cruise", "surge"), commands = listOf("travel")),
                ),
            ),
        ),
        stars = listOf(Star("SOL", 0.1, 0.5, visited = true, explored = true), Star("KENUEL", 0.3, 0.8, 1.2, 0.5)),
    )

    @Test
    fun fleetActionsOpenTheUnitsCommands() {
        val opened = mutableListOf<String>()
        compose.setContent { BobTheme { FleetScreen(snap, now, onReplicant = { opened += "R:$it" }, onDevice = { opened += "D:$it" }) } }
        compose.onNodeWithTag("device-actions-08115975").performClick()
        compose.onNodeWithTag("vessel-46B758F7").performClick()
        assertEquals(listOf("D:08115975", "R:46B758F7"), opened)
        val menu = deviceMenu(cat, snap, "08115975")!!
        assertEquals("only what available_commands lists", listOf("stow", "retarget", "travel"), menu.entries.map { it.spec.name })
    }

    @Test
    fun travelToAnotherStarOffersTheVesselAndSurgeCapableDevicesOnly() {
        var asked = ""
        compose.setContent { BobTheme { StarmapScreen(snap, now, onOpenSystem = {}) { star, dist -> asked = "$star $dist" } } }
        compose.onNodeWithText(" KENUEL").performClick()
        compose.onNodeWithTag("travel-KENUEL").performClick()
        assertEquals("KENUEL 1.3 ly", asked)
        val menu = travelMenu(cat, snap, "KENUEL", "1.3 ly")
        assertEquals(listOf("46B758F7", "BD4C4ADB"), menu.entries.map { it.target })
        assertTrue(menu.entries.all { it.prefill["destination"] == "KENUEL" })
        assertEquals("Destination  KENUEL · 1.3 ly", menu.heading)
    }

    @Test
    fun travelInsideTheSystemAlsoOffersDronesAndAScanWhenUnscanned() {
        var asked = ""
        val sys = SystemState("SOL", loading = false, system = StarSystem("SOL", scanned = false, bodies = listOf(Body("SOL-4", BodyKind.PLANET, "rocky", 1.5))))
        compose.setContent { BobTheme { SystemScreen(sys, snap, now, onBack = {}) { body, unscanned -> asked = "$body $unscanned" } } }
        compose.onNodeWithTag("travel-SOL-4").performClick()
        assertEquals("SOL-4 true", asked)
        val menu = travelMenu(cat, snap, "SOL-4", scanStar = "SOL")
        assertEquals(listOf("travel", "travel", "travel", "scan"), menu.entries.map { it.spec.name })
        assertTrue("08115975" in menu.entries.map { it.target })
    }

    @Test
    fun aCostlyCommandCannotBeSentBeforeItsDryRun() {
        val entry = travelMenu(cat, snap, "KENUEL").entries.first()
        val reviewed = CmdState("h", listOf(entry), entry = entry, args = entry.prefill).review()
        var sent = false
        compose.setContent { BobTheme { CommandBody(reviewed, {}, { _, _ -> }, {}, { sent = true }, {}, {}) } }
        compose.onNodeWithTag("request").assertExists()
        compose.onNodeWithTag("go").assertIsNotEnabled()
        compose.onNodeWithTag("go").performClick()
        assertTrue("no send before the dry run", !sent)
    }

    @Test
    fun aReviewedSafeCommandCanBeSent() {
        val entry = deviceMenu(cat, snap, "08115975")!!.entries.first { it.spec.name == "stow" }
        val reviewed = CmdState("h", listOf(entry), entry = entry).review()
        var sent = false
        compose.setContent { BobTheme { CommandBody(reviewed, {}, { _, _ -> }, {}, { sent = true }, {}, {}) } }
        compose.onNodeWithText("POST /v1/devices/08115975 {\"command\": \"stow\"}").assertExists()
        compose.onNodeWithTag("go").assertIsEnabled().performClick()
        assertTrue(sent)
    }
}

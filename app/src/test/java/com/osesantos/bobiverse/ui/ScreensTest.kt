package com.osesantos.bobiverse.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.osesantos.bobiverse.data.Activity
import com.osesantos.bobiverse.data.Device
import com.osesantos.bobiverse.data.Event
import com.osesantos.bobiverse.data.Replicant
import com.osesantos.bobiverse.data.Snapshot
import com.osesantos.bobiverse.data.Star
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class ScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val now = Instant.parse("2026-12-29T15:00:00Z")
    private val snap = Snapshot(
        replicants = listOf(
            Replicant(
                "46B758F7", "Tom-1", star = "SOL", location = "SOL-BELT-1",
                devices = listOf(
                    Device("36D4711F", "heaven_vessel", host = true, capacity = 0.92),
                    Device("08115975", "mining_drone", capacity = 0.42, activity = Activity.MINING, resource = "carbon", manager = "F36948C7"),
                    Device("B448D4AC", "maintenance_drone", activity = Activity.REPAIRING, resource = "→ 36D4711F", directiveName = "patrol"),
                ),
            ),
        ),
        stars = listOf(Star("FAR", 0.9, 0.2, 9.0, 0.0, explored = true), Star("SOL", 0.1, 0.5, visited = true, explored = true), Star("KENUEL", 0.3, 0.8, 1.2, 0.5)),
        events = listOf(Event("1", "travel.arrived", category = "travel", summary = "arrived at KENUEL from HELKLEUS", fields = listOf("origin" to "HELKLEUS"))),
    )

    @Test
    fun fleetShowsEachDevicesHullActivityAndDirective() {
        compose.setContent { BobTheme { FleetScreen(snap, now) } }
        compose.onNodeWithText("08115975").assertIsDisplayed()
        compose.onNodeWithText(" 42%", substring = true).assertIsDisplayed()
        compose.onNodeWithText("carbon · ↳ F36948C7").assertIsDisplayed()
        compose.onNodeWithText("→ 36D4711F · patrol").assertIsDisplayed()
        compose.onNodeWithText("⬢ host").assertIsDisplayed()
    }

    @Test
    fun starmapListsStarsNearestFirstAndOpensExploredOnes() {
        var opened = ""
        compose.setContent { BobTheme { StarmapScreen(snap, now, onOpenSystem = { opened = it }) } }
        compose.onNodeWithText("   1.3 ly").assertIsDisplayed()
        compose.onNodeWithText(" KENUEL").performClick()
        compose.onNodeWithText("uncharted · scan it when you arrive", substring = true).assertIsDisplayed()
        compose.onNodeWithText(" FAR").performClick()
        compose.onNodeWithTag("open-FAR").performClick()
        check(opened == "FAR") { "explored stars should open their system, got $opened" }
    }

    @Test
    fun commsOpensAnEventsDetails() {
        compose.setContent { BobTheme { CommsScreen(snap) } }
        compose.onNodeWithText("arrived at KENUEL from HELKLEUS").performClick()
        compose.onNodeWithText(" TRANSMISSION ").assertIsDisplayed()
        compose.onNodeWithText("HELKLEUS").assertIsDisplayed()
    }

    @Test
    fun openingAnUnreadMessageMarksItRead() {
        val read = mutableListOf<Long>()
        val inbox = InboxState(listOf(com.osesantos.bobiverse.data.Message(7, "new", "body", read = false), com.osesantos.bobiverse.data.Message(6, "old", "seen", read = true)), loading = false)
        compose.setContent { BobTheme { CommsScreen(snap, inbox, onRead = { read += it }) } }
        compose.onNodeWithTag("comms-inbox").performClick()
        compose.onNodeWithTag("message-7").performClick()
        compose.onNodeWithTag("message-6").performClick()
        check(read == listOf(7L)) { "only the unread one is marked, got $read" }
    }

    @Test
    fun bridgeHasTheBackgroundAlertsSwitch() {
        val toggled = mutableListOf<Boolean>()
        compose.setContent { BobTheme { BridgeScreen(UiState(hasToken = true, snapshot = snap), now, {}, notifications = true) { toggled += it } } }
        compose.onNodeWithTag("bridge").performScrollToNode(androidx.compose.ui.test.hasTestTag("notifications-switch"))
        compose.onNodeWithText("checks every 15 min while closed").assertExists()
        compose.onNodeWithTag("notifications-switch").performClick()
        check(toggled == listOf(false)) { "the switch should turn it off, got $toggled" }
    }

    @Test
    fun anUnreadMessageOlderThanThePageIsPointedTo() {
        var unreadOnly: Boolean? = null
        val inbox = InboxState(listOf(com.osesantos.bobiverse.data.Message(6, "old", "seen", read = true)), loading = false)
        val withCount = snap.copy(sync = snap.sync.copy(unread = 1))
        compose.setContent { BobTheme { CommsScreen(withCount, inbox, onUnreadOnly = { unreadOnly = it }) } }
        compose.onNodeWithTag("comms-inbox").performClick()
        compose.onNodeWithTag("unread-hint").assertExists()
        compose.onNodeWithTag("inbox-unread").performClick()
        check(unreadOnly == true) { "UNREAD should ask for unread messages only" }
    }
}

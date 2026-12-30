package com.osesantos.bobiverse.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.osesantos.bobiverse.data.Blueprint
import com.osesantos.bobiverse.data.Catalogue
import com.osesantos.bobiverse.data.Device
import com.osesantos.bobiverse.data.Replicant
import com.osesantos.bobiverse.data.Snapshot
import com.osesantos.bobiverse.data.build
import com.osesantos.bobiverse.data.buildPreview
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class BlueprintsTest {
    @get:Rule
    val compose = createComposeRule()

    private val cat = Catalogue.parse(File("src/main/assets/commands.json").readText())
    private val snap = Snapshot(
        replicants = listOf(Replicant("46B758F7", "Tom-1", star = "SOL", location = "SOL-BELT-1")),
        localInventory = mapOf("SOL-BELT-1" to mapOf("carbon" to 30, "structural" to 80)),
        blueprints = listOf(
            Blueprint("mining_drone", short = "Mines a belt.", printSeconds = 600, cost = mapOf("carbon" to 25, "structural" to 100)),
            Blueprint("survey_drone", printSeconds = 300, cost = mapOf("carbon" to 10)),
        ),
    )

    @Test
    fun costsAreCheckedAgainstTheStockAtThePrinter() {
        compose.setContent { BobTheme { BlueprintsScreen(snap) { _, _ -> } } }
        compose.onNodeWithText("costs at SOL-BELT-1 · Tom-1's printer").assertExists()
        compose.onNodeWithText("missing 20 structural").assertExists()
        compose.onNodeWithText("prints in 10m").assertExists()
    }

    @Test
    fun printOpensThePrintCommandWithTheTypeFilledIn() {
        var asked = ""
        compose.setContent { BobTheme { BlueprintsScreen(snap) { r, t -> asked = "$r $t" } } }
        compose.onNodeWithTag("print-survey_drone").performClick()
        assertEquals("46B758F7 survey_drone", asked)
        val menu = printMenu(cat, snap, "46B758F7", "survey_drone")!!
        val req = menu.entries.single().let { it.spec.buildPreview(it.target, it.prefill) ?: it.spec.build(it.target, it.prefill) }
        assertEquals("/v1/replicants/46B758F7/print", req.path)
        assertEquals("survey_drone", req.body["device_type"].toString().trim('"'))
    }

    @Test
    fun theDevicePopupShowsTheBlueprintsDescription() {
        val b = Blueprint("transport_hauler", short = "Hauls cargo.", description = "A long hull with clamps.", directives = listOf("delivery"), attach = 2, printSeconds = 900)
        compose.setContent { BobTheme { DeviceBody(DeviceView("X"), Device("X", "transport_hauler"), "Tom-1", cat, Instant.now(), {}, {}, {}, b) } }
        compose.onNodeWithText("Hauls cargo.").assertExists()
        compose.onNodeWithTag("blueprint-description").assertExists()
        compose.onNodeWithText("2 devices").assertExists()
        compose.onNodeWithText("15m").assertExists()
    }
}

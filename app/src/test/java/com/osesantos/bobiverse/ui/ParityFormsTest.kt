package com.osesantos.bobiverse.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.osesantos.bobiverse.data.Catalogue
import com.osesantos.bobiverse.data.Device
import com.osesantos.bobiverse.data.Replicant
import com.osesantos.bobiverse.data.Snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class ParityFormsTest {
    @get:Rule
    val compose = createComposeRule()

    private val cat = Catalogue.parse(File("src/main/assets/commands.json").readText())
    private val ctl = Device("MC91FF22", "ami_mining_controller", features = listOf("ami"), commands = listOf("adopt", "release", "set_directive", "launch"))
    private val snap = Snapshot(
        replicants = listOf(
            Replicant(
                "R", "Tom-1", star = "SOL",
                devices = listOf(
                    Device("V", "heaven_vessel", host = true), ctl,
                    Device("A1", "mining_drone"), Device("A2", "mining_drone", manager = "OTHER"),
                    Device("T1", "transport_drone"), Device("M1", "maintenance_drone", features = listOf("ami")),
                ),
            ),
        ),
    )

    @Test
    fun adoptOffersWhatTheControllerCanRunItsOwnKindTicked() {
        val (devices, ticked) = fleetChoices(snap, "SOL", ctl, release = false)
        assertEquals("own kind first; no host, no AMI device, not itself", listOf("A1", "A2", "T1"), devices.map { it.code })
        assertEquals("ticked when nothing else manages it", setOf("A1"), ticked)
        val (rel, relTicked) = fleetChoices(snap, "SOL", ctl, release = true)
        assertEquals("no digest yet: every candidate, unticked", listOf("A1", "A2", "T1"), rel.map { it.code })
        assertTrue(relTicked.isEmpty())
    }

    @Test
    fun aControllerOffersEveryCommandItListsNotJustM2s() {
        val titles = deviceMenu(cat, snap, "MC91FF22")!!.entries.map { it.spec.title }
        assertTrue(titles.toString(), "adopt" in titles && "launch" in titles && "directive gather_evenly" in titles)
        assertTrue("print" in replicantMenu(cat, snap, "R")!!.entries.map { it.spec.name })
    }

    @Test
    fun collectRowsAreCappedByStockAndFreeCargo() {
        val entry = deviceMenu(cat, snap.copy(replicants = listOf(snap.replicants[0].copy(devices = listOf(Device("T1", "transport_drone", commands = listOf("collect_resources")))))), "T1")!!.entries.single()
        val c = CmdState("h", listOf(entry), Stage.FORM, entry, mapOf("resources" to "10 structural"), stock = mapOf("structural" to 108, "volatiles" to 36), free = 23)
        assertEquals(23, c.maxFor("structural", emptyMap()))
        assertEquals("what fits beside the other rows", 13, c.maxFor("volatiles", mapOf("structural" to 10)))
        var value = c.args["resources"]!!
        compose.setContent { BobTheme { CommandBody(c.copy(args = mapOf("resources" to value)), {}, { _, v -> value = v }, {}, {}, {}, {}) } }
        compose.onNodeWithTag("more-structural").performClick()
        assertEquals("20 structural", value)
        compose.onNodeWithTag("max-volatiles").performClick()
        assertEquals("10 structural, 13 volatiles", value)
    }

    @Test
    fun theChecklistTogglesDevices() {
        val entry = deviceMenu(cat, snap, "MC91FF22")!!.entries.first { it.spec.name == "adopt" }
        val c = CmdState("h", listOf(entry), Stage.FORM, entry, mapOf("devices" to "A1"), choices = mapOf("devices" to listOf(Choice("A1", "mining drone"), Choice("T1", "transport drone"))))
        var value = "A1"
        compose.setContent { BobTheme { CommandBody(c, {}, { _, v -> value = v }, {}, {}, {}, {}) } }
        compose.onNodeWithTag("check-T1").performClick()
        assertEquals("A1, T1", value)
    }

    @Test
    fun collectWhereNoStockIsKnownStillListsEveryResource() {
        val hauler = Device("6EED37F2", "transport_hauler", location = "HELKLEUS-1", cargoCap = 80, commands = listOf("collect_resources"))
        val s = snap.copy(
            replicants = listOf(snap.replicants[0].copy(devices = listOf(hauler))),
            localInventory = mapOf("HELKLEUS-BELT-1" to mapOf("structural" to 603)),
        )
        val c = collectForm(s, deviceMenu(cat, s, "6EED37F2")!!.entries.single())
        assertEquals(com.osesantos.bobiverse.data.RESOURCES.toSet(), c.stock.keys)
        assertEquals("only free cargo caps it", 80, c.maxFor("structural", emptyMap()))
        assertEquals("no stock known at HELKLEUS-1 · stock is at HELKLEUS-BELT-1", c.stockNote)
        compose.setContent { BobTheme { CommandBody(c, {}, { _, _ -> }, {}, {}, {}, {}) } }
        compose.onNodeWithTag("more-rares").assertExists()
    }
}

package com.osesantos.bobiverse.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.osesantos.bobiverse.data.ArgSpec
import com.osesantos.bobiverse.data.CommandSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlacePickTest {
    @get:Rule val compose = createComposeRule()

    private val pick = PlacePick(listOf(Choice("TAPELEX")), "TAPELEX", listOf(Choice("TAPELEX-1"), Choice("TAPELEX-BELT-1"), Choice("TAPELEX-2")), setOf("TAPELEX-1", "TAPELEX-2"))
    private val spec = CommandSpec("travel", "travel", "", "device", "safe", args = listOf(ArgSpec("destination", "place", true)))
    private val state = CmdState("x", emptyList(), Stage.FORM, CmdEntry(spec, "D1", "drone"), places = mapOf("destination" to pick))

    @Test
    fun aPlanetDefaultsToItsL4() {
        assertEquals("TAPELEX-1-L4", pick.initial(""))
        assertEquals("TAPELEX-BELT-1", pick.copy(locations = pick.locations.drop(1)).initial(""))
    }

    @Test
    fun renameNamesThePlanetNotALagrangePoint() {
        val p = pick.copy(lagrange = lagrangeFor(ArgSpec("designation", "place", true)))
        assertEquals("TAPELEX-1", p.initial(""))
        assertEquals("TAPELEX-1", state.copy(places = mapOf("destination" to p), args = mapOf("destination" to "TAPELEX-1")).stepPlace("destination", "lagrange", 1).args["destination"])
    }

    @Test
    fun aPrefilledPlaceIsKeptAndOfferedFirstWhenUnknown() {
        assertEquals("TAPELEX-2", pick.initial("TAPELEX-2"))
        assertEquals("TAPELEX-9", pick.withPrefill("TAPELEX-9").locations.first().value)
    }

    @Test
    fun theLagrangeStepperAlsoOffersTheBodysSalvageSites() {
        val p = pick.copy(salvage = mapOf("TAPELEX-1" to listOf("SAL-1", "SAL-2")))
        var s = state.copy(places = mapOf("destination" to p), args = mapOf("destination" to "TAPELEX-1-L3"))
        val seen = List(4) { s = s.stepPlace("destination", "lagrange", 1); s.args["destination"] }
        assertEquals(listOf("TAPELEX-1-SAL-1", "TAPELEX-1-SAL-2", "TAPELEX-1", "TAPELEX-1-L4"), seen)
        assertEquals("TAPELEX-1" to "SAL-2", splitPlace("TAPELEX-1-SAL-2"))
    }

    @Test
    fun steppingTheLocationWrapsAndDropsTheLagrangeOffAPlanet() {
        val s = state.copy(args = mapOf("destination" to "TAPELEX-1-L4"))
        assertEquals("TAPELEX-BELT-1", s.stepPlace("destination", "location", 1).args["destination"])
        assertEquals("TAPELEX-2-L4", s.stepPlace("destination", "location", -1).args["destination"])
        val five = s.stepPlace("destination", "lagrange", 1)
        assertEquals("TAPELEX-1-L5", five.args["destination"])
        assertEquals("TAPELEX-2-L5", five.stepPlace("destination", "location", 2).args["destination"])
        assertEquals("TAPELEX-1", s.stepPlace("destination", "lagrange", -1).args["destination"])
    }

    @Test
    fun aSystemTravelShowsLocationAndLagrangeButNoSystem() {
        var step = ""
        compose.setContent { BobTheme { CommandBody(state.copy(args = mapOf("destination" to "TAPELEX-1-L4")), {}, { _, _ -> }, {}, {}, {}, {}, { a, p, d -> step = "$a $p $d" }) } }
        compose.onNodeWithText("TAPELEX-1").assertIsDisplayed()
        compose.onNodeWithText("L4").assertIsDisplayed()
        assertTrue(compose.onAllNodes(androidx.compose.ui.test.hasTestTag("place-destination-system-next")).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithTag("place-destination-lagrange-next").performClick()
        assertEquals("destination lagrange 1", step)
    }

    @Test
    fun aGalaxyTravelShowsTheSystemToo() {
        val g = state.copy(places = mapOf("destination" to pick.copy(galaxy = true)), args = mapOf("destination" to "TAPELEX-BELT-1"))
        compose.setContent { BobTheme { CommandBody(g, {}, { _, _ -> }, {}, {}, {}, {}) } }
        compose.onNodeWithTag("place-destination-system-next").assertIsDisplayed()
        assertTrue(compose.onAllNodes(androidx.compose.ui.test.hasTestTag("place-destination-lagrange-next")).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun startMiningStepsResourceAndSite() {
        val mine = CommandSpec("start_mining", "start_mining", "", "device", "safe", args = listOf(ArgSpec("resource_type", "resource", true), ArgSpec("target", "site")))
        val c = CmdState(
            "x", emptyList(), Stage.FORM, CmdEntry(mine, "MD1", "drone"), args = mapOf("resource_type" to "structural"),
            choices = mapOf("resource_type" to listOf(Choice("structural"), Choice("conductive")), "target" to listOf(Choice("", "any site"), Choice("SOL-4-SAL-1", "wreck"))),
        )
        val set = mutableListOf<String>()
        compose.setContent { BobTheme { CommandBody(c, {}, { a, v -> set += "$a=$v" }, {}, {}, {}, {}) } }
        compose.onNodeWithText("resource:").assertIsDisplayed()
        compose.onNodeWithText("site:").assertIsDisplayed()
        compose.onNodeWithText("any").assertIsDisplayed()
        compose.onNodeWithTag("arg-resource_type-next").performClick()
        compose.onNodeWithTag("arg-target-prev").performClick()
        assertEquals(listOf("resource_type=conductive", "target=SOL-4-SAL-1"), set)
    }

    @Test
    fun everyChoiceArgIsAStepperRow() {
        val spec = CommandSpec("repair", "repair", "", "device", "safe", args = listOf(ArgSpec("target", "device_code", true), ArgSpec("recall", "bool", choices = listOf("yes", "no"))))
        val c = CmdState("x", emptyList(), Stage.FORM, CmdEntry(spec, "M1", "drone"), args = mapOf("target" to "A1", "recall" to "yes"),
            choices = mapOf("target" to listOf(Choice("A1", "mining drone · 28%"), Choice("B2")), "recall" to listOf(Choice("yes"), Choice("no"))))
        val set = mutableListOf<String>()
        compose.setContent { BobTheme { CommandBody(c, {}, { a, v -> set += "$a=$v" }, {}, {}, {}, {}) } }
        compose.onNodeWithText("target:").assertIsDisplayed()
        compose.onNodeWithText("mining drone · 28%").assertIsDisplayed()
        compose.onNodeWithText("recall:").assertIsDisplayed()
        compose.onNodeWithTag("arg-recall-next").performClick()
        assertEquals(listOf("recall=no"), set)
    }
}

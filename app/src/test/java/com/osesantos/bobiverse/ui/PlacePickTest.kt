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
}

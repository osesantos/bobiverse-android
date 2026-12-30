package com.osesantos.bobiverse.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.osesantos.bobiverse.data.BodyKind
import com.osesantos.bobiverse.data.Device
import com.osesantos.bobiverse.data.Replicant
import com.osesantos.bobiverse.data.Snapshot
import com.osesantos.bobiverse.data.detailsFrom
import com.osesantos.bobiverse.data.json
import com.osesantos.bobiverse.data.obj
import com.osesantos.bobiverse.data.systemFrom
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

/** The asteroid and Kuiper shapes from the docs' examples (asteroids, terraforming/impacts). */
@RunWith(RobolectricTestRunner::class)
class AsteroidTest {
    @get:Rule
    val compose = createComposeRule()

    private val rock = """{"active_propulsors":1,"approach_angle":8.7,"approach_speed":0.79,"composition":"carbonaceous","current_thrust_per_hour":4.0,
        "designation":"DELTA-OBJ-3","impact_eta":"2026-09-02T22:03:55+01:00","impact_likelihood":100.0,"impact_target":"DELTA-3","mass_class":"large",
        "object_type":"incoming_asteroid","orbital_distance_au":35.71,"progress_pct":0.0,"required_strength":168.0,"status":"active"}"""

    @Test
    fun inboundObjectsAreBodiesAndKuiperFindsAreListed() {
        val sys = systemFrom("DELTA", json.parseToJsonElement("""{"star":{"designation":"DELTA"},"system_objects":[$rock]}""").obj())
        val o = sys.bodies.single { it.kind == BodyKind.OBJECT }
        assertEquals("DELTA-3", o.obj?.target)
        assertEquals(168.0, o.obj?.required)
        val d = detailsFrom("DELTA-KUIPER", json.parseToJsonElement(
            """{"location":"DELTA-KUIPER","kuiper_objects":[{"composition":"carbonaceous","designation":"DELTA-KUIPER-001","discovered_at":"2026-09-01T21:04:00.837309Z","mass_class":"large"}]}""",
        ).obj())
        assertEquals(Instant.parse("2026-09-02T21:04:00.837309Z"), d.kuiper.single().until)
        assertEquals("DELTA-3", detailsFrom("DELTA-OBJ-3", json.parseToJsonElement("""{"object":$rock}""").obj()).obj?.target)
    }

    @Test
    fun theRockShowsItsThreatAndYourDevicesAtRisk() {
        val sys = systemFrom("DELTA", json.parseToJsonElement("""{"star":{"designation":"DELTA"},"system_objects":[$rock]}""").obj())
        val snap = Snapshot(replicants = listOf(Replicant("R", "Tom-1", star = "DELTA", devices = listOf(
            Device("P1", "propulsor", location = "DELTA-OBJ-3"), Device("V1", "cargo_vessel", location = "DELTA-OBJ-3"),
        ))))
        val now = Instant.parse("2026-09-02T20:33:55Z")
        compose.setContent { BobTheme { SystemScreen(SystemState("DELTA", loading = false, system = sys), snap, now, onBack = {}) } }
        compose.onNodeWithTag("body-DELTA-OBJ-3").performClick()
        compose.onNodeWithText("DELTA-3").assertExists()
        compose.onNodeWithText("4.0/h of 168 needed · 1 propulsor").assertExists()
        compose.onNodeWithText("propulsor P1").assertExists()
    }
}

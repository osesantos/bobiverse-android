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

    @Test
    fun aTerraformReadingBecomesTheBodysDashboard() {
        val payload = """{"body":"MARYR-2","anomaly":{"type":"solar_flare","severity":"dramatic","ticks_until":4},
            "effects":{"cascade":[{"attribute":"biosphere","direction":"decrease","strength":"moderate"}],
              "devices":{"B70E7C07":{"device_type":"orbital_mirror","effects":[{"attribute":"temperature","direction":"increase","strength":"negligible"}]}},
              "equilibrium":[{"attribute":"toxicity","direction":"increase","strength":"weak"}]},
            "attributes":{"oxygen":{"delta":0.087,"value":5.23},"temperature":{"delta":-0.1548,"value":361.73}},
            "projections":{"temperature":{"+6":360.8,"+12":359.87,"+24":358.01}},
            "warnings":["temperature approaching Evaporation threshold (373)"]}"""
        val e = com.osesantos.bobiverse.data.eventFrom(json.parseToJsonElement(
            """{"id":"1","event":"terraform.status","created_at":"2026-12-30T10:00:00Z","payload":$payload}""").obj())
        val t = e.terraform!!
        assertEquals(listOf("temperature", "oxygen"), t.attributes.map { it.first })
        assertEquals("dramatic solar flare in 4 ticks", t.anomaly)
        assertEquals(listOf("orbital mirror B70E7C07: temperature ↑ negligible", "cascade: biosphere ↓ moderate", "drift: toxicity ↑ weak"), t.drivers)
        val sys = com.osesantos.bobiverse.data.StarSystem("MARYR", bodies = listOf(com.osesantos.bobiverse.data.Body("MARYR-2", BodyKind.PLANET, "rocky", 1.0)))
        compose.setContent { BobTheme { SystemScreen(SystemState("MARYR", loading = false, system = sys), Snapshot(events = listOf(e)), Instant.parse("2026-12-30T10:05:00Z"), onBack = {}) } }
        compose.onNodeWithText("361.73 ↓-0.155 → 358.01").assertExists()
        compose.onNodeWithText("⚠ temperature approaching Evaporation threshold (373)").assertExists()
    }
}

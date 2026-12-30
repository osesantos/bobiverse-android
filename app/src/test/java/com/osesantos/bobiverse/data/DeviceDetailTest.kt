package com.osesantos.bobiverse.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The device status, relay network, beacon audit and research shapes from the OpenAPI spec and the docs' examples. */
class DeviceDetailTest {
    private fun obj(s: String) = json.parseToJsonElement(s).obj()

    @Test
    fun aDevicesFullStatusReadsLeniently() {
        val d = deviceDetailFrom(
            obj(
                """{"device_code":"HUB1","device_type":"system_hub","queue_size":2,
                "print_queue":[{"device_type":"mining_drone","quantity":2},"survey_drone"],
                "upkeep_requirements":[{"resource_type":"carbon","quantity":40},{"resource_type":"structural","quantity":120}],
                "grace_period_remaining":432000,"system_status":{"integrity":0.9,"shield":"up"},"welcome_message":"Welcome to PHARM",
                "attach_used":1,"attach_capacity":4,"attached_devices":["7FE981A0"],"linked_device":"A59DA619","in_control_range":true,"taxi_mode":"off"}""",
            ),
        )
        assertEquals(listOf("device type mining_drone · quantity 2", "survey_drone"), d.queue)
        assertEquals(listOf("resource type carbon · quantity 40", "resource type structural · quantity 120"), d.upkeep)
        assertEquals(432000L, d.graceSeconds)
        assertTrue(d.systemStatus, "integrity: 0.9" in d.systemStatus && "shield: up" in d.systemStatus)
        assertEquals("Welcome to PHARM", d.welcome)
        assertEquals(listOf("7FE981A0"), d.attached)
        assertEquals(true, d.inControlRange)
    }

    @Test
    fun relayNetworkBeaconTrafficAndResearchTopics() {
        val n = networkFrom(obj("""{"status":"relaying","range_ly":7.5,"connections":[{"device_code":"R2","star":"KENUEL","distance_ly":1.4}]}"""))
        assertEquals(Triple("R2", "KENUEL", 1.4), n.connections.single())
        val t = trafficFrom(
            obj(
                """{"audit":[{"id":"1","device_code":"X","device_type":"heaven_vessel","replicant_code":"57F0F6C8","travel_type":"departure",
                "location":"SOL-OORT","vector":"-0.37,0.14,-0.92","logged_at":"2026-12-30T10:00:00Z"}],"next_cursor":null}""",
            ),
        )
        assertEquals("-0.37,0.14,-0.92", t.single().vector)
        val r = topicsFrom(obj("""{"research":[{"topic":"terraforming","title":"Terraforming","description":"Planetary engineering.","completed":false}]}"""))
        assertEquals(Topic("terraforming", "Terraforming", "Planetary engineering.", false), r.single())
    }
}

package com.osesantos.bobiverse.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class SystemsAndMapTest {
    private fun fixture(name: String) = json.parseToJsonElement(javaClass.classLoader!!.getResource("fixtures/$name")!!.readText()).obj()

    @Test
    fun aRealScanReadsAsASystemOrderedOutwards() {
        val s = systemFrom("CORJORYX", fixture("scan-corjoryx.json"))
        assertEquals("K", s.spectral)
        assertEquals(4820, s.tempK)
        assertEquals("CORJORYX-1-L4", s.entryPoint)
        assertEquals(listOf("CORJORYX-1", "CORJORYX-2", "CORJORYX-BELT-1", "CORJORYX-KUIPER", "CORJORYX-OORT"), s.bodies.map { it.designation })
        val belt = s.bodies[2]
        assertEquals(BodyKind.BELT, belt.kind)
        assertEquals(1.6, belt.auOuter, 0.0)
        assertEquals("structural" to "high", belt.resources[0])
        assertEquals(1, s.bodies[0].moons)
    }

    @Test
    fun aRealPlanetReadsAsBobctlShowsIt() {
        val d = detailsFrom("CORJORYX-1", fixture("corjoryx-1.json"))
        assertTrue("kind" to "terrestrial · volcanic" in d.facts)
        assertTrue("mass" to "1.044 Earths" in d.facts)
        assertTrue("radius" to "1.16 Earths" in d.facts)
        assertTrue("atmosphere" to "yes · 0.33 atm · O₂ 25% · toxicity 5.83" in d.facts)
        assertTrue("water" to "1% of the surface" in d.facts)
        val sal1 = d.sites.first { it.code == "CORJORYX-1-SAL-1" }
        assertEquals("Ejected Instrument Package", sal1.kind)
        assertEquals(SiteResource("silicates", "100%", 1.0), sal1.resources.first { it.resource == "silicates" })
        assertEquals(105, d.stock["rares"])
        assertEquals(listOf("08115975", "8DADB435"), d.devices.take(2).map { it.code })
    }

    @Test
    fun beltSitesShowWhatIsLeftOfTheOriginal() {
        val d = detailsFrom(
            "NUNKA-BELT-1",
            json.parseToJsonElement(
                """{"location":"NUNKA-BELT-1","belt":{"density":"moderate","resources":{"carbon":"high"},
                "resource_sites":[{"designation":"NUNKA-BELT-1-SITE-17","resources":{"structural":{"availability":"moderate","original":57,"remaining":40}}}]}}""",
            ).obj(),
        )
        assertEquals("40/57", d.sites.single().resources.single().amount)
        assertEquals(listOf("carbon" to "high"), d.scarcity)
    }

    private val stars = listOf(
        Star("FAR", 0.9, 0.2, 9.0, 0.0, explored = true),
        Star("SOL", 0.1, 0.5, 0.0, 0.0, visited = true, explored = true),
        Star("KENUEL", 0.3, 0.8, 1.2, 0.5),
    )

    @Test
    fun starsAreListedNearestFirstWithLightYears() {
        val rows = starList(stars, "SOL")
        assertEquals(listOf("SOL", "KENUEL", "FAR"), rows.map { it.star.designation })
        assertEquals(1.3, rows[1].dist, 1e-9)
    }

    @Test
    fun aDestinationResolvesToItsStar() {
        assertEquals("FAR", destStar(stars, "FAR-5-L4"))
        assertEquals("KENUEL", destStar(stars, "KENUEL"))
        assertEquals("", destStar(stars, "NOWHERE-1"))
    }

    @Test
    fun midSurgeTheRouteRunsFromTheOriginAndTheShipMoves() {
        val t0 = Instant.parse("2026-12-29T15:00:00Z")
        val r = Replicant(
            "R", "Tom-1", star = "", from = "SOL", activity = Activity.TRAVELING, destination = "KENUEL",
            task = Task("travel → KENUEL", t0, t0.plusSeconds(200)),
        )
        val s = Snapshot(replicants = listOf(r), stars = stars)
        val (_, route) = routes(s, t0.plusSeconds(100)).single()
        assertEquals("SOL", route.from.designation)
        assertEquals("KENUEL", route.to.designation)
        assertEquals(0.2 to 0.65, along(route).let { (x, y) -> Math.round(x * 100) / 100.0 to Math.round(y * 100) / 100.0 })
        assertEquals("distances measure from the origin mid-surge", "SOL", referenceStar(r))
        assertTrue("trips inside one system draw no route", routes(s.copy(replicants = listOf(r.copy(destination = "SOL-BELT-1"))), t0).isEmpty())
    }
}

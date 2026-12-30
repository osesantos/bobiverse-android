package com.osesantos.bobiverse.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.performClick
import com.osesantos.bobiverse.data.Catalogue
import com.osesantos.bobiverse.data.Snapshot
import com.osesantos.bobiverse.data.boardFrom
import com.osesantos.bobiverse.data.build
import com.osesantos.bobiverse.data.detailsFrom
import com.osesantos.bobiverse.data.json
import com.osesantos.bobiverse.data.myJobsFrom
import com.osesantos.bobiverse.data.obj
import com.osesantos.bobiverse.data.shopsFrom
import com.osesantos.bobiverse.data.stationDetailFrom
import com.osesantos.bobiverse.data.tradesFrom
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Instant

/** Shapes from the docs' examples: trading/directory, stations, stations/jobs, locations/megastructures. */
@RunWith(RobolectricTestRunner::class)
class TradeTest {
    @get:Rule
    val compose = createComposeRule()

    private fun obj(s: String) = json.parseToJsonElement(s).obj()
    private val cat = Catalogue.parse(File("src/main/assets/commands.json").readText())

    private val shops = shopsFrom(obj("""{"traders":[{"controller_code":"F61FA449","description":"We need volatiles, happy to trade.","is_local":false,"location":"SOL-3-1",
        "owner_name":"Riker","owner_replicant_code":"05AB5A1E","shop_name":"Riker's Lunar Supplies","star":"SOL","total_stock":10,"trade_count":1}]}"""))
    private val trades = tradesFrom(obj("""{"trades":[{"name":"Cheap Mining Drones For Sale","trade_code":"TRD-E400B1","current_stock":10,"initial_stock":10,
        "criteria":{"resources":{"structural":10,"volatiles":10}},"rewards":{"devices":{"mining_drone":1}},"created_at":"2026-05-10T14:04:32+01:00"}]}"""))

    @Test
    fun aShopsTradesCanBeBoughtWithTheTradeCodeFilledIn() {
        assertEquals("10 structural · 10 volatiles", trades.single().pay)
        assertEquals("1 mining drone", trades.single().get)
        var asked: List<Any>? = null
        val t = TradeState(loading = false, shops = shops, shop = shops.single(), trades = trades)
        compose.setContent { BobTheme { TradeScreen(t, Snapshot(), Instant.now(), {}, {}, {}) { sc, n, tg, _, loc, pre -> asked = listOf(sc, n, tg, loc, pre) } } }
        compose.onNodeWithTag("buy-TRD-E400B1").performClick()
        assertEquals(listOf("device", "buy", "F61FA449", "SOL-3-1", mapOf("trade_code" to "TRD-E400B1")), asked)
        val r = cat.find("device", "buy").build("F61FA449", mapOf("trade_code" to "TRD-E400B1"))
        assertEquals("/v1/devices/F61FA449/trades/TRD-E400B1", r.path)
    }

    @Test
    fun stationsShowReputationTheBoardAndYourJob() {
        val st = stationDetailFrom(obj("""{"name":"New Havana Station","slug":"new_havana","location":"ALKALAROPS-OBJ-2","available_jobs":1,
            "reputation":{"crew":10.0,"leader":10.0,"trader":10.0},"contributors":[{"favoured_faction":"crew","jobs_completed":3,"replicant_code":"FF760576","replicant_name":"mercutio"}],
            "factions":{"crew":{"name":"The Mechanics","summary":"Fix anything","influence":1.5},"leaders":{"name":"The Junta","summary":"x","influence":1.5}}}"""))
        val board = boardFrom(obj("""{"station":"new_havana","jobs":[{"id":42,"faction":"crew","tier":1,"title":"Structural Supply Run","description":"d",
            "objectives_summary":"Gather 120 structural","rewards_summary":"85 XP, 150 volatiles","reputation_reward":10.0,"deadline_hours":24}]}"""))
        val mine = myJobsFrom(obj("""{"jobs":[{"id":42,"station_slug":"new_havana","station_name":"New Havana Station","title":"Structural Supply Run","status":"accepted",
            "objectives":{"type":"gather_resources","resource":"structural","quantity":120},"expires_at":"2026-11-08T14:30:00Z"}],
            "stats":{"jobs_completed":7,"jobs_failed":1,"jobs_in_window":2,"window_days":5,"next_cooldown_hours":8,"next_available_at":null}}"""))
        assertEquals("42", board.single().id)
        assertEquals("type gather_resources · resource structural · quantity 120", mine.jobs.single().objectives)
        assertEquals("7 done · 1 failed · 2 in 5 days · next cooldown 8h", mine.stats)
        val asked = mutableListOf<String>()
        compose.setContent {
            BobTheme {
                TradeScreen(TradeState("STATIONS", loading = false, station = st, board = board), Snapshot(), Instant.parse("2026-11-08T10:30:00Z"), {}, {}, {}) { _, n, tg, _, _, _ -> asked += "$n $tg" }
            }
        }
        compose.onAllNodesWithText("influence 1.5 · rep 10").assertCountEquals(2) // "leaders" reads the "leader" reputation
        compose.onNodeWithTag("accept-42").performClick()
        assertEquals(listOf("accept_job 42"), asked)
        assertEquals("/v1/jobs/42/accept", cat.find("job", "accept_job").build("42", emptyMap()).path)
    }

    @Test
    fun aMegastructureShowsItsNeeds() {
        val d = detailsFrom("FLARM-OBJ-1", obj("""{"code":"FLARM-OBJ-1","location_type":"megastructure","megastructure":{"name":"Exodus Gate","progress":0.42,
            "requirements":{"surge_plate":{"needed":12,"contributed":5},"ftl_beacon":{"needed":6,"contributed":6}}},"devices":[],"inventory":[]}"""))
        assertEquals(listOf(Triple("surge_plate", 5, 12), Triple("ftl_beacon", 6, 6)), d.mega?.needs)
        val r = cat.find("location", "contribute").build("FLARM-OBJ-1", mapOf("devices" to "a473f411, F54FA154"))
        assertEquals("""{"devices":["A473F411","F54FA154"]}""", r.body.toString())
    }
}

package com.osesantos.bobiverse.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.osesantos.bobiverse.data.Snapshot
import com.osesantos.bobiverse.data.achievementsFrom
import com.osesantos.bobiverse.data.activeSimsFrom
import com.osesantos.bobiverse.data.json
import com.osesantos.bobiverse.data.obj
import com.osesantos.bobiverse.data.peopleFrom
import com.osesantos.bobiverse.data.profileFrom
import com.osesantos.bobiverse.data.scenariosFrom
import com.osesantos.bobiverse.data.simBoardsFrom
import com.osesantos.bobiverse.data.simHistoryFrom
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

/** Shapes from the docs' examples: simulations, achievements, the replicant directory. */
@RunWith(RobolectricTestRunner::class)
class SocialTest {
    @get:Rule
    val compose = createComposeRule()

    private fun obj(s: String) = json.parseToJsonElement(s).obj()

    @Test
    fun simulationShapesRead() {
        val sc = scenariosFrom(obj("""{"scenarios":[{"code":"mining_rush","name":"Mining Rush","description":"Mine 1,000","objective_type":"yield_quota","objective_target":1000,
            "entry_cost":{"device_type":"compute_core","quantity":1},"timeout_hours":24}]}""")).single()
        assertEquals("1 compute core", sc.cost)
        val active = activeSimsFrom(obj("""{"simulations":[{"simulation_id":42,"scenario_name":"Mining Rush","replicant_name":"Bob","started_at":"2026-07-10T14:30:00","is_mine":true,"timeout_hours":24},
            {"simulation_id":69,"scenario_name":"Resource Hunter","replicant_name":"Alice-7","is_mine":false}]}"""))
        assertEquals(listOf("42"), active.filter { it.mine }.map { it.id })
    }

    @Test
    fun simsShowYourRunsAndOpenALeaderboard() {
        val runs = simHistoryFrom(obj("""{"simulations":[{"id":42,"scenario_name":"Mining Rush","started_at":"2026-07-10T14:30:00","completed_at":"2026-07-10T15:12:34",
            "abandoned_at":null,"timed_out_at":null,"score_seconds":2554,"resources_mined":1247,"devices_printed":4},
            {"id":38,"scenario_name":"Hunter Gatherer","completed_at":null,"abandoned_at":"2026-07-09T11:45:00","score_seconds":null,"resources_mined":612,"devices_printed":2}]}"""))
        assertEquals(listOf("completed", "abandoned"), runs.map { it.outcome })
        val boards = simBoardsFrom(obj("""{"scenarios":[{"scenario_code":"mining_rush","scenario_name":"Mining Rush","completions":87,"best_time_seconds":1842}]}"""))
        var opened: String? = "none"
        compose.setContent { BobTheme { TradeScreen(TradeState("SIMS", loading = false, sims = runs, simBoards = boards), Snapshot(), Instant.now(), {}, {}, {}, Social(onSimTop = { opened = it })) { _, _, _, _, _, _ -> } } }
        compose.onNodeWithText("1247 mined · 4 printed", substring = true).assertExists()
        compose.onNodeWithTag("sim-mining_rush").performClick()
        assertEquals("mining_rush", opened)
    }

    @Test
    fun awardsAreTickedAndPeopleOpenTheirProfile() {
        val all = obj("""{"achievements":[{"achievement_key":"first_scan","title":"First Scan","description":"Completed your first system scan.","category":"exploration","xp_reward":100,"player_count":42},
            {"achievement_key":"devices_in_two_systems","title":"Two Systems","description":"d","category":"infrastructure","xp_reward":250,"player_count":18}]}""")
        val a = achievementsFrom(all, obj("""{"achievements":[{"achievement_key":"first_scan"}]}"""))
        assertEquals(listOf(true, false), a.map { it.mine })
        val people = peopleFrom(obj("""{"replicants":[{"name":"Sylphrena","replicant_code":"30B93F2F","last_location":"IMPOLLA","is_npc":true}],"next_cursor":10}"""))
        val p = profileFrom(obj("""{"name":"Sylphrena","replicant_code":"0B6A463F","description":"A curious individual.","plan":"Two more autofactories","pronouns":"she/her","is_npc":true}"""))
        assertEquals(listOf("pronouns" to "she/her", "description" to "A curious individual.", "plan" to "Two more autofactories"), p.profile)
        var asked: String? = null
        compose.setContent { BobTheme { TradeScreen(TradeState("PEOPLE", loading = false, people = people), Snapshot(), Instant.now(), {}, {}, {}, Social(onPerson = { asked = it })) { _, _, _, _, _, _ -> } } }
        compose.onNodeWithTag("person-30B93F2F").performClick()
        assertEquals("30B93F2F", asked)
    }
}

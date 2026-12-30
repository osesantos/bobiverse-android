package com.osesantos.bobiverse.data

import kotlinx.serialization.json.JsonObject
import java.time.Instant

/** A shop in the directory (docs: trading/directory). */
data class Shop(val controller: String, val name: String, val owner: String, val description: String, val star: String, val location: String, val stock: Int, val trades: Int)

/** One trade at a shop: what the buyer pays and gets. */
data class Trade(val code: String, val name: String, val stock: Int, val initial: Int, val pay: String, val get: String)

data class Faction(val key: String, val name: String, val summary: String, val influence: Double)

data class Station(val slug: String, val name: String, val location: String, val jobs: Int, val factions: List<Faction>)

data class StationDetail(val station: Station, val reputation: Map<String, Double>, val contributors: List<String>)

data class Job(
    val id: String,
    val title: String,
    val faction: String = "",
    val tier: Int = 0,
    val description: String = "",
    val objectives: String = "",
    val rewards: String = "",
    val reputation: Double = 0.0,
    val deadlineHours: Int = 0,
    val station: String = "",
    val status: String = "",
    val expires: Instant? = null,
)

/** Your accepted jobs and the cooldown line from GET /v1/jobs. */
data class MyJobs(val jobs: List<Job>, val stats: String, val nextAvailable: Instant?)

/** A megastructure's progress and its per-type needs (docs: locations/megastructures). */
data class Megastructure(val name: String, val progress: Double, val needs: List<Triple<String, Int, Int>>)

/** "100 structural · 5 mining drone" from a trade's {resources, devices}. */
private fun goods(o: JsonObject) = (o.o("resources").entries + o.o("devices").entries)
    .mapNotNull { (k, v) -> scalar(v)?.toDoubleOrNull()?.toInt()?.let { "$it ${k.replace('_', ' ')}" } }.joinToString(" · ").ifEmpty { "nothing" }

fun shopsFrom(r: JsonObject) = r.objs("traders").map {
    Shop(it.str("controller_code"), it.str("shop_name"), it.str("owner_name"), it.str("description"), it.str("star"), it.str("location"),
        it.num("total_stock")?.toInt() ?: 0, it.num("trade_count")?.toInt() ?: 0)
}

fun tradesFrom(r: JsonObject) = r.objs("trades").map {
    Trade(it.str("trade_code").ifEmpty { scalar(it["id"]).orEmpty() }, it.str("name"), it.num("current_stock")?.toInt() ?: 0,
        it.num("initial_stock")?.toInt() ?: 0, goods(it.o("criteria")), goods(it.o("rewards")))
}

fun stationFrom(s: JsonObject) = Station(
    s.str("slug"), s.str("name"), s.str("location"), s.num("available_jobs")?.toInt() ?: 0,
    s.o("factions").entries.mapNotNull { (k, v) -> (v as? JsonObject)?.let { Faction(k, it.str("name"), it.str("summary"), it.num("influence") ?: 0.0) } },
)

fun stationsFrom(r: JsonObject) = r.objs("stations").map(::stationFrom)

fun stationDetailFrom(r: JsonObject) = StationDetail(
    stationFrom(r),
    r.o("reputation").entries.mapNotNull { (k, v) -> scalar(v)?.toDoubleOrNull()?.let { k to it } }.toMap(),
    r.objs("contributors").map { "${it.str("replicant_name")} · ${it.num("jobs_completed")?.toInt() ?: 0} jobs · ${it.str("favoured_faction")}" },
)

fun jobFrom(j: JsonObject) = Job(
    scalar(j["id"]).orEmpty(), j.str("title"), j.str("faction"), j.num("tier")?.toInt() ?: 0, j.str("description"),
    j.str("objectives_summary").ifEmpty {
        j.o("objectives").entries.mapNotNull { (k, v) -> scalar(v)?.takeIf { it.isNotEmpty() }?.let { "${k.replace('_', ' ')} $it" } }.joinToString(" · ")
    },
    j.str("rewards_summary"), j.num("reputation_reward") ?: 0.0, j.num("deadline_hours")?.toInt() ?: 0,
    j.str("station_name").ifEmpty { j.str("station_slug") }, j.str("status"), parseTime(j.str("expires_at")),
)

fun boardFrom(r: JsonObject) = r.objs("jobs").map(::jobFrom)

fun myJobsFrom(r: JsonObject): MyJobs {
    val s = r.o("stats")
    val stats = listOfNotNull(
        s.num("jobs_completed")?.let { "${it.toInt()} done" }, s.num("jobs_failed")?.let { "${it.toInt()} failed" },
        s.num("jobs_in_window")?.let { n -> "${n.toInt()} in ${s.num("window_days")?.toInt() ?: 0} days" },
        s.num("next_cooldown_hours")?.let { "next cooldown ${it.toInt()}h" },
    ).joinToString(" · ")
    return MyJobs(r.objs("jobs").map(::jobFrom), stats, parseTime(s.str("next_available_at")))
}

fun megastructureFrom(m: JsonObject) = Megastructure(
    m.str("name"), m.num("progress") ?: 0.0,
    m.o("requirements").entries.mapNotNull { (k, v) -> (v as? JsonObject)?.let { Triple(k, it.num("contributed")?.toInt() ?: 0, it.num("needed")?.toInt() ?: 0) } },
)

fun leaderboardFrom(r: JsonObject) = r.objs("leaderboard").map { "#${it.num("rank")?.toInt() ?: 0} ${it.str("replicant")} · ${it.num("devices")?.toInt() ?: 0} devices" }

/** A scenario at a replicant interface (docs: simulations/scenarios). */
data class Scenario(val code: String, val name: String, val description: String, val cost: String, val hours: Int)

fun scenariosFrom(r: JsonObject) = r.objs("scenarios").map {
    val c = it.o("entry_cost")
    Scenario(it.str("code"), it.str("name"), it.str("description"),
        "${c.num("quantity")?.toInt() ?: 0} ${c.str("device_type").replace('_', ' ')}", it.num("timeout_hours")?.toInt() ?: 0)
}

/** A running simulation at an interface; only yours ([mine]) can be abandoned. */
data class ActiveSim(val id: String, val scenario: String, val replicant: String, val mine: Boolean, val started: Instant?)

fun activeSimsFrom(r: JsonObject) = r.objs("simulations").map {
    ActiveSim(scalar(it["simulation_id"]).orEmpty(), it.str("scenario_name"), it.str("replicant_name"), it.bool("is_mine"), parseTime(it.str("started_at")))
}

/** One past run: completed with a score, abandoned, or timed out. */
data class SimRun(val scenario: String, val outcome: String, val scoreSeconds: Long?, val mined: Int, val printed: Int, val started: Instant?)

fun simHistoryFrom(r: JsonObject) = r.objs("simulations").map {
    val outcome = when {
        it.str("completed_at").isNotEmpty() -> "completed"
        it.str("abandoned_at").isNotEmpty() -> "abandoned"
        it.str("timed_out_at").isNotEmpty() -> "timed out"
        else -> "running"
    }
    SimRun(it.str("scenario_name"), outcome, it.num("score_seconds")?.toLong(), it.num("resources_mined")?.toInt() ?: 0, it.num("devices_printed")?.toInt() ?: 0, parseTime(it.str("started_at")))
}

/** The leaderboard index: each completed scenario with its runs and best time. */
data class SimBoard(val code: String, val name: String, val completions: Int, val bestSeconds: Long)

fun simBoardsFrom(r: JsonObject) = r.objs("scenarios").map {
    SimBoard(it.str("scenario_code"), it.str("scenario_name"), it.num("completions")?.toInt() ?: 0, it.num("best_time_seconds")?.toLong() ?: 0)
}

fun simTopFrom(r: JsonObject) = r.objs("entries").map {
    "#${it.num("rank")?.toInt() ?: 0} ${it.str("name")} · ${duration(it.num("score_seconds")?.toLong() ?: 0)} · ${it.num("resources_mined")?.toInt() ?: 0} mined · ${it.num("devices_printed")?.toInt() ?: 0} printed"
}

/** An achievement, ticked when your account has it. */
data class Achievement(val key: String, val title: String, val description: String, val category: String, val xp: Int, val players: Int, val mine: Boolean)

fun achievementsFrom(all: JsonObject, mine: JsonObject?): List<Achievement> {
    val got = mine?.objs("achievements")?.map { it.str("achievement_key") }?.toSet().orEmpty()
    return all.objs("achievements").map {
        Achievement(it.str("achievement_key"), it.str("title"), it.str("description"), it.str("category"), it.num("xp_reward")?.toInt() ?: 0,
            it.num("player_count")?.toInt() ?: 0, it.str("achievement_key") in got)
    }
}

/** A replicant in the directory or its public profile. */
data class Person(val code: String, val name: String, val lastSeen: String = "", val npc: Boolean = false, val profile: List<Pair<String, String>> = emptyList())

fun peopleFrom(r: JsonObject) = r.objs("replicants").map { Person(it.str("replicant_code"), it.str("name"), it.str("last_location"), it.bool("is_npc")) }

fun profileFrom(r: JsonObject) = Person(
    r.str("replicant_code"), r.str("name"), npc = r.bool("is_npc"),
    profile = listOf("pronouns", "description", "plan", "project").mapNotNull { k -> r.str(k).takeIf { it.isNotEmpty() }?.let { k to it } },
)

/** One BobNet line from a relay's rolling log (docs: concepts/bobnet), newest first. */
data class Chat(val id: String, val channel: String, val from: String, val star: String, val text: String, val time: Instant?)

fun chatFrom(r: JsonObject) = r.objs("messages").map {
    Chat(scalar(it["id"]).orEmpty(), it.str("channel"), it.str("replicant_name"), it.str("current_star"), it.str("message"), parseTime(it.str("time")))
}

fun channelsFrom(r: JsonObject) = r.objs("channels").map { it.str("name") }.filter { it.isNotEmpty() }

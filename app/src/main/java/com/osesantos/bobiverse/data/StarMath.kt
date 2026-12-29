package com.osesantos.bobiverse.data

import kotlin.math.hypot

/** A star with its distance in light years from the reference star. */
data class StarRow(val star: Star, val dist: Double)

/** Where the map measures from: the replicant's star, or the star it left while mid-surge. */
fun referenceStar(r: Replicant?): String = r?.star?.ifEmpty { r.from }.orEmpty()

/** Every known star, nearest first from [ref] (or the first visited star when [ref] is unknown). */
fun starList(stars: List<Star>, ref: String): List<StarRow> {
    val from = stars.firstOrNull { it.designation == ref } ?: stars.firstOrNull { it.visited } ?: Star("", lx = 0.0, ly = 0.0)
    return stars.map { StarRow(it, hypot(it.lx - from.lx, it.ly - from.ly)) }
        .sortedWith(compareBy({ it.dist }, { it.star.designation }))
}

/** The star a destination is in: the star itself, or the known star its code starts with (FAR-5-L4 → FAR). */
fun destStar(stars: List<Star>, destination: String): String =
    stars.map { it.designation }.filter { destination == it || destination.startsWith("$it-") }.maxByOrNull { it.length }.orEmpty()

/** A replicant surging between two known stars: where it left, where it goes, and how far along it is. */
data class Route(val from: Star, val to: Star, val progress: Double)

fun routes(s: Snapshot, now: java.time.Instant): List<Pair<Replicant, Route>> = s.replicants.mapNotNull { r ->
    val task = r.task ?: return@mapNotNull null
    val from = s.stars.firstOrNull { it.designation == r.star.ifEmpty { r.from } } ?: return@mapNotNull null
    val to = s.stars.firstOrNull { it.designation == destStar(s.stars, r.destination) } ?: return@mapNotNull null
    if (from.designation == to.designation) null else r to Route(from, to, task.progress(now))
}

/** The point at [progress] (0..1) along a straight route, in the map's unit square. */
fun along(route: Route): Pair<Double, Double> =
    (route.from.x + (route.to.x - route.from.x) * route.progress) to (route.from.y + (route.to.y - route.from.y) * route.progress)

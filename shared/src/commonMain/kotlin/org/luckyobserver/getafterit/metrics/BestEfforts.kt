package org.luckyobserver.getafterit.metrics

import kotlinx.serialization.Serializable

/** Best efforts over distances and up climbs, both in m. */
@Serializable
data class Efforts(val distancesM: List<Int>, val climbsM: List<Int>) {
    /** Both, each sorted once. */
    operator fun plus(other: Efforts) =
        Efforts((distancesM + other.distancesM).distinct().sorted(), (climbsM + other.climbsM).distinct().sorted())

    companion object {
        val NONE = Efforts(emptyList(), emptyList())
    }
}

private const val MILE = 1609
val RUN_EFFORTS = Efforts(listOf(
    400, 800, 1000, MILE, 2 * MILE + 1, 5000, 8000, 10_000, 15_000, 16_093, 20_000, 21_098, 25_000, 30_000, 42_195,
    50_000, 80_467, 100_000, 160_934,
), emptyList())
val WALK_EFFORTS = Efforts(listOf(MILE, 5000, 10_000, 21_098, 42_195), emptyList())
val BIKE_EFFORTS = Efforts(listOf(10_000, 20_000, 40_000, 100_000, 160_934), emptyList())
val HIKE_EFFORTS = Efforts(emptyList(), listOf(300, 500, 1000))

/** The race distances and climbs an activity's list is picked from, as well as its own. */
val STANDARD_EFFORTS = RUN_EFFORTS + WALK_EFFORTS + BIKE_EFFORTS + HIKE_EFFORTS

/** The best efforts a starter activity, by its id, shows; none for the rest. */
fun defaultEfforts(base: String): Efforts = when (base) {
    "Run" -> RUN_EFFORTS
    "Walk" -> WALK_EFFORTS
    "Bike" -> BIKE_EFFORTS
    "Hike" -> HIKE_EFFORTS
    else -> Efforts.NONE
}

/** Drops out-of-order points so the two-pointer window searches see non-decreasing distance and time. */
private fun monotonic(totals: List<Pair<Double, Long>>): List<Pair<Double, Long>> {
    if (totals.size < 2) return totals
    val out = ArrayList<Pair<Double, Long>>(totals.size)
    for (p in totals) {
        val prev = out.lastOrNull()
        if (prev != null && (p.first < prev.first || p.second < prev.second)) continue
        out += p
    }
    return out
}

/**
 * The fastest time, in ms, to cover each of [targets] in one go, from [totals]: the running total (distance or climb)
 * and time at each point. The start is placed between points, so an effort covers its target exactly.
 */
fun fastest(totals: List<Pair<Double, Long>>, targets: List<Int>): Map<Int, Long> = buildMap {
    val pts = monotonic(totals)
    if (pts.size < 2) return@buildMap
    for (target in targets) {
        if (target <= 0) continue
        var from = 0
        var best: Double? = null
        for (to in pts.indices) {
            val (endM, endMs) = pts[to]
            if (endM - pts[0].first < target) continue
            // The last point at least the target back from here.
            while (from + 1 < to && endM - pts[from + 1].first >= target) from++
            if (from + 1 >= pts.size || endM - pts[from].first < target) continue
            val (aM, aMs) = pts[from]
            val (bM, bMs) = pts[from + 1]
            val dm = bM - aM
            val startMs = if (dm <= 0.0) aMs.toDouble() else aMs + (endM - target - aM) / dm * (bMs - aMs)
            val elapsed = endMs - startMs
            if (elapsed > 0 && elapsed.isFinite() && (best == null || elapsed < best)) best = elapsed
        }
        best?.let { put(target, it.toLong()) }
    }
}

/** The times, in minutes, each summary keeps the farthest distance covered in. */
val FARTHEST_MINUTES = listOf(1, 5, 10, 20, 30, 60, 120)

/**
 * The most of [totals] (as for [fastest]) covered in each of [minutes] in one go; the window's start is placed
 * between points, so it lasts exactly that long.
 */
fun farthest(totals: List<Pair<Double, Long>>, minutes: List<Int>): Map<Int, Double> = buildMap {
    val pts = monotonic(totals)
    if (pts.size < 2) return@buildMap
    for (min in minutes) {
        if (min <= 0) continue
        val windowMs = min * 60_000L
        var from = 0
        var best: Double? = null
        for (to in pts.indices) {
            val (endM, endMs) = pts[to]
            if (endMs - pts[0].second < windowMs) continue
            // The last point at least the window back from here.
            while (from + 1 < to && endMs - pts[from + 1].second >= windowMs) from++
            if (from + 1 >= pts.size || endMs - pts[from].second < windowMs) continue
            val (aM, aMs) = pts[from]
            val (bM, bMs) = pts[from + 1]
            val dt = bMs - aMs
            val startM = if (dt <= 0L) aM else aM + (endMs - windowMs - aMs).toDouble() / dt * (bM - aM)
            val dist = endM - startM
            if (dist.isFinite() && (best == null || dist > best)) best = dist
        }
        best?.let { put(min, it) }
    }
}

/** The [n] fastest of [runs] over [target], each with its time, fastest first; from [efforts] of each, such as its best distances. */
fun ranked(runs: List<RunSummary>, target: Int, n: Int, efforts: (RunSummary) -> Map<Int, Long>): List<Pair<RunSummary, Long>> =
    runs.mapNotNull { run -> efforts(run)[target]?.let { run to it } }.sortedBy { it.second }.take(n)

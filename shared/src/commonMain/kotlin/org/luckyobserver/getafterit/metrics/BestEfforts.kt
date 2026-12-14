package org.luckyobserver.getafterit.metrics

/** Which best efforts an activity type shows: distances in m, or climbs in m. */
enum class EffortSet(val distancesM: List<Int>, val climbsM: List<Int>) {
    RUN(listOf(400, 1000, 1609, 5000, 10_000, 21_098, 42_195), emptyList()),
    WALK(listOf(1609, 5000, 10_000), emptyList()),
    BIKE(listOf(10_000, 20_000, 40_000, 100_000), emptyList()),
    HIKE(emptyList(), listOf(300, 500, 1000)),
    NONE(emptyList(), emptyList()),
}

/** Every distance any set shows; each activity's summary keeps them all, so changing a type's set needs no rework. */
val EFFORT_DISTANCES_M = EffortSet.entries.flatMap { it.distancesM }.distinct().sorted()

/** Every climb any set shows. */
val EFFORT_CLIMBS_M = EffortSet.entries.flatMap { it.climbsM }.distinct().sorted()

/**
 * The fastest time, in ms, to cover each of [targets] in one go, from [totals]: the running total (distance or climb)
 * and time at each point. The start is placed between points, so an effort covers its target exactly.
 */
fun fastest(totals: List<Pair<Double, Long>>, targets: List<Int>): Map<Int, Long> = buildMap {
    for (target in targets) {
        var from = 0
        var best: Double? = null
        for (to in totals.indices) {
            val (endM, endMs) = totals[to]
            if (endM - totals[0].first < target) continue
            // The last point at least the target back from here.
            while (endM - totals[from + 1].first >= target) from++
            val (aM, aMs) = totals[from]
            val (bM, bMs) = totals[from + 1]
            val startMs = aMs + (endM - target - aM) / (bM - aM) * (bMs - aMs)
            if (best == null || endMs - startMs < best) best = endMs - startMs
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
    for (min in minutes) {
        val windowMs = min * 60_000L
        var from = 0
        var best: Double? = null
        for ((endM, endMs) in totals) {
            if (endMs - totals[0].second < windowMs) continue
            // The last point at least the window back from here.
            while (endMs - totals[from + 1].second >= windowMs) from++
            val (aM, aMs) = totals[from]
            val (bM, bMs) = totals[from + 1]
            val startM = aM + (endMs - windowMs - aMs).toDouble() / (bMs - aMs) * (bM - aM)
            if (best == null || endM - startM > best) best = endM - startM
        }
        best?.let { put(min, it) }
    }
}

/** The [n] fastest of [runs] over [target], each with its time, fastest first; from [efforts] of each, such as its best distances. */
fun ranked(runs: List<RunSummary>, target: Int, n: Int, efforts: (RunSummary) -> Map<Int, Long>): List<Pair<RunSummary, Long>> =
    runs.mapNotNull { run -> efforts(run)[target]?.let { run to it } }.sortedBy { it.second }.take(n)

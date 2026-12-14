package org.luckyobserver.getafterit.metrics

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/**
 * How hard [run] was, as a relative, personal number: Edwards TRIMP, the minutes in each heart rate zone times the
 * zone's number. A [workout] rated for effort counts session RPE instead, the rating times its minutes, since heart
 * rate undercounts lifting.
 */
fun load(run: RunSummary, workout: Boolean): Double {
    if (workout && run.rpe != null) return run.rpe * run.elapsedMs / 60_000.0
    return run.zoneMs.withIndex().sumOf { (zone, ms) -> ms / 60_000.0 * (zone + 1) }
}

/** Fitness and fatigue on [day]: load averaged over about 42 and 7 days. */
data class Form(val day: LocalDate, val fitness: Double, val fatigue: Double)

/** [Form] each day from the first of [runs] to [today], with each run's [load]. */
fun Calendar.form(runs: List<RunSummary>, load: (RunSummary) -> Double, today: LocalDate): List<Form> {
    if (runs.isEmpty()) return emptyList()
    val byDay = runs.groupBy(::day).mapValues { (_, r) -> r.sumOf(load) }
    var fitness = 0.0
    var fatigue = 0.0
    return generateSequence(byDay.keys.min()) { it.plus(1, DateTimeUnit.DAY) }.takeWhile { it <= today }.map { d ->
        val l = byDay[d] ?: 0.0
        fitness += (l - fitness) / FITNESS_DAYS
        fatigue += (l - fatigue) / FATIGUE_DAYS
        Form(d, fitness, fatigue)
    }.toList()
}

/**
 * Speed per heartbeat (m/min per bpm) for a steady activity: most of its heart rate time in zones 1 and 2, and an even
 * speed. Null otherwise, since hills, intervals and hard efforts say little about aerobic fitness.
 */
fun efficiency(run: RunSummary): Double? {
    val hr = run.avgHr ?: return null
    val zoneTotal = run.zoneMs.sum()
    if (run.movingMs == 0L || zoneTotal == 0L || (run.zoneMs[0] + run.zoneMs[1]) < STEADY_ZONE_SHARE * zoneTotal) return null
    if ((run.speedCv ?: return null) > STEADY_SPEED_CV) return null
    return run.distM / (run.movingMs / 60_000.0) / hr
}

/** The median of [runs]' heart rates at paces from [fromSKm] up to [toSKm] s/km, by month (its first day), for months with any. */
fun Calendar.hrAtPace(runs: List<RunSummary>, fromSKm: Int, toSKm: Int): List<Pair<LocalDate, Int>> =
    runs.groupBy { day(it).let { d -> LocalDate(d.year, d.month, 1) } }
        .mapValues { (_, r) -> r.flatMap { run -> run.hrByPace.filterKeys { it in fromSKm until toSKm }.values }.sorted() }
        .filterValues { it.isNotEmpty() }
        .map { (month, hrs) -> month to hrs[hrs.size / 2] }
        .sortedBy { it.first }

private const val FITNESS_DAYS = 42.0
private const val FATIGUE_DAYS = 7.0
private const val STEADY_ZONE_SHARE = 0.8
private const val STEADY_SPEED_CV = 0.15

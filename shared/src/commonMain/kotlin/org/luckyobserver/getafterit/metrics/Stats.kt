package org.luckyobserver.getafterit.metrics

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.luckyobserver.getafterit.settings.Kind
import kotlin.math.roundToInt

/** What Stats looks at: every activity, those of one [kind], or those of some [types] of it. */
data class Scope(val kind: Kind? = null, val types: Set<String>? = null) {
    fun of(runs: List<RunSummary>, kindOf: (String) -> Kind) =
        runs.filter { (types == null || it.activity in types) && (kind == null || kindOf(it.activity) == kind) }
}

/** A sum Stats shows; each means something only for some kinds of activity. */
enum class Metric {
    COUNT, TIME, DISTANCE, CLIMB, RUNS, VERTICAL, DOWNHILL;

    /** Over [runs]: seconds for [TIME], metres for lengths. Workouts' time is their time less pauses. */
    fun sum(runs: List<RunSummary>, kindOf: (String) -> Kind): Double = runs.sumOf {
        when (this) {
            COUNT -> 1.0
            TIME -> (if (kindOf(it.activity) == Kind.WORKOUT) it.timeMs else it.movingMs) / 1000.0
            DISTANCE -> it.distM
            CLIMB -> it.gainM
            RUNS -> it.skiRuns.toDouble()
            VERTICAL -> it.descentM
            DOWNHILL -> it.downhillM
        }
    }

    companion object {
        /** The metrics that mean something for [kind]; across kinds (null), only those every activity has. */
        fun of(kind: Kind?): List<Metric> = when (kind) {
            null, Kind.WORKOUT -> listOf(TIME, COUNT)
            Kind.GPS -> listOf(DISTANCE, TIME, CLIMB, COUNT)
            Kind.SKI -> listOf(VERTICAL, RUNS, DOWNHILL, TIME, COUNT)
        }
    }
}

/**
 * The days a period's totals cover, [from] up to [until], and the days of the period before they're
 * compared with. A period still going on ([partial]) is compared with as many days of the one before.
 */
data class Window(val from: LocalDate, val until: LocalDate, val beforeFrom: LocalDate, val beforeUntil: LocalDate, val partial: Boolean)

fun Calendar.window(period: Period, start: LocalDate, today: LocalDate): Window {
    val end = next(period, start)
    val before = previous(period, start)
    if (today < start || today >= end) return Window(start, end, before, start, partial = false)
    return partial(start, today, before)
}

/** A custom range, [from] up to [until], compared with as many days just before it; partial when it holds [today]. */
fun rangeWindow(from: LocalDate, until: LocalDate, today: LocalDate): Window {
    val before = from.minus(from.daysUntil(until), DateTimeUnit.DAY)
    if (today < from || today >= until) return Window(from, until, before, from, partial = false)
    return partial(from, today, before)
}

private fun partial(start: LocalDate, today: LocalDate, before: LocalDate): Window {
    val days = start.daysUntil(today) + 1
    return Window(start, today.plus(1, DateTimeUnit.DAY), before, minOf(before.plus(days, DateTimeUnit.DAY), start), partial = true)
}

/**
 * The bars of a [period]'s chart, each a first day and the day after its last: a week's days, a month's weeks,
 * a year's months; for All, the years from [first]'s to [last]'s.
 */
fun Calendar.buckets(period: Period, start: LocalDate, first: LocalDate, last: LocalDate): List<Pair<LocalDate, LocalDate>> {
    val end = next(period, start)
    return when (period) {
        Period.WEEK -> (0 until 7).map { start.plus(it, DateTimeUnit.DAY) }.map { it to it.plus(1, DateTimeUnit.DAY) }
        Period.MONTH -> generateSequence(this.start(Period.WEEK, start)) { it.plus(1, DateTimeUnit.WEEK) }.takeWhile { it < end }
            .map { maxOf(it, start) to minOf(it.plus(1, DateTimeUnit.WEEK), end) }.toList()
        Period.YEAR, Period.SEASON -> (0 until 12).map { start.plus(it, DateTimeUnit.MONTH) }.map { it to it.plus(1, DateTimeUnit.MONTH) }
        Period.ALL -> (first.year..last.year).map { LocalDate(it, 1, 1) to LocalDate(it + 1, 1, 1) }
    }
}

/** A custom range's bars, [from] up to [until]: days up to a month, weeks up to half a year, else months; each cut to the range. */
fun Calendar.buckets(from: LocalDate, until: LocalDate): List<Pair<LocalDate, LocalDate>> {
    val days = from.daysUntil(until)
    val (first, unit) = when {
        days <= 31 -> from to DateTimeUnit.DAY
        days <= 183 -> start(Period.WEEK, from) to DateTimeUnit.WEEK
        else -> LocalDate(from.year, from.month, 1) to DateTimeUnit.MONTH
    }
    return generateSequence(first) { it.plus(1, unit) }.takeWhile { it < until }.map { maxOf(it, from) to minOf(it.plus(1, unit), until) }.toList()
}

/**
 * Each [period] (a year, or a ski season) of [runs] from the first's to [today]'s, by its first day, with [metric]'s
 * running total at the end of each of its days; the one under way stops at [today].
 */
fun Calendar.cumulative(runs: List<RunSummary>, period: Period, metric: Metric, kindOf: (String) -> Kind, today: LocalDate): List<Pair<LocalDate, List<Double>>> {
    if (runs.isEmpty()) return emptyList()
    val byDay = runs.groupBy(::day)
    val current = start(period, today)
    return generateSequence(start(period, byDay.keys.min())) { next(period, it) }.takeWhile { it <= current }.map { first ->
        val days = first.daysUntil(if (first == current) today.plus(1, DateTimeUnit.DAY) else next(period, first))
        var total = 0.0
        first to (0 until days).map { i ->
            total += byDay[first.plus(i, DateTimeUnit.DAY)]?.let { metric.sum(it, kindOf) } ?: 0.0
            total
        }
    }.toList()
}

/** How regularly some activities happen: the most days and weeks in a row with one, and the most days between two. */
data class Consistency(val streakDays: Int, val streakWeeks: Int, val breakDays: Int)

fun Calendar.consistency(runs: List<RunSummary>): Consistency {
    val days = runs.map(::day).distinct().sorted()
    val weeks = days.map { start(Period.WEEK, it) }.distinct()
    return Consistency(inARow(days, DateTimeUnit.DAY), inARow(weeks, DateTimeUnit.WEEK), days.zipWithNext { a, b -> a.daysUntil(b) - 1 }.maxOrNull() ?: 0)
}

/** The most of [sorted] that follow each other a [unit] apart. */
private fun inARow(sorted: List<LocalDate>, unit: DateTimeUnit.DateBased): Int {
    var best = 0
    var run = 0
    sorted.forEachIndexed { i, d ->
        run = if (i > 0 && sorted[i - 1].plus(1, unit) == d) run + 1 else 1
        best = maxOf(best, run)
    }
    return best
}

/** How many of [runs] started on each day of the week, from the week's first day. */
fun Calendar.byWeekday(runs: List<RunSummary>): List<Int> {
    val first = start(Period.WEEK, LocalDate(2026, 1, 1))
    return (0 until 7).map { i -> first.plus(i, DateTimeUnit.DAY).dayOfWeek }.map { wd -> runs.count { day(it).dayOfWeek == wd } }
}

/** [now] against [before] in whole percent, or null when there's nothing before to compare with. */
fun change(now: Double, before: Double): Int? = if (before <= 0) null else ((now - before) / before * 100).roundToInt()

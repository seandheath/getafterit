package org.luckyobserver.getafterit.metrics

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

enum class Period { WEEK, MONTH, YEAR, ALL }

/** Sums over some activities; workouts count toward [count] and [movingMs] but have no distance or climb. */
data class Totals(val count: Int, val movingMs: Long, val distM: Double, val gainM: Double)

/** [isWorkout] says which activity types are workouts, whose time is their elapsed time. */
fun totals(runs: List<RunSummary>, isWorkout: (String) -> Boolean) = Totals(
    count = runs.size,
    movingMs = runs.sumOf { if (isWorkout(it.activity)) it.elapsedMs else it.movingMs },
    distM = runs.sumOf { it.distM },
    gainM = runs.sumOf { it.gainM },
)

/** Where each period starts and how long it is, in [zone] with weeks starting on [weekStart]. */
class Calendar(val zone: ZoneId, private val weekStart: DayOfWeek) {
    fun start(period: Period, day: LocalDate): LocalDate = when (period) {
        Period.WEEK -> day.with(TemporalAdjusters.previousOrSame(weekStart))
        Period.MONTH -> day.withDayOfMonth(1)
        Period.YEAR, Period.ALL -> day.withDayOfYear(1)
    }

    fun next(period: Period, start: LocalDate): LocalDate = when (period) {
        Period.WEEK -> start.plusWeeks(1)
        Period.MONTH -> start.plusMonths(1)
        Period.YEAR, Period.ALL -> start.plusYears(1)
    }

    fun previous(period: Period, start: LocalDate): LocalDate = when (period) {
        Period.WEEK -> start.minusWeeks(1)
        Period.MONTH -> start.minusMonths(1)
        Period.YEAR, Period.ALL -> start.minusYears(1)
    }

    fun day(run: RunSummary): LocalDate = ZonedDateTime.ofInstant(Instant.ofEpochMilli(run.startMs), zone).toLocalDate()

    fun millis(day: LocalDate) = day.atStartOfDay(zone).toInstant().toEpochMilli()

    /** Activities from [from] up to, not including, [until]. */
    fun between(runs: List<RunSummary>, from: LocalDate, until: LocalDate) =
        runs.filter { it.startMs >= millis(from) && it.startMs < millis(until) }
}

/**
 * Totals for the period beginning [start] and for the one before it. For the period still under way,
 * the one before counts only up to the same point, for "vs last week"; for a past period both are whole.
 */
fun periodTotals(
    runs: List<RunSummary>, isWorkout: (String) -> Boolean, period: Period, start: LocalDate, nowMs: Long, cal: Calendar,
): Pair<Totals, Totals?> {
    if (period == Period.ALL) return totals(runs, isWorkout) to null
    val prevStart = cal.previous(period, start)
    val next = cal.next(period, start)
    if (nowMs >= cal.millis(next)) return totals(cal.between(runs, start, next), isWorkout) to totals(cal.between(runs, prevStart, start), isWorkout)
    val elapsed = nowMs - cal.millis(start)
    val current = runs.filter { it.startMs >= cal.millis(start) && it.startMs <= nowMs }
    val previous = runs.filter { it.startMs >= cal.millis(prevStart) && it.startMs <= cal.millis(prevStart) + elapsed }
    return totals(current, isWorkout) to totals(previous, isWorkout)
}

/** The last [count] periods, oldest first, each with its start day; for All, every year since the first activity. */
fun buckets(
    runs: List<RunSummary>, isWorkout: (String) -> Boolean, period: Period, today: LocalDate, cal: Calendar, count: Int = 12,
): List<Pair<LocalDate, Totals>> {
    val last = cal.start(period, today)
    val first = if (period == Period.ALL) {
        cal.start(period, runs.minOfOrNull { cal.day(it) } ?: today)
    } else {
        generateSequence(last) { cal.previous(period, it) }.elementAt(count - 1)
    }
    return generateSequence(first) { cal.next(period, it) }.takeWhile { !it.isAfter(last) }
        .map { start -> start to totals(cal.between(runs, start, cal.next(period, start)), isWorkout) }
        .toList()
}

/** Weeks in a row, ending this week or last, with at least one activity. */
fun weekStreak(runs: List<RunSummary>, today: LocalDate, cal: Calendar): Int {
    val weeks = runs.map { cal.start(Period.WEEK, cal.day(it)) }.toSet()
    var week = cal.start(Period.WEEK, today)
    if (week !in weeks) week = cal.previous(Period.WEEK, week)  // this week isn't over yet
    var streak = 0
    while (week in weeks) {
        streak++
        week = cal.previous(Period.WEEK, week)
    }
    return streak
}

/**
 * Each day's recordings of a ski activity ([isSki]) as one, as History shows them: a stop for lunch
 * doesn't split the day. As History counts skiing, distance is downhill distance only and riding a
 * lift isn't climb.
 */
fun skiDays(runs: List<RunSummary>, isSki: (String) -> Boolean, zone: ZoneId): List<RunSummary> {
    val (ski, other) = runs.partition { isSki(it.activity) }
    val days = ski.groupBy { it.activity to Instant.ofEpochMilli(it.startMs).atZone(zone).toLocalDate() }.values.map { parts ->
        val p = parts.sortedBy { it.startMs }
        val hrMs = p.filter { it.avgHr != null }.sumOf { it.elapsedMs }
        RunSummary(
            file = p.first().file,
            title = p.first().title,
            activity = p.first().activity,
            startMs = p.first().startMs,
            elapsedMs = p.last().startMs + p.last().elapsedMs - p.first().startMs,
            movingMs = p.sumOf { it.movingMs },
            distM = p.sumOf { it.downhillM },
            gainM = 0.0,
            lossM = p.sumOf { it.lossM },
            maxEleM = p.mapNotNull { it.maxEleM }.maxOrNull(),
            avgHr = if (hrMs == 0L) null else (p.sumOf { (it.avgHr ?: 0) * it.elapsedMs } / hrMs).toInt(),
            maxHr = p.mapNotNull { it.maxHr }.maxOrNull(),
            skiRuns = p.sumOf { it.skiRuns },
            downhillM = p.sumOf { it.downhillM },
            descentM = p.sumOf { it.descentM },
            topSpeedMps = p.maxOf { it.topSpeedMps },
            downhillMs = p.sumOf { it.downhillMs },
            liftMs = p.sumOf { it.liftMs },
            parts = p.map { it.file },
        )
    }
    return other + days
}

/** Best efforts across every activity, or null when none qualifies; ski days have records of their own. */
class Records(runs: List<RunSummary>, isWorkout: (String) -> Boolean, isSki: (String) -> Boolean) {
    private val moving = runs.filter { !isWorkout(it.activity) && !isSki(it.activity) }
    private val ski = runs.filter { isSki(it.activity) }
    val topSpeed = ski.maxByOrNull { it.topSpeedMps }?.takeIf { it.topSpeedMps > 0 }
    val mostVertical = ski.maxByOrNull { it.descentM }?.takeIf { it.descentM > 0 }
    val longest = moving.maxByOrNull { it.distM }?.takeIf { it.distM > 0 }
    val mostClimb = moving.maxByOrNull { it.gainM }?.takeIf { it.gainM > 0 }
    val longestTime = moving.maxByOrNull { it.movingMs }?.takeIf { it.movingMs > 0 }
    /** Fastest average pace over at least 5 km, so a jog to the corner doesn't count. */
    val fastest = moving.filter { it.distM >= 5000 }.minByOrNull { it.movingMs / it.distM }
}

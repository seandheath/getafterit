package org.luckyobserver.getafterit.metrics

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import kotlin.time.Clock
import kotlin.time.Instant
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.settings.Kind

/** A ski [SEASON] is a year from [Calendar]'s season start. */
enum class Period { WEEK, MONTH, YEAR, SEASON, ALL }

/** Sums over some activities; workouts count toward [count] and [movingMs] but have no distance or climb. */
data class Totals(val count: Int, val movingMs: Long, val distM: Double, val gainM: Double)

/** [isWorkout] says which activity types are workouts, whose time is their elapsed time. */
fun totals(runs: List<RunSummary>, isWorkout: (String) -> Boolean) = Totals(
    count = runs.size,
    movingMs = runs.sumOf { if (isWorkout(it.activity)) it.timeMs else it.movingMs },
    distM = runs.sumOf { it.distM },
    gainM = runs.sumOf { it.gainM },
)

/** Where each period starts and how long it is, in [zone] with weeks starting on [weekStart] and ski seasons on the first of [seasonMonth]. */
class Calendar(val zone: TimeZone, private val weekStart: DayOfWeek, private val seasonMonth: Int = 7) {
    fun today(): LocalDate = Clock.System.todayIn(zone)

    fun start(period: Period, day: LocalDate): LocalDate = when (period) {
        Period.WEEK -> day.minus((day.dayOfWeek.isoDayNumber - weekStart.isoDayNumber + 7) % 7, DateTimeUnit.DAY)
        Period.MONTH -> LocalDate(day.year, day.month, 1)
        Period.YEAR, Period.ALL -> LocalDate(day.year, 1, 1)
        Period.SEASON -> LocalDate(if (day.month.number >= seasonMonth) day.year else day.year - 1, seasonMonth, 1)
    }

    fun next(period: Period, start: LocalDate): LocalDate = start.plus(1, unit(period))

    fun previous(period: Period, start: LocalDate): LocalDate = start.minus(1, unit(period))

    private fun unit(period: Period) = when (period) {
        Period.WEEK -> DateTimeUnit.WEEK
        Period.MONTH -> DateTimeUnit.MONTH
        Period.YEAR, Period.SEASON, Period.ALL -> DateTimeUnit.YEAR
    }

    fun day(run: RunSummary): LocalDate = Instant.fromEpochMilliseconds(run.startMs).toLocalDateTime(zone).date

    fun millis(day: LocalDate) = day.atStartOfDayIn(zone).toEpochMilliseconds()

    /** Activities from [from] up to, not including, [until]. */
    fun between(runs: List<RunSummary>, from: LocalDate, until: LocalDate) =
        runs.filter { it.startMs >= millis(from) && it.startMs < millis(until) }
}

/**
 * Each day's recordings of a ski activity ([isSki]) as one, newest first among the rest, as History shows them: a stop for lunch
 * doesn't split the day. As History counts skiing, distance is downhill distance only and riding a
 * lift isn't climb.
 */
fun skiDays(runs: List<RunSummary>, isSki: (String) -> Boolean, zone: TimeZone): List<RunSummary> {
    val (ski, other) = runs.partition { isSki(it.activity) }
    val days = ski.groupBy { it.activity to Instant.fromEpochMilliseconds(it.startMs).toLocalDateTime(zone).date }.values.map { parts ->
        val p = parts.sortedBy { it.startMs }
        val hrMs = p.filter { it.avgHr != null }.sumOf { it.elapsedMs }
        val top = p.maxBy { it.topSpeedMps }
        val fastest = p.maxBy { it.maxSpeedMps }
        RunSummary(
            file = p.first().file,
            title = p.first().title,
            activity = p.first().activity,
            startMs = p.first().startMs,
            elapsedMs = p.maxOf { it.startMs + it.elapsedMs } - p.first().startMs,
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
            topSpeedMps = top.topSpeedMps,
            downhillMs = p.sumOf { it.downhillMs },
            liftMs = p.sumOf { it.liftMs },
            topSpeedAtMs = top.topSpeedAtMs,
            maxSpeedMps = fastest.maxSpeedMps,
            maxSpeedAtMs = fastest.maxSpeedAtMs,
            minEleM = p.mapNotNull { it.minEleM }.minOrNull(),
            lifts = p.sumOf { it.lifts },
            longestRunM = p.maxOf { it.longestRunM },
            tallestRunM = p.maxOf { it.tallestRunM },
            bestDistances = p.map { it.bestDistances }.reduce { a, b -> a + b.mapValues { (k, v) -> minOf(v, a[k] ?: v) } },
            bestClimbs = p.map { it.bestClimbs }.reduce { a, b -> a + b.mapValues { (k, v) -> minOf(v, a[k] ?: v) } },
            zoneMs = p.map { it.zoneMs }.reduce { a, b -> a.zip(b, Long::plus) },
            zoneStarts = p.first().zoneStarts,
            stoppedMps = p.first().stoppedMps,
            rpe = p.first().rpe,
            farthestM = p.map { it.farthestM }.reduce { a, b -> a + b.mapValues { (k, v) -> maxOf(v, a[k] ?: v) } },
            bestClimbRateMh = p.mapNotNull { it.bestClimbRateMh }.maxOrNull(),
            climbingHr = null,
            // A ski day keeps its notes in its first part.
            notes = p.first().notes,
            centre = p.mapNotNull { it.centre }.takeIf { it.isNotEmpty() }?.let { at -> LatLon(at.map { it.lat }.average(), at.map { it.lon }.average()) },
            timeMs = p.sumOf { it.timeMs },
            outline = outline(p.flatMap { it.outline }),
            efforts = p.first().efforts,
            parts = p.map { it.file },
        )
    }
    return (other + days).sortedByDescending { it.startMs }
}

/** A figure an activity can set a record for; the lowest wins where [lowerWins], else the highest. */
enum class RecordOf(val lowerWins: Boolean = false) {
    /** The fastest over a distance or up a climb, in ms. */
    DISTANCE_TIME(true), CLIMB_TIME(true),
    /** The farthest in a time, in m. */
    FARTHEST,
    DISTANCE, CLIMB, MOVING_TIME, TOP_SPEED, VERTICAL, RUNS, LONGEST_RUN, TALLEST_RUN, PEAK_ALTITUDE, WORKOUT_TIME, AVG_HR,
}

/** A record of [of] set at [value]; [target] is the distance or climb in m, or the time in minutes, where it has one. */
data class SetRecord(val of: RecordOf, val target: Int, val value: Double)

/**
 * The records [run] set: each figure where it beat every one of [earlier] (its type's activities before it) that has
 * it. [kind] picks the figures, and [efforts] the best efforts; the farthest in a time counts with best distances.
 */
fun recordsSet(run: RunSummary, earlier: List<RunSummary>, kind: Kind, efforts: Efforts): List<SetRecord> {
    fun figure(of: RecordOf, target: Int = 0, value: (RunSummary) -> Double?) = Triple(of, target, value)
    val figures = when (kind) {
        Kind.GPS -> efforts.distancesM.map { m -> figure(RecordOf.DISTANCE_TIME, m) { it.bestDistances[m]?.toDouble() } } +
            efforts.climbsM.map { m -> figure(RecordOf.CLIMB_TIME, m) { it.bestClimbs[m]?.toDouble() } } +
            (if (efforts.distancesM.isNotEmpty()) FARTHEST_MINUTES else emptyList())
                .map { min -> figure(RecordOf.FARTHEST, min) { it.farthestM[min] } } +
            listOf(figure(RecordOf.DISTANCE) { it.distM }, figure(RecordOf.CLIMB) { it.gainM }, figure(RecordOf.MOVING_TIME) { it.movingMs.toDouble() })
        Kind.SKI -> listOf(
            figure(RecordOf.TOP_SPEED) { it.topSpeedMps }, figure(RecordOf.VERTICAL) { it.descentM },
            figure(RecordOf.RUNS) { it.skiRuns.toDouble() }, figure(RecordOf.LONGEST_RUN) { it.longestRunM },
            figure(RecordOf.TALLEST_RUN) { it.tallestRunM }, figure(RecordOf.PEAK_ALTITUDE) { it.maxEleM },
        )
        Kind.WORKOUT -> listOf(figure(RecordOf.WORKOUT_TIME) { it.timeMs.toDouble() }, figure(RecordOf.AVG_HR) { it.avgHr?.toDouble() })
    }
    return figures.mapNotNull { (of, target, value) ->
        val mine = value(run)?.takeIf { it > 0 } ?: return@mapNotNull null
        val theirs = earlier.mapNotNull(value).filter { it > 0 }
        if (theirs.isEmpty()) return@mapNotNull null
        SetRecord(of, target, mine).takeIf { if (of.lowerWins) mine < theirs.min() else mine > theirs.max() }
    }
}

/** Best efforts across every activity, or null when none qualifies; workouts and ski days have records of their own. */
class Records(runs: List<RunSummary>, isWorkout: (String) -> Boolean, isSki: (String) -> Boolean) {
    private val moving = runs.filter { !isWorkout(it.activity) && !isSki(it.activity) }
    private val workouts = runs.filter { isWorkout(it.activity) }
    private val ski = runs.filter { isSki(it.activity) }
    val topSpeed = ski.maxByOrNull { it.topSpeedMps }?.takeIf { it.topSpeedMps > 0 }
    val mostVertical = ski.maxByOrNull { it.descentM }?.takeIf { it.descentM > 0 }
    val mostRuns = ski.maxByOrNull { it.skiRuns }?.takeIf { it.skiRuns > 0 }
    val longestRun = ski.maxByOrNull { it.longestRunM }?.takeIf { it.longestRunM > 0 }
    val tallestRun = ski.maxByOrNull { it.tallestRunM }?.takeIf { it.tallestRunM > 0 }
    val peakAltitude = ski.filter { it.maxEleM != null }.maxByOrNull { it.maxEleM!! }
    val longestWorkout = workouts.maxByOrNull { it.timeMs }?.takeIf { it.timeMs > 0 }
    val highestAvgHr = workouts.filter { it.avgHr != null }.maxByOrNull { it.avgHr!! }
    val longest = moving.maxByOrNull { it.distM }?.takeIf { it.distM > 0 }
    val mostClimb = moving.maxByOrNull { it.gainM }?.takeIf { it.gainM > 0 }
    val longestTime = moving.maxByOrNull { it.movingMs }?.takeIf { it.movingMs > 0 }
    /** Fastest average pace over at least 5 km, so a jog to the corner doesn't count. */
    val fastest = moving.filter { it.distM >= 5000 && it.movingMs > 0 }.minByOrNull { it.movingMs / it.distM }
}

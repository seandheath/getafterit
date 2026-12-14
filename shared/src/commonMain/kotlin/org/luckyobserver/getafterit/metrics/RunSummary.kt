package org.luckyobserver.getafterit.metrics

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.luckyobserver.getafterit.course.LatLon
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** What the history screens show for one run, worked out once from its points. */
@Serializable
data class RunSummary(
    val file: String,
    val title: String,
    val activity: String,
    val startMs: Long,
    val elapsedMs: Long,
    val movingMs: Long,
    val distM: Double,
    val gainM: Double,
    val lossM: Double,
    val maxEleM: Double?,
    val avgHr: Int?,
    val maxHr: Int?,
    /** As if the activity were skiing: runs, their distance and drop, and the top speed on them. */
    val skiRuns: Int,
    val downhillM: Double,
    val descentM: Double,
    val topSpeedMps: Double,
    /** Moving time on the ski runs, and time on lifts. */
    val downhillMs: Long,
    val liftMs: Long,
    /** When the ski top speed was reached. */
    val topSpeedAtMs: Long?,
    /** The fastest speed anywhere in the activity that the ground covered bears out (see [topSpeed]), and when. */
    val maxSpeedMps: Double,
    val maxSpeedAtMs: Long?,
    val minEleM: Double?,
    /** Lift rides, as [SkiTracker] counts them. */
    val lifts: Int,
    /** The longest ski run's distance, and the biggest drop of one. */
    val longestRunM: Double,
    val tallestRunM: Double,
    /** The fastest time in ms over each of [EFFORT_DISTANCES_M] it covers, and up each of [EFFORT_CLIMBS_M]. */
    val bestDistances: Map<Int, Long>,
    val bestClimbs: Map<Int, Long>,
    /** The time in each heart rate zone, and the bpm each zone started at then. */
    val zoneMs: List<Long>,
    val zoneStarts: List<Int>,
    /** The auto-pause speed its moving time was counted with. */
    val stoppedMps: Double,
    /** How hard it felt, 1 to 10, if rated. */
    val rpe: Int?,
    /** How much the moving speed varied: its standard deviation over its mean; null with under a minute of speeds. */
    val speedCv: Double?,
    /** For an hour or more with heart rate: how far speed per heartbeat fell from the first half of the moving time to the second, in percent. */
    val decouplingPct: Double?,
    /** Median heart rate at each pace held for a minute or more, by the pace's [PACE_BAND_S] s/km band (its start). */
    val hrByPace: Map<Int, Int>,
    /** The farthest it went in each of [FARTHEST_MINUTES], in m. */
    val farthestM: Map<Int, Double>,
    /** The most climbed in [CLIMB_RATE_MINUTES], as m an hour; null on a shorter activity. */
    val bestClimbRateMh: Double?,
    /** The average heart rate while climbing; null without one. */
    val climbingHr: Int?,
    /** The notes written on it, for searching. */
    val notes: String,
    /** The middle of where it went, null without a position: for a ski day, its area. */
    val centre: LatLon?,
    /** The saved files this is made of: more than one for a ski day recorded in parts (see [skiDays]). */
    @Transient val parts: List<String> = listOf(file),
)

/**
 * Totals for [track], worked out from its points, with heart rate zones starting at [zoneStarts] bpm and moving
 * at [stoppedMps] or more.
 */
fun summarize(file: String, track: Track, zoneStarts: List<Int>, stoppedMps: Double): RunSummary {
    val stats = TrackStats(CLIMB_STEP_M, stoppedMps)
    val ski = SkiTracker()
    val distances = mutableListOf<Pair<Double, Long>>()
    val climbs = mutableListOf<Pair<Double, Long>>()
    val moving = mutableListOf<Triple<Double, Long, Int?>>()  // distance, moving time and heart rate at each point
    track.segments.forEachIndexed { i, segment ->
        if (i > 0) {
            stats.newSegment()
            ski.newSegment()
        }
        segment.forEach {
            stats.add(it)
            ski.add(it)
            distances += stats.distM to it.timeMs
            climbs += stats.gainM to it.timeMs
            moving += Triple(stats.distM, stats.movingMs, it.hr)
        }
    }
    ski.finish()
    val runs = ski.runs
    val topRun = runs.maxByOrNull { it.topMps }
    val fastest = track.segments.mapNotNull(::topSpeed).maxByOrNull { it.speedMps!! }
    val points = track.segments.flatten()
    val hrs = points.mapNotNull { it.hr }
    return RunSummary(
        file = file,
        title = track.name.ifEmpty { file.removeSuffix(".gpx") },
        activity = track.activity,
        startMs = points.first().timeMs,
        elapsedMs = points.last().timeMs - points.first().timeMs,
        movingMs = stats.movingMs,
        distM = track.distanceM ?: stats.distM,
        gainM = stats.gainM,
        lossM = stats.lossM,
        maxEleM = points.mapNotNull { it.eleM }.maxOrNull(),
        avgHr = if (hrs.isEmpty()) null else hrs.average().roundToInt(),
        maxHr = hrs.maxOrNull(),
        skiRuns = runs.size,
        downhillM = runs.sumOf { it.distM },
        descentM = runs.sumOf { it.dropM },
        topSpeedMps = topRun?.topMps ?: 0.0,
        downhillMs = runs.sumOf { it.movingMs },
        liftMs = ski.lifts.sumOf { it.end.timeMs - it.start.timeMs },
        topSpeedAtMs = topRun?.topAtMs,
        maxSpeedMps = fastest?.speedMps ?: 0.0,
        maxSpeedAtMs = fastest?.timeMs,
        minEleM = points.mapNotNull { it.eleM }.minOrNull(),
        lifts = ski.lifts.size,
        longestRunM = runs.maxOfOrNull { it.distM } ?: 0.0,
        tallestRunM = runs.maxOfOrNull { it.dropM } ?: 0.0,
        bestDistances = fastest(distances, EFFORT_DISTANCES_M),
        bestClimbs = fastest(climbs, EFFORT_CLIMBS_M),
        zoneMs = zoneMs(track.segments, zoneStarts),
        zoneStarts = zoneStarts,
        stoppedMps = stoppedMps,
        rpe = track.rpe,
        speedCv = speedCv(points),
        decouplingPct = decoupling(moving),
        hrByPace = hrByPace(points),
        farthestM = farthest(distances, FARTHEST_MINUTES),
        bestClimbRateMh = farthest(climbs, listOf(CLIMB_RATE_MINUTES))[CLIMB_RATE_MINUTES]?.let { it * 60 / CLIMB_RATE_MINUTES },
        climbingHr = climbingHr(points),
        notes = track.notes,
        centre = points.filter { it.lat != null }.takeIf { it.isNotEmpty() }?.let { at -> LatLon(at.map { it.lat!! }.average(), at.map { it.lon!! }.average()) },
    )
}

/** The average heart rate from the low to the high of each climb the activity's Climbs list. */
private fun climbingHr(points: List<TrackPoint>): Int? {
    val climbs = rises(points) { it.eleM }
    return points.filter { p -> p.hr != null && climbs.any { (low, high) -> p.timeMs in low.timeMs..high.timeMs } }
        .takeIf { it.isNotEmpty() }?.map { it.hr!! }?.average()?.roundToInt()
}

private fun speedCv(points: List<TrackPoint>): Double? {
    val speeds = points.mapNotNull { it.speedMps }.filter { it > PaceFilter.STOPPED_MPS }
    if (speeds.size < 60) return null
    val mean = speeds.average()
    return sqrt(speeds.sumOf { (it - mean) * (it - mean) } / speeds.size) / mean
}

private fun decoupling(moving: List<Triple<Double, Long, Int?>>): Double? {
    val (totalM, totalMs) = moving.last().let { it.first to it.second }
    if (totalMs < DECOUPLING_MIN_MS || moving.none { it.third != null }) return null
    val (first, second) = moving.partition { it.second <= totalMs / 2 }
    fun ef(half: List<Triple<Double, Long, Int?>>, m: Double, ms: Long) =
        half.mapNotNull { it.third }.takeIf { it.isNotEmpty() }?.average()?.let { hr -> m / ms / hr }
    val half = first.last()
    val a = ef(first, half.first, half.second) ?: return null
    val b = ef(second, totalM - half.first, totalMs - half.second) ?: return null
    return (a - b) / a * 100
}

private fun hrByPace(points: List<TrackPoint>): Map<Int, Int> = points
    .filter { it.hr != null && (it.speedMps ?: 0.0) > PaceFilter.STOPPED_MPS }
    .groupBy { (1000 / it.speedMps!!).toInt() / PACE_BAND_S * PACE_BAND_S }
    .filterValues { it.size >= 60 }
    .mapValues { (_, at) -> at.map { it.hr!! }.sorted()[at.size / 2] }

/** How long a climb rate has to be held to count as [RunSummary.bestClimbRateMh]. */
const val CLIMB_RATE_MINUTES = 10

/** The width of [RunSummary.hrByPace]'s pace bands, in s/km. */
const val PACE_BAND_S = 15
private const val DECOUPLING_MIN_MS = 60 * 60_000L

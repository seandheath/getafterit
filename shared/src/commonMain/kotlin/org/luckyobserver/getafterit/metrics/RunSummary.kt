package org.luckyobserver.getafterit.metrics

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.luckyobserver.getafterit.course.LatLon
import kotlin.math.pow
import kotlin.math.roundToInt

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
    /** The fastest time in ms over each of [efforts]' distances it covers, and up each of its climbs. */
    val bestDistances: Map<Int, Long>,
    val bestClimbs: Map<Int, Long>,
    /** The time in each heart rate zone, and the bpm each zone started at then. */
    val zoneMs: List<Long>,
    val zoneStarts: List<Int>,
    /** The auto-pause speed its moving time was counted with. */
    val stoppedMps: Double,
    /** How hard it felt, 1 to 10, if rated. */
    val rpe: Int?,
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
    /** The elapsed time less pauses: the time its track segments span. */
    val timeMs: Long,
    /** Up to [OUTLINE_POINTS] places along where it went, evenly by point, for a small picture of the route. */
    val outline: List<LatLon> = emptyList(),
    /** The grade-adjusted speed in each heart rate zone, in m/s; null for a zone held under [GAP_MIN_MS] while moving. */
    val gapMps: List<Double?> = emptyList(),
    /** The best efforts looked for, those of every activity: a summary made for others is made again. */
    val efforts: Efforts,
    /** The saved files this is made of: more than one for a ski day recorded in parts (see [skiDays]). */
    @Transient val parts: List<String> = listOf(file),
)

/**
 * Totals for [track], worked out from its points, with heart rate zones starting at [zoneStarts] bpm, moving
 * at [stoppedMps] or more, and the best [efforts].
 */
fun summarize(file: String, track: Track, zoneStarts: List<Int>, stoppedMps: Double, efforts: Efforts): RunSummary {
    val stats = TrackStats(CLIMB_STEP_M, stoppedMps)
    val ski = SkiTracker(stoppedMps)
    val distances = mutableListOf<Pair<Double, Long>>()
    val climbs = mutableListOf<Pair<Double, Long>>()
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
        bestDistances = fastest(distances, efforts.distancesM),
        bestClimbs = fastest(climbs, efforts.climbsM),
        zoneMs = zoneMs(track.segments, zoneStarts),
        zoneStarts = zoneStarts,
        stoppedMps = stoppedMps,
        rpe = track.rpe,
        farthestM = farthest(distances, FARTHEST_MINUTES),
        bestClimbRateMh = farthest(climbs, listOf(CLIMB_RATE_MINUTES))[CLIMB_RATE_MINUTES]?.let { it * 60 / CLIMB_RATE_MINUTES },
        climbingHr = climbingHr(points),
        notes = track.notes,
        centre = points.filter { it.lat != null }.takeIf { it.isNotEmpty() }?.let { at -> LatLon(at.map { it.lat!! }.average(), at.map { it.lon!! }.average()) },
        timeMs = track.segments.sumOf { if (it.isEmpty()) 0L else it.last().timeMs - it.first().timeMs },
        outline = outline(points.mapNotNull { p -> p.lat?.let { LatLon(it, p.lon!!) } }),
        gapMps = gapByZone(points, distances.map { it.first }, zoneStarts, stoppedMps),
        efforts = efforts,
    )
}

const val OUTLINE_POINTS = 48

/** Every so many of [places], with the last, to make at most [OUTLINE_POINTS]. */
internal fun outline(places: List<LatLon>): List<LatLon> {
    if (places.size <= OUTLINE_POINTS) return places
    val step = (places.size - 1) / (OUTLINE_POINTS - 1.0)
    return List(OUTLINE_POINTS) { places[(it * step).roundToInt()] }
}

/** The average heart rate from the low to the high of each climb the activity's Climbs list. */
private fun climbingHr(points: List<TrackPoint>): Int? {
    val climbs = rises(points) { it.eleM }
    return points.filter { p -> p.hr != null && climbs.any { (low, high) -> p.timeMs in low.timeMs..high.timeMs } }
        .takeIf { it.isNotEmpty() }?.map { it.hr!! }?.average()?.roundToInt()
}

/**
 * The time-weighted grade-adjusted speed of the moving [points] in each zone of [zoneStarts]: each speed scaled by
 * how much harder or easier its grade is than flat, by Minetti's cost of running on a slope. The grade is over the
 * last [GRADE_M] along [distM] (the distance at each point), steep ones held to [MAX_GRADE].
 */
private fun gapByZone(points: List<TrackPoint>, distM: List<Double>, zoneStarts: List<Int>, stoppedMps: Double): List<Double?> {
    fun cost(i: Double) = 155.4 * i.pow(5) - 30.4 * i.pow(4) - 43.3 * i.pow(3) + 46.3 * i * i + 19.5 * i + 3.6
    val ms = LongArray(zoneStarts.size)
    val m = DoubleArray(zoneStarts.size)
    var back = 0
    for (i in 1 until points.size) {
        while (back + 1 < i && distM[i] - distM[back + 1] >= GRADE_M) back++
        val p = points[i]
        val dt = p.timeMs - points[i - 1].timeMs
        val hr = p.hr ?: continue
        val speed = p.speedMps ?: continue
        if (dt !in 1..ZONE_GAP_MS || speed <= stoppedMps) continue
        val run = distM[i] - distM[back]
        val rise = p.eleM?.let { e -> points[back].eleM?.let { e - it } }
        val grade = if (rise != null && run >= GRADE_M) (rise / run).coerceIn(-MAX_GRADE, MAX_GRADE) else 0.0
        val z = zoneOf(hr, zoneStarts)
        ms[z] += dt
        m[z] += speed * cost(grade) / cost(0.0) * dt
    }
    return List(zoneStarts.size) { z -> if (ms[z] >= GAP_MIN_MS) m[z] / ms[z] else null }
}

/** How long a zone has to be held, moving, for its grade-adjusted speed to count. */
const val GAP_MIN_MS = 2 * 60_000L
private const val GRADE_M = 100.0
private const val MAX_GRADE = 0.45

/** How long a climb rate has to be held to count as [RunSummary.bestClimbRateMh]. */
const val CLIMB_RATE_MINUTES = 10


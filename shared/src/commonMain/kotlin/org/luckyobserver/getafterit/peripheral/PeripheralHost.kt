package org.luckyobserver.getafterit.peripheral

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.course.Progress
import org.luckyobserver.getafterit.map.Screen
import org.luckyobserver.getafterit.map.World
import org.luckyobserver.getafterit.map.worldPixel
import org.luckyobserver.getafterit.map.worldToScreen
import org.luckyobserver.getafterit.metrics.HeartRateLog
import org.luckyobserver.getafterit.metrics.SkiRun
import org.luckyobserver.getafterit.metrics.SkiState
import org.luckyobserver.getafterit.recording.Phase
import org.luckyobserver.getafterit.settings.WorkoutTimer
import org.luckyobserver.getafterit.settings.Settings
import kotlin.time.Clock

/**
 * What the phone offers a peripheral, such as a watch: the activity being recorded, and the actions a
 * peripheral can take on it. The phone records on its own; a peripheral shows and controls the recording.
 */
interface PeripheralHost {
    /** The settings, as last saved. */
    val settings: StateFlow<Settings>
    /** The run in progress, or null. */
    val recording: StateFlow<Recording?>
    /** Set up and waiting for Start, with no run in progress. */
    val ready: StateFlow<Boolean>
    /** The run's totals every few seconds; null until the first, and after it stops. */
    val stats: StateFlow<Stats?>
    /** The last GPS fix, while the GPS runs. */
    val fix: StateFlow<Fix?>
    /** Each chest strap reading, then null once they stop. */
    val strapBpm: SharedFlow<Int?>

    /** Where the phone last was, for a map before the GPS's first fix; null when it has never had one. */
    fun lastPlace(): LatLon?
    /** Keeps the GPS, barometer and strap running between recordings, for a peripheral's map and heart rate. */
    fun setLive(live: Boolean)
    /** Picks the activity to record next. */
    fun pick(activityId: String)
    /**
     * Starts recording from [atMs], earlier for a run a peripheral started while the phone couldn't hear; does nothing
     * during a run. False when the phone may not use location all the time, so can't record.
     */
    fun start(atMs: Long = Clock.System.now().toEpochMilliseconds()): Boolean
    /** When the last saved run ended (wall clock ms), 0 for none: a peripheral's run started before then was that one. */
    fun lastRunEndMs(): Long
    /** Saves the run in progress, if any; returns its saved GPX file name once saved, or null. */
    suspend fun stop(): String?
    fun setPaused(paused: Boolean)
    fun bookmark(timeMs: Long, note: String)
    /** Starts a new lap at [timeMs]. */
    fun lap(timeMs: Long)
    /** Undoes the last lap, so the one before runs on. */
    fun deleteLastLap()
    /** A reading from the peripheral's own heart rate sensor, recorded while the strap has none. */
    fun heartRate(bpm: Int)
    /**
     * Fills [log] into the run being recorded, or the saved run of [activityName] it overlaps, else records it as
     * a run of its own; if the peripheral [stopped] the run while the phone couldn't hear, stops it there. False
     * when it needed recording and the phone can't record.
     */
    suspend fun backfill(activityName: String, log: HeartRateLog, stopped: Boolean): Boolean
    /**
     * The map around [at], as the phone draws it (tiles, route and trail), turned [headingDeg] from north and moved
     * [scrollX], [scrollY] screen pixels from [at]; null when no tiles could be had, usually without signal.
     */
    suspend fun mapView(at: LatLon, zoom: Int, headingDeg: Double, scrollX: Int, scrollY: Int, width: Int, height: Int): MapView?
}

/** The run in progress: when it started (wall clock) and whether it's paused. */
data class Recording(val startedAtMs: Long, val paused: Boolean)

/** A GPS fix, with the elevation recorded for it (else the GPS's), the heading and the place on the route. */
data class Fix(val at: LatLon, val elevationM: Double?, val headingDeg: Double?, val route: Progress?)

/** The current run's numbers at [atMs]; the times are in ms so [at] can count them on exactly. */
data class Stats(
    val movingMs: Long,
    val distM: Long,
    val paceSKm: Int?,
    val gainM: Long,
    val lossM: Long,
    /** Since the start, pauses included. */
    val elapsedMs: Long,
    /** From the strap when it's fresh, else the peripheral's sensor. */
    val hr: Int?,
    val avgHr: Int?,
    val atMs: Long,
    /** As if skiing: runs so far, their distance and drop, the top speed on them, and what's happening now. */
    val skiRuns: Int,
    val downhillM: Long,
    val descentM: Long,
    val topMps: Double,
    val skiState: SkiState,
    /** The lap under way, from 1, and where it started: [timeMs], distance and [movingMs] by then. */
    val lap: Int,
    val lapStartMs: Long,
    val lapStartM: Long,
    val lapStartMovingMs: Long,
    /** The lap before, once there is one: its time (pauses left out), distance and moving time. */
    val lastLap: LapTotals?,
    /** The moving time at the start of the split (km or mile, by the units) under way, and the last whole split's. */
    val splitStartMovingMs: Long,
    val lastSplitS: Long?,
    /** The workout timer, when one runs. */
    val timer: TimerStats? = null,
    /** The time in each heart rate zone, and how long the heart rate has been in the zone it's in now. */
    val zoneMs: List<Long> = emptyList(),
    val zoneNowMs: Long = 0,
    val maxSpeedMps: Double = 0.0,
    /** When the sun sets where the activity is, on the solar day under way; null where it doesn't. */
    val sunsetMs: Long? = null,
    /** The elevation now, and the lowest and highest so far. */
    val eleM: Double? = null,
    val minEleM: Double? = null,
    val maxEleM: Double? = null,
    /** As if skiing: the last finished run, the time on runs and on lifts, the longest run and the tallest. */
    val lastRun: SkiRun? = null,
    val runS: Long = 0,
    val liftS: Long = 0,
    val longestRunM: Double = 0.0,
    val tallestRunM: Double = 0.0,
    /** What counts on after [atMs]: moving time while [moving], and the time in zone [zone] while it's set. */
    val moving: Boolean = false,
    val zone: Int? = null,
    val paused: Boolean = false,
    /** Since the start, pauses left out: the workout's time, as History and the watch count it. */
    val timeMs: Long,
) {
    /** These numbers at [nowMs], the times counted on from [atMs]; elapsed time counts through pauses. */
    fun at(nowMs: Long): Stats {
        val since = nowMs - atMs
        val movingSince = if (moving) since else 0
        return copy(
            atMs = nowMs,
            elapsedMs = elapsedMs + since,
            timeMs = timeMs + if (paused) 0 else since,
            movingMs = movingMs + movingSince,
            zoneMs = zoneMs.mapIndexed { i, ms -> if (i == zone) ms + since else ms },
            zoneNowMs = zoneNowMs + if (zone != null) since else 0,
            timer = if (paused || timer?.phase == Phase.DONE) timer else timer?.let { t ->
                t.copy(
                    leftMs = t.leftMs?.let { maxOf(0, it - since) },
                    roundMs = t.roundMs + since,
                    workMs = t.workMs + if (t.phase == Phase.WORK) since else 0,
                )
            },
        )
    }
}

/**
 * A workout timer's round (of [rounds], 0 for no limit), phase, ms left in the phase (null when nothing ends it),
 * ms into the round and the work so far; with the [timer] itself and the finished rounds' work, for a peripheral
 * to run it on while the phone can't reach it.
 */
data class TimerStats(
    val round: Int, val rounds: Int, val phase: Phase, val leftMs: Long?, val roundMs: Long, val workMs: Long,
    val timer: WorkoutTimer? = null, val doneWorkMs: Long = 0,
)

/** A finished lap's time, pauses left out, its distance and its moving time. */
data class LapTotals(val s: Long, val m: Long, val movingS: Long)

/** A drawn map: [rgb] pixels (0xRRGGBB), [width] by [height], turned [headingDeg] from north. */
class MapView(
    val rgb: IntArray,
    val width: Int,
    val height: Int,
    val headingDeg: Double,
    private val center: World,
    private val zoom: Int,
    private val current: () -> Boolean,
) {
    /** Where [at] falls on the image, in pixels from its top left. */
    fun place(at: LatLon): Screen {
        val c = worldPixel(at.lat, at.lon, zoom)
        val s = worldToScreen(c.x - center.x, c.y - center.y, headingDeg)
        return Screen(s.u + width / 2.0, s.v + height / 2.0)
    }

    /** The route or the map's tiles changed since it was drawn. */
    fun stale(): Boolean = !current()
}

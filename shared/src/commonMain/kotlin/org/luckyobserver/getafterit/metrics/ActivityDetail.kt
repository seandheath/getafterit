package org.luckyobserver.getafterit.metrics

import kotlin.math.roundToInt

/** One recorded point with the totals so far, worked out as [TrackStats] does for the activity's summary. */
data class Sample(
    val point: TrackPoint,
    val distM: Double,
    val movingMs: Long,
    /** Over the last [PACE_WINDOW_MS] of moving time; null when stopped or too little distance. */
    val paceSKm: Int?,
)

/** One mile or km (the last may be shorter). */
data class Split(val distM: Double, val movingMs: Long, val gainM: Double, val lossM: Double, val avgHr: Int?)

/** A sustained rise from [start] to [end]. */
data class Climb(val start: Sample, val end: Sample) {
    val gainM get() = end.point.eleM!! - start.point.eleM!!
    /** Metres climbed per hour. */
    val verticalSpeed get() = gainM * 3_600_000 / (end.point.timeMs - start.point.timeMs).coerceAtLeast(1)
}

/** A [bookmark] at the point recorded when it was made. */
data class BookmarkAt(val at: Sample, val bookmark: Bookmark)

/** A pause between track segments, at the place it started. */
data class Pause(val at: Sample, val durationMs: Long)

/** Everything the activity screen shows beyond the summary. */
class ActivityDetail(
    val samples: List<Sample>,
    val splits: List<Split>,
    val climbs: List<Climb>,
    /** Time in heart rate zones 1-5. */
    val zoneMs: LongArray,
    /** The bpm each zone started at for [zoneMs]. */
    val zoneStarts: List<Int>,
    val pauses: List<Pause>,
    /** As if the activity were skiing; only shown for ski activities. */
    val skiRuns: List<SkiRun>,
    val skiLifts: List<SkiLift>,
    /** Laps, from the track's lap times; empty without them. */
    val laps: List<Split>,
    /** When each lap after the first started. */
    val lapTimes: List<Long>,
    val bookmarks: List<BookmarkAt>,
    val notes: String,
    val timer: TimerRecord?,
)

private const val PACE_WINDOW_MS = 60_000L
private const val PACE_MIN_M = 10.0
private const val CLIMB_MIN_M = 30.0
// A climb ends once the elevation falls this far below its top.
private const val CLIMB_DROP_M = 10.0
// Heart rate counts toward a zone only across short gaps, like moving time.
internal const val ZONE_GAP_MS = 10_000L

/** The time in each heart rate zone, the zones starting at [zoneStarts] bpm; a gap over [ZONE_GAP_MS] between readings counts for none. */
fun zoneMs(segments: List<List<TrackPoint>>, zoneStarts: List<Int>): List<Long> {
    val ms = LongArray(zoneStarts.size)
    for (segment in segments) {
        segment.zipWithNext { prev, p ->
            val dt = p.timeMs - prev.timeMs
            if (p.hr != null && dt in 1..ZONE_GAP_MS) ms[zoneOf(p.hr, zoneStarts)] += dt
        }
    }
    return ms.toList()
}

/** The average and max heart rate of [points] from [fromMs] to [toMs]; null without a reading. */
fun hrBetween(points: List<TrackPoint>, fromMs: Long, toMs: Long): Pair<Int, Int>? {
    val hrs = points.filter { it.timeMs in fromMs..toMs }.mapNotNull { it.hr }
    return if (hrs.isEmpty()) null else hrs.average().roundToInt() to hrs.max()
}

/** The zone, from 0, that [hr] is in; below zone 1 counts as zone 1, as on the watch. */
fun zoneOf(hr: Int, zoneStarts: List<Int>): Int = (zoneStarts.count { hr >= it } - 1).coerceAtLeast(0)

/** How long the heart rate has stayed in the zone of the last reading in [segment], by the same rules as [zoneMs]. */
fun zoneStreakMs(segment: List<TrackPoint>, zoneStarts: List<Int>): Long {
    fun zone(hr: Int) = zoneOf(hr, zoneStarts)
    val readings = segment.filter { it.hr != null }
    val last = readings.lastOrNull() ?: return 0
    var since = last
    for (p in readings.asReversed().drop(1)) {
        val dt = since.timeMs - p.timeMs
        if (dt !in 0..ZONE_GAP_MS || zone(p.hr!!) != zone(last.hr!!)) break
        since = p
    }
    return (last.timeMs - since.timeMs).coerceAtLeast(0)
}

/**
 * Breaks [track] down by [splitM] (a mile or a km) with heart rate zones starting at [zoneStarts] bpm, moving at
 * [stoppedMps] or more.
 */
fun analyze(track: Track, splitM: Double, zoneStarts: List<Int>, stoppedMps: Double): ActivityDetail {
    val stats = TrackStats(CLIMB_STEP_M, stoppedMps)
    val samples = mutableListOf<Sample>()
    val pauses = mutableListOf<Pause>()
    val splits = mutableListOf<Split>()
    var splitStart = Mark(stats)
    val splitHr = mutableListOf<Int>()
    val ski = SkiTracker(stoppedMps)
    val laps = mutableListOf<Split>()
    var lapStart = Mark(stats)
    val lapHr = mutableListOf<Int>()
    val lapTimes = ArrayDeque(track.laps)

    track.segments.forEachIndexed { i, segment ->
        if (i > 0) {
            stats.newSegment()
            ski.newSegment()
            samples.lastOrNull()?.let { pauses += Pause(it, segment.first().timeMs - it.point.timeMs) }
        }
        for (p in segment) {
            while (lapTimes.isNotEmpty() && p.timeMs >= lapTimes.first()) {
                lapTimes.removeFirst()
                laps += split(stats, lapStart, lapHr)
                lapStart = Mark(stats)
                lapHr.clear()
            }
            stats.add(p)
            ski.add(p)
            val sample = Sample(p, stats.distM, stats.movingMs, null)
            samples += sample.copy(paceSKm = recentPace(samples, sample))
            p.hr?.let { hr ->
                splitHr += hr
                lapHr += hr
            }
            if (stats.distM - splitStart.distM >= splitM) {
                splits += split(stats, splitStart, splitHr)
                splitStart = Mark(stats)
                splitHr.clear()
            }
        }
    }
    if (stats.distM - splitStart.distM >= 1) splits += split(stats, splitStart, splitHr)
    while (lapTimes.isNotEmpty()) {
        lapTimes.removeFirst()
        laps += split(stats, lapStart, lapHr)
        lapStart = Mark(stats)
        lapHr.clear()
    }
    if (track.laps.isNotEmpty()) laps += split(stats, lapStart, lapHr)
    ski.finish()
    val bookmarks = track.bookmarks.map { b -> BookmarkAt(samples.firstOrNull { it.point.timeMs >= b.timeMs } ?: samples.last(), b) }
    return ActivityDetail(samples, splits, climbs(samples), zoneMs(track.segments, zoneStarts).toLongArray(), zoneStarts, pauses, ski.runs, ski.lifts, laps, track.laps, bookmarks, track.notes, track.timer)
}

/** The totals where a split starts. */
private class Mark(stats: TrackStats) {
    val distM = stats.distM
    val movingMs = stats.movingMs
    val gainM = stats.gainM
    val lossM = stats.lossM
}

private fun split(stats: TrackStats, start: Mark, hr: List<Int>) = Split(
    distM = stats.distM - start.distM,
    movingMs = stats.movingMs - start.movingMs,
    gainM = stats.gainM - start.gainM,
    lossM = stats.lossM - start.lossM,
    avgHr = if (hr.isEmpty()) null else hr.average().roundToInt(),
)

/** Moving time over distance across the last [PACE_WINDOW_MS] of moving time before [now]. */
private fun recentPace(before: List<Sample>, now: Sample): Int? {
    if (now.point.speedMps == null) return null
    var from = now
    for (i in before.indices.reversed()) {
        from = before[i]
        if (now.movingMs - from.movingMs >= PACE_WINDOW_MS) break
    }
    val m = now.distM - from.distM
    if (m < PACE_MIN_M) return null
    return ((now.movingMs - from.movingMs) / m).roundToInt().coerceAtMost(TrackStats.MAX_PACE_SEC_PER_KM)
}

/** Rises of at least [CLIMB_MIN_M] from a low to a high, each ending when the elevation drops [CLIMB_DROP_M] from its high. */
private fun climbs(samples: List<Sample>): List<Climb> = rises(samples) { it.point.eleM }.map { (low, high) -> Climb(low, high) }

/** The low and high of each rise [climbs] counts, among [items] with elevation [ele]. */
internal fun <T> rises(items: List<T>, ele: (T) -> Double?): List<Pair<T, T>> {
    val rises = mutableListOf<Pair<T, T>>()
    var low: T? = null
    var high: T? = null
    for (s in items) {
        val e = ele(s) ?: continue
        val l = low
        val h = high
        if (l == null || h == null) {
            low = s
            high = s
            continue
        }
        when {
            e > ele(h)!! -> high = s
            ele(h)!! - e >= CLIMB_DROP_M -> {
                if (ele(h)!! - ele(l)!! >= CLIMB_MIN_M) rises += l to h
                low = s
                high = s
            }
            // As low as the start of a rise too small to count: the rise starts again here, where it leaves the low.
            e <= ele(l)!! -> {
                low = s
                high = s
            }
        }
    }
    val l = low
    val h = high
    if (l != null && h != null && ele(h)!! - ele(l)!! >= CLIMB_MIN_M) rises += l to h
    return rises
}

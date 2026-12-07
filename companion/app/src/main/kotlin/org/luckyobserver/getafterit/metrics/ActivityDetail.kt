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

/** A pause between track segments, at the place it started. */
data class Pause(val at: Sample, val durationMs: Long)

/** Everything the activity screen shows beyond the summary. */
class ActivityDetail(
    val samples: List<Sample>,
    val splits: List<Split>,
    val climbs: List<Climb>,
    /** Time in heart rate zones 1-5 (under 60, 60-70, 70-80, 80-90, 90%+ of max). */
    val zoneMs: LongArray,
    val pauses: List<Pause>,
)

private const val PACE_WINDOW_MS = 60_000L
private const val PACE_MIN_M = 10.0
private const val CLIMB_MIN_M = 30.0
// A climb ends once the elevation falls this far below its top.
private const val CLIMB_DROP_M = 10.0
// Heart rate counts toward a zone only across short gaps, like moving time.
private const val ZONE_GAP_MS = 10_000L

/** Breaks [track] down by [splitM] (a mile or a km) with heart rate zones from [maxHr]. */
fun analyze(track: Track, splitM: Double, maxHr: Int): ActivityDetail {
    val stats = TrackStats(CLIMB_STEP_M)
    val samples = mutableListOf<Sample>()
    val pauses = mutableListOf<Pause>()
    val splits = mutableListOf<Split>()
    var splitStart = Mark(stats)
    val splitHr = mutableListOf<Int>()
    val zoneMs = LongArray(5)

    track.segments.forEachIndexed { i, segment ->
        if (i > 0) {
            stats.newSegment()
            samples.lastOrNull()?.let { pauses += Pause(it, segment.first().timeMs - it.point.timeMs) }
        }
        var prev: TrackPoint? = null
        for (p in segment) {
            stats.add(p)
            val sample = Sample(p, stats.distM, stats.movingMs, null)
            samples += sample.copy(paceSKm = recentPace(samples, sample))
            p.hr?.let { hr ->
                splitHr += hr
                val dt = prev?.let { p.timeMs - it.timeMs } ?: 0L
                if (dt <= ZONE_GAP_MS) zoneMs[zone(hr, maxHr)] += dt
            }
            prev = p
            if (stats.distM - splitStart.distM >= splitM) {
                splits += split(stats, splitStart, splitHr)
                splitStart = Mark(stats)
                splitHr.clear()
            }
        }
    }
    if (stats.distM - splitStart.distM >= 1) splits += split(stats, splitStart, splitHr)
    return ActivityDetail(samples, splits, climbs(samples), zoneMs, pauses)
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

private fun zone(hr: Int, maxHr: Int) = ((hr * 100 / maxHr - 50) / 10).coerceIn(0, 4)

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
private fun climbs(samples: List<Sample>): List<Climb> {
    val climbs = mutableListOf<Climb>()
    var low: Sample? = null
    var high: Sample? = null
    for (s in samples) {
        val ele = s.point.eleM ?: continue
        val l = low
        val h = high
        if (l == null || h == null) {
            low = s
            high = s
            continue
        }
        when {
            ele > h.point.eleM!! -> high = s
            h.point.eleM - ele >= CLIMB_DROP_M -> {
                if (h.point.eleM - l.point.eleM!! >= CLIMB_MIN_M) climbs += Climb(l, h)
                low = s
                high = s
            }
            // Lower than the start of a rise too small to count: the rise starts again here.
            ele < l.point.eleM!! -> {
                low = s
                high = s
            }
        }
    }
    val l = low
    val h = high
    if (l != null && h != null && h.point.eleM!! - l.point.eleM!! >= CLIMB_MIN_M) climbs += Climb(l, h)
    return climbs
}

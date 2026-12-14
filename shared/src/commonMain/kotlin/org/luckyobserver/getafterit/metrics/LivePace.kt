package org.luckyobserver.getafterit.metrics

import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.course.haversine
import org.luckyobserver.getafterit.synchronized
import kotlin.math.roundToInt

/**
 * Live pace on the move: the filtered GPS speed, which is smooth but can read low, scaled so that over the last
 * [CORRECTION_MS] it covers the distance the positions did, counted as the run's own distance is (see [TrackStats]).
 * The scale is held to [MIN_SCALE]..[MAX_SCALE] so a GPS jump can't swing it.
 *
 * Stopped, and so no pace, once for [stopWindowMs] the GPS's own speed stayed under [stopMps] and no fix was
 * [stopDistM] or more from the latest: both must agree, as either alone calls a slow walk under trees stopped.
 */
class LivePace(
    private val stopWindowMs: Long,
    private val stopMps: Double,
    private val stopDistM: Double,
    autoPauseMps: Double,
) {
    private class Fix(val timeMs: Long, val at: LatLon, val rawMps: Double?, val mps: Double?, val distM: Double)

    private val fixes = ArrayDeque<Fix>()
    private val stats = TrackStats(CLIMB_STEP_M, autoPauseMps)

    /** A fix at [timeMs], with the GPS's own speed [rawMps] and the filtered [mps]. */
    fun add(timeMs: Long, at: LatLon, rawMps: Double?, mps: Double?) = synchronized(this) {
        stats.add(TrackPoint(timeMs, at.lat, at.lon, mps, null, null))
        fixes.addLast(Fix(timeMs, at, rawMps, mps, stats.distM))
        while (timeMs - fixes.first().timeMs > maxOf(CORRECTION_MS, stopWindowMs)) fixes.removeFirst()
    }

    fun paceSecPerKm(): Int? = synchronized(this) {
        val last = fixes.lastOrNull() ?: return null
        val mps = last.mps ?: return null
        if (stopped(last)) return null
        val window = fixes.filter { last.timeMs - it.timeMs <= CORRECTION_MS }
        val gpsM = window.zipWithNext { a, b -> (b.mps ?: 0.0) * (b.timeMs - a.timeMs) / 1000 }.sum()
        val scale = if (gpsM < MIN_CORRECTION_M) 1.0
            else ((last.distM - window.first().distM) / gpsM).coerceIn(MIN_SCALE, MAX_SCALE)
        (1000 / (mps * scale)).roundToInt().coerceAtMost(TrackStats.MAX_PACE_SEC_PER_KM)
    }

    private fun stopped(last: Fix): Boolean {
        if (last.timeMs - fixes.first().timeMs < stopWindowMs) return false
        return fixes.filter { last.timeMs - it.timeMs <= stopWindowMs }
            .all { (it.rawMps ?: 0.0) < stopMps && haversine(it.at, last.at) < stopDistM }
    }

    companion object {
        const val CORRECTION_MS = 60_000L
        const val MIN_SCALE = 0.8
        const val MAX_SCALE = 1.2
        /** Under this much GPS-speed distance in the window, there's nothing to correct against. */
        const val MIN_CORRECTION_M = 10.0
        const val STOP_WINDOW_S = 5
        const val STOP_MPS = 0.3
        /** Over GPS's few metres of wander while standing, and under a walk's 5 s. */
        const val STOP_DIST_M = 5.0
    }
}

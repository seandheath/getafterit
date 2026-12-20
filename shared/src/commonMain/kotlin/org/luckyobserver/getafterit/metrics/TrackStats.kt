package org.luckyobserver.getafterit.metrics

import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.course.haversine

/**
 * One recorded point. [speedMps] is the filtered speed, null when stopped. [lat] and [lon] are both null
 * for a workout point the watch recorded without the phone, which has only time and heart rate.
 */
data class TrackPoint(
    val timeMs: Long,
    val lat: Double?,
    val lon: Double?,
    val speedMps: Double?,
    val eleM: Double?,
    val hr: Int?,
    val raw: RawFix? = null,
) {
    val position: LatLon? get() = lat?.let { LatLon(it, lon!!) }
}

/** What the GPS and barometer read for a point before any filtering, kept so a recording can be replayed. */
data class RawFix(
    val speedMps: Double?,
    val accuracyM: Double?,
    val bearingDeg: Double?,
    val altM: Double?,
    val verticalAccuracyM: Double?,
    val baroAltM: Double?,
) {
    fun fields() = listOf(speedMps, accuracyM, bearingDeg, altM, verticalAccuracyM, baroAltM)
}

// Recorded runs' elevation is barometric (see Tracker).
const val CLIMB_STEP_M = 3.0

/**
 * A run's totals, built up point by point.
 *
 * Distance and moving time both come from the positions, in steps of at least [MIN_STEP_M], so a standing
 * runner's position jitter adds nothing. A step counts its distance and its time when its average speed is at least
 * [stoppedMps], gaps between fixes included: the GPS's own speed can read stopped on a slow climb, and counting the
 * distance but not the time would make the pace too fast. So the average pace over the moving time always covers
 * the distance.
 * Climb uses a dead-band of [climbStepM]: a change counts once elevation has
 * moved that far from the last counted level, so sensor noise doesn't add up.
 */
class TrackStats(private val climbStepM: Double, val stoppedMps: Double) {
    var distM = 0.0
        private set
    var movingMs = 0L
        private set
    var gainM = 0.0
        private set
    var lossM = 0.0
        private set

    private var anchor: TrackPoint? = null  // where the step being walked started
    private var level: Double? = null
    private var lastStepMoving = true

    /** Whether the time since the last step counts as moving so far: there is one, and the step before it moved. */
    val moving get() = anchor != null && lastStepMoving

    /** The moving time at [nowMs], the step under way counted as [moving] says. */
    fun movingMsAt(nowMs: Long): Long = movingMs + if (moving) (nowMs - anchor!!.timeMs).coerceAtLeast(0) else 0

    /** After a pause: nothing between the last point and the next one counts. */
    fun newSegment() {
        anchor = null
        level = null
        lastStepMoving = true
    }

    fun add(p: TrackPoint) {
        val here = p.position
        val from = anchor
        if (here != null && from == null) {
            anchor = p
        } else if (here != null && from != null) {
            val ms = p.timeMs - from.timeMs
            if (ms >= 0) {
                val m = haversine(from.position!!, here)
                if (m >= MIN_STEP_M) {
                    lastStepMoving = m * 1000 >= stoppedMps * ms
                    if (lastStepMoving) {
                        distM += m
                        movingMs += ms
                    }
                    anchor = p
                }
            }
        }

        val ele = p.eleM ?: return
        val ref = level
        if (ref == null || ele - ref >= climbStepM || ref - ele >= climbStepM) {
            if (ref != null && ele > ref) gainM += ele - ref
            if (ref != null && ele < ref) lossM += ref - ele
            level = ele
        }
    }

    companion object {
        /** Pace capped at 3600 sec/km (a slow walk); the watch shows "--" at the cap. */
        const val MAX_PACE_SEC_PER_KM: Int = 3600
        private const val MIN_STEP_M = 5.0
    }
}

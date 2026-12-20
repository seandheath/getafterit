package org.luckyobserver.getafterit.metrics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp

/**
 * Current running speed from the GPS's Doppler speed, one fix at a time.
 *
 * Differencing positions is jittery: a short window spans a few points,
 * each carrying full position error. Doppler speed is far steadier. Here it is filtered as:
 * reject bad fixes, median of 3 (removes spikes), then a one-euro low-pass
 * (Casiez et al., CHI 2012) whose cutoff rises with the rate of change, so
 * it is smooth while steady and quick on a surge or slowdown. Smoothing is
 * done on speed and only converted to pace by the caller, since averaging
 * pace is biased and blows up near a stop.
 *
 * Starting parameters from research, to be tuned in the field: [fcMin] sets
 * steady-state smoothing (0.02 Hz is a time constant of about 8 s), [beta]
 * how fast it follows changes.
 */
class PaceFilter(
    private val fcMin: Double = 0.02,
    private val beta: Double = 0.1,
    private val dCut: Double = 0.2,
) {
    private val recent = ArrayDeque<Double>()
    private var speed: Double? = null
    private var dSpeed = 0.0
    private var lastMs = 0L

    /**
     * Feeds one fix; returns the filtered speed in m/s, or null when stopped.
     * Fixes that can't be trusted, including any faster than [maxMps], leave the current value unchanged;
     * below [stoppedMps] counts as stopped, so 0 never stops.
     */
    fun onFix(timeMs: Long, speedMps: Float?, accuracyM: Float, stoppedMps: Double = STOPPED_MPS, maxMps: Float = MAX_SPEED_MPS): Double? {
        if (speedMps == null || !speedMps.isFinite() || speedMps < 0f || !accuracyM.isFinite() || accuracyM > MAX_ACCURACY_M || speedMps > maxMps || timeMs <= lastMs) {
            return speed
        }
        recent.addLast(speedMps.toDouble())
        if (recent.size > MEDIAN_OF) recent.removeFirst()
        val x = recent.sorted()[recent.size / 2]
        if (x < stoppedMps) {
            // Stopped: forget the history so the first fix after resuming shows straight away.
            recent.clear()
            speed = null
            dSpeed = 0.0
            lastMs = timeMs
            return null
        }
        val prev = speed
        val dt = (timeMs - lastMs) / 1000.0
        lastMs = timeMs
        if (prev == null) {
            speed = x
            return x
        }
        dSpeed += alpha(dt, dCut) * ((x - prev) / dt - dSpeed)
        var cutoff = fcMin + beta * abs(dSpeed)
        if (accuracyM > TRUST_LESS_ACCURACY_M) cutoff /= 2
        return (prev + alpha(dt, cutoff) * (x - prev)).also { speed = it }
    }

    fun reset() {
        recent.clear()
        speed = null
        dSpeed = 0.0
        lastMs = 0L
    }

    private fun alpha(dt: Double, cutoffHz: Double) = 1 - exp(-2 * PI * cutoffHz * dt)

    companion object {
        private const val MEDIAN_OF = 3
        private const val MAX_ACCURACY_M = 30f
        private const val TRUST_LESS_ACCURACY_M = 15f
        const val MAX_SPEED_MPS = 7f   // about 2:23/km, beyond trail running
        /** For activities shown as speed, such as cycling: about 90 km/h, beyond a road bike's descent. */
        const val FAST_MAX_SPEED_MPS = 25f
        /** About 145 km/h: fast skiers pass a bike's 90. */
        const val SKI_MAX_SPEED_MPS = 40f
        const val STOPPED_MPS = 0.5           // about 33 min/km
        /** Auto-pause off: nothing is slower. */
        const val NEVER_STOPPED_MPS = 0.0
        /** Steep climbs are slower than a run's slowest walk; just above the 3600 sec/km pace cap. */
        const val HIKING_STOPPED_MPS = 0.3
    }
}

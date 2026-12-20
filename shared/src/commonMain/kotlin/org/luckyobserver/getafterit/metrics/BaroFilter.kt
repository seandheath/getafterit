package org.luckyobserver.getafterit.metrics

import org.luckyobserver.getafterit.synchronized
import kotlin.concurrent.Volatile

/**
 * Barometric altitude (standard atmosphere) from the phone's pressure readings, a few a second. A reading
 * is first the median of the last few, so a gust, a door or a squeeze of the phone lasting a moment is
 * dropped, then a low-pass with a time constant of a few seconds smooths the rest.
 */
class BaroFilter {
    private val recent = ArrayDeque<Double>()

    /** Null until the first reading. */
    @Volatile var altitudeM: Double? = null
        private set

    fun add(altM: Double) = synchronized(this) {
        recent.addLast(altM)
        if (recent.size > MEDIAN_OF) recent.removeFirst()
        val median = recent.sorted()[recent.size / 2]
        altitudeM = altitudeM?.let { it + SMOOTHING * (median - it) } ?: median
    }

    fun reset() = synchronized(this) {
        recent.clear()
        altitudeM = null
    }

    private companion object {
        const val MEDIAN_OF = 5
        const val SMOOTHING = 0.05
    }
}

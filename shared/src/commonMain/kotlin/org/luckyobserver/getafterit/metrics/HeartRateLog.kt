package org.luckyobserver.getafterit.metrics

import kotlin.math.abs

/**
 * Heart rate a peripheral kept of a run, for the stretches the phone missed: its [points], one per sample at
 * most, from [startMs] to [endMs], when its last sample ends.
 */
class HeartRateLog(val startMs: Long, val points: List<TrackPoint>, val endMs: Long) {

    /**
     * The phone's [phone] segments, which are the recording, with the log's nearest reading within a sample
     * on each point without heart rate; and if the peripheral [stopped] while the phone couldn't hear, without
     * the points after that stop.
     */
    fun fillGaps(phone: List<List<TrackPoint>>, stopped: Boolean): List<List<TrackPoint>> =
        phone.map { seg ->
            seg.filter { !stopped || it.timeMs < endMs }.map { p -> if (p.hr != null) p else p.copy(hr = nearestHr(p)) }
        }.filter { it.isNotEmpty() }

    private fun nearestHr(p: TrackPoint): Int? =
        points.filter { abs(it.timeMs - p.timeMs) < SAMPLE_MS }.minByOrNull { abs(it.timeMs - p.timeMs) }?.hr

    companion object {
        const val SAMPLE_MS = 5_000L
    }
}

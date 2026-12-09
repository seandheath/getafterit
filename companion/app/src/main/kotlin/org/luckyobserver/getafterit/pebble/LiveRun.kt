package org.luckyobserver.getafterit.pebble

import kotlinx.coroutines.flow.MutableStateFlow
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.course.Progress
import org.luckyobserver.getafterit.metrics.SkiState

/** The current run's numbers for the phone screen. */
object LiveRun {
    data class Stats(
        val movingS: Long,
        val distM: Long,
        val paceSKm: Int?,
        val gainM: Long,
        val lossM: Long,
        /** Since the start, pauses included, as History counts a workout's time. */
        val elapsedS: Long,
        /** From the strap when it's fresh, else the watch. */
        val hr: Int?,
        val avgHr: Int?,
        val atMs: Long,
        /** As if skiing: runs so far, their distance and drop, the top speed on them, and what's happening now. */
        val skiRuns: Int,
        val downhillM: Long,
        val descentM: Long,
        val topMps: Double,
        val skiState: SkiState,
    )

    /** Null until the first update of a run, and after it stops. */
    val stats = MutableStateFlow<Stats?>(null)

    /** Where the runner is on the followed route; null without one or a fix. */
    val route = MutableStateFlow<Progress?>(null)

    /** Filtered GPS speed (null when stopped) and when it was computed, on the elapsedRealtime clock. */
    data class Speed(val speedMps: Double?, val atMs: Long)

    @Volatile var speed = Speed(null, 0L)

    /** The run's breadcrumb trail, as drawn on the watch map. */
    val trail = MutableStateFlow<List<LatLon>>(emptyList())
}

package org.luckyobserver.getafterit.ui

import org.luckyobserver.getafterit.metrics.Sample
import org.luckyobserver.getafterit.metrics.TrackPoint
import kotlin.test.Test
import kotlin.test.assertEquals

class LapMarkersTest {
    private fun samples(count: Int, stepMs: Long = 10_000L, stepM: Double = 50.0, startMs: Long = 1_000_000L): List<Sample> =
        List(count) { i ->
            Sample(TrackPoint(startMs + i * stepMs, 40.0, -73.0, 5.0, 100.0, 150), i * stepM, i * stepMs, 200)
        }

    @Test fun emptyLapTimesOrSamplesReturnsEmpty() {
        assertEquals(emptyList(), lapMarkers(samples(5), emptyList(), overTime = false))
        assertEquals(emptyList(), lapMarkers(emptyList(), listOf(1_010_000L), overTime = true))
    }

    @Test fun distanceAxisMapsLapTimestampsToSampleDistancesAndPrependsLap1() {
        val s = samples(6, stepMs = 10_000L, stepM = 100.0, startMs = 1_000_000L)
        val laps = listOf(1_015_000L, 1_040_000L)
        assertEquals(
            listOf(0.0 to 1, 200.0 to 2, 400.0 to 3),
            lapMarkers(s, laps, overTime = false),
        )
    }

    @Test fun timeAxisSupportsSecondsAndMillisecondsScales() {
        val s = samples(6, stepMs = 10_000L, stepM = 0.0, startMs = 1_000_000L)
        val laps = listOf(1_015_000L, 1_035_000L, 1_050_000L)
        assertEquals(
            listOf(0.0 to 1, 15.0 to 2, 35.0 to 3, 50.0 to 4),
            lapMarkers(s, laps, overTime = true, timeScale = 1000.0),
        )
        assertEquals(
            listOf(0.0 to 1, 15_000.0 to 2, 35_000.0 to 3, 50_000.0 to 4),
            lapMarkers(s, laps, overTime = true, timeScale = 1.0),
        )
    }

    @Test fun outOfRangeTimestampsAreIgnored() {
        val s = samples(5, stepMs = 10_000L, stepM = 100.0, startMs = 1_000_000L)
        // t0 = 1_000_000, tEnd = 1_040_000
        assertEquals(emptyList(), lapMarkers(s, listOf(999_000L, 1_000_000L, 1_040_001L), overTime = true))
        assertEquals(
            listOf(0.0 to 1, 20.0 to 3),
            lapMarkers(s, listOf(1_000_000L, 1_020_000L, 1_050_000L), overTime = true, timeScale = 1000.0),
        )
    }
}

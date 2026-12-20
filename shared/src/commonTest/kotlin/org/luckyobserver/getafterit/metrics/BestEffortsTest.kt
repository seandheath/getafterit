package org.luckyobserver.getafterit.metrics

import org.luckyobserver.getafterit.settings.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BestEffortsTest {

    /** A point a second: [speeds] in m/s, one per second. */
    private fun totals(speeds: List<Double>) = speeds.runningFold(0.0) { m, v -> m + v }.mapIndexed { i, m -> m to i * 1000L }

    @Test fun theFastestStretchIsFoundAndCutToTheDistance() {
        // 4 m/s, then 1000 m at 5 m/s, then 4 m/s again.
        val t = totals(List(500) { 4.0 } + List(200) { 5.0 } + List(500) { 4.0 })
        val best = fastest(t, listOf(1000, 5000, 10_000))
        assertEquals(200_000L, best[1000])
        assertEquals(1_200_000L, best[5000])  // the whole way
        assertEquals(null, best[10_000])
    }

    @Test fun anEffortCanStartBetweenPoints() {
        // 4 m/s with a point every 40 m: 420 m takes 105 s, though no two points are 420 m apart.
        val t = (0..20).map { it * 40.0 to it * 10_000L }
        assertEquals(105_000L, fastest(t, listOf(420))[420])
    }

    @Test fun theFarthestInATimeIsTheFastestStretchThatLong() {
        // 4 m/s for 10 min, 5 m/s for 1 min, then 4 m/s for 10 min.
        val t = totals(List(600) { 4.0 } + List(60) { 5.0 } + List(600) { 4.0 })
        val best = farthest(t, listOf(1, 5, 30))
        assertEquals(300.0, best[1]!!, 0.001)
        assertEquals(240 * 4.0 + 300, best[5]!!, 0.001)
        assertEquals(null, best[30])
    }

    @Test fun theRecordsAnActivitySetAreWhereItBeatEveryEarlierOne() {
        val earlier = listOf(summary("a").copy(distM = 5000.0, bestDistances = mapOf(5000 to 1_500_000L), farthestM = mapOf(20 to 3900.0)))
        val run = summary("b").copy(distM = 4000.0, bestDistances = mapOf(1000 to 270_000L, 5000 to 1_450_000L), farthestM = mapOf(20 to 4100.0))
        val set = recordsSet(run, earlier, Kind.GPS, RUN_EFFORTS)
        // Not the 1 km, which nothing earlier ran, nor the distance, which is shorter.
        assertEquals(listOf(SetRecord(RecordOf.DISTANCE_TIME, 5000, 1_450_000.0), SetRecord(RecordOf.FARTHEST, 20, 4100.0)), set)
        assertEquals(emptyList(), recordsSet(run, emptyList(), Kind.GPS, RUN_EFFORTS))
        // Climbs alone: no distance, and no farthest in a time.
        assertEquals(emptyList(), recordsSet(run, earlier, Kind.GPS, HIKE_EFFORTS))
    }

    // 5 min flat at 100 bpm, 20 min up at 0.5 m/s and 150 bpm, then 10 min down at 110 bpm.
    @Test fun aHikeKeepsItsBestClimbRateAndItsHeartRateClimbing() {
        val ele = List(300) { 100.0 } + List(1200) { 100.0 + it * 0.5 } + List(600) { 700.0 - it * 0.5 }
        val hr = List(300) { 100 } + List(1200) { 150 } + List(600) { 110 }
        val points = ele.indices.map { TrackPoint(it * 1000L, 44.0 + it * 0.00001, -70.0, 1.0, ele[it], hr[it]) }
        val s = summarize("h.gpx", Track("h", "Hike", listOf(points)), listOf(100, 120, 140, 160, 180), PaceFilter.STOPPED_MPS, STANDARD_EFFORTS)
        assertEquals(1800.0, s.bestClimbRateMh!!, 30.0)
        assertEquals(150, s.climbingHr)
    }

    @Test fun runsAreRankedByTheirBestEffort() {
        fun run(file: String, ms: Long?) = summary(file).copy(bestDistances = ms?.let { mapOf(5000 to it) } ?: emptyMap())
        val runs = listOf(run("a", 1_500_000), run("b", 1_400_000), run("c", null), run("d", 1_600_000))
        assertEquals(listOf("b", "a"), ranked(runs, 5000, 2) { it.bestDistances }.map { it.first.file })
    }

    @Test fun nonMonotonicTimestampsDoNotCrashFastestOrFarthest() {
        val skewed = listOf(0.0 to 0L, 500.0 to 60_000L, 1000.0 to 120_000L, 1200.0 to 30_000L, 1500.0 to 180_000L)
        assertEquals(120_000L, fastest(skewed, listOf(1000))[1000])
        assertEquals(500.0, farthest(skewed, listOf(1))[1]!!, 1.0)
    }

    @Test fun gradeAdjustedPaceIsTheSpeedOnTheFlatAndFasterUphill() {
        // Ten minutes north at 3 m/s and 130 bpm (zone 2 of these zones), flat or climbing 5 m in every 100.
        fun gap(rise: Double) = summarize("a.gpx", Track("a", "Run", listOf((0..600).map {
            TrackPoint(it * 1000L, 44.0 + it * 3 / 111_195.0, -70.0, 3.0, 100.0 + it * 3 * rise, 130)
        })), listOf(100, 120, 140, 160, 180), PaceFilter.STOPPED_MPS, STANDARD_EFFORTS).gapMps
        val flat = gap(0.0)
        assertEquals(3.0, flat[1]!!, 0.01)
        assertEquals(listOf(null, null, null, null), flat.filterIndexed { z, _ -> z != 1 })
        assertTrue(gap(0.05)[1]!! > 3.5, "uphill counts for more")
    }

    private fun summary(file: String) =
        RunSummary(file, file, "Run", 0, 0, 0, 0.0, 0.0, 0.0, null, null, null, 0, 0.0, 0.0, 0.0, 0, 0, null, 0.0, null, null, 0, 0.0, 0.0, emptyMap(), emptyMap(), emptyList(), emptyList(), PaceFilter.STOPPED_MPS, null, emptyMap(), null, null, "", null, 0, efforts = STANDARD_EFFORTS)
}

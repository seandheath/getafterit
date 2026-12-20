package org.luckyobserver.getafterit.metrics

import kotlin.test.assertEquals
import kotlin.test.Test

class TrackStatsTest {

    // About 1.11 m of latitude per 1e-5 degree.
    private fun point(s: Int, northM: Double, speed: Double?, ele: Double? = null) =
        TrackPoint(s * 1000L, 44.0 + northM / 111_195.0, -70.0, speed, ele, null)

    // So the phone's moving time counts on each second rather than a step at a time.
    @Test fun theMovingTimeCountsOnFromTheLastStepWhileMoving() {
        val t = TrackStats(3.0, PaceFilter.STOPPED_MPS)
        for (s in 0..10) t.add(point(s, s * 3.0, 3.0))  // a step each 2 s, the last at 10 s
        assertEquals(11_500, t.movingMsAt(11_500))
        for (s in 11..60) t.add(point(s, 30.0, 0.0))  // stopped
        assertEquals(60_000, t.movingMsAt(60_000))  // the stop still looks like moving until a step shows it
        t.add(point(61, 36.0, 3.0))
        assertEquals(10_000, t.movingMsAt(70_000))
        t.newSegment()
        assertEquals(t.movingMs, t.movingMsAt(80_000))
    }

    @Test fun pointsWithoutPositionAddNoDistance() {
        val t = TrackStats(3.0, PaceFilter.STOPPED_MPS)
        for (s in 0..100) t.add(TrackPoint(s * 1000L, null, null, 3.0, null, 120))
        assertEquals(0.0, t.distM, 0.0)
    }

    // Counting the distance but not the time made the pace too fast, as on a 50-mile run on 2026-12-12.
    @Test fun aGapWithoutFixesCountsItsDistanceAndItsTime() {
        val t = TrackStats(3.0, PaceFilter.STOPPED_MPS)
        for (s in 0..10) t.add(point(s, s * 3.0, 3.0))
        for (s in 15..60 step 5) t.add(TrackPoint(s * 1000L, null, null, null, null, 120))  // the phone lost the GPS
        for (s in 61..70) t.add(point(s, 100.0 + (s - 61) * 3.0, 3.0))
        assertEquals(127.0, t.distM, 6.0)
        assertEquals(70_000.0, t.movingMs.toDouble(), 3_000.0)
    }

    // The GPS's own speed can read stopped on a slow climb; the ground covered still counts, with its time.
    @Test fun slowGoingTheGpsSpeedCallsStoppedStillCounts() {
        val t = TrackStats(3.0, PaceFilter.HIKING_STOPPED_MPS)
        for (s in 0..100) t.add(point(s, s * 0.6, null))
        assertEquals(60.0, t.distM, 6.0)
        assertEquals(100_000.0, t.movingMs.toDouble(), 10_000.0)
    }

    @Test fun movingAddsDistanceAndTime() {
        val t = TrackStats(3.0, PaceFilter.STOPPED_MPS)
        for (s in 0..100) t.add(point(s, s * 3.0, 3.0))
        assertEquals(300.0, t.distM, 6.0)
        assertEquals(100_000L, t.movingMs)
    }

    @Test fun jitterWhileStoppedAddsNothing() {
        val t = TrackStats(3.0, PaceFilter.STOPPED_MPS)
        for (s in 0..100) t.add(point(s, if (s % 2 == 0) 0.0 else 4.0, 3.0))
        assertEquals(0.0, t.distM, 0.0)
        assertEquals(0L, t.movingMs)
    }

    @Test fun driftingSlowerThanTheStopSpeedAddsNothing() {
        val t = TrackStats(3.0, PaceFilter.STOPPED_MPS)
        for (s in 0..100) t.add(point(s, s * 0.2, 3.0))
        assertEquals(0.0, t.distM, 0.0)
        assertEquals(0L, t.movingMs)
    }

    @Test fun aGapThatCoveredLittleIsNotMovingTime() {
        val t = TrackStats(3.0, PaceFilter.STOPPED_MPS)
        t.add(point(0, 0.0, 3.0))
        t.add(point(6, 18.0, 3.0))
        t.add(point(600, 30.0, 3.0))  // ten minutes at an aid station
        assertEquals(6000L, t.movingMs)
        assertEquals(18.0, t.distM, 1.0)
    }

    @Test fun elevationNoiseInsideTheDeadBandIsIgnored() {
        val t = TrackStats(3.0, PaceFilter.STOPPED_MPS)
        for (s in 0..100) t.add(point(s, 0.0, null, 100.0 + if (s % 2 == 0) 0.0 else 2.5))
        assertEquals(0.0, t.gainM, 0.0)
        assertEquals(0.0, t.lossM, 0.0)
    }

    @Test fun climbAndDescentCount() {
        val t = TrackStats(3.0, PaceFilter.STOPPED_MPS)
        for (s in 0..50) t.add(point(s, 0.0, null, 100.0 + s))        // up 50 m
        for (s in 51..80) t.add(point(s, 0.0, null, 150.0 - (s - 50))) // down 30 m
        assertEquals(48.0, t.gainM, 3.0)
        assertEquals(30.0, t.lossM, 3.0)
    }

    @Test fun nothingCountsAcrossAPause() {
        val t = TrackStats(3.0, PaceFilter.STOPPED_MPS)
        t.add(point(0, 0.0, 3.0, 100.0))
        t.add(point(1, 6.0, 6.0, 100.0))
        t.newSegment()
        // Resumed 200 m on and 20 m higher, 5 s later: none of that is the run's.
        t.add(point(6, 206.0, 6.0, 120.0))
        t.add(point(7, 212.0, 6.0, 120.0))
        assertEquals(12.0, t.distM, 1.0)
        assertEquals(2000L, t.movingMs)
        assertEquals(0.0, t.gainM, 0.0)
    }

    @Test fun newSegmentResetsStoppedStateAndNegativeDtIsIgnored() {
        val t = TrackStats(3.0, PaceFilter.STOPPED_MPS)
        t.add(point(0, 0.0, 3.0))
        t.add(point(100, 10.0, 0.1))  // stopped step (0.1 m/s < 0.5)
        assertEquals(false, t.moving)
        t.newSegment()
        t.add(point(200, 10.0, 3.0))
        assertEquals(true, t.moving)
        assertEquals(0L, t.movingMsAt(190_000))  // earlier than anchor does not go negative
        t.add(point(195, 25.0, 3.0))  // out-of-order point ignored
        assertEquals(0L, t.movingMs)
    }
}

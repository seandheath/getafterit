package org.luckyobserver.getafterit.metrics

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test

class SkiRunsTest {

    private var t = 0
    private var northM = 0.0

    // Each point is a second on; about 1.11 m of latitude per 1e-5 degree.
    private fun at(northM: Double, ele: Double, speed: Double?) =
        TrackPoint(t++ * 1000L, 46.0 + northM / 111_195.0, 7.0, speed, ele, null)

    /** [seconds] moving on north at [speed] m/s while the elevation goes from [from] to [to]. */
    private fun leg(seconds: Int, from: Double, to: Double, speed: Double?) =
        (0 until seconds).map { at(northM, from + (to - from) * it / seconds, speed).also { northM += speed ?: 0.0 } }

    private fun track(points: List<TrackPoint>) = SkiTracker().apply {
        points.forEach(::add)
        finish()
    }

    @Test fun liftsAndRunsAlternate() {
        val day = (1..3).flatMap {
            leg(300, 1000.0, 1300.0, 4.0) + leg(120, 1300.0, 1000.0, 10.0)
        } + leg(60, 1000.0, 1000.0, null)
        val s = track(day)
        assertEquals(3, s.lifts.size)
        assertEquals(3, s.runs.size)
        for (run in s.runs) {
            assertEquals(300.0, run.dropM, 3.0)
            // 119 one-second steps of 10 m.
            assertEquals(1190.0, run.distM, 15.0)
            assertEquals(10.0, run.topMps, 1e-9)
        }
    }

    @Test fun waitingAtTheTopIsNotPartOfTheRun() {
        val s = track(leg(300, 1000.0, 1300.0, 4.0) + leg(60, 1300.0, 1300.0, null) + leg(120, 1300.0, 1000.0, 10.0))
        val run = s.runs.single()
        assertEquals(119_000.0, (run.end.timeMs - run.start.timeMs).toDouble(), 2_000.0)
    }

    @Test fun shufflingInTheLiftLineAddsNoRuns() {
        val shuffle = (0 until 300).map { at(0.0, 1000.0 + (it % 20) * 0.2, if (it % 10 < 3) 0.8 else null) }
        val s = track(shuffle + leg(300, 1000.0, 1300.0, 4.0))
        assertEquals(0, s.runs.size)
        assertEquals(1, s.lifts.size)
    }

    @Test fun aShortClimbMidRunKeepsOneRun() {
        val s = track(leg(60, 1300.0, 1200.0, 10.0) + leg(30, 1200.0, 1210.0, 2.0) + leg(60, 1210.0, 1100.0, 10.0))
        assertEquals(1, s.runs.size)
        assertEquals(200.0, s.runs.single().dropM, 3.0)
    }

    @Test fun aDipBetweenLiftSectionsKeepsOneLift() {
        val s = track(leg(200, 1000.0, 1200.0, 4.0) + leg(30, 1200.0, 1190.0, 3.0) + leg(200, 1190.0, 1400.0, 4.0))
        assertEquals(1, s.lifts.size)
        assertEquals(400.0, s.lifts.single().gainM, 3.0)
        assertEquals(0, s.runs.size)
    }

    @Test fun aSpeedTheGroundCoveredDoesNotBearOutIsNotTheTopSpeed() {
        val run = leg(120, 1300.0, 1000.0, 10.0).toMutableList()
        run[30] = run[30].copy(speedMps = 35.0)
        // A glitch of several fixes in a row, as the chip's Doppler speed gives.
        for (i in 60..63) run[i] = run[i].copy(speedMps = 35.0)
        val top = track(run).runs.single()
        assertEquals(10.0, top.topMps, 1e-9)
        assertTrue(top.topAtMs !in (listOf(30) + (60..63)).map { run[it].timeMs })
    }

    @Test fun aRealBurstOfSpeedIsTheTopSpeed() {
        val run = leg(60, 1300.0, 1150.0, 10.0) + leg(10, 1150.0, 1100.0, 20.0) + leg(60, 1100.0, 1000.0, 10.0)
        val top = track(run).runs.single()
        assertEquals(20.0, top.topMps, 1e-9)
    }

    @Test fun aRunUnderwayCountsOnceItHasDroppedEnough() {
        val s = SkiTracker()
        leg(20, 1300.0, 1280.0, 10.0).forEach(s::add)
        assertEquals(0, s.runs.size)
        leg(20, 1280.0, 1250.0, 10.0).forEach(s::add)
        assertEquals(1, s.runs.size)
        assertEquals(SkiState.RUN, s.state)
    }

    @Test fun pauseAcrossElevationChangeDoesNotSynthesizeLiftOrRun() {
        val s = SkiTracker()
        leg(120, 1300.0, 1000.0, 10.0).forEach(s::add)
        s.newSegment()
        // Resumed 300 m higher after riding up while paused: no bogus lift synthesized.
        t += 600
        leg(30, 1300.0, 1300.0, 0.0).forEach(s::add)
        s.finish()
        assertEquals(1, s.runs.size)
        assertEquals(0, s.lifts.size)
    }

    @Test fun shortPauseMidRunKeepsOneRun() {
        val s = SkiTracker()
        leg(60, 1300.0, 1150.0, 10.0).forEach(s::add)
        s.newSegment()
        t += 60
        leg(60, 1150.0, 1000.0, 10.0).forEach(s::add)
        s.finish()
        assertEquals(297.5, s.runs.single().dropM, 0.1)
        assertEquals(0, s.lifts.size)
    }

    @Test fun customStoppedMpsIsAppliedToSkiRunMovingTime() {
        val s = SkiTracker(stoppedMps = 5.0)
        leg(120, 1300.0, 1000.0, 3.0).forEach(s::add)
        s.finish()
        assertEquals(0L, s.runs.single().movingMs)
    }
}

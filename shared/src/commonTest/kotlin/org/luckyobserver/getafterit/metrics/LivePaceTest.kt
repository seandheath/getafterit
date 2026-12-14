package org.luckyobserver.getafterit.metrics

import org.luckyobserver.getafterit.course.LatLon
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LivePaceTest {
    private val pace = LivePace(5_000, 0.3, 5.0, PaceFilter.NEVER_STOPPED_MPS)
    private var northM = 0.0

    /** A second's fix after moving [m] north, the GPS reading [rawMps] and the filter [mps]. */
    private fun second(t: Int, m: Double, rawMps: Double?, mps: Double? = rawMps) {
        northM += m
        pace.add(t * 1000L, LatLon(40 + northM / 111_195, -74.0), rawMps, mps)
    }

    @Test fun aGpsSpeedReadingLowIsCorrectedByTheDistance() {
        for (t in 0..60) second(t, 3.0, 2.7)
        val p = assertNotNull(pace.paceSecPerKm())
        assertTrue(p in 328..338, "$p s/km at 3 m/s")
    }

    @Test fun theCorrectionIsCapped() {
        for (t in 0..60) second(t, 3.0, 2.0)
        assertEquals((1000 / (2.0 * LivePace.MAX_SCALE)).roundToInt(), pace.paceSecPerKm())
    }

    @Test fun standingStillIsStoppedOnceTheWindowHasPassed() {
        for (t in 0..30) second(t, 3.0, 3.0)
        // GPS wander of a metre or two each way, with a speed under the cutoff.
        for (t in 31..35) second(t, if (t % 2 == 0) 2.0 else -2.0, 0.1)
        assertNotNull(pace.paceSecPerKm(), "not yet 5 s stopped")
        second(36, 0.0, 0.1)
        assertNull(pace.paceSecPerKm())
    }

    @Test fun aWalkTheGpsSpeedCallsStoppedIsStillMoving() {
        for (t in 0..60) second(t, 1.2, 0.0, 1.0)
        assertNotNull(pace.paceSecPerKm())
    }

    @Test fun movingAgainShowsPaceAtOnce() {
        for (t in 0..30) second(t, 3.0, 3.0)
        for (t in 31..60) second(t, 0.0, 0.0, 0.0)
        assertNull(pace.paceSecPerKm())
        second(61, 3.0, 3.0, 1.0)
        val p = assertNotNull(pace.paceSecPerKm())
        assertTrue(p < TrackStats.MAX_PACE_SEC_PER_KM, "$p s/km")
    }
}

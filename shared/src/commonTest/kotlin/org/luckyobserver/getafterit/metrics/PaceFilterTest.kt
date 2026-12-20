package org.luckyobserver.getafterit.metrics

import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class PaceFilterTest {

    /** Feeds one fix a second starting at second [from]; returns the last output. */
    private fun PaceFilter.feed(speeds: List<Float>, from: Int = 1, accuracy: Float = 5f): Double? {
        var out: Double? = null
        speeds.forEachIndexed { i, v -> out = onFix((from + i) * 1000L, v, accuracy) }
        return out
    }

    @Test fun steadySpeedPassesThrough() {
        assertEquals(3.0, PaceFilter().feed(List(30) { 3f })!!, 1e-6)
    }

    @Test fun singleSpikeIsRemovedByTheMedian() {
        val f = PaceFilter()
        f.feed(List(10) { 3f })
        assertEquals(3.0, f.feed(listOf(6.5f, 3f), from = 11)!!, 1e-6)
    }

    @Test fun jitterIsDamped() {
        // Alternating 2.5 / 3.5 m/s around 3: the output should stay well inside that band.
        val out = PaceFilter().feed(List(60) { if (it % 2 == 0) 2.5f else 3.5f })!!
        assertTrue(out in 2.8..3.2, "got $out")
    }

    @Test fun followsARealChange() {
        val f = PaceFilter()
        f.feed(List(30) { 2.5f })
        val after10s = f.feed(List(10) { 3.5f }, from = 31)!!
        assertTrue(after10s > 3.0, "got $after10s")
    }

    @Test fun stopsBelowWalkingAndResumesAtOnce() {
        val f = PaceFilter()
        f.feed(List(10) { 3f })
        assertNull(f.feed(List(3) { 0.2f }, from = 11))
        // The median needs two of three fresh values above the stop line, then no slow ramp.
        assertEquals(3.2, f.feed(listOf(3.2f, 3.2f), from = 14)!!, 1e-6)
    }

    @Test fun hikingStopLineIsLower() {
        var run: Double? = 0.0
        var hike: Double? = null
        val f = PaceFilter()
        val g = PaceFilter()
        for (i in 1..5) {
            run = f.onFix(i * 1000L, 0.4f, 5f)
            hike = g.onFix(i * 1000L, 0.4f, 5f, PaceFilter.HIKING_STOPPED_MPS)
        }
        assertNull(run)
        assertEquals(0.4, hike!!, 1e-6)
    }

    @Test fun ignoresInaccurateAndImplausibleFixes() {
        val f = PaceFilter()
        f.feed(List(5) { 3f })
        assertEquals(3.0, f.onFix(6000, 5f, 50f)!!, 1e-6)
        assertEquals(3.0, f.onFix(7000, 9f, 5f)!!, 1e-6)
        assertEquals(3.0, f.onFix(8000, null, 5f)!!, 1e-6)
    }

    @Test fun resetClearsPriorSpeedAndTimestamp() {
        val f = PaceFilter()
        f.feed(List(10) { 3f })
        f.reset()
        assertEquals(5.0, f.onFix(1000, 5f, 5f)!!, 1e-6)
    }

    @Test fun rejectsNonFiniteAndNegativeSpeeds() {
        val f = PaceFilter()
        f.feed(List(5) { 3f })
        assertEquals(3.0, f.onFix(6000, Float.NaN, 5f)!!, 1e-6)
        assertEquals(3.0, f.onFix(7000, Float.POSITIVE_INFINITY, 5f)!!, 1e-6)
        assertEquals(3.0, f.onFix(8000, -1f, 5f)!!, 1e-6)
        assertEquals(3.0, f.onFix(9000, 4f, Float.NaN)!!, 1e-6)
    }
}

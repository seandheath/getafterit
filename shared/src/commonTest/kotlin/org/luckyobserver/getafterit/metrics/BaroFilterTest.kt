package org.luckyobserver.getafterit.metrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BaroFilterTest {
    @Test fun aMomentarySpikeIsDropped() {
        val f = BaroFilter()
        repeat(20) { f.add(100.0) }
        f.add(130.0)
        f.add(125.0)
        repeat(20) { f.add(100.0) }
        assertEquals(100.0, f.altitudeM!!, 0.01)
    }

    @Test fun aRealChangeComesThrough() {
        val f = BaroFilter()
        repeat(20) { f.add(100.0) }
        repeat(200) { f.add(110.0) }
        assertEquals(110.0, f.altitudeM!!, 0.1)
    }

    @Test fun resetClearsPriorAltitude() {
        val f = BaroFilter()
        repeat(10) { f.add(100.0) }
        f.reset()
        assertNull(f.altitudeM)
        f.add(500.0)
        assertEquals(500.0, f.altitudeM!!, 1e-6)
    }
}

package org.luckyobserver.getafterit.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DurationTest {
    @Test fun blanksCountAsZero() {
        assertEquals(90, durationS(listOf("", "1", "30")))
        assertEquals(3723, durationS(listOf("1", "2", "3")))
        assertEquals(7200, durationS(listOf("2", "", "")))
    }

    @Test fun minutesOrSecondsPast59OrNothingAtAllGiveNone() {
        assertNull(durationS(listOf("", "60", "")))
        assertNull(durationS(listOf("", "", "60")))
        assertNull(durationS(listOf("", "", "")))
        assertNull(durationS(listOf("0", "0", "0")))
    }
}

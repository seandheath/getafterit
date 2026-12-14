package org.luckyobserver.getafterit.course

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class SunTest {
    private fun ms(iso: String) = Instant.parse(iso).toEpochMilliseconds()

    // Sunsets as published by the US Naval Observatory.
    @Test fun newYorkInJuneAndDecember() {
        val nyc = LatLon(40.7128, -74.0060)
        assertEquals(ms("2026-06-22T00:31:00Z").toDouble(), sunsetMs(nyc, ms("2026-06-21T15:00:00Z"))!!.toDouble(), 120_000.0)
        assertEquals(ms("2026-12-13T21:28:00Z").toDouble(), sunsetMs(nyc, ms("2026-12-13T15:00:00Z"))!!.toDouble(), 120_000.0)
    }

    @Test fun tokyoEastOfGreenwich() {
        assertEquals(ms("2026-03-20T08:53:00Z").toDouble(), sunsetMs(LatLon(35.6762, 139.6503), ms("2026-03-20T03:00:00Z"))!!.toDouble(), 120_000.0)
    }

    @Test fun noSunsetInTheArcticSummer() {
        assertNull(sunsetMs(LatLon(78.2, 15.6), ms("2026-06-21T12:00:00Z")))
    }
}

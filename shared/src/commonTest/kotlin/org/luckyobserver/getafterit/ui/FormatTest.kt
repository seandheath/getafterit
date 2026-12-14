package org.luckyobserver.getafterit.ui

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals

class FormatTest {
    @Test fun fileSizesAreShortAndBaseThousand() {
        assertEquals("0 B", formatFileSize(0))
        assertEquals("900 B", formatFileSize(900))
        assertEquals("0.90 kB", formatFileSize(901))
        assertEquals("1.5 kB", formatFileSize(1500))
        assertEquals("17 MB", formatFileSize(17_000_000))
        assertEquals("1.2 GB", formatFileSize(1_234_567_890))
    }

    @Test fun fixedRoundsHalfUpToTheGivenPlaces() {
        assertEquals("1.00", 1.0.fixed(2))
        assertEquals("0.13", 0.125.fixed(2))
        assertEquals("12", 12.0.fixed(0))
        assertEquals("-1.3", (-1.25).fixed(1))
        assertEquals("0.0", (-0.04).fixed(1))
        assertEquals("0.05", 0.05.fixed(2))
    }

    @Test fun durationSwitchesToHoursAtOneHour() {
        assertEquals("59:59", formatDuration(3599))
        assertEquals("1:00:00", formatDuration(3600))
    }

    @Test fun clockIn12Or24HourLocalTime() {
        fun at(hour: Int, minute: Int) = LocalDateTime(2026, 12, 12, hour, minute).toInstant(TimeZone.currentSystemDefault()).toEpochMilliseconds()
        assertEquals("13:05", formatClock(at(13, 5), hours24 = true))
        assertEquals("1:05 PM", formatClock(at(13, 5), hours24 = false))
        assertEquals("00:30", formatClock(at(0, 30), hours24 = true))
        assertEquals("12:30 AM", formatClock(at(0, 30), hours24 = false))
        assertEquals("12:00 PM", formatClock(at(12, 0), hours24 = false))
    }

    @Test fun distanceInMilesAndKilometres() {
        assertEquals("1.00 mi", formatDistance(1609.344, miles = true))
        assertEquals("2.50 km", formatDistance(2500.0, miles = false))
    }

    @Test fun paceConvertsToMilesAndHidesStoppedOrTooSlow() {
        assertEquals("8:02 /mi", formatPace(300, miles = true))
        assertEquals("5:00 /km", formatPace(300, miles = false))
        assertEquals("--", formatPace(null, miles = true))
        assertEquals("--", formatPace(3600, miles = false))
    }

    @Test fun elevationInFeetOrMeters() {
        assertEquals("328 ft", formatElevation(100, miles = true))
        assertEquals("100 m", formatElevation(100, miles = false))
    }
}

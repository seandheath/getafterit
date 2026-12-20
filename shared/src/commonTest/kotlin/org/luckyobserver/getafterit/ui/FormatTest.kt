package org.luckyobserver.getafterit.ui

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.luckyobserver.getafterit.metrics.PaceFilter
import org.luckyobserver.getafterit.metrics.RunSummary
import org.luckyobserver.getafterit.metrics.STANDARD_EFFORTS
import org.luckyobserver.getafterit.metrics.Sample
import org.luckyobserver.getafterit.settings.SummaryStat
import org.luckyobserver.getafterit.metrics.TrackPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FormatTest {
    @Test fun skiVerticalIsAnAmountWhileDescentIsMinusBesideClimbsPlus() {
        // 50 m lost on foot; 600 m skied down.
        val run = RunSummary("a", "a", "Ski", 0, 3_600_000, 1_800_000, 1000.0, 50.0, 50.0, null, null, null, 2, 1500.0, 600.0, 10.0,
            0, 0, null, 0.0, null, null, 0, 0.0, 0.0, emptyMap(), emptyMap(), List(5) { 0L }, listOf(100, 120, 140, 160, 180),
            PaceFilter.STOPPED_MPS, null, emptyMap(), null, null, "", null, 3_000_000, efforts = STANDARD_EFFORTS)
        assertEquals("600 m", summaryValue(SummaryStat.VERTICAL, run, miles = false))
        assertEquals("-50 m", summaryValue(SummaryStat.DESCENT, run, miles = false))
    }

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
        assertEquals("0:00", formatDuration(-5))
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

    @Test fun fitZoomHandlesMixedNullPositionsAndGlobeSpanningBounds() {
        fun sample(lat: Double?, lon: Double?) = Sample(TrackPoint(0L, lat, lon, null, null, null), 0.0, 0L, null)
        val mixed = listOf(sample(null, null), sample(44.0, -70.0), sample(null, null), sample(44.01, -70.01))
        val z = fitZoom(mixed, 400, 300)
        assertTrue(z != null && z in 2..17)
        assertNull(fitZoom(listOf(sample(null, null)), 400, 300))
        val globe = listOf(sample(60.0, -170.0), sample(-60.0, 170.0))
        assertEquals(2, fitZoom(globe, 400, 300))
    }

    @Test fun distancesAreNamedAsRunnersNameThem() {
        assertEquals(listOf("800 m", "1 mile", "2 miles", "15 km", "10 miles", "Half marathon", "Marathon", "100 miles", "3.5 km"),
            listOf(800, 1609, 3219, 15_000, 16_093, 21_098, 42_195, 160_934, 3500).map(::distanceLabel))
    }
}

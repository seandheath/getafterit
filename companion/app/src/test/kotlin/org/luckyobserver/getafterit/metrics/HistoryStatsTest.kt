package org.luckyobserver.getafterit.metrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset

class HistoryStatsTest {
    private val cal = Calendar(ZoneOffset.UTC, DayOfWeek.MONDAY)

    private fun run(day: String, distM: Double = 5000.0, movingMs: Long = 1_800_000, gainM: Double = 50.0, activity: String = "running") =
        RunSummary(day, day, activity, cal.millis(LocalDate.parse(day)) + 36_000_000, movingMs + 60_000, movingMs, distM, gainM, gainM, null, null, null)

    @Test fun weekComparesWithTheSamePointLastWeek() {
        // Wednesday 2026-11-25 noon; last week's Monday counts, last week's Thursday doesn't yet.
        val runs = listOf(run("2026-11-23"), run("2026-11-24"), run("2026-11-16"), run("2026-11-19"))
        val now = cal.millis(LocalDate.parse("2026-11-25")) + 43_200_000
        val (current, previous) = periodTotals(runs, Period.WEEK, now, cal)
        assertEquals(2, current.count)
        assertEquals(10_000.0, current.distM, 0.0)
        assertEquals(1, previous!!.count)
    }

    @Test fun allHasNoComparison() {
        val (current, previous) = periodTotals(listOf(run("2025-01-01"), run("2026-01-01")), Period.ALL, 0, cal)
        assertEquals(2, current.count)
        assertNull(previous)
    }

    @Test fun workoutsCountTimeButNotDistance() {
        val t = totals(listOf(run("2026-11-24", distM = 0.0, movingMs = 0, gainM = 0.0, activity = "workout"), run("2026-11-25")))
        assertEquals(2, t.count)
        assertEquals(5000.0, t.distM, 0.0)
        assertEquals(60_000L + 1_800_000, t.movingMs)
    }

    @Test fun twelveWeeklyBucketsEndingThisWeek() {
        val b = buckets(listOf(run("2026-11-25"), run("2026-09-07")), Period.WEEK, LocalDate.parse("2026-11-25"), cal)
        assertEquals(12, b.size)
        assertEquals(LocalDate.parse("2026-11-23"), b.last().first)
        assertEquals(LocalDate.parse("2026-09-07"), b.first().first)
        assertEquals(1, b.first().second.count)
        assertEquals(1, b.last().second.count)
    }

    @Test fun allBucketsAreYearsSinceTheFirst() {
        val b = buckets(listOf(run("2024-06-01"), run("2026-11-25")), Period.ALL, LocalDate.parse("2026-11-25"), cal)
        assertEquals(listOf(2024, 2025, 2026), b.map { it.first.year })
    }

    @Test fun streakCountsWeeksInARowAndForgivesThisWeek() {
        val today = LocalDate.parse("2026-11-25")
        // Last three weeks, nothing yet this week, a gap before.
        val runs = listOf(run("2026-11-17"), run("2026-11-10"), run("2026-11-03"), run("2026-10-20"))
        assertEquals(3, weekStreak(runs, today, cal))
        assertEquals(4, weekStreak(runs + run("2026-11-24"), today, cal))
    }

    @Test fun fastestNeedsFiveKilometres() {
        val r = Records(listOf(run("2026-11-01", distM = 1000.0, movingMs = 180_000), run("2026-11-02", distM = 6000.0, movingMs = 1_800_000)))
        assertEquals("2026-11-02", r.fastest!!.file)
        assertEquals("2026-11-02", r.longest!!.file)
    }
}

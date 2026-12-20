package org.luckyobserver.getafterit.metrics

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HistoryStatsTest {
    private val ZONES = listOf(100, 120, 140, 160, 180)
    private val cal = Calendar(TimeZone.UTC, DayOfWeek.MONDAY)

    private fun workout(type: String) = type == "workout"
    private fun ski(type: String) = type == "skiing"

    private fun run(day: String, distM: Double = 5000.0, movingMs: Long = 1_800_000, gainM: Double = 50.0, activity: String = "running",
                    hour: Int = 10, skiRuns: Int = 0, topMps: Double = 0.0) =
        RunSummary("$day $hour", day, activity, cal.millis(LocalDate.parse(day)) + hour * 3_600_000L, movingMs + 60_000, movingMs, distM, gainM, gainM,
            null, null, null, skiRuns, skiRuns * 1000.0, skiRuns * 300.0, topMps, skiRuns * 120_000L, skiRuns * 300_000L, null, 0.0, null, null, 0, skiRuns * 400.0, skiRuns * 50.0, emptyMap(), emptyMap(), List(5) { 0L }, ZONES, PaceFilter.STOPPED_MPS, null, emptyMap(), null, null, "", null, movingMs + 60_000, efforts = STANDARD_EFFORTS)

    @Test fun periodsStartOnTheWeekStartAndTheFirstOfTheMonthAndYear() {
        val thursday = LocalDate.parse("2026-12-10")
        assertEquals(LocalDate.parse("2026-12-07"), cal.start(Period.WEEK, thursday))
        assertEquals(LocalDate.parse("2026-12-06"), Calendar(TimeZone.UTC, DayOfWeek.SUNDAY).start(Period.WEEK, thursday))
        assertEquals(LocalDate.parse("2026-12-10"), Calendar(TimeZone.UTC, DayOfWeek.THURSDAY).start(Period.WEEK, thursday))
        assertEquals(LocalDate.parse("2026-12-01"), cal.start(Period.MONTH, thursday))
        assertEquals(LocalDate.parse("2026-01-01"), cal.start(Period.YEAR, thursday))
        assertEquals(LocalDate.parse("2027-01-01"), cal.next(Period.MONTH, LocalDate.parse("2026-12-01")))
        assertEquals(LocalDate.parse("2026-11-30"), cal.previous(Period.WEEK, LocalDate.parse("2026-12-07")))
    }

    @Test fun workoutsCountTimeButNotDistance() {
        // "yoga" is a user's workout-kind activity.
        val t = totals(listOf(run("2026-11-24", distM = 0.0, movingMs = 0, gainM = 0.0, activity = "yoga"), run("2026-11-25"))) { it == "yoga" }
        assertEquals(2, t.count)
        assertEquals(5000.0, t.distM, 0.0)
        assertEquals(60_000L + 1_800_000, t.movingMs)
    }

    @Test fun fastestNeedsFiveKilometres() {
        val r = Records(listOf(run("2026-11-01", distM = 1000.0, movingMs = 180_000), run("2026-11-02", distM = 6000.0, movingMs = 1_800_000)), ::workout, ::ski)
        assertEquals("2026-11-02 10", r.fastest!!.file)
        assertEquals("2026-11-02 10", r.longest!!.file)
    }

    @Test fun aSkiDaysRecordingsBecomeOneWithDownhillDistanceOnly() {
        val runs = listOf(
            run("2026-12-05", distM = 9000.0, activity = "skiing", hour = 9, skiRuns = 5, topMps = 20.0),
            run("2026-12-05", distM = 7000.0, activity = "skiing", hour = 13, skiRuns = 3, topMps = 25.0),
            run("2026-12-06", distM = 8000.0, activity = "skiing", skiRuns = 4),
            run("2026-12-05"),
        )
        val days = skiDays(runs, ::ski, TimeZone.UTC)
        assertEquals(3, days.size)
        val day = days.single { it.parts.size == 2 }
        assertEquals(listOf("2026-12-05 9", "2026-12-05 13"), day.parts)
        assertEquals(8, day.skiRuns)
        assertEquals(8000.0, day.distM, 0.0)
        assertEquals(25.0, day.topSpeedMps, 0.0)
        assertEquals(0.0, day.gainM, 0.0)
        // 9:00 to the end of the 13:00 recording.
        assertEquals(4 * 3_600_000L + 1_860_000L, day.elapsedMs)
    }

    @Test fun skiDaysAreListedNewestFirstAmongTheRest() {
        val runs = listOf(
            run("2026-12-07"), run("2026-12-05"),
            run("2026-12-06", activity = "skiing", hour = 9), run("2026-12-06", activity = "skiing", hour = 13),
        )
        assertEquals(listOf("2026-12-07 10", "2026-12-06 9", "2026-12-05 10"), skiDays(runs, ::ski, TimeZone.UTC).map { it.file })
    }

    @Test fun skiDaysHaveTheirOwnRecords() {
        val runs = listOf(run("2026-12-05", distM = 90_000.0, activity = "skiing", skiRuns = 9, topMps = 25.0), run("2026-12-06"))
        val r = Records(runs, ::workout, ::ski)
        assertEquals("2026-12-06 10", r.longest!!.file)
        assertEquals("2026-12-05 10", r.topSpeed!!.file)
        assertEquals("2026-12-05 10", r.mostVertical!!.file)
        assertEquals("2026-12-05 10", r.mostRuns!!.file)
        assertEquals("2026-12-05 10", r.longestRun!!.file)
        assertNull(r.longestWorkout)
    }

    @Test fun workoutsHaveTheirOwnRecords() {
        val runs = listOf(
            run("2026-12-05", distM = 0.0, activity = "workout", movingMs = 3_600_000).copy(avgHr = 120),
            run("2026-12-06", distM = 0.0, activity = "workout", movingMs = 1_800_000).copy(avgHr = 150),
            run("2026-12-07", distM = 9000.0),
        )
        val r = Records(runs, ::workout, ::ski)
        assertEquals("2026-12-05 10", r.longestWorkout!!.file)
        assertEquals("2026-12-06 10", r.highestAvgHr!!.file)
        assertEquals("2026-12-07 10", r.longest!!.file)
    }

    @Test fun fastestIgnoresZeroMovingTimeAndSkiDaysKeepRpeAndMaxEndTime() {
        val zeroTime = run("2026-12-01", distM = 10_000.0, movingMs = 0)
        val valid = run("2026-12-02", distM = 6_000.0, movingMs = 1_800_000)
        assertEquals("2026-12-02 10", Records(listOf(zeroTime, valid), ::workout, ::ski).fastest!!.file)

        val longFirst = run("2026-12-05", activity = "skiing", hour = 9, movingMs = 4 * 3_600_000).copy(rpe = 7)
        val shorterOverlap = run("2026-12-05", activity = "skiing", hour = 10, movingMs = 1_800_000)
        val day = skiDays(listOf(longFirst, shorterOverlap), ::ski, TimeZone.UTC).single()
        assertEquals(7, day.rpe)
        assertEquals(4 * 3_600_000L + 60_000L, day.elapsedMs)
    }
}

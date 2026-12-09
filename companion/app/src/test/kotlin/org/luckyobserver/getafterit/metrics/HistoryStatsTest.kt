package org.luckyobserver.getafterit.metrics

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset

class HistoryStatsTest {
    private val cal = Calendar(ZoneOffset.UTC, DayOfWeek.MONDAY)

    private fun workout(type: String) = type == "workout"
    private fun ski(type: String) = type == "skiing"

    private fun run(day: String, distM: Double = 5000.0, movingMs: Long = 1_800_000, gainM: Double = 50.0, activity: String = "running",
                    hour: Int = 10, skiRuns: Int = 0, topMps: Double = 0.0) =
        RunSummary("$day $hour", day, activity, cal.millis(LocalDate.parse(day)) + hour * 3_600_000L, movingMs + 60_000, movingMs, distM, gainM, gainM,
            null, null, null, skiRuns, skiRuns * 1000.0, skiRuns * 300.0, topMps, skiRuns * 120_000L, skiRuns * 300_000L)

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
        val days = skiDays(runs, ::ski, ZoneOffset.UTC)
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

    @Test fun skiDaysHaveTheirOwnRecords() {
        val runs = listOf(run("2026-12-05", distM = 90_000.0, activity = "skiing", skiRuns = 9, topMps = 25.0), run("2026-12-06"))
        val r = Records(runs, ::workout, ::ski)
        assertEquals("2026-12-06 10", r.longest!!.file)
        assertEquals("2026-12-05 10", r.topSpeed!!.file)
        assertEquals("2026-12-05 10", r.mostVertical!!.file)
    }
}

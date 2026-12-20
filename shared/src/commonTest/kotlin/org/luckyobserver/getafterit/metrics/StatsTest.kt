package org.luckyobserver.getafterit.metrics

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import org.luckyobserver.getafterit.settings.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StatsTest {
    private val cal = Calendar(TimeZone.UTC, DayOfWeek.MONDAY)
    private fun kindOf(type: String) = when (type) {
        "lifting" -> Kind.WORKOUT
        "skiing" -> Kind.SKI
        else -> Kind.GPS
    }
    private fun run(activity: String, distM: Double = 5000.0) =
        RunSummary(activity, activity, activity, 0, 3_600_000, 1_800_000, distM, 50.0, 50.0, null, null, null, 2, 1500.0, 600.0, 10.0, 0, 0, null, 0.0, null, null, 0, 0.0, 0.0, emptyMap(), emptyMap(), List(5) { 0L }, listOf(100, 120, 140, 160, 180), PaceFilter.STOPPED_MPS, null, emptyMap(), null, null, "", null, 3_000_000, efforts = STANDARD_EFFORTS)
    private fun day(s: String) = LocalDate.parse(s)

    @Test fun aScopeKeepsItsKindOrType() {
        val runs = listOf(run("running"), run("hiking"), run("lifting"), run("skiing"))
        assertEquals(4, Scope().of(runs, ::kindOf).size)
        assertEquals(listOf("running", "hiking"), Scope(Kind.GPS).of(runs, ::kindOf).map { it.activity })
        assertEquals(listOf("hiking"), Scope(Kind.GPS, setOf("hiking")).of(runs, ::kindOf).map { it.activity })
    }

    @Test fun workoutsCountTheirTimeLessPausesAndOthersTheirMovingTime() {
        val runs = listOf(run("running"), run("lifting"))
        assertEquals(1800.0 + 3000.0, Metric.TIME.sum(runs, ::kindOf))
        assertEquals(600.0, Metric.VERTICAL.sum(listOf(run("skiing")), ::kindOf))
    }

    @Test fun metricsThatDoNotApplyAreLeftOut() {
        assertEquals(listOf(Metric.TIME, Metric.COUNT), Metric.of(null))
        assertEquals(listOf(Metric.TIME, Metric.COUNT), Metric.of(Kind.WORKOUT))
        assertEquals(false, Metric.DISTANCE in Metric.of(Kind.SKI))
    }

    @Test fun aPeriodGoingOnIsComparedWithAsManyDaysOfTheOneBefore() {
        val month = cal.window(Period.MONTH, day("2026-12-01"), today = day("2026-12-12"))
        assertEquals(Window(day("2026-12-01"), day("2026-12-13"), day("2026-11-01"), day("2026-11-13"), partial = true), month)
        // March 31st has no match in February: the whole of February.
        val march = cal.window(Period.MONTH, day("2026-03-01"), today = day("2026-03-31"))
        assertEquals(day("2026-03-01"), march.beforeUntil)
        val year = cal.window(Period.YEAR, day("2025-01-01"), today = day("2026-12-12"))
        assertEquals(Window(day("2025-01-01"), day("2026-01-01"), day("2024-01-01"), day("2025-01-01"), partial = false), year)
    }

    @Test fun barsSplitAPeriodIntoDaysWeeksMonthsOrYears() {
        val any = day("2026-12-12")
        assertEquals(7, cal.buckets(Period.WEEK, day("2026-12-07"), any, any).size)
        // December 2026 starts on a Tuesday: its first and last weeks are cut to the month.
        val weeks = cal.buckets(Period.MONTH, day("2026-12-01"), any, any)
        assertEquals(day("2026-12-01") to day("2026-12-07"), weeks.first())
        assertEquals(day("2026-12-28") to day("2027-01-01"), weeks.last())
        assertEquals(5, weeks.size)
        assertEquals(12, cal.buckets(Period.YEAR, day("2026-01-01"), any, any).size)
        assertEquals(listOf(2024, 2025, 2026), cal.buckets(Period.ALL, day("2026-01-01"), day("2024-05-01"), any).map { it.first.year })
    }

    @Test fun changeIsAPercentOfWhatCameBefore() {
        assertEquals(50, change(15.0, 10.0))
        assertEquals(-100, change(0.0, 10.0))
        assertNull(change(10.0, 0.0))
    }

    @Test fun aSeasonStartsOnItsMonthAndRunsAYear() {
        val north = Calendar(TimeZone.UTC, DayOfWeek.MONDAY, seasonMonth = 7)
        assertEquals(day("2026-07-01"), north.start(Period.SEASON, day("2026-12-12")))
        assertEquals(day("2025-07-01"), north.start(Period.SEASON, day("2026-03-01")))
        assertEquals(day("2027-07-01"), north.next(Period.SEASON, day("2026-07-01")))
        assertEquals(day("2026-01-01"), Calendar(TimeZone.UTC, DayOfWeek.MONDAY, seasonMonth = 1).start(Period.SEASON, day("2026-08-15")))
        assertEquals(12, north.buckets(Period.SEASON, day("2026-07-01"), day("2020-01-01"), day("2026-12-12")).size)
    }

    @Test fun aCustomRangeIsComparedWithAsManyDaysBefore() {
        val w = rangeWindow(day("2026-11-10"), day("2026-11-20"), today = day("2026-12-12"))
        assertEquals(Window(day("2026-11-10"), day("2026-11-20"), day("2026-10-31"), day("2026-11-10"), partial = false), w)
        // Running past today: so far against as many days before.
        val now = rangeWindow(day("2026-12-10"), day("2026-12-20"), today = day("2026-12-12"))
        assertEquals(Window(day("2026-12-10"), day("2026-12-13"), day("2026-11-30"), day("2026-12-03"), partial = true), now)
    }

    @Test fun aCustomRangeIsBarredByDayWeekOrMonthByLength() {
        val days = cal.buckets(day("2026-11-10"), day("2026-11-20"))
        assertEquals(10, days.size)
        val weeks = cal.buckets(day("2026-11-04"), day("2026-12-24"))
        assertEquals(day("2026-11-04") to day("2026-11-09"), weeks.first())  // cut to the range
        assertEquals(day("2026-12-21") to day("2026-12-24"), weeks.last())
        val months = cal.buckets(day("2026-01-15"), day("2026-12-13"))
        assertEquals(12, months.size)
        assertEquals(day("2026-01-15") to day("2026-02-01"), months.first())
    }

    @Test fun eachYearRunsUpItsTotalDayByDay() {
        fun on(date: String, distM: Double) = run("running", distM).copy(startMs = cal.millis(day(date)) + 3_600_000)
        val runs = listOf(on("2025-01-02", 1000.0), on("2025-01-02", 500.0), on("2025-12-31", 2000.0), on("2026-01-03", 4000.0))
        val years = cal.cumulative(runs, Period.YEAR, Metric.DISTANCE, ::kindOf, today = day("2026-01-05"))
        assertEquals(listOf(day("2025-01-01"), day("2026-01-01")), years.map { it.first })
        val (_, last) = years[0]
        assertEquals(365, last.size)
        assertEquals(listOf(0.0, 1500.0, 1500.0), last.take(3))
        assertEquals(3500.0, last.last())
        assertEquals(listOf(0.0, 0.0, 4000.0, 4000.0, 4000.0), years[1].second)  // up to today
    }

    @Test fun consistencyCountsStreaksAndBreaks() {
        fun on(date: String, hour: Int = 7) = run("running").copy(startMs = cal.millis(day(date)) + hour * 3_600_000L)
        // Mon 7 Dec to Wed 9 Dec in a row (two on the 8th), then nothing until Mon 21 Dec, then Mon 28 Dec.
        val runs = listOf(on("2026-12-07"), on("2026-12-08"), on("2026-12-08", 18), on("2026-12-09"), on("2026-12-21"), on("2026-12-28"))
        assertEquals(Consistency(streakDays = 3, streakWeeks = 2, breakDays = 11), cal.consistency(runs))
        assertEquals(listOf(3, 2, 1, 0, 0, 0, 0), cal.byWeekday(runs))  // weeks start on Monday
    }
}

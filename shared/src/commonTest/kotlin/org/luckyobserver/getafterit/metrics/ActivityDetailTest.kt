package org.luckyobserver.getafterit.metrics

import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.Test

// Zones starting at 50, 60, 70, 80 and 90% of 190.
private val ZONES_190 = listOf(95, 114, 133, 152, 171)

class ActivityDetailTest {

    // About 1.11 m of latitude per 1e-5 degree.
    private fun point(s: Int, northM: Double, speed: Double? = 3.0, ele: Double? = null, hr: Int? = null) =
        TrackPoint(s * 1000L, 44.0 + northM / 111_195.0, -70.0, speed, ele, hr)

    private fun track(vararg segments: List<TrackPoint>) = Track("t", "running", segments.toList())

    @Test fun splitsAddUpToTheTotals() {
        // 3 m/s for 1000 s: 3 km, so three 1 km splits of about 333 s each.
        val t = track((0..1000).map { point(it, it * 3.0) })
        val d = analyze(t, 1000.0, ZONES_190, PaceFilter.STOPPED_MPS)
        assertEquals(3, d.splits.size)
        assertEquals(d.samples.last().distM, d.splits.sumOf { it.distM }, 1e-6)
        for (split in d.splits.take(2)) assertEquals(333_000.0, split.movingMs.toDouble(), 3_000.0)
    }

    @Test fun lapsSplitAtTheirStartTimes() {
        // 3 m/s for 300 s, with laps starting at 100 s and 250 s.
        val points = (0..300).map { point(it, it * 3.0) }
        val d = analyze(Track("t", "running", listOf(points), listOf(100_000L, 250_000L)), 1000.0, ZONES_190, PaceFilter.STOPPED_MPS)
        assertEquals(3, d.laps.size)
        assertEquals(d.samples.last().distM, d.laps.sumOf { it.distM }, 1e-6)
        listOf(300.0, 450.0, 150.0).zip(d.laps) { m, lap -> assertEquals(m, lap.distM, 10.0) }
        listOf(100_000L, 150_000L, 50_000L).zip(d.laps) { ms, lap -> assertEquals(ms.toDouble(), lap.movingMs.toDouble(), 3_000.0) }
    }

    @Test fun bookmarksSitAtThePointRecordedWhenTheyWereMade() {
        val points = (0..100).map { point(it, it * 3.0) }
        val mark = Bookmark(points[40].timeMs + 500, "view")
        val d = analyze(Track("t", "Run", listOf(points), bookmarks = listOf(mark)), 1000.0, ZONES_190, PaceFilter.STOPPED_MPS)
        assertEquals(listOf(BookmarkAt(d.samples[41], mark)), d.bookmarks)
    }

    @Test fun noLapsWithoutLapTimes() {
        assertEquals(emptyList<Split>(), analyze(track((0..100).map { point(it, it * 3.0) }), 1000.0, ZONES_190, PaceFilter.STOPPED_MPS).laps)
    }

    @Test fun shortLastSplitIsKept() {
        val d = analyze(track((0..500).map { point(it, it * 3.0) }), 1000.0, ZONES_190, PaceFilter.STOPPED_MPS)
        assertEquals(2, d.splits.size)
        assertEquals(500.0, d.splits.last().distM, 10.0)
    }

    @Test fun paceIsOverTheLastMinute() {
        // 3 m/s is 333 sec/km.
        val d = analyze(track((0..200).map { point(it, it * 3.0) }), 1000.0, ZONES_190, PaceFilter.STOPPED_MPS)
        assertEquals(333.0, d.samples.last().paceSKm!!.toDouble(), 5.0)
        assertNull(d.samples.first().paceSKm)
    }

    @Test fun heartRateZonesShareTheTime() {
        // 100 s at 120 bpm (zone 2 starts at 114), then 100 s at 175 (zone 5 starts at 171).
        val d = analyze(track((0..200).map { point(it, it * 3.0, hr = if (it <= 100) 120 else 175) }), 1000.0, ZONES_190, PaceFilter.STOPPED_MPS)
        assertEquals(100_000L, d.zoneMs[1])
        assertEquals(100_000L, d.zoneMs[4])
    }

    @Test fun heartRateBetweenTwoTimesIsItsAverageAndMax() {
        val points = (0..10).map { point(it, it * 3.0, hr = if (it == 7) null else 100 + it) }
        assertEquals(104 to 106, hrBetween(points, 2_000, 6_000))
        assertNull(hrBetween(points, 7_000, 7_000))
    }

    @Test fun theStreakInAZoneRunsBackToTheLastChangeOrGap() {
        val z2Then5 = (0..200).map { point(it, it * 3.0, hr = if (it <= 100) 120 else 175) }
        assertEquals(99_000L, zoneStreakMs(z2Then5, ZONES_190))
        // 30 s without a reading breaks the streak, as it counts for no zone.
        val gap = (0..50).map { point(it, it * 3.0, hr = 175) } + (80..100).map { point(it, it * 3.0, hr = 175) }
        assertEquals(20_000L, zoneStreakMs(gap, ZONES_190))
        assertEquals(0L, zoneStreakMs(listOf(point(0, 0.0)), ZONES_190))
    }

    @Test fun pausesComeFromSegments() {
        val d = analyze(track((0..10).map { point(it, it * 3.0) }, (70..80).map { point(it, it * 3.0) }), 1000.0, ZONES_190, PaceFilter.STOPPED_MPS)
        assertEquals(1, d.pauses.size)
        assertEquals(60_000L, d.pauses.single().durationMs)
    }

    @Test fun climbsNeedThirtyMetresAndEndOnADrop() {
        // Up 50 m over 500 s, down 20 m, a 5 m bump, then flat.
        val ele = (0..500).map { 100.0 + it / 10.0 } + (1..200).map { 150.0 - it / 10.0 } +
            (1..50).map { 130.0 + it / 10.0 } + List(100) { 135.0 }
        val d = analyze(track(ele.mapIndexed { i, e -> point(i, i * 3.0, ele = e) }), 1000.0, ZONES_190, PaceFilter.STOPPED_MPS)
        assertEquals(1, d.climbs.size)
        assertEquals(50.0, d.climbs.single().gainM, 0.5)
        assertEquals(360.0, d.climbs.single().verticalSpeed, 5.0)  // 50 m in 500 s
    }

    @Test fun zoneMsIgnoresNegativeDt() {
        val seg = listOf(point(10, 0.0, hr = 150), point(5, 10.0, hr = 150), point(7, 20.0, hr = 150))
        assertEquals(listOf(0L, 0L, 2_000L, 0L, 0L), zoneMs(listOf(seg), ZONES_190))
    }

    @Test fun trailingLapAfterLastPointStillProducesSplit() {
        val points = (0..10).map { point(it, it * 3.0) }
        val d = analyze(Track("t", "Run", listOf(points), laps = listOf(5_000L, 20_000L)), 1000.0, ZONES_190, PaceFilter.STOPPED_MPS)
        assertEquals(3, d.laps.size)
    }

    @Test fun heartRateLogSkipsNullHrPointsWhenFillingGaps() {
        val log = HeartRateLog(
            0L,
            listOf(
                TrackPoint(2_000L, null, null, null, null, 145),
                TrackPoint(4_000L, null, null, null, null, null),
            ),
            10_000L,
        )
        val phone = listOf(listOf(point(4, 0.0, hr = null)))
        assertEquals(145, log.fillGaps(phone, stopped = false).single().last().hr)
    }
}

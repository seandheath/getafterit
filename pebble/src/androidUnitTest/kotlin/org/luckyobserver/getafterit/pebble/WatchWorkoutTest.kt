package org.luckyobserver.getafterit.pebble

import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.luckyobserver.getafterit.metrics.Bookmark
import org.luckyobserver.getafterit.metrics.HeartRateLog
import kotlin.test.Test
import org.luckyobserver.getafterit.metrics.TrackPoint

class WatchWorkoutTest {

    private fun uint32(v: Long) = byteArrayOf((v and 0xFF).toByte(), (v shr 8 and 0xFF).toByte(), (v shr 16 and 0xFF).toByte(), (v shr 24 and 0xFF).toByte())

    /** A record as the watch sends it, with [presses] of kind (1 lap, 2 bookmark) at Unix seconds. */
    private fun record(startS: Long, name: String, samples: List<Int>, presses: List<Pair<Int, Long>> = emptyList()) =
        uint32(startS) + name.toByteArray() + 0 + presses.size.toByte() +
            presses.flatMap { (kind, s) -> listOf(kind.toByte()) + uint32(s).toList() } + samples.map { it.toByte() }

    private fun watch(samples: List<Int>) = parseWatchWorkout(record(0, "RUN", samples)).second

    private fun at(s: Int, hr: Int?) = TrackPoint(s * 1000L, 44.0, -70.0, null, null, hr)

    @Test fun samplesBecomeReadingsSkippingPausedAndNone() {
        val (name, w) = parseWatchWorkout(record(1_700_000_000, "YOGA", listOf(100, 0, 110, 255, 120)))
        assertEquals("YOGA", name)
        assertEquals(1_700_000_000_000L, w.startMs)
        assertEquals(listOf(100, 110, 120), w.points.map { it.hr })
        assertEquals(listOf(1_700_000_000_000L, 1_700_000_010_000L, 1_700_000_020_000L), w.points.map { it.timeMs })
        assertEquals(1_700_000_025_000L, w.endMs)
    }

    @Test fun pressesThePhoneMissedComeWithTheirTimes() {
        val (_, w) = parseWatchWorkout(record(1_700_000_000, "RUN", listOf(100, 110),
            listOf(1 to 1_700_000_003L, 2 to 1_700_000_004L, 3 to 1_700_000_005L, 4 to 1_700_000_006L, 1 to 1_700_000_008L)))
        assertEquals(listOf(1_700_000_003_000L, 1_700_000_008_000L), w.laps)
        assertEquals(listOf(1_700_000_004_000L), w.bookmarks)
        assertEquals(listOf(1_700_000_005_000L to true, 1_700_000_006_000L to false), w.pauses)
        assertEquals(listOf(100, 110), w.points.map { it.hr })
    }

    @Test fun aRecordShortOfItsPressesIsRefused() {
        assertFailsWith<IllegalArgumentException> { parseWatchWorkout(uint32(0) + "RUN".toByteArray() + 0 + 2.toByte() + 1.toByte()) }
    }

    @Test fun lapsAndBookmarksSentAgainAreAddedOnce() {
        val w = HeartRateLog(0, emptyList(), 60_000, laps = listOf(10_000, 40_000), bookmarks = listOf(20_000))
        assertEquals(listOf(5_000L, 10_000L, 40_000L), w.mergeLaps(listOf(5_000, 10_000)))
        // The phone heard the lap a second after the watch's clock had it.
        assertEquals(listOf(5_000L, 11_000L, 40_000L), w.mergeLaps(listOf(5_000, 11_000)))
        assertEquals(listOf(Bookmark(20_500, "kept"), Bookmark(50_000, "")),
            HeartRateLog(0, emptyList(), 60_000, bookmarks = listOf(20_000, 50_000)).mergeBookmarks(listOf(Bookmark(20_500, "kept"))))
    }

    @Test fun phonePointsWithoutHeartRateTakeTheWatchsNearest() {
        val phone = listOf(at(0, 90), at(6, null), at(30, null))
        assertEquals(listOf(listOf(phone[0], phone[1].copy(hr = 85), phone[2])),
            watch(listOf(80, 85)).fillGaps(listOf(phone), stopped = false))
    }

    @Test fun theRecordingKeepsItsSegmentsAndOnlyGainsHeartRate() {
        // A GPS segment with a 20 s dropout, then one after a pause.
        val phone = listOf((0..9).map { at(it, null) } + (30..39).map { at(it, null) }, (60..64).map { at(it, 100) })
        val filled = watch(List(13) { 120 }).fillGaps(phone, stopped = false)
        assertEquals(phone.map { it.size }, filled.map { it.size })
        assertEquals(List(20) { 120 } + List(5) { 100 }, filled.flatten().map { it.hr })
    }

    @Test fun aPauseOnTheWatchCutsWhatThePhoneRecordedMeanwhile() {
        val phone = listOf((0..60 step 5).map { at(it, 90) })
        val w = HeartRateLog(0, emptyList(), 60_000, pauses = listOf(12_000L to true, 33_000L to false, 52_000L to true))
        val cut = w.fillGaps(phone, stopped = false)
        assertEquals(listOf(listOf(0, 5, 10), listOf(35, 40, 45, 50)), cut.map { seg -> seg.map { (it.timeMs / 1000).toInt() } })
        // A pause between two points, with none taken during it, still ends the segment.
        val short = HeartRateLog(0, emptyList(), 60_000, pauses = listOf(21_000L to true, 23_000L to false))
        assertEquals(listOf(5, 8), short.fillGaps(phone, stopped = false).map { it.size })
    }

    @Test fun aStopTheWatchMadeAloneEndsTheRecordingThere() {
        val w = watch(List(6) { 120 })  // stopped at 30 s
        val phone = listOf((0..44).map { at(it, 90) })
        assertEquals(29_000L, w.fillGaps(phone, stopped = true).last().last().timeMs)
        assertEquals(44_000L, w.fillGaps(phone, stopped = false).last().last().timeMs)
        // A watch stop before the phone's first point leaves the watch's own points.
        assertEquals(w.points, w.fillGaps(listOf((40..44).map { at(it, 90) }), stopped = true).single())
    }

    @Test fun aRunThePhoneJoinedLateStartsWithTheWatchsPoints() {
        val w = watch(List(6) { 120 })
        val phone = listOf((20..24).map { at(it, 90) })
        val filled = w.fillGaps(phone, stopped = false).single()
        assertEquals(listOf(0L, 5_000, 10_000, 15_000, 20_000, 21_000), filled.take(6).map { it.timeMs })
        assertEquals(120, filled.first().hr)
    }
}

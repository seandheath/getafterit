package org.luckyobserver.getafterit.pebble

import kotlin.test.assertEquals
import kotlin.test.Test
import org.luckyobserver.getafterit.metrics.TrackPoint

class WatchWorkoutTest {

    private fun record(startS: Long, name: String, samples: List<Int>) =
        byteArrayOf((startS and 0xFF).toByte(), (startS shr 8 and 0xFF).toByte(), (startS shr 16 and 0xFF).toByte(), (startS shr 24 and 0xFF).toByte()) +
            name.toByteArray() + 0 + samples.map { it.toByte() }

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

    @Test fun aStopTheWatchMadeAloneEndsTheRecordingThere() {
        val w = watch(List(6) { 120 })  // stopped at 30 s
        val phone = listOf((0..44).map { at(it, 90) })
        assertEquals(29_000L, w.fillGaps(phone, stopped = true).last().last().timeMs)
        assertEquals(44_000L, w.fillGaps(phone, stopped = false).last().last().timeMs)
        // A watch stop before the phone's first point leaves nothing, which the caller must not save.
        assertEquals(emptyList<List<TrackPoint>>(), w.fillGaps(listOf((40..44).map { at(it, 90) }), stopped = true))
    }
}

package org.luckyobserver.getafterit.pebble

import org.luckyobserver.getafterit.metrics.HeartRateLog
import org.luckyobserver.getafterit.metrics.TrackPoint

private const val PAUSED = 255

private const val LAP = 1
private const val BOOKMARK = 2
private const val PAUSE = 3
private const val RESUME = 4

/**
 * Reads the heart rate the watch kept of a run, as it sends it: the start in Unix seconds (uint32, little-endian),
 * the activity's name as the watch shows it (upper case, NUL-terminated), a count of presses the phone didn't hear
 * (uint8), each its kind ([LAP], [BOOKMARK], [PAUSE] or [RESUME]) and its time in Unix seconds (uint32), then a byte per sample:
 * heart rate, 0 for none, or [PAUSED]. Returns the name and the log; throws on a malformed record.
 */
fun parseWatchWorkout(bytes: ByteArray): Pair<String, HeartRateLog> {
    require(bytes.size >= 6) { "workout record of ${bytes.size} bytes" }
    fun uint32(at: Int) = (0 until 4).sumOf { (bytes[at + it].toLong() and 0xFF) shl (8 * it) }
    val startMs = uint32(0) * 1000
    val nul = (4 until bytes.size).firstOrNull { bytes[it] == 0.toByte() } ?: throw IllegalArgumentException("workout name not terminated")
    val presses = bytes.getOrNull(nul + 1)?.toInt()?.and(0xFF) ?: throw IllegalArgumentException("workout record without its presses")
    val samplesAt = nul + 2 + presses * 5
    require(bytes.size >= samplesAt) { "workout record of ${bytes.size} bytes holds fewer than its $presses presses" }
    val laps = mutableListOf<Long>()
    val bookmarks = mutableListOf<Long>()
    val pauses = mutableListOf<Pair<Long, Boolean>>()
    for (i in 0 until presses) {
        val at = nul + 2 + i * 5
        when (val kind = bytes[at].toInt()) {
            LAP -> laps += uint32(at + 1) * 1000
            BOOKMARK -> bookmarks += uint32(at + 1) * 1000
            PAUSE, RESUME -> pauses += uint32(at + 1) * 1000 to (kind == PAUSE)
            else -> throw IllegalArgumentException("workout press of kind $kind")
        }
    }
    fun timeOf(i: Int) = startMs + (i - samplesAt) * HeartRateLog.SAMPLE_MS
    val points = (samplesAt until bytes.size).mapNotNull { i ->
        val v = bytes[i].toInt() and 0xFF
        if (v == PAUSED || v == 0) null else TrackPoint(timeOf(i), null, null, null, null, v)
    }
    return bytes.decodeToString(4, nul) to HeartRateLog(startMs, points, timeOf(bytes.size), laps, bookmarks, pauses)
}

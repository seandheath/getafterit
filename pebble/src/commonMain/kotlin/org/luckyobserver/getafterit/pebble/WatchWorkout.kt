package org.luckyobserver.getafterit.pebble

import org.luckyobserver.getafterit.metrics.HeartRateLog
import org.luckyobserver.getafterit.metrics.TrackPoint

private const val PAUSED = 255

/**
 * Reads the heart rate the watch kept of a run, as it sends it: the start in Unix seconds (uint32, little-endian),
 * the activity's name as the watch shows it (upper case, NUL-terminated), then a byte per sample: heart rate,
 * 0 for none, or [PAUSED]. Returns the name and the log; throws on a malformed record.
 */
fun parseWatchWorkout(bytes: ByteArray): Pair<String, HeartRateLog> {
    require(bytes.size >= 5) { "workout record of ${bytes.size} bytes" }
    val startMs = (0 until 4).sumOf { (bytes[it].toLong() and 0xFF) shl (8 * it) } * 1000
    val nul = (4 until bytes.size).firstOrNull { bytes[it] == 0.toByte() } ?: throw IllegalArgumentException("workout name not terminated")
    fun timeOf(i: Int) = startMs + (i - nul - 1) * HeartRateLog.SAMPLE_MS
    val points = (nul + 1 until bytes.size).mapNotNull { i ->
        val v = bytes[i].toInt() and 0xFF
        if (v == PAUSED || v == 0) null else TrackPoint(timeOf(i), null, null, null, null, v)
    }
    return bytes.decodeToString(4, nul) to HeartRateLog(startMs, points, timeOf(bytes.size))
}

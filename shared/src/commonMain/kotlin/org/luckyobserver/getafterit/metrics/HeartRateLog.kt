package org.luckyobserver.getafterit.metrics

import kotlin.math.abs

/**
 * Heart rate a peripheral kept of a run, for the stretches the phone missed: its [points], one per sample at
 * most, from [startMs] to [endMs], when its last sample ends; with the times of the [laps], [bookmarks] and
 * [pauses] pressed on it that the phone didn't hear, each pause its time and whether it paused (or resumed).
 */
class HeartRateLog(
    val startMs: Long, val points: List<TrackPoint>, val endMs: Long,
    val laps: List<Long> = emptyList(), val bookmarks: List<Long> = emptyList(),
    val pauses: List<Pair<Long, Boolean>> = emptyList(),
) {
    // The stretches paused on the peripheral, the last open until it resumes.
    private val paused: List<LongRange> = buildList {
        var from: Long? = null
        for ((at, pause) in pauses.sortedBy { it.first }) {
            if (pause && from == null) from = at
            if (!pause && from != null) add(from until at).also { from = null }
        }
        from?.let { add(it until Long.MAX_VALUE) }
    }

    /** How long the run had gone at [atMs], the log's pauses left out. */
    fun activeAt(atMs: Long): Long = atMs - startMs - paused.sumOf { maxOf(0, minOf(it.last, atMs) - maxOf(it.first, startMs)) }

    /** The time when the run had gone [activeMs], the log's pauses left out. */
    fun wallAt(activeMs: Long): Long {
        var at = startMs + activeMs
        for (r in paused) if (r.first < at) at += minOf(r.last, endMs) - r.first
        return at
    }

    /** [laps] with the log's added, in order; one within [SAME_MS] of a lap already there is that lap, sent again. */
    fun mergeLaps(laps: List<Long>): List<Long> =
        (laps + this.laps.filter { t -> laps.none { abs(it - t) <= SAME_MS } }).sorted()

    /** [marks] with the log's bookmarks added, without a note, in order; as with [mergeLaps], one sent again isn't added twice. */
    fun mergeBookmarks(marks: List<Bookmark>): List<Bookmark> =
        (marks + bookmarks.filter { t -> marks.none { abs(it.timeMs - t) <= SAME_MS } }.map { Bookmark(it, "") }).sortedBy { it.timeMs }

    /**
     * The phone's [phone] segments, which are the recording, after the log's points from before the phone's
     * first, with the log's nearest reading within a sample on each point without heart rate; without the points taken while paused on the peripheral, a segment
     * ending at each such pause; and if the peripheral [stopped] while the phone couldn't hear, without the
     * points after that stop.
     */
    fun fillGaps(phone: List<List<TrackPoint>>, stopped: Boolean): List<List<TrackPoint>> {
        // The log's own points before the phone's first, as for a run the phone joined late.
        val first = phone.firstOrNull()?.first()?.timeMs ?: Long.MAX_VALUE
        val joined = listOf(points.filter { it.timeMs < first } + phone.firstOrNull().orEmpty()) + phone.drop(1)
        return joined.flatMap { seg -> cutPauses(seg.filter { !stopped || it.timeMs < endMs }) }
            .map { seg -> seg.map { p -> if (p.hr != null) p else p.copy(hr = nearestHr(p)) } }
    }

    private fun cutPauses(seg: List<TrackPoint>): List<List<TrackPoint>> {
        val cut = mutableListOf(mutableListOf<TrackPoint>())
        for (p in seg) {
            if (paused.any { p.timeMs in it }) continue
            val before = cut.last().lastOrNull()
            if (before != null && paused.any { it.first in before.timeMs..p.timeMs }) cut += mutableListOf<TrackPoint>()
            cut.last() += p
        }
        return cut.filter { it.isNotEmpty() }
    }

    private fun nearestHr(p: TrackPoint): Int? =
        points.filter { it.hr != null && abs(it.timeMs - p.timeMs) < SAMPLE_MS }
            .minByOrNull { abs(it.timeMs - p.timeMs) }?.hr

    companion object {
        const val SAMPLE_MS = 5_000L
        // The watch counts in seconds, and a press it heard no reply to may yet have reached the phone.
        const val SAME_MS = 2_000L
    }
}

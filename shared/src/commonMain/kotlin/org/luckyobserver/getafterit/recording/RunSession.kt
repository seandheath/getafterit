package org.luckyobserver.getafterit.recording

import kotlinx.io.files.Path
import org.luckyobserver.getafterit.delete
import org.luckyobserver.getafterit.exists
import org.luckyobserver.getafterit.readText
import org.luckyobserver.getafterit.synchronized
import org.luckyobserver.getafterit.writeTextAtomically
import kotlin.concurrent.Volatile

/** Whether a run is being recorded, kept in [file] so a restarted process carries on with it. */
class RunSession(private val file: Path) {
    /** When the run in progress started (wall clock ms), or null when there is none. */
    @Volatile var startedAt: Long? = null
        private set

    /** Nothing is recorded while paused. */
    @Volatile var paused = false
        private set

    // The pauses ended, from and to (wall clock ms), in order and apart; and when the pause under way started.
    @Volatile private var pauses: List<LongRange> = emptyList()
    @Volatile private var pausedAt = 0L

    init {
        if (file.exists()) {
            // Not readLines, which would drop an empty last line: no pauses ended yet.
            val (at, p, pauseAt, ended) = file.readText().split("\n")
            startedAt = at.toLong()
            paused = p.toBooleanStrict()
            pausedAt = pauseAt.toLong()
            pauses = ended.split(' ').filter { it.isNotEmpty() }.map { it.substringBefore('-').toLong()..it.substringAfter('-').toLong() }
        }
    }

    val active get() = startedAt != null

    fun start(atMs: Long) = write(atMs, false, 0, emptyList())

    /**
     * Pauses or resumes at [atMs]; only a change does anything. [atMs] may have passed, for a pause a
     * peripheral made while the phone couldn't hear: it joins the pauses it overlaps, and a resume before
     * its pause counts the pause as none.
     */
    fun setPaused(paused: Boolean, atMs: Long) = synchronized(this) {
        val at = checkNotNull(startedAt) { "no run to pause" }
        if (paused == this.paused) return@synchronized
        if (paused) {
            write(at, true, atMs, pauses)
            return@synchronized
        }
        if (atMs <= pausedAt) {
            write(at, false, 0, pauses)
            return@synchronized
        }
        val joined = mutableListOf<LongRange>()
        for (r in (pauses + listOf(pausedAt..atMs)).sortedBy { it.first }) {
            val last = joined.lastOrNull()
            if (last != null && r.first <= last.last) joined[joined.lastIndex] = last.first..maxOf(last.last, r.last)
            else joined += r
        }
        write(at, false, 0, joined)
    }

    /** How long the run has gone at [nowMs], pauses left out. */
    fun activeMs(nowMs: Long): Long = activeAt(nowMs)

    /** How long the run had gone at [atMs], now or earlier, pauses left out. */
    fun activeAt(atMs: Long): Long = synchronized(this) {
        val start = checkNotNull(startedAt) { "no run" }
        val open = if (paused && atMs > pausedAt) listOf(pausedAt..atMs) else emptyList()
        atMs - start - (pauses + open).sumOf { maxOf(0, minOf(it.last, atMs) - maxOf(it.first, start)) }
    }

    /** The wall clock time when the run had gone [activeMs], pauses left out. */
    fun wallAt(activeMs: Long): Long = synchronized(this) {
        var at = checkNotNull(startedAt) { "no run" } + activeMs
        for (r in pauses) if (r.first < at) at += r.last - r.first
        at
    }

    fun clear() = synchronized(this) {
        file.delete()
        startedAt = null
        paused = false
    }

    // Written before it's used, so a crash right after a start can't lose the run.
    private fun write(atMs: Long, paused: Boolean, pausedAt: Long, pauses: List<LongRange>) = synchronized(this) {
        file.writeTextAtomically("$atMs\n$paused\n$pausedAt\n${pauses.joinToString(" ") { "${it.first}-${it.last}" }}")
        startedAt = atMs
        this.paused = paused
        this.pausedAt = pausedAt
        this.pauses = pauses
    }
}

package org.luckyobserver.getafterit.recording

import kotlinx.io.files.Path
import org.luckyobserver.getafterit.delete
import org.luckyobserver.getafterit.exists
import org.luckyobserver.getafterit.readLines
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

    // Ms paused before the pause under way, and when that pause started.
    @Volatile private var pausedMs = 0L
    @Volatile private var pausedAt = 0L

    init {
        if (file.exists()) {
            val (at, p, ms, pauseAt) = file.readLines()
            startedAt = at.toLong()
            paused = p.toBooleanStrict()
            pausedMs = ms.toLong()
            pausedAt = pauseAt.toLong()
        }
    }

    val active get() = startedAt != null

    fun start(atMs: Long) = write(atMs, false, 0, 0)

    /** Pauses or resumes at [nowMs]; only a change does anything. */
    fun setPaused(paused: Boolean, nowMs: Long) = synchronized(this) {
        val at = checkNotNull(startedAt) { "no run to pause" }
        if (paused == this.paused) return@synchronized
        if (paused) write(at, true, pausedMs, nowMs) else write(at, false, pausedMs + nowMs - pausedAt, 0)
    }

    /** How long the run has gone at [nowMs], pauses left out. */
    fun activeMs(nowMs: Long): Long = synchronized(this) {
        nowMs - checkNotNull(startedAt) { "no run" } - pausedMs - if (paused) nowMs - pausedAt else 0
    }

    fun clear() = synchronized(this) {
        file.delete()
        startedAt = null
        paused = false
    }

    // Written before it's used, so a crash right after a start can't lose the run.
    private fun write(atMs: Long, paused: Boolean, pausedMs: Long, pausedAt: Long) = synchronized(this) {
        file.writeTextAtomically("$atMs\n$paused\n$pausedMs\n$pausedAt")
        startedAt = atMs
        this.paused = paused
        this.pausedMs = pausedMs
        this.pausedAt = pausedAt
    }
}

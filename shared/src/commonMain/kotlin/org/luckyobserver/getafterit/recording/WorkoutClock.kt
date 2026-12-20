package org.luckyobserver.getafterit.recording

import kotlinx.serialization.Serializable
import org.luckyobserver.getafterit.peripheral.TimerStats
import org.luckyobserver.getafterit.settings.TimerMode
import org.luckyobserver.getafterit.settings.WorkoutTimer

enum class Phase { WORK, REST, DONE }

/**
 * Where a workout timer stands: the round under way (from 1; the last when done), its phase, ms left in the phase
 * (null when nothing ends it), ms into the round and the work so far.
 */
data class TimerState(val round: Int, val phase: Phase, val leftMs: Long?, val roundMs: Long, val workMs: Long)

/**
 * What a timer has kept, in active ms (pauses left out): each finished round's work, when the round under way
 * started, and when Lap marked its work done in a round window; and when (wall clock ms) each Lap that meant
 * something was pressed, so the timer can be worked out again when a press or pause arrives late.
 */
@Serializable
data class TimerProgress(
    val roundWorkMs: List<Long> = emptyList(), val roundStartMs: Long = 0, val workDoneMs: Long? = null,
    val pressedAt: List<Long> = emptyList(),
)

/** How long round [index] (from 0) of fixed intervals or a round window lasts; the last interval ends with its work. */
internal fun WorkoutTimer.roundMs(index: Int): Long = when (mode) {
    TimerMode.INTERVALS -> (workS + if (index == rounds - 1) 0 else restS) * 1000L
    TimerMode.WINDOW -> workS * 1000L
    TimerMode.COUNTER, TimerMode.COUNTDOWN -> error("a round counter's rounds end on Lap")
}

/** Where the timer stands at [activeMs] from [progress], as the recording screen and a peripheral show it. */
fun WorkoutTimer.stats(progress: TimerProgress, activeMs: Long): TimerStats {
    val (moved, state) = advance(progress, activeMs)
    return TimerStats(state.round, rounds, state.phase, state.leftMs, state.roundMs, state.workMs, this, moved.roundWorkMs.sum())
}

/** Moves [progress] on to [activeMs], finishing the rounds that ran out, and says where the timer then stands. */
fun WorkoutTimer.advance(progress: TimerProgress, activeMs: Long): Pair<TimerProgress, TimerState> {
    var p = progress
    if (mode.lapEndsRound) {
        val roundMs = activeMs - p.roundStartMs
        val leftMs = capS?.let { maxOf(0, it * 1000L - activeMs) }
        val phase = if (leftMs == 0L || (mode == TimerMode.COUNTDOWN && p.roundWorkMs.size == rounds)) Phase.DONE else Phase.WORK
        return p to TimerState(p.roundWorkMs.size + 1, phase, leftMs, roundMs, p.roundWorkMs.sum() + roundMs)
    }
    while (p.roundWorkMs.size < rounds && activeMs >= p.roundStartMs + roundMs(p.roundWorkMs.size)) {
        val end = p.roundStartMs + roundMs(p.roundWorkMs.size)
        val work = if (mode == TimerMode.WINDOW) (p.workDoneMs ?: end) - p.roundStartMs else workS * 1000L
        p = p.copy(roundWorkMs = p.roundWorkMs + work, roundStartMs = end, workDoneMs = null)
    }
    val done = p.roundWorkMs.sum()
    if (p.roundWorkMs.size == rounds) return p to TimerState(rounds, Phase.DONE, null, 0, done)
    val inRound = activeMs - p.roundStartMs
    val leftMs = p.roundStartMs + roundMs(p.roundWorkMs.size) - activeMs
    val state = if (mode == TimerMode.WINDOW) {
        val workDone = p.workDoneMs
        TimerState(p.roundWorkMs.size + 1, if (workDone == null) Phase.WORK else Phase.REST, leftMs, inRound,
            done + (workDone ?: activeMs) - p.roundStartMs)
    } else {
        val working = inRound < workS * 1000L
        TimerState(p.roundWorkMs.size + 1, if (working) Phase.WORK else Phase.REST,
            if (working) workS * 1000L - inRound else leftMs, inRound, done + minOf(inRound, workS * 1000L))
    }
    return p to state
}

/** Lap pressed at [activeMs]: a round counter's or countdown's round ends, a window's work is done; null when it means nothing then. */
fun WorkoutTimer.press(progress: TimerProgress, activeMs: Long): TimerProgress? {
    val (p, state) = advance(progress, activeMs)
    if (state.phase != Phase.WORK) return null
    return when (mode) {
        TimerMode.COUNTER, TimerMode.COUNTDOWN -> p.copy(roundWorkMs = p.roundWorkMs + (activeMs - p.roundStartMs), roundStartMs = activeMs)
        TimerMode.WINDOW -> p.copy(workDoneMs = activeMs)
        TimerMode.INTERVALS -> null
    }
}

/**
 * The timer as if Lap had been pressed at each of [pressedAt] (wall clock ms, in any order), [activeAt] giving
 * how long the run had gone at each; the presses that meant nothing are left out of its [TimerProgress.pressedAt].
 */
fun WorkoutTimer.replay(pressedAt: List<Long>, activeAt: (Long) -> Long): TimerProgress =
    pressedAt.sorted().fold(TimerProgress()) { p, at -> press(p, activeAt(at))?.let { it.copy(pressedAt = it.pressedAt + at) } ?: p }

/** When each round after the first started (wall clock ms, by [wallAt] of the active ms), for those [progress] has begun. */
fun WorkoutTimer.roundStarts(progress: TimerProgress, wallAt: (Long) -> Long): List<Long> = when {
    // A round counter's rounds start at the presses that ended the one before; a countdown's last ends it.
    mode.lapEndsRound -> progress.pressedAt.take(if (mode == TimerMode.COUNTDOWN) rounds - 1 else progress.pressedAt.size)
    else -> progress.roundWorkMs.indices.filter { it + 1 < rounds }.map { j -> wallAt((0..j).sumOf { roundMs(it) }) }
}

/** The work of each round for the saved activity: the finished rounds', and the one under way's unless a counter's. */
fun WorkoutTimer.roundsWorked(progress: TimerProgress, activeMs: Long): List<Long> {
    val (p, state) = advance(progress, activeMs)
    if (mode.lapEndsRound || state.phase == Phase.DONE || state.workMs == p.roundWorkMs.sum()) return p.roundWorkMs
    return p.roundWorkMs + (state.workMs - p.roundWorkMs.sum())
}

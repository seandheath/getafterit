package org.luckyobserver.getafterit.metrics

/** One ski run, from leaving the top to reaching the bottom; its top speed (see [topSpeed]) was at [topAtMs]. */
data class SkiRun(
    val start: TrackPoint, val end: TrackPoint, val distM: Double, val movingMs: Long, val dropM: Double, val topMps: Double, val topAtMs: Long?,
) {
    /** Over its moving time. */
    val avgMps get() = if (movingMs > 0) distM * 1000 / movingMs else 0.0
}

/** One lift ride (or any climb big enough to be one), from the bottom to the top. */
data class SkiLift(val start: TrackPoint, val end: TrackPoint) {
    val gainM get() = end.eleM!! - start.eleM!!
}

/** What the skier is doing now, from the last [TREND_MS] of elevation; the order matches the watch. */
enum class SkiState { IDLE, RUN, LIFT }

/**
 * Splits a ski day into runs and lifts, one point at a time.
 *
 * Elevation goes down a run and up a lift, so the track is cut at its highs and lows:
 * a descent ends once the elevation rises [RISE_END_M] above its low, and a climb once
 * it falls [DROP_END_M] below its high. So a short uphill stretch on a run stays part
 * of the run, and a small dip between the sections of a lift doesn't split the lift.
 * Shuffling in a lift line changes nothing. A descent counts as a run from [RUN_MIN_DROP_M],
 * a climb as a lift from [LIFT_MIN_GAIN_M]; waits at the top and bottom are trimmed off.
 */
class SkiTracker(private val stoppedMps: Double = PaceFilter.STOPPED_MPS) {
    private val done = mutableListOf<SkiRun>()
    private val doneLifts = mutableListOf<SkiLift>()

    /** Points since the last high or low, each with whether it starts a track segment. */
    private val since = mutableListOf<Pair<TrackPoint, Boolean>>()
    private var descending = false
    /** Index in [since] of the lowest point of a descent, or the highest of a climb. */
    private var extreme = 0
    private var newSegment = false
    private val recent = ArrayDeque<TrackPoint>()

    /** Runs so far, the one under way included once it's big enough. */
    val runs: List<SkiRun> get() = done + listOfNotNull(current())
    val lifts: List<SkiLift> get() = doneLifts
    /** Runs so far, without the one under way. */
    val finished: List<SkiRun> get() = done

    val state: SkiState get() {
        val first = recent.firstOrNull()?.eleM ?: return SkiState.IDLE
        val change = recent.last().eleM!! - first
        return when {
            change <= -TREND_M -> SkiState.RUN
            change >= TREND_M -> SkiState.LIFT
            else -> SkiState.IDLE
        }
    }

    /** After a pause: distance doesn't count across it. */
    fun newSegment() {
        newSegment = true
        recent.clear()
    }

    fun add(p: TrackPoint) {
        val ele = p.eleM ?: return
        recent.addLast(p)
        while (p.timeMs - recent.first().timeMs > TREND_MS) recent.removeFirst()
        since += p to newSegment
        newSegment = false
        if (since.size == 1) return
        val extremeEle = since[extreme].first.eleM!!
        if (descending) {
            if (ele < extremeEle) extreme = since.lastIndex
            else if (ele - extremeEle >= RISE_END_M) turn()
        } else {
            if (ele >= extremeEle) extreme = since.lastIndex
            else if (extremeEle - ele >= DROP_END_M) turn()
        }
    }

    /** Ends the track: the descent or climb under way counts if it's big enough. */
    fun finish() {
        if (since.isEmpty()) return
        if (descending) current()?.let { done += it } else lift()?.let { doneLifts += it }
        since.clear()
        extreme = 0
        descending = false
    }

    /** The descent or climb up to [extreme] is over; the next goes the other way from there. */
    private fun turn() {
        if (since.last().second) {
            // The change came while paused: what came before counts, and the gap is neither a run nor a lift.
            val resumed = since.removeAt(since.lastIndex)
            finish()
            since += resumed
            return
        }
        if (descending) run(extreme)?.let { done += it } else lift()?.let { doneLifts += it }
        val rest = since.subList(extreme, since.size).toList()
        since.clear()
        since += rest
        descending = !descending
        extreme = since.indices.let { i -> if (descending) i.minBy { since[it].first.eleM!! } else i.maxBy { since[it].first.eleM!! } }
    }

    /** The descent under way as a run, once it has dropped far enough. */
    private fun current(): SkiRun? = if (descending) run(extreme) else null

    private fun run(end: Int): SkiRun? {
        val high = since[0].first.eleM!!
        val low = since[end].first.eleM!!
        val from = (0..end).last { since[it].first.eleM!! >= high - TRIM_M }
        val to = (from..end).first { since[it].first.eleM!! <= low + TRIM_M }
        if (high - low < RUN_MIN_DROP_M || since[to].first.timeMs - since[from].first.timeMs < RUN_MIN_MS) return null
        val stats = TrackStats(CLIMB_STEP_M, stoppedMps)
        for (i in from..to) {
            if (since[i].second && i > from) stats.newSegment()
            stats.add(since[i].first)
        }
        val top = topSpeed((from..to).map { since[it].first })
        return SkiRun(since[from].first, since[to].first, stats.distM, stats.movingMs, high - low, top?.speedMps ?: 0.0, top?.timeMs)
    }

    private fun lift(): SkiLift? {
        val low = since[0].first.eleM!!
        val high = since[extreme].first.eleM!!
        val from = (0..extreme).last { since[it].first.eleM!! <= low + TRIM_M }
        val to = (from..extreme).first { since[it].first.eleM!! >= high - TRIM_M }
        val lift = SkiLift(since[from].first, since[to].first)
        return lift.takeIf { lift.gainM >= LIFT_MIN_GAIN_M && lift.end.timeMs - lift.start.timeMs >= LIFT_MIN_MS }
    }

    companion object {
        const val RISE_END_M = 20.0
        const val DROP_END_M = 30.0
        const val RUN_MIN_DROP_M = 30.0
        const val LIFT_MIN_GAIN_M = 40.0
        private const val RUN_MIN_MS = 20_000L
        private const val LIFT_MIN_MS = 60_000L
        // A wait at the top or bottom is where the elevation stays within this of the high or low.
        private const val TRIM_M = 1.0
        private const val TREND_MS = 30_000L
        private const val TREND_M = 5.0
    }
}

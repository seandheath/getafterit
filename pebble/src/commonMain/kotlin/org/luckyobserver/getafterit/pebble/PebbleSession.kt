package org.luckyobserver.getafterit.pebble

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import org.luckyobserver.getafterit.peripheral.PeripheralHost
import org.luckyobserver.getafterit.peripheral.Stats
import kotlinx.io.Buffer
import kotlinx.io.readByteArray
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * The watch's link to the [host]: the watch's commands and heart rate go to it, and its settings, run state,
 * totals, strap heart rate and the map go to the watch through [send], which is true once the watch has the
 * message. [paired] says whether the watch has its companion association, which a start from the watch with this
 * app closed needs. [onWatchInfo] gets what the watch says of itself: which app to update when the two don't work
 * together, its inbox size and the activity bytes it couldn't keep, each null when the message didn't say.
 *
 * Received numbers arrive as Int32 or UInt32 whatever width the watch wrote them in.
 */
class PebbleSession(
    private val host: PeripheralHost,
    private val scope: CoroutineScope,
    private val send: suspend (Message) -> Boolean,
    private val paired: () -> Boolean,
    private val onWatchInfo: (update: String?, inbox: Int?, storageShort: Int?) -> Unit,
) {
    private val watchMap = WatchMap(host, scope, send)
    /** Between the watchapp opening and closing on the wrist. */
    @Volatile private var open = false

    init {
        // Changes made on the phone; the watch's own commands are answered as they come.
        scope.launch { host.recording.drop(1).collect { sendRunState() } }
        scope.launch { host.ready.drop(1).collect { sendRunState() } }
        scope.launch { host.settings.drop(1).collect { send(it.toWatch()) } }
        scope.launch { host.stats.filterNotNull().collect { send(metrics(it, host.strapBpm.replayCache.firstOrNull())) } }
        // Each strap reading goes straight to the watch rather than waiting for the 5 s stats.
        scope.launch { host.strapBpm.filterNotNull().collect { send(mapOf(Keys.HR to Value.UInt16(it))) } }
        scope.launch { host.fix.filterNotNull().collect { if (open) watchMap.onFix(it) } }
    }

    fun opened() {
        open = true
        // Settings only: the watch may have a run of its own or a stopped one queued to send, which its
        // hello or next state says; receiving settings also prompts any queued upload.
        scope.launch { send(host.settings.value.toWatch()) }
        host.setLive(true)
        watchMap.opened()
    }

    fun closed() {
        open = false
        host.setLive(false)
    }

    /** Acts on a message from the watch; true acks it, false refuses it so the watch tries again. */
    suspend fun receive(data: Message): Boolean {
        val update = Protocol.update(data[Keys.PROTOCOL]?.asInt())
        onWatchInfo(update, data[Keys.INBOX]?.asInt(), data[Keys.STORAGE]?.asInt())
        if (update != null) {
            // Out of step: the watch is only told which app to update. A watch from before the protocol shows
            // the error; a newer one reads the protocol.
            scope.launch {
                send(mapOf(
                    Keys.SET_PROTOCOL to Value.UInt16(Protocol.VERSION),
                    Keys.ERROR to Value.Text(update),
                ))
            }
            return true
        }
        // A process that started while the watchapp was already open never heard it open; the watch's
        // periodic nudge reaches us here instead.
        val hello = data.containsKey(Keys.HELLO)
        if (!open) {
            open = true
            host.setLive(true)
            watchMap.opened()
            if (!hello) scope.launch { send(host.settings.value.toWatch()) }
        }
        data[Keys.ZOOM]?.let {
            watchMap.setView(
                it.asInt(), data[Keys.SCROLL_X]!!.asInt(), data[Keys.SCROLL_Y]!!.asInt(),
                data[Keys.FORWARDS_UP]!!.asInt() == 1, data[Keys.WANTS_MAP]!!.asInt() == 1,
            )
        }
        // The watch counts in the list it was last sent; one changed since is sent again on that change.
        data[Keys.MODE]?.let { m -> host.settings.value.activities.getOrNull(m.asInt())?.let { host.pick(it.id) } }
        data[Keys.PAUSED]?.let { host.setPaused(it.asInt() == 1) }
        if (data.containsKey(Keys.BOOKMARK)) host.bookmark(Clock.System.now().toEpochMilliseconds(), "")
        if (data.containsKey(Keys.LAP_PRESSED)) host.lap(Clock.System.now().toEpochMilliseconds())
        data[Keys.WATCH_HR]?.let { host.heartRate(it.asInt()) }
        // Single-event messages don't carry RUN_AT, QUEUED or READY, so they never indicate out-of-step state.
        if (data.containsKey(Keys.BOOKMARK) || data.containsKey(Keys.LAP_PRESSED) ||
            data.containsKey(Keys.WATCH_HR) || data.containsKey(Keys.STORAGE)) return true
        val watchRun = data[Keys.RUN_AT]?.let { it.asInt().toLong() * 1000 }
        val queued = (data[Keys.QUEUED]?.asInt() ?: 0) > 0
        // A run under way on the watch is joined below rather than stopped.
        if (hello) scope.launch { syncWatch(sendState = !queued && watchRun == null) }
        data[Keys.WORKOUT]?.let { return receiveWorkoutPiece((it as Value.Bytes).value) }
        data[Keys.WORKOUT_END]?.let { return saveWatchWorkout(it.asInt(), stopped = data.containsKey(Keys.STOPPED)) }
        if (data.containsKey(Keys.CMD_STOP)) return stop()
        val run = host.recording.value
        // Keys from a newer minor of the protocol are ignored.
        when {
            watchRun != null && run == null -> return join(watchRun)
            // From before the phone's last run ended, which the watch didn't hear stop while it was away, and the
            // phone has started another since: that one stops, and the watch joins this one.
            watchRun != null && watchRun < host.lastRunEndMs() -> scope.launch {
                send(mapOf(Keys.RUN_STOPPED to Value.UInt8(1)))
                sendRunState()
            }
            // Out of step after a time apart: no run on the watch while the phone records one, or Ready on only one
            // of them. Not while the watch has a stopped run still to send, which may stop the phone's.
            watchRun == null && !queued && !hello && (run != null || host.ready.value != data.containsKey(Keys.READY)) ->
                scope.launch { sendRunState() }
        }
        return true
    }

    /**
     * Send the settings, then with [sendState] whether a run is in progress. Not while the watch has a run of its
     * own: one it stopped while the phone was away stops the phone's too, and one under way is joined.
     */
    private suspend fun syncWatch(sendState: Boolean) {
        send(host.settings.value.toWatch())
        if (sendState) sendRunState()
    }

    /** The run in progress and whether it's paused, or that one is set up, or neither; the watch's stopping screen waits for it. */
    private suspend fun sendRunState() {
        val run = host.recording.value
        send(when {
            run != null -> mapOf(Keys.RUN_STARTED to Value.UInt8(1), Keys.RUN_PAUSED to Value.UInt8(if (run.paused) 1 else 0))
            host.ready.value -> mapOf(Keys.READY to Value.UInt8(1)) + timerSetup()
            else -> mapOf(Keys.RUN_STOPPED to Value.UInt8(1))
        })
    }

    /** The workout timer as set, for the watch to run from its start away from the phone. */
    private fun timerSetup(): Message = host.settings.value.timer?.let {
        mapOf(
            Keys.TIMER_MODE to Value.UInt8(it.mode.ordinal),
            Keys.TIMER_SET_WORK_S to Value.UInt32(it.workS.toLong()),
            Keys.TIMER_SET_REST_S to Value.UInt32(it.restS.toLong()),
            Keys.TIMER_CAP_S to Value.UInt32((it.capS ?: 0).toLong()),
            Keys.TIMER_ROUNDS to Value.UInt16(it.rounds),
        )
    } ?: emptyMap()

    /**
     * Records the watch's run from its start [atMs]: started there, perhaps away from the phone. One from before the
     * phone's last run ended was that run, which the watch hadn't heard stop, so it's told again. Going foreground
     * from the background (app closed) is only allowed with the watch's companion association, so without it the
     * start is refused and the watch tries again; one the phone can't record is refused with why.
     */
    private fun join(atMs: Long): Boolean {
        if (atMs < host.lastRunEndMs()) {
            scope.launch { sendRunState() }
            return true
        }
        if (!paired()) {
            scope.launch { send(mapOf(Keys.ERROR to Value.Text(NOT_PAIRED))) }
            return false
        }
        if (!host.start(atMs)) {
            scope.launch { send(mapOf(Keys.ERROR to Value.Text(CANT_RECORD))) }
            return false
        }
        scope.launch { sendRunState() }
        return true
    }

    private suspend fun stop(): Boolean {
        host.stop()
        scope.launch { sendRunState() }
        return true
    }

    // A workout the watch recorded while the phone was away, arriving in pieces.
    private val workoutUpload = Buffer()

    private fun receiveWorkoutPiece(piece: ByteArray): Boolean {
        if (piece.size < 2) return false
        val offset = (piece[0].toInt() and 0xFF) or (piece[1].toInt() and 0xFF shl 8)
        if (offset == 0) workoutUpload.clear()
        // A piece out of order means one was lost: refused, so the watch sends the workout again from the start.
        if (offset.toLong() != workoutUpload.size) return false
        workoutUpload.write(piece, 2, piece.size)
        return true
    }

    /**
     * Saves the heart rate the watch kept, [length] bytes, of a run in progress or one [stopped] on the watch;
     * the ack tells the watch it can let it go.
     */
    private suspend fun saveWatchWorkout(length: Int, stopped: Boolean): Boolean {
        if (workoutUpload.size != length.toLong()) return false
        val bytes = workoutUpload.readByteArray()
        val (name, log) = try {
            parseWatchWorkout(bytes)
        } catch (e: IllegalArgumentException) {
            // Acked so the watch lets it go: sent again, it would only fail again.
            scope.launch { send(mapOf(Keys.ERROR to Value.Text("Couldn't read the watch's heart rate: ${e.message}"))) }
            return true
        }
        // The watch has the name in capitals; a deleted activity keeps the name the watch had.
        val activity = host.settings.value.activities.find { it.name.uppercase() == name }?.name ?: name
        // An in-progress watch workout needs the companion association to start recording from the background.
        if (!stopped && host.recording.value == null && !paired()) {
            scope.launch { send(mapOf(Keys.ERROR to Value.Text(NOT_PAIRED))) }
            return false
        }
        // Stopped on the watch while the phone was away: the phone stops too, at the watch's stop.
        if (!host.backfill(activity, log, stopped)) {
            scope.launch { send(mapOf(Keys.ERROR to Value.Text(CANT_RECORD))) }
            return false
        }
        if (stopped) scope.launch { sendRunState() }
        return true
    }
}

private const val CANT_RECORD = "Open Get After It on the phone to fix location or battery"
private const val NOT_PAIRED = "Pair the watch in Get After It's Pebble settings on the phone"

/**
 * The run's totals for the watch, as the phone's screen showed them when they were worked out, with when it next
 * ticks; pace left out while stopped; heart rate only from the [strapHr], as the watch has its own.
 */
private fun metrics(totals: Stats, strapHr: Int?): Message = buildMap {
    // The screen ticks on whole seconds of the clock; the totals go out as soon as they're worked out.
    val tickMs = totals.atMs / 1000 * 1000
    val stats = totals.at(tickMs)
    put(Keys.TIME_NEXT_MS, Value.UInt16((tickMs + 1000 - totals.atMs).toInt()))
    // Just after the start, the screen shows 0 still at its next tick, as less than a second has gone by then.
    put(Keys.TIME_S, Value.UInt32(totals.at(tickMs + 1000).timeMs / 1000))
    stats.paceSKm?.let { put(Keys.PACE_CURRENT, Value.UInt16(it.coerceIn(0, 3600))) }
    put(Keys.TIME, Value.UInt32(stats.movingMs / 1000))
    put(Keys.DISTANCE, Value.UInt32(stats.distM))
    put(Keys.GAIN, Value.UInt32(stats.gainM))
    put(Keys.LOSS, Value.UInt32(stats.lossM))
    strapHr?.let { put(Keys.HR, Value.UInt16(it)) }
    put(Keys.SKI_RUNS, Value.UInt32(stats.skiRuns.toLong()))
    put(Keys.SKI_DOWN, Value.UInt32(stats.downhillM))
    put(Keys.SKI_VERT, Value.UInt32(stats.descentM))
    put(Keys.SKI_TOP, Value.UInt16((stats.topMps * 100).roundToInt()))
    put(Keys.SKI_STATE, Value.UInt8(stats.skiState.ordinal))
    put(Keys.LAP, Value.UInt16(stats.lap))
    put(Keys.LAP_S, Value.UInt32((stats.timeMs - stats.lapStartMs) / 1000))
    put(Keys.LAP_START_M, Value.UInt32(stats.lapStartM))
    put(Keys.LAP_START_MOVING_S, Value.UInt32(stats.lapStartMovingMs / 1000))
    stats.lastLap?.let {
        put(Keys.LAST_LAP_S, Value.UInt32(it.s))
        put(Keys.LAST_LAP_M, Value.UInt32(it.m))
        put(Keys.LAST_LAP_MOVING_S, Value.UInt32(it.movingS))
    }
    put(Keys.SPLIT_START_MOVING_S, Value.UInt32(stats.splitStartMovingMs / 1000))
    stats.lastSplitS?.let { put(Keys.LAST_SPLIT_S, Value.UInt32(it)) }
    stats.timer?.let {
        put(Keys.TIMER_ROUND, Value.UInt16(it.round))
        put(Keys.TIMER_ROUNDS, Value.UInt16(it.rounds))
        put(Keys.TIMER_PHASE, Value.UInt8(it.phase.ordinal))
        put(Keys.TIMER_LEFT_S, Value.Int32(it.leftMs?.let { ms -> ((ms + 999) / 1000).toInt() } ?: -1))
        put(Keys.TIMER_ROUND_S, Value.UInt32(it.roundMs / 1000))
        put(Keys.TIMER_WORK_S, Value.UInt32(it.workMs / 1000))
        it.timer?.let { set ->
            put(Keys.TIMER_MODE, Value.UInt8(set.mode.ordinal))
            put(Keys.TIMER_SET_WORK_S, Value.UInt32(set.workS.toLong()))
            put(Keys.TIMER_SET_REST_S, Value.UInt32(set.restS.toLong()))
            put(Keys.TIMER_CAP_S, Value.UInt32((set.capS ?: 0).toLong()))
            put(Keys.TIMER_DONE_WORK_S, Value.UInt32(it.doneWorkMs / 1000))
        }
    }
    stats.zoneMs.takeIf { it.isNotEmpty() }?.map { it / 1000 }?.let { zones ->
        put(Keys.ZONE_NOW_S, Value.UInt32(stats.zoneNowMs / 1000))
        put(Keys.ZONE_2_UP_S, Value.UInt32(zones.drop(1).sum()))
        put(Keys.ZONE_3_UP_S, Value.UInt32(zones.drop(2).sum()))
        put(Keys.ZONE_4_UP_S, Value.UInt32(zones.drop(3).sum()))
        put(Keys.ZONE_5_S, Value.UInt32(zones.drop(4).sum()))
    }
    put(Keys.MAX_SPEED, Value.UInt16((stats.maxSpeedMps * 100).roundToInt().coerceAtMost(UShort.MAX_VALUE.toInt())))
    stats.sunsetMs?.let { put(Keys.SUNSET, Value.Int32((it / 1000).toInt())) }
    stats.lastRun?.let {
        put(Keys.LAST_RUN_DROP, Value.UInt32(it.dropM.roundToLong()))
        put(Keys.LAST_RUN_S, Value.UInt32(it.movingMs / 1000))
        put(Keys.LAST_RUN_TOP, Value.UInt16((it.topMps * 100).roundToInt()))
        put(Keys.LAST_RUN_M, Value.UInt32(it.distM.roundToLong()))
    }
    put(Keys.LONGEST_RUN, Value.UInt32(stats.longestRunM.roundToLong()))
    put(Keys.TALLEST_RUN, Value.UInt32(stats.tallestRunM.roundToLong()))
    put(Keys.ON_RUNS_S, Value.UInt32(stats.runS))
    put(Keys.ON_LIFTS_S, Value.UInt32(stats.liftS))
    stats.maxEleM?.let { put(Keys.PEAK_ALT, Value.Int32(it.roundToInt())) }
    stats.eleM?.let { e -> stats.minEleM?.let { put(Keys.ABOVE_BASE, Value.Int32((e - it).roundToInt())) } }
}

private fun Value.asInt(): Int = when (this) {
    is Value.Int32 -> value
    is Value.UInt32 -> value.toInt()
    else -> error("expected a number from the watch, got $this")
}

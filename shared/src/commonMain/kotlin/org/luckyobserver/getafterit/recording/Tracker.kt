package org.luckyobserver.getafterit.recording

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path
import org.luckyobserver.getafterit.settings.WorkoutTimer
import kotlin.math.abs
import org.luckyobserver.getafterit.Alerts
import kotlinx.serialization.json.Json
import org.luckyobserver.getafterit.course.CourseStore
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.course.haversine
import org.luckyobserver.getafterit.course.sunsetMs
import org.luckyobserver.getafterit.delete
import org.luckyobserver.getafterit.exists
import org.luckyobserver.getafterit.readText
import org.luckyobserver.getafterit.synchronized
import org.luckyobserver.getafterit.writeTextAtomically
import org.luckyobserver.getafterit.map.Line
import org.luckyobserver.getafterit.map.TileStore
import org.luckyobserver.getafterit.map.World
import org.luckyobserver.getafterit.map.composeView
import org.luckyobserver.getafterit.map.screenToWorld
import org.luckyobserver.getafterit.map.viewTiles
import org.luckyobserver.getafterit.map.worldPixel
import org.luckyobserver.getafterit.metrics.BaroFilter
import org.luckyobserver.getafterit.metrics.HeartRateLog
import org.luckyobserver.getafterit.metrics.LivePace
import org.luckyobserver.getafterit.metrics.PaceFilter
import org.luckyobserver.getafterit.metrics.RawFix
import org.luckyobserver.getafterit.metrics.TrackPoint
import org.luckyobserver.getafterit.metrics.UnusedReading
import org.luckyobserver.getafterit.metrics.RunLibrary
import org.luckyobserver.getafterit.metrics.RunRecorder
import org.luckyobserver.getafterit.metrics.TimerRecord
import org.luckyobserver.getafterit.metrics.TrackStats
import org.luckyobserver.getafterit.metrics.topSpeed
import org.luckyobserver.getafterit.metrics.zoneMs
import org.luckyobserver.getafterit.metrics.zoneOf
import org.luckyobserver.getafterit.metrics.zoneStreakMs
import org.luckyobserver.getafterit.peripheral.Fix
import org.luckyobserver.getafterit.peripheral.LapTotals
import org.luckyobserver.getafterit.peripheral.MapView
import org.luckyobserver.getafterit.peripheral.PeripheralHost
import org.luckyobserver.getafterit.peripheral.Recording
import org.luckyobserver.getafterit.peripheral.Stats
import org.luckyobserver.getafterit.settings.Kind
import org.luckyobserver.getafterit.settings.Settings
import org.luckyobserver.getafterit.settings.SettingsStore
import org.luckyobserver.getafterit.settings.TimerMode
import kotlin.concurrent.Volatile
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn

/**
 * Records activities: GPS fixes, barometric elevation and heart rate (the strap's, else a peripheral's) go to a
 * [RunRecorder], and the totals to [stats] every [STATS_PERIOD_MS]. One per process, driven by the phone's
 * screens and peripherals, through [PeripheralHost]; the phone's sensors come through [device]. A run in
 * progress when the process starts, after the system killed it, resumes from its file.
 */
class Tracker(
    private val device: Device,
    private val store: SettingsStore,
    private val runs: RunLibrary,
    private val courses: CourseStore,
    private val tiles: TileStore,
    filesDir: Path,
) : PeripheralHost {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + Alerts.handler)
    // GPS fixes, the trail and the route are touched only on this single-threaded dispatcher.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val serial = Dispatchers.Default.limitedParallelism(1)
    // Turning the GPS and strap on and off, which any thread may ask for.
    private val sensorLock = Any()

    override val settings: StateFlow<Settings> = store.flow

    private val session = RunSession(Path(filesDir, "run.txt"))

    private val _recording = MutableStateFlow(readRecording())
    private val _saved = MutableStateFlow<String?>(null)
    /** The activity a stop just saved, by file name, from the phone or the watch, until the app has opened it. */
    val saved: StateFlow<String?> = _saved.asStateFlow()

    fun savedShown() {
        _saved.value = null
    }
    override val recording: StateFlow<Recording?> = _recording.asStateFlow()

    private val _ready = MutableStateFlow(false)
    override val ready: StateFlow<Boolean> = _ready.asStateFlow()

    /** Set up and waiting for Start, or back to setting up. */
    fun setReady(ready: Boolean) {
        _ready.value = ready && !session.active
    }

    // When the last run this process saved ended; the saved runs say for those before it.
    @Volatile private var endedAt = 0L

    override fun lastRunEndMs(): Long = maxOf(endedAt, runs.all().maxOfOrNull { it.startMs + it.elapsedMs } ?: 0)

    private val _stats = MutableStateFlow<Stats?>(null)
    override val stats: StateFlow<Stats?> = _stats.asStateFlow()

    private val _fix = MutableStateFlow<Fix?>(null)
    override val fix: StateFlow<Fix?> = _fix.asStateFlow()

    private val _gps = MutableStateFlow<Gps?>(null)
    /** The GPS's last fix, however rough, while fixes keep coming; null while it searches or is off. */
    val gps: StateFlow<Gps?> = _gps.asStateFlow()

    private val _trail = MutableStateFlow<List<LatLon>>(emptyList())
    /** The run's breadcrumb trail. */
    val trail: StateFlow<List<LatLon>> = _trail.asStateFlow()

    // A SharedFlow, not a StateFlow, so a steady heart rate is still sent each time and stays fresh on the watch.
    private val _strapBpm = MutableSharedFlow<Int?>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val strapBpm: SharedFlow<Int?> = _strapBpm.asSharedFlow()

    override fun lastPlace(): LatLon? = if (device.canLocate) device.lastPlace() else null

    @Volatile private var live = false

    override fun setLive(live: Boolean) {
        this.live = live
        updateSensors()
    }

    private fun needsSensors() = live || session.active

    @Volatile private var warm = false

    /** Runs the GPS before an activity, while the app shows Start, so it has a fix by the time one starts. */
    fun setWarm(warm: Boolean) {
        this.warm = warm
        updateGps()
    }

    override fun pick(activityId: String) {
        val settings = settings.value
        if (activityId == settings.current.id) return
        store.save(settings.copy(activity = activityId))
        updateSensors()
    }

    // Barometric climb is good to a metre or two; GPS altitude wanders far more.
    private val recorder = RunRecorder(filesDir, if (device.hasBarometer) 3.0 else 10.0)

    // A workout timer's progress, kept so a restarted app carries on with it, and the round and phase last shown.
    // Both are touched only on the serial dispatcher.
    private val timerFile = Path(filesDir, "timer.json")
    private var timerProgress = if (timerFile.exists()) Json.decodeFromString<TimerProgress>(timerFile.readText()) else TimerProgress()
    private var timerShown: Pair<Int, Phase>? = null

    private fun saveTimer(progress: TimerProgress) {
        timerProgress = progress
        timerFile.writeTextAtomically(Json.encodeToString(progress))
    }

    override fun start(atMs: Long): Boolean {
        if (session.active) return true
        if (!device.canRecord) return false
        baro.reset()
        baroRawM = null
        speed = null to 0L
        session.start(atMs)
        _ready.value = false
        recorder.start(settings.value.current.autoPauseMps)
        livePace = newLivePace()
        _recording.value = readRecording()
        scope.launch(serial) {
            paceFilter.reset()
            timerFile.delete()
            timerProgress = TimerProgress()
            timerShown = 1 to Phase.WORK
            autoLapAt = null
            pressedLapAt = null
            // The screen shows the totals once there are some, so there are some from the start.
            pushStats()
        }
        startRecording()
        return true
    }

    override suspend fun stop(): String? {
        // Paused first so no fix or sample lands while the file is saved.
        var running = false
        if (!withContext(serial) { session.active.also { if (it) { running = !session.paused; session.setPaused(true, now()) } } }) return null
        sampleJob?.cancelAndJoin()
        // A last sample, so the recording's length runs to the stop rather than to whenever the last one was.
        if (running) sample()
        stopSampling()
        // Saved and cleared in one go on the serial thread, so no fix, lap, bookmark or stats land in between;
        // a second stop finds nothing to save. Saving a long run takes a moment.
        val saved = withContext(serial) {
            if (!session.active) return@withContext null
            val timer = settings.value.timer?.let { TimerRecord(it, it.roundsWorked(timerProgress, session.activeMs(now()))) }
            timerFile.delete()
            timerProgress = TimerProgress()
            timerShown = null
            // The watch and phone only change the activity between recordings.
            recorder.finish(runs.dir, settings.value.current.name, timer).also {
                endedAt = now()
                session.clear()
                _stats.value = null
                _saved.value = it?.name  // before the recording ends, so the app never shows the start screen in between
                _recording.value = null
                trailPoints.clear()
                trailRun = null
                _trail.value = emptyList()
            }
        }
        saved?.let { runs.recorded(it.name) }
        device.stopBarometer()
        updateSensors()
        device.stopForeground()
        return saved?.name
    }

    /** Only a change does anything. */
    override fun setPaused(paused: Boolean) {
        if (!session.active || paused == session.paused) return
        // A point at the pause and at the resume, so the saved track spans the time just as the session counts it.
        if (paused) pointNow()
        session.setPaused(paused, now())
        pausedChanged(paused)
        if (!paused) pointNow()
    }

    private fun pointNow() {
        if (settings.value.current.kind != Kind.WORKOUT) recorder.add(now(), null, null, null, null, null, currentHr())
        else if (workoutLocated) recorder.add(now(), workoutAt, null, null, null, null, currentHr())
    }

    // The latest pause or resume from a peripheral's log applied, so one sent again isn't counted twice.
    private var loggedPauseAt = 0L

    /** The pauses a peripheral made while the phone couldn't hear, at when they were made. */
    private fun pauseAsLogged(pauses: List<Pair<Long, Boolean>>) {
        val was = session.paused
        for ((at, paused) in pauses.sortedBy { it.first }.filter { it.first > loggedPauseAt }) {
            session.setPaused(paused, at)
            loggedPauseAt = at
        }
        if (session.paused != was) pausedChanged(session.paused)
    }

    private fun pausedChanged(paused: Boolean) {
        if (paused) recorder.pause()
        livePace = newLivePace()
        speed = null to 0L
        _recording.value = readRecording()
        // So the screen's timers stop, or go on, at once.
        scope.launch(serial) {
            paceFilter.reset()
            pushStats()
        }
    }

    override fun bookmark(timeMs: Long, note: String) {
        scope.launch(serial) { if (session.active) recorder.bookmark(timeMs, note) }
    }

    /** Undoes the last bookmark; false when there was none. */
    suspend fun deleteLastBookmark(): Boolean = withContext(serial) { session.active && recorder.deleteLastBookmark() }

    // When the route last lapped by itself and when Lap was last pressed: one crossing of the line makes one lap.
    // Both, like the laps, change only on the serial thread with the fixes.
    private var autoLapAt: Long? = null
    private var pressedLapAt: Long? = null

    override fun lap(timeMs: Long) {
        scope.launch(serial) {
            if (!session.active) return@launch
            // With a timer, Lap ends a counter's round or a window's work, and isn't a lap otherwise.
            val timer = settings.value.timer
            if (timer != null) {
                val next = timer.press(timerProgress, session.activeMs(timeMs))?.let { it.copy(pressedAt = it.pressedAt + timeMs) } ?: return@launch
                val last = timer.mode == TimerMode.COUNTDOWN && next.roundWorkMs.size == timer.rounds
                if (timer.mode.lapEndsRound && !last) recorder.lap(timeMs)
                saveTimer(next)
                tickTimer()
                // Stopping waits on this thread.
                if (last) scope.launch { stop() }
                return@launch
            }
            // Pressed just after the route lapped: the press is the lap.
            if (autoLapAt?.let { timeMs - it <= LAP_ABSORB_MS } == true) recorder.deleteLastLap()
            recorder.lap(timeMs)
            pressedLapAt = timeMs
            autoLapAt = null
            pushStats()
        }
    }

    override fun deleteLastLap() {
        scope.launch(serial) {
            if (!session.active) return@launch
            recorder.deleteLastLap()
            pushStats()
        }
    }

    // A peripheral's heart rate sensor, such as the watch's, which sends it while the strap has none.
    @Volatile private var watchBpm: Int? = null
    @Volatile private var watchAt = 0L

    override fun heartRate(bpm: Int) {
        watchBpm = bpm
        watchAt = device.elapsedMs()
    }

    override suspend fun backfill(activityName: String, log: HeartRateLog, stopped: Boolean): Boolean {
        val startedAt = session.startedAt
        // The run recording now: the watch's reaches into it, and didn't start before the phone's last run ended.
        val recording = startedAt != null && settings.value.current.name == activityName && log.endMs >= startedAt &&
            log.startMs >= lastRunEndMs()
        if (!recording) {
            if (withContext(Dispatchers.IO) { runs.fillWatchHeartRate(activityName, log, stopped) }) return true
            // One the phone never heard of, started and stopped on the peripheral away from it: saved as it is, without
            // a recording, which the peripheral would take for a run started on the phone.
            if (stopped) {
                saveWatchWorkout(activityName, log)
                return true
            }
            if (startedAt != null) return true
            // One still going: recorded from the peripheral's start.
            settings.value.activities.find { it.name == activityName }?.let { pick(it.id) }
            if (!start(log.startMs)) return false
        }
        val settings = settings.value
        // Before the points are cut to them, so none lands in a pause after the cut; one stopped on the watch is
        // paused from its stop, so no point lands after it before the run is saved, nor any timer's time.
        pauseAsLogged(if (stopped) log.pauses + (log.endMs to true) else log.pauses)
        // Nor a sample taken late, after the cut, as one at the start of a run recorded only now.
        if (stopped) stopSampling()
        val timer = settings.timer
        withContext(Dispatchers.IO) {
            // A timer's laps are its rounds, worked out below.
            val filling = if (timer == null) log else HeartRateLog(log.startMs, log.points, log.endMs, bookmarks = log.bookmarks, pauses = log.pauses)
            recorder.fillGaps(filling, stopped)
        }
        if (timer != null) withContext(serial) { replayTimer(timer, log.laps) }
        if (stopped) stop()
        return true
    }

    private suspend fun saveWatchWorkout(activityName: String, log: HeartRateLog) {
        val activity = settings.value.activities.find { it.name == activityName }
        val timer = settings.value.workoutTimer?.takeIf { activity?.kind == Kind.WORKOUT }
        // A timer's laps are its rounds, worked out from the presses as a recording does.
        val (laps, record) = if (timer == null) log.laps to null else {
            val progress = timer.replay(log.laps, log::activeAt)
            val activeMs = log.activeAt(log.endMs)
            timer.roundStarts(timer.advance(progress, activeMs).first, log::wallAt) to TimerRecord(timer, timer.roundsWorked(progress, activeMs))
        }
        withContext(Dispatchers.IO) { runs.addWatchWorkout(activityName, log, laps, record) }
    }

    /**
     * The timer worked out again from its presses and [late] ones (wall clock ms) a peripheral kept while the phone
     * couldn't hear, as if each had come when pressed, with pauses that came late too; its rounds' laps with it.
     */
    private fun replayTimer(timer: WorkoutTimer, late: List<Long>) {
        val known = timerProgress.pressedAt
        val presses = known + late.filter { t -> known.none { abs(it - t) <= HeartRateLog.SAME_MS } }
        val (progress, _) = timer.advance(timer.replay(presses, session::activeAt), session.activeMs(now()))
        recorder.setLaps(timer.roundStarts(progress, session::wallAt))
        saveTimer(progress)
        tickTimer()
    }

    /** Re-check the activity and strap settings, after a change. */
    fun updateSensors() {
        updateGps()
        updateStrap()
    }

    private fun readRecording() =
        session.startedAt?.let { Recording(it, session.paused) }

    private fun now() = Clock.System.now().toEpochMilliseconds()

    /** Foreground, GPS, barometer and strap on for the activity in progress. */
    private fun startRecording() {
        device.startForeground()
        if (device.hasBarometer) device.startBarometer(::onAltitude)
        updateSensors()
        startSampling()
    }

    private val baro = BaroFilter()
    @Volatile private var baroRawM: Double? = null  // the barometer's last altitude, as read
    private fun onAltitude(alt: Double) {
        baroRawM = alt
        baro.add(alt)
    }

    // === GPS ===

    @Volatile private var gpsOn = false
    private val paceFilter = PaceFilter()
    private var heading: Double? = null  // last GPS bearing, kept while stationary
    private val trailPoints = mutableListOf<LatLon>()
    private var trailRun: Long? = null
    private var lap: Int? = null  // of the followed route, during a run
    /** The live pace of what's being recorded, started afresh at each start, pause and resume. */
    @Volatile private var livePace = newLivePace()
    private fun newLivePace() = settings.value.current.let { LivePace(it.stopWindowS * 1000L, it.stopMps, it.stopDistM, it.autoPauseMps) }
    /** Filtered GPS speed (null when stopped) and when it was computed, on [Device.elapsedMs]'s clock. */
    @Volatile private var speed: Pair<Double?, Long> = null to 0L

    /** GPS when wanted, except in a workout, which needs none once it has its place. */
    private fun updateGps() {
        synchronized(sensorLock) {
            val wanted = (warm || needsSensors() && settings.value.current.kind != Kind.WORKOUT) && device.canLocate
            if (wanted == gpsOn) return
            gpsOn = wanted
            if (wanted) {
                device.startGps { fix -> scope.launch(serial) { onFix(fix) } }
            } else {
                device.stopGps()
                _fix.value = null
                _gps.value = null
            }
        }
    }

    private var gpsLost: Job? = null

    private fun onFix(loc: GpsFix) {
        // One that came in just before the GPS was turned off.
        if (!gpsOn) return
        val gps = Gps(loc.at, loc.accuracyM)
        _gps.value = gps
        gpsLost?.cancel()
        gpsLost = scope.launch(serial) {
            delay(GPS_LOST_MS)
            _gps.value = null
        }
        // Floats by their own digits, not their binary expansion (2.7f, not 2.700000047683716).
        val raw = RawFix(loc.speedMps?.toString()?.toDouble(), loc.accuracyM?.toString()?.toDouble(), loc.bearingDeg?.toString()?.toDouble(),
            loc.altitudeM, loc.verticalAccuracyM?.toString()?.toDouble(), baroRawM)
        fun keepUnused(reason: String) {
            if (session.active) recorder.unused(TrackPoint(loc.timeMs, loc.at.lat, loc.at.lon, null, null, currentHr(), raw), reason)
        }
        if (loc.accuracyM == null || loc.accuracyM > MAX_ACCURACY_M) return keepUnused(UnusedReading.ACCURACY)
        val here = loc.at
        val atMs = loc.elapsedMs
        val settings = settings.value
        val activity = settings.current
        val mps = paceFilter.onFix(atMs, loc.speedMps, loc.accuracyM, activity.autoPauseMps,
            if (activity.kind == Kind.SKI) PaceFilter.SKI_MAX_SPEED_MPS else activity.topSpeedMps.toFloat())
        speed = mps to atMs
        // The recorded elevation is the barometer's, which ski runs and climb are counted from.
        if (session.paused) keepUnused(UnusedReading.PAUSED) else if (activity.kind == Kind.WORKOUT) keepUnused(UnusedReading.WORKOUT)
        val recordedEle = if (!session.active || session.paused || activity.kind == Kind.WORKOUT) null else recorder.add(
            loc.timeMs, here, mps, loc.altitudeM, loc.verticalAccuracyM, baro.altitudeM, currentHr(), raw,
        ).also {
            recordedFixAt = device.elapsedMs()
            livePace.add(atMs, here, loc.speedMps?.toDouble(), mps)
        }
        if (loc.bearingDeg != null && loc.speedMps != null && loc.speedMps > MOVING_SPEED_MPS) heading = loc.bearingDeg.toDouble()
        updateTrail(here)
        // The loaded course is followed only when picked on the Start screen; otherwise just the breadcrumb.
        val course = if (settings.routeFollowed) courses.get() else null
        val p = course?.course?.progress(here, settings.routeLaps)
        if (p != null && session.active) {
            // Counted at the line unless laps are pressed, and not again just after a press.
            val pressed = pressedLapAt?.let { loc.timeMs - it <= LAP_ABSORB_MS } == true
            lap?.let {
                if (p.lap > it && settings.routeLapsAuto && !pressed) {
                    recorder.lap(loc.timeMs)
                    autoLapAt = loc.timeMs
                }
            }
            lap = p.lap
        }
        _fix.value = Fix(here, recordedEle ?: loc.altitudeM, heading, p)
    }

    /** Breadcrumb of the current run, restarted when a new run begins. */
    private fun updateTrail(fix: LatLon) {
        val run = session.startedAt
        if (run != trailRun) {
            val settings = settings.value
            val course = if (settings.routeFollowed) courses.get()?.course else null
            course?.reset()
            lap = null
            trailPoints.clear()
            trailRun = run
            // A run resumed after a restart picks up its trail and its place on the route, lap included.
            if (run != null) {
                for (p in recorder.positions()) {
                    if (trailPoints.isNotEmpty() && haversine(trailPoints.last(), p) < TRAIL_STEP_M) continue
                    trailPoints += p
                    lap = course?.progress(p, settings.routeLaps)?.lap
                }
            }
            _trail.value = trailPoints.toList()
        }
        if (run == null || session.paused) return
        if (trailPoints.isEmpty() || haversine(trailPoints.last(), fix) >= TRAIL_STEP_M) {
            trailPoints += fix
            _trail.value = trailPoints.toList()
        }
    }

    // === Heart rate ===

    // Live heart rate straight from the paired chest strap.
    private fun onStrapBpm(bpm: Int) {
        strapAt = device.elapsedMs()
        strapValue = bpm
        _strapBpm.tryEmit(bpm)
    }
    @Volatile private var strapValue: Int? = null
    @Volatile private var strapAt = 0L

    private fun currentStrapBpm(): Int? =
        strapValue.takeIf { device.elapsedMs() - strapAt <= STRAP_HR_FRESH_MS }

    /** Heart rate to record: the strap's when fresh, else the watch's. */
    private fun currentHr(): Int? =
        currentStrapBpm() ?: watchBpm.takeIf { device.elapsedMs() - watchAt <= WATCH_HR_FRESH_MS }

    /** Connect to the paired strap when it's wanted; otherwise disconnect. */
    private fun updateStrap() = synchronized(sensorLock) {
        device.stopStrap()
        if (needsSensors() && settings.value.strapHr && device.canUseBluetooth) device.startStrap(::onStrapBpm)
    }

    // Every SAMPLE_MS, a sample keeps the time and heart rate when no fix does. A workout has no route: every
    // sample is at the place it started, so the GPX is a stationary track; with no place, no position. A GPS
    // activity records a sample without a position while there's no usable fix, so it's saved even indoors.
    private var sampleJob: Job? = null
    @Volatile private var workoutAt: LatLon? = null
    @Volatile private var workoutLocated = false
    @Volatile private var recordedFixAt = 0L  // elapsedRealtime of the last fix recorded
    private val waiting = mutableListOf<Pair<Long, Int?>>()  // a workout's samples taken before its place is known

    private fun startSampling() {
        val workout = settings.value.current.kind == Kind.WORKOUT
        if (workout) {
            // A workout resumed after a restart keeps its place, or its lack of one.
            workoutAt = recorder.lastPosition()
            workoutLocated = recorder.hasPoints()
            // A place the GPS has (warmed up on Start) does; otherwise the workout waits for one.
            if (!workoutLocated) _gps.value?.let { workoutAt = it.at; workoutLocated = true } ?: locateWorkout()
        }
        // Sampled at once, not after the first wait: the recording's length runs from its first sample.
        sampleJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                if (!session.paused) sample()
                delay(SAMPLE_MS)
            }
        }
    }

    private fun sample() {
        if (settings.value.current.kind != Kind.WORKOUT) {
            if (device.elapsedMs() - recordedFixAt > SAMPLE_MS) recorder.add(now(), null, null, null, null, null, currentHr())
            return
        }
        waiting += now() to currentHr()
        if (!workoutLocated) return
        for ((time, hr) in waiting) recorder.add(time, workoutAt, null, null, null, null, hr)
        waiting.clear()
    }

    private suspend fun stopSampling() {
        sampleJob?.cancelAndJoin()
        sampleJob = null
        // A workout stopped before its place came (indoors that can take half a minute) keeps its readings, placed
        // nowhere, or it would be lost.
        for ((time, hr) in waiting) recorder.add(time, null, null, null, null, null, hr)
        workoutAt = null
        workoutLocated = false
        waiting.clear()
    }

    /** Where the workout started: a fresh GPS fix, or the last known place when none comes (indoors), or none. */
    private fun locateWorkout() = device.locate { place ->
        workoutAt = place
        workoutLocated = true
    }

    // === Map ===

    override suspend fun mapView(at: LatLon, zoom: Int, headingDeg: Double, scrollX: Int, scrollY: Int, width: Int, height: Int): MapView? {
        val settings = settings.value
        val key = tiles.key(settings)
        // The loaded course is followed only when picked on the Start screen; otherwise just the breadcrumb.
        val course = if (settings.routeFollowed) courses.get() else null
        val offset = screenToWorld(scrollX.toDouble(), scrollY.toDouble(), headingDeg)
        val here = worldPixel(at.lat, at.lon, zoom)
        val center = World(here.x + offset.x, here.y + offset.y)
        val loaded = withContext(Dispatchers.IO) {
            viewTiles(center, headingDeg, width, height)
                .mapNotNull { t -> tiles.tile(settings, zoom, t.x, t.y, settings.current.kind == Kind.SKI)?.let { t to it } }.toMap()
        }
        if (loaded.isEmpty()) return null
        val lines = listOfNotNull(course?.let { saved -> Line(saved.course.points.map { worldPixel(it.lat, it.lon, zoom) }, COURSE_RGB, 3) }) +
            Line(trail.value.map { worldPixel(it.lat, it.lon, zoom) }, TRAIL_RGB, 3)
        return MapView(composeView(center, headingDeg, width, height, loaded, lines), width, height, headingDeg, center, zoom) {
            val now = store.get()
            tiles.key(now) == key && (if (now.routeFollowed) courses.get() else null) === course
        }
    }

    // === Stats ===

    /** Filtered GPS speed as pace, or null when stopped or the GPS has gone quiet. */
    private fun currentPaceSecPerKm(): Int? {
        val (mps, atMs) = speed
        if (mps == null || device.elapsedMs() - atMs > PACE_STALE_MS) return null
        return (1000 / mps).roundToInt().coerceAtMost(TrackStats.MAX_PACE_SEC_PER_KM)
    }

    /**
     * Moves the timer on: each round that began since is a lap where it began. A new round or phase buzzes and is
     * pushed at once, for the watch to show and buzz too.
     */
    private fun tickTimer() {
        if (!session.active || session.paused) return
        val timer = settings.value.timer ?: return
        val now = now()
        val active = session.activeMs(now)
        val (progress, state) = timer.advance(timerProgress, active)
        var start = timerProgress.roundStartMs
        for (j in timerProgress.roundWorkMs.size until progress.roundWorkMs.size) {
            start += timer.roundMs(j)
            if (j + 1 < timer.rounds) recorder.lap(session.wallAt(start))
        }
        if (progress != timerProgress) saveTimer(progress)
        val shown = state.round to state.phase
        if (shown == timerShown) return
        if (timerShown != null) device.buzz()
        timerShown = shown
        pushStats()
    }

    private fun pushStats() {
        if (!session.active) return
        val t = recorder.totals()
        val segments = recorder.segments()
        // The GPS's own speed can read well under the ground covered on foot, so live pace corrects it by the
        // distance; a ski run's speed changes too fast for that.
        val pace = if (settings.value.current.kind == Kind.SKI) currentPaceSecPerKm()
            else currentPaceSecPerKm()?.let { livePace.paceSecPerKm() }
        val now = now()
        val startedAt = session.startedAt ?: now
        val starts = listOf(RunRecorder.Mark(startedAt, 0.0, 0)) + t.laps
        val lapStart = starts.last()
        val lastLap = starts.zipWithNext { a, b ->
            LapTotals((session.activeAt(b.timeMs) - session.activeAt(a.timeMs)) / 1000, (b.distM - a.distM).roundToLong(), (b.movingMs - a.movingMs) / 1000)
        }.lastOrNull()
        val splits = if (settings.value.miles) t.miSplits else t.kmSplits
        val zoneStarts = settings.value.zoneStarts(Clock.System.todayIn(TimeZone.currentSystemDefault()))
        val elevations = segments.flatten().mapNotNull { it.eleM }
        val paused = session.paused
        val (movingMs, moving) = recorder.movingAt(now)
        // The time since the last point counts toward the zone the heart rate is in now, if that's the last point's.
        val hr = currentHr()
        val last = segments.last().lastOrNull()
        val zone = hr?.let { zoneOf(it, zoneStarts) }
            ?.takeIf { !paused && zoneStarts.isNotEmpty() && last?.hr != null && zoneOf(last.hr, zoneStarts) == it }
        val sinceLast = if (zone != null) now - last!!.timeMs else 0
        _stats.value = Stats(
            movingMs, t.distM.roundToLong(), pace, t.gainM.roundToLong(), t.lossM.roundToLong(),
            now - startedAt, hr, t.avgHr, now,
            t.skiRuns, t.downhillM.roundToLong(), t.descentM.roundToLong(), t.topMps, t.skiState,
            starts.size, session.activeAt(lapStart.timeMs), lapStart.distM.roundToLong(), lapStart.movingMs, lastLap,
            splits.lastOrNull() ?: 0, splits.lastOrNull()?.let { (it - (splits.getOrNull(splits.size - 2) ?: 0)) / 1000 },
            settings.value.timer?.stats(timerProgress, session.activeMs(now)),
            zoneMs(segments, zoneStarts).mapIndexed { i, ms -> if (i == zone) ms + sinceLast else ms },
            zoneStreakMs(segments.last(), zoneStarts) + sinceLast,
            segments.mapNotNull(::topSpeed).maxOfOrNull { it.speedMps!! } ?: 0.0,
            recorder.lastPosition()?.let { sunsetMs(it, now) },
            elevations.lastOrNull(), elevations.minOrNull(), elevations.maxOrNull(),
            t.lastRun, t.runMs / 1000, t.liftMs / 1000, t.longestRunM, t.tallestRunM,
            moving, zone, paused, session.activeMs(now),
        )
    }

    // Last, once every field above is set.
    init {
        if (session.active) {
            recorder.resume(settings.value.current.autoPauseMps)
            livePace = newLivePace()
            // Android stops the app when location is taken back; the run so far is saved rather than resumed.
            if (device.canRecord) startRecording() else scope.launch { stop() }
        }
        scope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(STATS_PERIOD_MS)
                if (strapValue != null && currentStrapBpm() == null) {
                    strapValue = null
                    _strapBpm.tryEmit(null)
                }
                if (session.active) withContext(serial) { pushStats() }
            }
        }
        scope.launch {
            while (isActive) {
                delay(TIMER_TICK_MS)
                if (session.active && !session.paused) withContext(serial) { tickTimer() }
            }
        }
    }

    private companion object {
        /** How often the totals are worked out; matches the watchapp's HR sample period. */
        const val STATS_PERIOD_MS = 5_000L
        /** How often a workout timer is looked at, so its phases change on time. */
        const val TIMER_TICK_MS = 250L
        const val STRAP_HR_FRESH_MS = 15_000L
        // The watch sends its reading every 5 s.
        const val WATCH_HR_FRESH_MS = 15_000L
        const val SAMPLE_MS = 5_000L
        const val PACE_STALE_MS = 10_000L
        // As the saved activity's pace chart (see ActivityDetail).
        /** Without a fix for this long, the GPS is searching again. */
        const val GPS_LOST_MS = 10_000L
        const val MOVING_SPEED_MPS = 0.5f
        const val TRAIL_STEP_M = 5.0
        /** A Lap press this close to the route's own lap, either side, takes its place. */
        const val LAP_ABSORB_MS = 30_000L
        const val COURSE_RGB = 0xFF00FF
        const val TRAIL_RGB = 0x0000FF
    }
}

/** A fix as the GPS gave it, with its accuracy in metres when it says; [usable] when it's good enough to record. */
data class Gps(val at: LatLon, val accuracyM: Float?) {
    val usable get() = accuracyM != null && accuracyM <= MAX_ACCURACY_M
}

private const val MAX_ACCURACY_M = 30f

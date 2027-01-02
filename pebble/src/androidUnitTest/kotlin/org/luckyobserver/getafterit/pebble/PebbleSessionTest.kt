package org.luckyobserver.getafterit.pebble

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.Test
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.metrics.HeartRateLog
import org.luckyobserver.getafterit.metrics.SkiState
import org.luckyobserver.getafterit.peripheral.Fix
import org.luckyobserver.getafterit.peripheral.MapView
import org.luckyobserver.getafterit.peripheral.PeripheralHost
import org.luckyobserver.getafterit.peripheral.Recording
import org.luckyobserver.getafterit.peripheral.LapTotals
import org.luckyobserver.getafterit.peripheral.Stats
import org.luckyobserver.getafterit.peripheral.TimerStats
import org.luckyobserver.getafterit.recording.Phase
import org.luckyobserver.getafterit.settings.Kind
import org.luckyobserver.getafterit.settings.Settings
import org.luckyobserver.getafterit.settings.TimerMode
import org.luckyobserver.getafterit.settings.WorkoutTimer

/** A host whose state the test sets; it draws no maps unless a test overrides [mapView]. */
internal open class FakeHost : PeripheralHost {
    override val settings = MutableStateFlow(Settings())
    override val recording = MutableStateFlow<Recording?>(null)
    override val ready = MutableStateFlow(false)
    override val stats = MutableStateFlow<Stats?>(null)
    override val fix = MutableStateFlow<Fix?>(null)
    override val strapBpm = MutableSharedFlow<Int?>(replay = 1)
    var picked: String? = null
    var liveSensors = false
    var backfilled: Triple<String, HeartRateLog, Boolean>? = null
    override fun lastPlace(): LatLon? = null
    override fun setLive(live: Boolean) { liveSensors = live }
    override fun pick(activityId: String) { picked = activityId }
    var canRecord = true
    override fun start(atMs: Long): Boolean {
        if (canRecord) recording.value = recording.value ?: Recording(atMs, false)
        return canRecord
    }
    var lastEndMs = 0L
    override fun lastRunEndMs() = lastEndMs
    override suspend fun stop(): String? { recording.value = null; return null }
    override fun setPaused(paused: Boolean) { recording.value = recording.value?.copy(paused = paused) }
    override fun bookmark(timeMs: Long, note: String) {}
    var laps = 0
    override fun lap(timeMs: Long) { laps++ }
    override fun deleteLastLap() { laps-- }
    override fun heartRate(bpm: Int) {}
    override suspend fun backfill(activityName: String, log: HeartRateLog, stopped: Boolean): Boolean {
        backfilled = Triple(activityName, log, stopped)
        return canRecord
    }
    override suspend fun mapView(at: LatLon, zoom: Int, headingDeg: Double, scrollX: Int, scrollY: Int, width: Int, height: Int): MapView? = null
}

class PebbleSessionTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val host = FakeHost()
    private val sent = mutableListOf<Message>()
    private var paired = true
    private var update: String? = null
    private val session = PebbleSession(host, scope, { sent += it; true }, { paired }) { u, _, _ -> update = u }

    @AfterTest fun tearDown() = scope.cancel()

    /** A message from a watch speaking this protocol. */
    private fun watch(vararg items: Pair<UInt, Value>): Message =
        mapOf(Keys.PROTOCOL to Value.UInt32(Protocol.VERSION.toLong())) + items

    private fun receive(msg: Message) = runBlocking { session.receive(msg) }

    private fun one(n: Int) = Value.UInt32(n.toLong())

    private fun lastWith(key: UInt) = sent.last { key in it }

    @Test fun keysFromANewerMinorAreAcked() {
        assertEquals(true, receive(watch(250u to one(1))))
    }

    @Test fun aWatchOnAnotherMajorIsOnlyToldWhichAppToUpdate() {
        val newer = mapOf(Keys.PROTOCOL to one((Protocol.MAJOR + 1) shl 8), Keys.RUN_AT to one(1))
        assertEquals(true, receive(newer))
        assertNotNull(update)
        assertEquals(Value.Text(update!!), lastWith(Keys.ERROR)[Keys.ERROR])
        assertEquals(null, host.recording.value)
    }

    @Test fun lapOnTheWatchStartsALapAndTheWatchHearsOfIt() {
        host.start()
        receive(watch(Keys.LAP_PRESSED to one(1)))
        assertEquals(1, host.laps)
        host.stats.value = Stats(
            600_000, 2000, 300, 0, 0, 660_000, null, null, 0, 0, 0, 0, 0.0, SkiState.LIFT,
            lap = 2, lapStartMs = 400_000, lapStartM = 1500, lapStartMovingMs = 380_000,
            lastLap = LapTotals(400, 1500, 380), splitStartMovingMs = 0, lastSplitS = null, timeMs = 660_000,
        )
        val m = lastWith(Keys.LAP)
        assertEquals(Value.UInt16(2), m[Keys.LAP])
        assertEquals(Value.UInt32(661), m[Keys.TIME_S])
        assertEquals(Value.UInt32(260), m[Keys.LAP_S])
        assertEquals(Value.UInt32(1500), m[Keys.LAST_LAP_M])
    }

    @Test fun aWorkoutTimerGoesWithTheStats() {
        host.start()
        host.stats.value = Stats(
            0, 0, null, 0, 0, 200_000, null, null, 0, 0, 0, 0, 0.0, SkiState.LIFT, 1, 0, 0, 0, null, 0, null,
            TimerStats(3, 5, Phase.REST, 24_001, 155_000, 400_000), timeMs = 200_000,
        )
        val m = lastWith(Keys.TIMER_ROUND)
        assertEquals(Value.UInt16(5), m[Keys.TIMER_ROUNDS])
        assertEquals(Value.UInt8(1), m[Keys.TIMER_PHASE])
        assertEquals(Value.Int32(25), m[Keys.TIMER_LEFT_S])
        assertEquals(Value.UInt32(400), m[Keys.TIMER_WORK_S])
    }

    @Test fun theWatchGetsTheTimesThePhonesScreenShowsAndWhenItNextTicks() {
        host.start()
        // Worked out 0.7 s after a whole second, which the phone's screen showed 0.7 s less of, and goes to 11 s at the next.
        host.stats.value = Stats(
            0, 0, null, 0, 0, 10_900, null, null, 1_700, 0, 0, 0, 0.0, SkiState.LIFT, 1, 0, 0, 0, null, 0, null,
            TimerStats(1, 5, Phase.WORK, null, 3_900, 3_900), timeMs = 10_900,
        )
        val m = lastWith(Keys.TIME_S)
        assertEquals(Value.UInt32(11), m[Keys.TIME_S])
        assertEquals(Value.UInt32(3), m[Keys.TIMER_ROUND_S])
        assertEquals(Value.UInt16(300), m[Keys.TIME_NEXT_MS])
    }

    @Test fun zoneTimesGoAsZoneAndAbove() {
        host.start()
        host.stats.value = Stats(
            0, 0, null, 0, 0, 200_000, null, null, 0, 0, 0, 0, 0.0, SkiState.LIFT, 1, 0, 0, 0, null, 0, null,
            zoneMs = listOf(10_000, 20_000, 30_000, 40_000, 50_000), zoneNowMs = 7_000, sunsetMs = 1_800_000_000_000, timeMs = 200_000,
        )
        val m = lastWith(Keys.ZONE_NOW_S)
        assertEquals(Value.UInt32(7), m[Keys.ZONE_NOW_S])
        assertEquals(Value.UInt32(140), m[Keys.ZONE_2_UP_S])
        assertEquals(Value.UInt32(50), m[Keys.ZONE_5_S])
        assertEquals(Value.Int32(1_800_000_000), m[Keys.SUNSET])
    }

    @Test fun theWatchPicksByIndexAmongAllActivities() {
        receive(watch(Keys.MODE to one(2)))
        assertEquals(host.settings.value.activities[2].id, host.picked)
    }

    @Test fun aStartFromTheWatchNeedsTheCompanionAssociation() {
        paired = false
        assertEquals(false, receive(watch(Keys.RUN_AT to one(1))))
        assertEquals(null, host.recording.value)
        assertEquals(Value.Text("Pair the watch in Get After It's Pebble settings on the phone"), lastWith(Keys.ERROR)[Keys.ERROR])
        paired = true
        assertEquals(true, receive(watch(Keys.RUN_AT to one(1))))
        assertNotNull(host.recording.value)
        assertEquals(Value.UInt8(0), lastWith(Keys.RUN_STARTED)[Keys.RUN_PAUSED])
    }

    @Test fun anInProgressWatchWorkoutNeedsTheCompanionAssociationWhileAStoppedOneDoesNot() {
        paired = false
        val record = byteArrayOf(0, 0, 0, 0) + "WORKOUT".encodeToByteArray() + 0 + 0
        receive(watch(Keys.WORKOUT to Value.Bytes(byteArrayOf(0, 0) + record)))
        assertEquals(false, receive(watch(Keys.WORKOUT_END to one(record.size))))
        assertEquals(null, host.backfilled)
        assertEquals(Value.Text("Pair the watch in Get After It's Pebble settings on the phone"), lastWith(Keys.ERROR)[Keys.ERROR])

        receive(watch(Keys.WORKOUT to Value.Bytes(byteArrayOf(0, 0) + record)))
        assertEquals(true, receive(watch(Keys.WORKOUT_END to one(record.size), Keys.STOPPED to one(1))))
        assertNotNull(host.backfilled)
    }

    @Test fun aStartThePhoneCantRecordIsRefusedWithWhy() {
        host.canRecord = false
        assertEquals(false, receive(watch(Keys.RUN_AT to one(1))))
        assertEquals(null, host.recording.value)
        assertEquals(Value.Text("Open Get After It on the phone to fix location or battery"), lastWith(Keys.ERROR)[Keys.ERROR])
    }

    @Test fun aRunTheWatchStartedAwayIsJoinedFromItsStartWhenItSaysHello() {
        assertEquals(true, receive(watch(Keys.HELLO to one(1), Keys.RUN_AT to one(1_800_000_000))))
        assertEquals(1_800_000_000_000, host.recording.value?.startedAtMs)
        assertTrue(sent.none { Keys.RUN_STOPPED in it })
        assertNotNull(lastWith(Keys.RUN_STARTED))
    }

    @Test fun aWatchRunFromBeforeThePhonesLastRunEndedIsStoppedNotJoined() {
        host.lastEndMs = 1_800_000_060_000
        assertEquals(true, receive(watch(Keys.RUN_AT to one(1_800_000_000))))
        assertEquals(null, host.recording.value)
        assertTrue(Keys.RUN_STOPPED in sent.last())
    }

    @Test fun aRunUnderWayOnThePhoneIsntStartedAgainByTheWatch() {
        host.start(5)
        receive(watch(Keys.RUN_AT to one(1_800_000_000)))
        assertEquals(5, host.recording.value?.startedAtMs)
    }

    @Test fun readyOnThePhoneGoesToTheWatchWithTheTimerAndCancellingSendsItBack() {
        receive(watch(Keys.HELLO to one(1)))
        host.settings.value = Settings().let {
            it.copy(activity = it.activities.first { a -> a.kind == Kind.WORKOUT }.id, workoutTimer = WorkoutTimer(TimerMode.COUNTDOWN, rounds = 5))
        }
        host.ready.value = true
        val m = lastWith(Keys.READY)
        assertEquals(Value.UInt8(TimerMode.COUNTDOWN.ordinal), m[Keys.TIMER_MODE])
        assertEquals(Value.UInt16(5), m[Keys.TIMER_ROUNDS])
        assertEquals(Value.UInt32(0), m[Keys.TIMER_CAP_S])
        host.ready.value = false
        assertTrue(Keys.RUN_STOPPED in sent.last())
    }

    @Test fun aStoppedWorkoutThePhoneCantRecordIsRefusedSoTheWatchKeepsIt() {
        host.canRecord = false
        val record = byteArrayOf(0, 0, 0, 0) + "RUN".encodeToByteArray() + 0 + 0
        receive(watch(Keys.WORKOUT to Value.Bytes(byteArrayOf(0, 0) + record)))
        assertEquals(false, receive(watch(Keys.WORKOUT_END to one(record.size), Keys.STOPPED to one(1))))
        assertEquals(Value.Text("Open Get After It on the phone to fix location or battery"), lastWith(Keys.ERROR)[Keys.ERROR])
    }

    @Test fun aStopFromTheWatchSavesThenTellsIt() {
        host.start()
        assertEquals(true, receive(watch(Keys.CMD_STOP to one(1))))
        assertEquals(null, host.recording.value)
        assertTrue(Keys.RUN_STOPPED in sent.last())
    }

    @Test fun aWatchWithoutTheRunThePhoneRecordsIsToldOfIt() {
        host.start(100_000)
        session.opened()
        sent.clear()
        receive(watch())
        assertTrue(Keys.RUN_STARTED in sent.last())
        sent.clear()
        receive(watch(Keys.RUN_AT to one(100)))
        assertEquals(emptyList(), sent)
    }

    @Test fun aWatchStillOnTheRunThePhoneStoppedBeforeTheOneItRecordsIsMovedOn() {
        host.lastEndMs = 50_000
        host.start(100_000)
        session.opened()
        sent.clear()
        receive(watch(Keys.RUN_AT to one(10)))
        assertTrue(Keys.RUN_STOPPED in sent[sent.size - 2])
        assertTrue(Keys.RUN_STARTED in sent.last())
    }

    @Test fun aWatchWithAStoppedRunToSendIsLeftAlone() {
        host.start(100_000)
        sent.clear()
        session.opened()
        assertTrue(sent.none { Keys.RUN_STARTED in it })
        sent.clear()
        receive(watch(Keys.QUEUED to one(1)))
        assertEquals(emptyList(), sent)
    }

    @Test fun reconnectingWithAQueuedStopNeverSendsRunStarted() {
        host.start(100_000)
        sent.clear()
        receive(watch(Keys.QUEUED to one(1)))
        assertTrue(sent.none { Keys.RUN_STARTED in it })
    }

    @Test fun watchEventsDuringARunDoNotSendRunStarted() {
        host.start(100_000)
        session.opened()
        sent.clear()
        receive(watch(Keys.WATCH_HR to one(150)))
        receive(watch(Keys.LAP_PRESSED to one(1)))
        receive(watch(Keys.BOOKMARK to one(1)))
        receive(watch(Keys.STORAGE to one(0)))
        assertTrue(sent.none { Keys.RUN_STARTED in it })
    }

    @Test fun pausingOnEitherSideShowsOnTheOther() {
        host.start()
        receive(watch(Keys.PAUSED to one(1)))
        assertEquals(true, host.recording.value?.paused)
        host.setPaused(false)
        assertEquals(Value.UInt8(0), lastWith(Keys.RUN_PAUSED)[Keys.RUN_PAUSED])
    }

    @Test fun settingsSavedOnThePhoneGoToTheWatch() {
        receive(watch(Keys.HELLO to one(1)))
        host.settings.value = Settings(miles = false)
        assertEquals(Value.Int32(0), lastWith(Keys.SET_MILES)[Keys.SET_MILES])
    }

    @Test fun aWorkoutArrivesInPiecesInOrderOrIsRefused() {
        val record = byteArrayOf(0, 0, 0, 0) + "RUN".toByteArray() + 0 + byteArrayOf(0, 100, 110)
        fun piece(offset: Int, bytes: ByteArray) = Keys.WORKOUT to Value.Bytes(byteArrayOf(offset.toByte(), 0) + bytes)
        assertEquals(true, receive(watch(piece(0, record.copyOfRange(0, 5)))))
        assertEquals(false, receive(watch(piece(7, record.copyOfRange(7, record.size)))))
        assertEquals(true, receive(watch(piece(5, record.copyOfRange(5, record.size)))))
        assertEquals(true, receive(watch(Keys.WORKOUT_END to one(record.size), Keys.STOPPED to one(1))))
        val (name, log, stopped) = host.backfilled!!
        assertEquals("Run", name)
        assertEquals(listOf(100, 110), log.points.map { it.hr })
        assertTrue(stopped)
    }

    @Test fun aWorkoutOfTheWrongLengthIsRefused() {
        receive(watch(Keys.WORKOUT to Value.Bytes(byteArrayOf(0, 0, 1, 2, 3))))
        assertEquals(false, receive(watch(Keys.WORKOUT_END to one(4))))
        assertEquals(null, host.backfilled)
    }

    @Test fun shortWorkoutPiecesAreRefused() {
        assertEquals(false, receive(watch(Keys.WORKOUT to Value.Bytes(byteArrayOf()))))
        assertEquals(false, receive(watch(Keys.WORKOUT to Value.Bytes(byteArrayOf(0)))))
    }

    @Test fun closedTurnsOffLiveSensors() {
        session.opened()
        assertTrue(host.liveSensors)
        session.closed()
        assertEquals(false, host.liveSensors)
    }
}

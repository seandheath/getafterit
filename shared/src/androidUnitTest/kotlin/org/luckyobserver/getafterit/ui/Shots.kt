package org.luckyobserver.getafterit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.luckyobserver.getafterit.course.LatLon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import org.luckyobserver.getafterit.map.PisteMap
import org.luckyobserver.getafterit.map.TilePlatform
import org.luckyobserver.getafterit.map.TileStore
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import org.luckyobserver.getafterit.metrics.Track
import org.luckyobserver.getafterit.metrics.TrackPoint
import org.luckyobserver.getafterit.metrics.TimerRecord
import org.luckyobserver.getafterit.metrics.analyze
import org.luckyobserver.getafterit.metrics.PaceFilter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.luckyobserver.getafterit.metrics.RunSummary
import org.luckyobserver.getafterit.metrics.STANDARD_EFFORTS
import org.luckyobserver.getafterit.metrics.SkiState
import org.luckyobserver.getafterit.peripheral.LapTotals
import org.luckyobserver.getafterit.peripheral.PeripheralStatus
import org.luckyobserver.getafterit.peripheral.PeripheralView
import org.luckyobserver.getafterit.recording.Gps
import org.luckyobserver.getafterit.peripheral.Stats
import org.luckyobserver.getafterit.peripheral.TimerStats
import org.luckyobserver.getafterit.recording.Phase
import org.luckyobserver.getafterit.settings.Settings
import org.luckyobserver.getafterit.settings.TimerMode
import org.luckyobserver.getafterit.settings.WorkoutTimer
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screens drawn from the fixtures below to PNGs, with no emulator or device: `make shot SCREEN=recordingWorkout`,
 * or every one with `make shot`. They land in shared/build/shots unless SHOT_DIR says otherwise.
 */
@RunWith(org.robolectric.RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class Shots {
    private val dir = System.getenv("SHOT_DIR") ?: "build/shots"
    private val now = System.currentTimeMillis()
    private val settings = Settings()

    private fun shot(name: String, content: @androidx.compose.runtime.Composable () -> Unit) =
        // On the app's background, as App draws every screen, so the picture has no transparent gaps.
        captureRoboImage("$dir/$name.png") { AppTheme { Surface(color = MaterialTheme.colorScheme.background) { content() } } }

    // The map is drawn from tiles on the device; a plain panel stands in for it here.
    private val noMap: MapSlot = { _, _, modifier -> Box(modifier.fillMaxSize().background(Color(0xFFD8DED3))) }

    private fun recording(stats: Stats?, activityId: String, timer: WorkoutTimer? = null, paused: Boolean = false, ready: Boolean = false) =
        shot(if (ready) "ready-$activityId" else "recording-$activityId") {
        RecordingScreen(
            ready = ready, onStart = {}, onCancel = {},
            stats = stats, gps = null, route = null, routeLaps = null, course = null, trail = emptyList(), miles = settings.miles,
            clock24h = false, paused = paused, activity = settings.activities.first { it.id == activityId }, bookmarkNoteS = 0,
            stopHoldMs = 2000, undoHoldMs = 2000, onPause = {}, onStop = {}, onBookmark = { _, _ -> }, timer = timer, onLap = {}, onDeleteLap = {}, onDeleteBookmark = { true },
            onSettings = {}, map = noMap,
        )
    }

    /** Live numbers: [timeMs] since the start less pauses, with the rest as a run or workout has them. */
    private fun stats(
        timeMs: Long, distM: Long = 0, paceSKm: Int? = null, hr: Int? = null, avgHr: Int? = null, lap: Int = 1,
        lapStartMs: Long = 0, lastLap: LapTotals? = null, timer: TimerStats? = null, paused: Boolean = false,
    ) = Stats(
        movingMs = timeMs, distM = distM, paceSKm = paceSKm, gainM = 0, lossM = 0, elapsedMs = timeMs, hr = hr, avgHr = avgHr,
        atMs = now, skiRuns = 0, downhillM = 0, descentM = 0, topMps = 0.0, skiState = SkiState.IDLE, lap = lap,
        lapStartMs = lapStartMs, lapStartM = 0, lapStartMovingMs = lapStartMs, lastLap = lastLap, splitStartMovingMs = 0,
        lastSplitS = null, timer = timer, zoneMs = listOf(60_000, 300_000, 600_000, 120_000, 0), zoneNowMs = 90_000,
        moving = !paused, zone = hr?.let { 2 }, paused = paused, timeMs = timeMs,
    )

    @Test fun recordingRun() = recording(
        stats(timeMs = 1_712_000, distM = 5_230, paceSKm = 318, hr = 158, avgHr = 151, lap = 3, lapStartMs = 1_200_000,
            lastLap = LapTotals(598, 1_609, 590)),
        "Run",
    )

    @Test fun recordingWorkout() {
        val timer = WorkoutTimer(TimerMode.INTERVALS, rounds = 8, workS = 90, restS = 45)
        recording(
            stats(timeMs = 742_000, hr = 188, avgHr = 162, lap = 6, lapStartMs = 675_000,
                timer = TimerStats(6, 8, Phase.WORK, 23_000, 67_000, 517_000, timer, 450_000)),
            "Workout", timer,
        )
    }

    @Test fun readyWorkout() = recording(null, "Workout", WorkoutTimer(TimerMode.COUNTDOWN, rounds = 5), ready = true)

    private fun start(activityId: String, timer: WorkoutTimer? = null) = shot("start-$activityId") {
        StartScreen(
            activities = settings.activities, picked = settings.activities.first { it.id == activityId }, onPick = {},
            followRoute = false, routeLaps = null, onRouteLaps = {}, routeLapsAuto = true, onRouteLapsAuto = {}, timer = timer,
            onTimer = {}, onNoRoute = {}, peripherals = listOf(PeripheralStatus("Pebble connected", "Time 2", true)),
            gps = Gps(LatLon(40.78, -73.97), 6f), backupError = null, onBackupProblem = {}, update = null, onUpdate = {},
            course = null, courseError = null, miles = settings.miles, routes = emptyList(), onPickRoute = {}, onImportRoute = {},
            onRenameRoute = { _, _ -> }, onDeleteRoute = {}, onReady = {}, map = noMap,
        )
    }

    @Test fun startRun() = start("Run")

    @Test fun startWorkout() = start("Workout", WorkoutTimer(TimerMode.INTERVALS, rounds = 8, workS = 90, restS = 45))

    @Test fun settings() = shot("settings") {
        val offline = OfflineMapState(
            map = null, theme = null, status = null, onPickMap = {}, onPickTheme = {}, onClearTheme = {}, onOpenPage = {},
            pistes = emptyList(), onPickPistes = {}, pistesDownloading = false, pistesDoneMb = null, pistesTotalMb = 0,
            pistesBuilding = false, pistesDownloadResult = null, openSkiMapKept = 0, onDownloadPistes = {},
            onCancelPistesDownload = {}, onRenamePistes = { _, _ -> }, onDeletePistes = {},
        )
        val backup = BackupState(
            folder = "Nextcloud/getafterit", error = null, copying = false, progress = null, size = 48_000_000L to 2_000_000L,
            status = null, ask = null, askRestore = false, onPick = {}, onStop = {}, onRestore = {}, onAnswer = {}, onDismissError = null,
        )
        SettingsScreen(
            initial = settings, offline = offline, backup = backup, strap = StrapState("Polar H10", {}, {}),
            peripherals = listOf(PeripheralView("Pebble", PeripheralStatus("Watch connected", null, true), { null }, { _, _ -> })),
            updateStatus = "Up to date", snackbar = SnackbarHostState(), onChange = {}, onBack = {},
        )
    }

    @Test fun stats() = shot("stats") {
        // Four runs most weeks for three months, of varied length.
        val runs = (0 until 90).filter { it % 7 in setOf(0, 2, 4, 5) && it % 23 != 4 }.map { d ->
            val distM = 5_000.0 + (d * 37 % 40) * 150
            summary("Run $d", "Run", now - d * 86_400_000L - 3_600_000, timeMs = (distM * 330).toLong(), distM = distM, avgHr = 150,
                gainM = (d * 13 % 20) * 10.0)
        }
        StatsScreen(
            runs = runs, skiAreas = emptyList(), miles = settings.miles, settings = settings, onSettings = {}, onImportFolder = {},
            onOpen = {}, mapPicture = { null },
        )
    }

    @Test fun history() = shot("history") {
        HistoryScreen(
            runs = listOf(
                summary("Morning run", "Run", now - 3_600_000, timeMs = 2_710_000, distM = 8_046.0, avgHr = 152, outline = loop(1.0, 0.6)),
                summary("Intervals with a very long name that goes on and on", "Workout", now - 90_000_000, timeMs = 2_455_000, avgHr = 141),
                summary("Evening walk", "Walk", now - 180_000_000, timeMs = 3_120_000, distM = 4_120.0, avgHr = null, outline = loop(0.5, 1.0)),
                summary("Hill repeats", "Run", now - 270_000_000, timeMs = 3_305_000, distM = 9_870.0, avgHr = 163, gainM = 312.0, outline = loop(1.0, 0.2)),
            ),
            miles = settings.miles, settings = settings, importProblems = null, onImportFolder = {}, onShareRun = {}, onShareImage = {},
            onAttach = {}, onTakePhoto = {}, onSaveAsRoute = {}, onChangeActivity = { _, _ -> }, onDelete = {}, onOpen = {}, mapPicture = { null },
        )
    }

    @Test fun activityRun() = activity("Run", summary("Morning run", "Run", now - 3_600_000, timeMs = 2_700_000, distM = 8_046.0, avgHr = 152, gainM = 64.0))

    @Test fun activityWorkout() = activity("Workout", summary("Treadmill", "Workout", now - 3_600_000, timeMs = 2_455_000, avgHr = 141))

    /** An activity's page: a 45 minute loop for a run; a workout, here a treadmill asking for its distance, has no track to map. */
    private fun activity(id: String, run: RunSummary) {
        val dir = Path(SystemTemporaryDirectory, "shots-$now").also { SystemFileSystem.createDirectories(it) }
        val pistes = PisteMap(dir, {}, {})
        // Tiles come from the network on the device; a plain colour stands in for them.
        val tiles = TileStore(dir, object : TilePlatform {
            override fun download(url: String) = ByteArray(1)
            override fun decode(png: ByteArray) = IntArray(256 * 256) { 0xFFE4E9DF.toInt() }
            override fun renderOffline(z: Int, x: Int, y: Int) = decode(ByteArray(0))
            override fun offlineCovers(z: Int, x: Int, y: Int) = false
            override val offlineVersion = 0
        }, pistes)
        val path = loop(1.6, 1.0)
        val points = List(540) { i ->
            val p = path[i * path.size / 540]
            if (id == "Run") TrackPoint(run.startMs + i * 5_000L, p.lat, p.lon, 3.0, 30 + 12 * sin(i / 60.0), 140 + (i / 20) % 25)
            else TrackPoint(run.startMs + i * 5_000L, null, null, null, null, 140 + (i / 20) % 25)
        }
        val shown = settings.copy(activities = settings.activities.map { if (it.id == "Workout") it.copy(name = "Treadmill", askDistance = true) else it })
        shot("activity-$id") {
            ActivityScreen(
                run = run, area = null, records = emptyList(), miles = settings.miles, settings = shown, tiles = tiles, pistes = pistes,
                load = { analyze(Track(run.title, id, listOf(points)), METERS_PER_MILE, run.zoneStarts, PaceFilter.STOPPED_MPS) },
                mapPicture = { drawMapPicture(tiles, shown, analyze(Track(run.title, id, listOf(points)), METERS_PER_MILE, run.zoneStarts, PaceFilter.STOPPED_MPS).samples, false, emptyList())?.let { imageOf(it.argb, MAP_PX_W, MAP_PX_H) } },
                onBack = {}, onShare = {}, onShareImage = {}, onSaveAsRoute = {}, onRename = {}, onChangeActivity = {}, onBookmarks = {},
                onNotes = {}, onLaps = {}, onRpe = {}, askDistance = false, onDistance = {}, onNoDistance = {}, onDelete = {},
                attachments = emptyList(), cover = null, onAttach = {}, onTakePhoto = {}, onOpenAttachment = {}, onDetach = {}, onSetCover = {},
                snackbar = SnackbarHostState(),
            )
        }
    }

    @Test fun shareRun() = share("Run", summary("Morning run", "Run", now - 3_600_000, timeMs = 2_700_000, distM = 8_046.0, avgHr = 152, gainM = 64.0))

    @Test fun shareWorkout() = share("Workout", summary("CrossFit", "Workout", now - 3_600_000, timeMs = 2_455_000, avgHr = 141))

    /**
     * Each picture Share image offers, at its own size: a run's over a map of its loop with five laps, a workout's of
     * five rounds; both with a note.
     */
    private fun share(id: String, run: RunSummary) {
        val dir = Path(SystemTemporaryDirectory, "shots-$now").also { SystemFileSystem.createDirectories(it) }
        val tiles = TileStore(dir, object : TilePlatform {
            override fun download(url: String) = ByteArray(1)
            override fun decode(png: ByteArray) = IntArray(256 * 256) { 0xFFE4E9DF.toInt() }
            override fun renderOffline(z: Int, x: Int, y: Int) = decode(ByteArray(0))
            override fun offlineCovers(z: Int, x: Int, y: Int) = false
            override val offlineVersion = 0
        }, PisteMap(dir, {}, {}))
        val workout = id == "Workout"
        val path = loop(1.6, 1.0)
        val points = List(540) { i ->
            val p = path[i * path.size / 540]
            if (workout) TrackPoint(run.startMs + i * 5_000L, null, null, null, null, 120 + (i / 9) % 50)
            else TrackPoint(run.startMs + i * 5_000L, p.lat, p.lon, 3.0 + 0.4 * sin(i / 30.0), 30 + 12 * sin(i / 60.0), 140 + (i / 20) % 25)
        }
        val track = Track(run.title, id, listOf(points), laps = if (workout) emptyList() else List(4) { run.startMs + (it + 1) * 540_000L },
            notes = "Felt strong on the hills; easy last mile.",
            timer = if (workout) TimerRecord(WorkoutTimer(TimerMode.COUNTDOWN, rounds = 5), listOf(452_000, 470_000, 488_000, 503_000, 542_000)) else null)
        val d = analyze(track, METERS_PER_MILE, run.zoneStarts, PaceFilter.STOPPED_MPS)
        val map = if (workout) null else drawMapPicture(tiles, settings, d.samples, false, emptyList(), CARD_PX, SHARE_MAP_PX, CARD_DENSITY, SHARE_MAP_FIT_PX)
        for (kind in shareKinds(d)) shot("share-$id-${kind.name.lowercase()}") {
            CompositionLocalProvider(LocalDensity provides Density(CARD_DENSITY)) {
                ShareCard(kind, run, d, settings, settings.miles, map, if (map == null) null else points.first() to points.last(),
                    listOf(MapSource("© OpenStreetMap contributors", "ODbL", "")))
            }
        }
    }

    /** A wobbly loop [w] by [h] km round Central Park. */
    private fun loop(w: Double, h: Double) = List(60) {
        val a = it * 2 * PI / 59
        LatLon(40.78 + h / 222 * sin(a) * (1 + 0.15 * sin(5 * a)), -73.97 + w / 168 * cos(a))
    }

    private fun summary(
        title: String, activity: String, startMs: Long, timeMs: Long, distM: Double = 0.0, avgHr: Int?, gainM: Double = 0.0,
        outline: List<LatLon> = emptyList(),
    ) =
        RunSummary(
            file = "$startMs.gpx", title = title, activity = activity, startMs = startMs, elapsedMs = timeMs + 60_000,
            movingMs = timeMs, distM = distM, gainM = gainM, lossM = gainM, maxEleM = null, avgHr = avgHr, maxHr = avgHr?.plus(20),
            skiRuns = 0, downhillM = 0.0, descentM = 0.0, topSpeedMps = 0.0, downhillMs = 0, liftMs = 0, topSpeedAtMs = null,
            maxSpeedMps = 0.0, maxSpeedAtMs = null, minEleM = null, lifts = 0, longestRunM = 0.0, tallestRunM = 0.0,
            bestDistances = emptyMap(), bestClimbs = emptyMap(), zoneMs = List(5) { 0L }, zoneStarts = listOf(100, 120, 140, 160, 180),
            stoppedMps = PaceFilter.STOPPED_MPS, rpe = null,
            farthestM = emptyMap(), bestClimbRateMh = null, climbingHr = null, notes = "", centre = null, timeMs = timeMs,
            outline = outline, efforts = STANDARD_EFFORTS,
        )
}

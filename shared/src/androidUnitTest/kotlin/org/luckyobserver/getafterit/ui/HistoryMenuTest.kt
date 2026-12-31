package org.luckyobserver.getafterit.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.luckyobserver.getafterit.backup.Backup
import org.luckyobserver.getafterit.backup.BackupFolder
import org.luckyobserver.getafterit.backup.BackupPlatform
import org.luckyobserver.getafterit.course.CourseStore
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.deleteRecursively
import org.luckyobserver.getafterit.map.PisteMap
import org.luckyobserver.getafterit.map.TilePlatform
import org.luckyobserver.getafterit.map.TileStore
import org.luckyobserver.getafterit.metrics.PaceFilter
import org.luckyobserver.getafterit.metrics.RunLibrary
import org.luckyobserver.getafterit.metrics.RunRecorder
import org.luckyobserver.getafterit.metrics.RunSummary
import org.luckyobserver.getafterit.metrics.STANDARD_EFFORTS
import org.luckyobserver.getafterit.metrics.Track
import org.luckyobserver.getafterit.metrics.TrackPoint
import org.luckyobserver.getafterit.metrics.analyze
import org.luckyobserver.getafterit.recording.Device
import org.luckyobserver.getafterit.recording.GpsFix
import org.luckyobserver.getafterit.recording.Tracker
import org.luckyobserver.getafterit.settings.Settings
import org.luckyobserver.getafterit.settings.SettingsStore
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class HistoryMenuTest {
    @get:Rule val rule = createComposeRule()

    private val dir = Path(SystemTemporaryDirectory, "history-menu-${Random.nextLong()}").also { SystemFileSystem.createDirectories(it) }
    private val settings = Settings()
    private val now = System.currentTimeMillis()

    @After fun cleanUp() = dir.deleteRecursively()

    @Test fun gpsRunMenuShowsAllActionsAndTriggersCallbacks() {
        val run = summary("Morning run", "Run", now - 3_600_000, distM = 5_000.0)
        val events = mutableListOf<String>()
        rule.setContent {
            AppTheme {
                HistoryScreen(
                    runs = listOf(run),
                    miles = settings.miles,
                    settings = settings,
                    importProblems = null,
                    onImportFolder = {},
                    onShareRun = { events += "share:${it.file}" },
                    onShareImage = { events += "shareImage:${it.file}" },
                    onAttach = { events += "attach:${it.file}" },
                    onTakePhoto = { events += "takePhoto:${it.file}" },
                    onSaveAsRoute = { events += "saveAsRoute:${it.file}" },
                    onChangeActivity = { r, a -> events += "changeActivity:${r.file}:$a" },
                    onDelete = { events += "delete:${it.file}" },
                    onOpen = {},
                    mapPicture = { null },
                )
            }
        }

        fun openMenu() {
            rule.onNode(hasScrollAction()).performScrollToKey(run.file)
            rule.onNodeWithContentDescription("More for ${run.title}").performClick()
        }

        openMenu()
        for (label in listOf("Share GPX", "Share image", "Save as route", "Attach photo or file", "Take photo", "Change activity", "Delete")) {
            rule.onNodeWithText(label).assertIsDisplayed()
        }
        rule.onNodeWithText("Share GPX").performClick()

        openMenu()
        rule.onNodeWithText("Share image").performClick()

        openMenu()
        rule.onNodeWithText("Save as route").performClick()

        openMenu()
        rule.onNodeWithText("Attach photo or file").performClick()

        openMenu()
        rule.onNodeWithText("Take photo").performClick()

        openMenu()
        rule.onNodeWithText("Change activity").performClick()
        rule.onNodeWithText("Walk").performClick()

        openMenu()
        rule.onNodeWithText("Delete").performClick()
        rule.onNodeWithText("Delete").performClick()

        assertEquals(
            listOf(
                "share:${run.file}",
                "shareImage:${run.file}",
                "saveAsRoute:${run.file}",
                "attach:${run.file}",
                "takePhoto:${run.file}",
                "changeActivity:${run.file}:Walk",
                "delete:${run.file}",
            ),
            events,
        )
    }

    @Test fun workoutMenuHidesSaveAsRouteAndChangeActivityWhenOnlyOneWorkoutExists() {
        val workout = summary("Gym", "Workout", now - 3_600_000, distM = 0.0)
        rule.setContent {
            AppTheme {
                HistoryScreen(
                    runs = listOf(workout),
                    miles = settings.miles,
                    settings = settings,
                    importProblems = null,
                    onImportFolder = {},
                    onShareRun = {},
                    onShareImage = {},
                    onAttach = {},
                    onTakePhoto = {},
                    onSaveAsRoute = {},
                    onChangeActivity = { _, _ -> },
                    onDelete = {},
                    onOpen = {},
                    mapPicture = { null },
                )
            }
        }

        rule.onNode(hasScrollAction()).performScrollToKey(workout.file)
        rule.onNodeWithContentDescription("More for ${workout.title}").performClick()

        for (label in listOf("Share GPX", "Share image", "Attach photo or file", "Take photo", "Delete")) {
            rule.onNodeWithText(label).assertIsDisplayed()
        }
        rule.onNodeWithText("Save as route").assertDoesNotExist()
        rule.onNodeWithText("Change activity").assertDoesNotExist()
    }

    @Test fun changeActivityPreservesOpenRunFromHistoryAndUpdatesWhenOpen() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val store = SettingsStore(Path(dir, "settings.json")) {}
            val runs = RunLibrary(Path(dir, "runs"), { listOf(100, 120, 140, 160, 180) }, { PaceFilter.STOPPED_MPS }, { STANDARD_EFFORTS }, {}, {})
            val courses = CourseStore(dir, { _, _ -> }, {})
            val pistes = PisteMap(Path(dir, "pistes"), {}, {})
            val tiles = TileStore(Path(dir, "cache"), fakeTilePlatform(), pistes)
            val backup = Backup(
                object : BackupPlatform {
                    override fun keep(folder: String) = Unit
                    override fun release(folder: String) = Unit
                    override fun open(folder: String): BackupFolder = error("no folder")
                    override fun label(folder: String) = folder
                },
                Path(dir, "backup.json"), dir, store, runs, courses, pistes,
            ) {}
            val jobs = Jobs(scope, fakeJobPlatform(), pistes, runs, backup, Path(dir, "job")) {}
            val tracker = Tracker(fakeDevice(), store, runs, courses, tiles, dir)
            val state = AppState(fakePlatform(), scope, store, runs, courses, pistes, tiles, backup, tracker, emptyList(), jobs)

            val track = Track("Morning run", "Run", listOf((0..20).map { TrackPoint(now - 60_000L + it * 1_000L, 44.0 + it / 40_000.0, -70.0, 3.0, 100.0, 150) }))
            runs.import("morning.gpx", RunRecorder.toGpx(track))
            val saved = runs.all().single()
            assertEquals("Run", saved.activity)
            assertNull(state.openRun)

            state.changeActivity(saved, "Walk")
            withTimeout(10_000) { while (state.history.firstOrNull()?.activity != "Walk") delay(10) }
            assertNull(state.openRun)
            assertEquals("Walk", runs.all().single().activity)

            val updated = state.history.single()
            state.openRun = updated
            state.changeActivity(updated, "Hike")
            withTimeout(10_000) { while (state.history.firstOrNull()?.activity != "Hike") delay(10) }
            assertEquals("Hike", state.openRun?.activity)
            assertEquals("Hike", runs.all().single().activity)
        } finally {
            scope.cancel()
        }
    }

    @Test fun shareImagesLoadsDetailOnDemandAndCapturesCard() {
        val run = summary("Morning run", "Run", now - 3_600_000, distM = 5_000.0)
        val points = List(20) { i -> TrackPoint(run.startMs + i * 5_000L, 40.78 + i * 0.0005, -73.97 + i * 0.0005, 3.0, 30.0 + i, 150) }
        val detail = analyze(Track(run.title, run.activity, listOf(points)), METERS_PER_MILE, run.zoneStarts, PaceFilter.STOPPED_MPS)
        val pistes = PisteMap(Path(dir, "pistes"), {}, {})
        val tiles = TileStore(Path(dir, "tiles"), fakeTilePlatform(), pistes)

        var loadCalls = 0
        var shared: List<Pair<String, ImageBitmap>>? = null
        var dismissed = false
        var rootView: View? = null

        rule.setContent {
            rootView = LocalView.current
            AppTheme {
                Surface(Modifier.fillMaxSize()) {
                    ShareImages(
                        run = run,
                        detail = null,
                        load = {
                            loadCalls++
                            detail
                        },
                        miles = settings.miles,
                        settings = settings,
                        tiles = tiles,
                        pistes = pistes,
                        onShare = { shared = it },
                        onDismiss = { dismissed = true },
                    )
                }
            }
        }

        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("Share image").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(1, loadCalls)
        rule.onNodeWithText("Share image").assertIsDisplayed()
        // Robolectric's test clock doesn't run View.draw between frames; force one draw pass after the offscreen card composes.
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Summary").performClick()
        rule.mainClock.advanceTimeByFrame()
        rule.runOnUiThread {
            rootView!!.draw(Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)))
        }
        rule.mainClock.autoAdvance = true
        rule.waitUntil(timeoutMillis = 10_000) { shared != null && dismissed }

        val images = assertNotNull(shared)
        assertEquals(1, images.size)
        assertEquals("Summary", images.single().first)
        assertEquals(CARD_PX, images.single().second.width)
        assertEquals(CARD_PX, images.single().second.height)
        assertTrue(dismissed)
    }

    private fun summary(title: String, activity: String, startMs: Long, distM: Double) = RunSummary(
        file = "$startMs.gpx", title = title, activity = activity, startMs = startMs, elapsedMs = 1_800_000,
        movingMs = 1_800_000, distM = distM, gainM = 50.0, lossM = 50.0, maxEleM = null, avgHr = 150, maxHr = 170,
        skiRuns = 0, downhillM = 0.0, descentM = 0.0, topSpeedMps = 0.0, downhillMs = 0, liftMs = 0, topSpeedAtMs = null,
        maxSpeedMps = 0.0, maxSpeedAtMs = null, minEleM = null, lifts = 0, longestRunM = 0.0, tallestRunM = 0.0,
        bestDistances = emptyMap(), bestClimbs = emptyMap(), zoneMs = List(5) { 0L }, zoneStarts = listOf(100, 120, 140, 160, 180),
        stoppedMps = PaceFilter.STOPPED_MPS, rpe = null, farthestM = emptyMap(), bestClimbRateMh = null, climbingHr = null,
        notes = "", centre = null, timeMs = 1_800_000, outline = emptyList(), efforts = STANDARD_EFFORTS,
    )

    private fun fakeTilePlatform() = object : TilePlatform {
        override fun download(url: String) = ByteArray(1)
        override fun decode(png: ByteArray) = IntArray(256 * 256) { 0xFFE4E9DF.toInt() }
        override fun renderOffline(z: Int, x: Int, y: Int) = decode(ByteArray(0))
        override fun offlineCovers(z: Int, x: Int, y: Int) = false
        override val offlineVersion = 0
    }

    private fun fakeJobPlatform() = object : JobPlatform {
        override fun openSkiMapBuiltMs() = 0L
        override fun openSkiMapSavedMs(file: String): Long? = null
        override fun openSkiMapKeptBytes() = 0L
        override fun downloadOpenSkiMap(file: String, onBytes: (Long) -> Unit, active: () -> Boolean) = Unit
        override fun importOpenSkiMap(file: String, name: String) = Unit
        override fun skiAreas() = emptyList<org.luckyobserver.getafterit.metrics.SkiArea>()
        override fun keepRunning(busy: Boolean) = Unit
    }

    private fun fakeDevice() = object : Device {
        override val canLocate = false
        override val canRecord = false
        override val canUseBluetooth = false
        override fun elapsedMs() = 0L
        override fun startGps(onFix: (GpsFix) -> Unit) = Unit
        override fun stopGps() = Unit
        override fun lastPlace(): LatLon? = null
        override fun locate(onPlace: (LatLon?) -> Unit) = onPlace(null)
        override val hasBarometer = false
        override fun startBarometer(onAltitudeM: (Double) -> Unit) = Unit
        override fun stopBarometer() = Unit
        override fun startStrap(onBpm: (Int) -> Unit) = Unit
        override fun stopStrap() = Unit
        override fun startForeground() = Unit
        override fun stopForeground() = Unit
        override fun buzz() = Unit
    }

    private fun fakePlatform() = object : Platform {
        override fun missingSetup() = emptyList<SetupItem>()
        override fun pick(what: Pick) = Unit
        override fun share(title: String, files: List<Path>) = Unit
        override fun openFile(file: Path) = Unit
        override fun takePhoto(file: Path) = Unit
        override fun shareImages(title: String, images: List<Pair<String, ImageBitmap>>) = Unit
        @Composable override fun KeepScreenOn() = Unit
        override fun offlineMap(): StoredFile? = null
        override fun offlineTheme(): StoredFile? = null
        override fun clearOfflineTheme() = Unit
        override fun strapName(): String? = null
        override fun canUseBluetooth() = false
        override fun pairStrap() = Unit
        override fun forgetStrap() = Unit
        override val releaseTag: String? = null
        override fun latestReleaseTag() = ""
    }
}

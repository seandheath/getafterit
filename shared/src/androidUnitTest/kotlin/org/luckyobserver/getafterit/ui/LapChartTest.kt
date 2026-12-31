package org.luckyobserver.getafterit.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.luckyobserver.getafterit.deleteRecursively
import org.luckyobserver.getafterit.map.PisteMap
import org.luckyobserver.getafterit.map.TilePlatform
import org.luckyobserver.getafterit.map.TileStore
import org.luckyobserver.getafterit.metrics.ActivityDetail
import org.luckyobserver.getafterit.metrics.PaceFilter
import org.luckyobserver.getafterit.metrics.RunSummary
import org.luckyobserver.getafterit.metrics.STANDARD_EFFORTS
import org.luckyobserver.getafterit.metrics.Track
import org.luckyobserver.getafterit.metrics.TrackPoint
import org.luckyobserver.getafterit.metrics.analyze
import org.luckyobserver.getafterit.settings.Settings
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class LapChartTest {
    @get:Rule val rule = createComposeRule()

    private val dir = Path(SystemTemporaryDirectory, "lap-chart-${Random.nextLong()}").also { SystemFileSystem.createDirectories(it) }
    private val settings = Settings()
    private val startMs = 1_700_000_000_000L

    @After fun cleanUp() = dir.deleteRecursively()

    private fun runDetail(workout: Boolean, lapOffsetsS: List<Int>): Pair<RunSummary, ActivityDetail> {
        val points = List(60) { i ->
            TrackPoint(
                timeMs = startMs + i * 10_000L,
                lat = if (workout) null else 40.78 + i * 0.0003,
                lon = if (workout) null else -73.97 + i * 0.0003,
                speedMps = if (workout) null else 3.2 + (i % 5) * 0.2,
                eleM = if (workout) null else 30.0 + (i % 10) * 2.0,
                hr = 140 + (i % 25),
            )
        }
        val laps = lapOffsetsS.map { startMs + it * 1000L }
        val activity = if (workout) "Workout" else "Run"
        val detail = analyze(Track("Intervals", activity, listOf(points), laps), METERS_PER_MILE, listOf(100, 120, 140, 160, 180), PaceFilter.STOPPED_MPS)
        val summary = RunSummary(
            file = "$startMs.gpx", title = "Intervals", activity = activity, startMs = startMs, elapsedMs = 590_000,
            movingMs = 590_000, distM = detail.samples.last().distM, gainM = 50.0, lossM = 50.0, maxEleM = 48.0, avgHr = 152, maxHr = 165,
            skiRuns = 0, downhillM = 0.0, descentM = 0.0, topSpeedMps = 0.0, downhillMs = 0, liftMs = 0, topSpeedAtMs = null,
            maxSpeedMps = 4.0, maxSpeedAtMs = null, minEleM = 30.0, lifts = 0, longestRunM = 0.0, tallestRunM = 0.0,
            bestDistances = emptyMap(), bestClimbs = emptyMap(), zoneMs = detail.zoneMs.toList(), zoneStarts = detail.zoneStarts,
            stoppedMps = PaceFilter.STOPPED_MPS, rpe = null, farthestM = emptyMap(), bestClimbRateMh = null, climbingHr = null,
            notes = "", centre = null, timeMs = 590_000, outline = emptyList(), efforts = STANDARD_EFFORTS,
        )
        return summary to detail
    }

    private fun drawOnce(view: View) {
        rule.runOnUiThread {
            view.draw(Canvas(Bitmap.createBitmap(411, 891, Bitmap.Config.ARGB_8888)))
        }
    }

    @Test fun activityScreenChartsRenderWithLapsInLightTheme() {
        val (run, detail) = runDetail(workout = false, lapOffsetsS = listOf(120, 240, 250, 360, 480))
        val pistes = PisteMap(Path(dir, "pistes"), {}, {})
        val tiles = TileStore(Path(dir, "tiles"), fakeTilePlatform(), pistes)
        var rootView: View? = null

        rule.setContent {
            rootView = LocalView.current
            AppTheme {
                ActivityScreen(
                    run = run, area = null, records = emptyList(), miles = true, settings = settings, tiles = tiles, pistes = pistes,
                    load = { detail }, mapPicture = { null }, onBack = {}, onShare = {}, onShareImage = {}, onSaveAsRoute = {},
                    onRename = {}, onChangeActivity = {}, onBookmarks = {}, onNotes = {}, onLaps = {}, onRpe = {}, askDistance = false,
                    onDistance = {}, onNoDistance = {}, onDelete = {}, attachments = emptyList(), cover = null, onAttach = {},
                    onTakePhoto = {}, onOpenAttachment = {}, onDetach = {}, onSetCover = {}, snackbar = SnackbarHostState(),
                )
            }
        }
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("Elevation").fetchSemanticsNodes().isNotEmpty()
        }
        drawOnce(rootView!!)
        rule.onNodeWithText("Heart rate").assertExists()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
    fun activityScreenChartsRenderWithWorkoutRoundsInDarkTheme() {
        val (run, detail) = runDetail(workout = true, lapOffsetsS = (1..20).map { it * 25 })
        val pistes = PisteMap(Path(dir, "pistes"), {}, {})
        val tiles = TileStore(Path(dir, "tiles"), fakeTilePlatform(), pistes)
        var rootView: View? = null

        rule.setContent {
            rootView = LocalView.current
            AppTheme {
                ActivityScreen(
                    run = run, area = null, records = emptyList(), miles = true, settings = settings, tiles = tiles, pistes = pistes,
                    load = { detail }, mapPicture = { null }, onBack = {}, onShare = {}, onShareImage = {}, onSaveAsRoute = {},
                    onRename = {}, onChangeActivity = {}, onBookmarks = {}, onNotes = {}, onLaps = {}, onRpe = {}, askDistance = false,
                    onDistance = {}, onNoDistance = {}, onDelete = {}, attachments = emptyList(), cover = null, onAttach = {},
                    onTakePhoto = {}, onOpenAttachment = {}, onDetach = {}, onSetCover = {}, snackbar = SnackbarHostState(),
                )
            }
        }
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("Heart rate").fetchSemanticsNodes().isNotEmpty()
        }
        drawOnce(rootView!!)
    }

    @Test fun shareChartsCardRendersWithGpsLaps() {
        val (gpsRun, gpsDetail) = runDetail(workout = false, lapOffsetsS = listOf(100, 200, 300, 400, 500))
        var rootView: View? = null

        rule.setContent {
            rootView = LocalView.current
            AppTheme {
                Surface(Modifier.fillMaxSize()) {
                    ShareCard(ShareKind.CHARTS, gpsRun, gpsDetail, settings, miles = true, map = null, ends = null, sources = emptyList())
                }
            }
        }
        rule.onNodeWithText("Pace").assertIsDisplayed()
        drawOnce(rootView!!)
    }

    @Test fun shareChartsCardRendersWithDenseWorkoutRounds() {
        val (workoutRun, workoutDetail) = runDetail(workout = true, lapOffsetsS = (1..20).map { it * 25 })
        var rootView: View? = null

        rule.setContent {
            rootView = LocalView.current
            AppTheme {
                Surface(Modifier.fillMaxSize()) {
                    ShareCard(ShareKind.CHARTS, workoutRun, workoutDetail, settings, miles = true, map = null, ends = null, sources = emptyList())
                }
            }
        }
        rule.onNodeWithText("Heart rate").assertIsDisplayed()
        drawOnce(rootView!!)
    }

    private fun fakeTilePlatform() = object : TilePlatform {
        override fun download(url: String) = ByteArray(1)
        override fun decode(png: ByteArray) = IntArray(256 * 256) { 0xFFE4E9DF.toInt() }
        override fun renderOffline(z: Int, x: Int, y: Int) = decode(ByteArray(0))
        override fun offlineCovers(z: Int, x: Int, y: Int) = false
        override val offlineVersion = 0
    }
}

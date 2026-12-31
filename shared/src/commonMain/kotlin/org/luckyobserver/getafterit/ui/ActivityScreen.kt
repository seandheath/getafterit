package org.luckyobserver.getafterit.ui

import kotlinx.io.files.Path as FilePath
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.style.TextAlign
import org.jetbrains.compose.resources.DrawableResource
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.text.font.FontStyle
import org.luckyobserver.getafterit.settings.Kind
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import kotlinx.io.files.SystemFileSystem
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.CancellationException
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.ListItem
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import org.jetbrains.compose.resources.painterResource
import org.luckyobserver.getafterit.resources.Res
import org.luckyobserver.getafterit.resources.ic_arrow_back
import org.luckyobserver.getafterit.resources.ic_delete
import org.luckyobserver.getafterit.resources.ic_downhill_skiing
import org.luckyobserver.getafterit.resources.ic_edit
import org.luckyobserver.getafterit.resources.ic_favorite
import org.luckyobserver.getafterit.resources.ic_landscape
import org.luckyobserver.getafterit.resources.ic_route
import org.luckyobserver.getafterit.resources.ic_speed
import org.luckyobserver.getafterit.resources.ic_timer
import org.luckyobserver.getafterit.resources.ic_trending_down
import org.luckyobserver.getafterit.resources.ic_trending_up
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.luckyobserver.getafterit.map.Line
import org.luckyobserver.getafterit.map.PisteMap
import org.luckyobserver.getafterit.map.TileStore
import org.luckyobserver.getafterit.map.World
import org.luckyobserver.getafterit.map.composeView
import org.luckyobserver.getafterit.map.viewTiles
import org.luckyobserver.getafterit.map.worldPixel
import org.luckyobserver.getafterit.metrics.ActivityDetail
import org.luckyobserver.getafterit.metrics.Bookmark
import org.luckyobserver.getafterit.metrics.BookmarkAt
import org.luckyobserver.getafterit.metrics.RunSummary
import org.luckyobserver.getafterit.metrics.Sample
import org.luckyobserver.getafterit.metrics.CLIMB_RATE_MINUTES
import org.luckyobserver.getafterit.metrics.RecordOf
import org.luckyobserver.getafterit.metrics.SetRecord
import org.luckyobserver.getafterit.metrics.SkiLift
import org.luckyobserver.getafterit.metrics.hrBetween
import org.luckyobserver.getafterit.metrics.TimerRecord
import org.luckyobserver.getafterit.settings.TimerMode
import org.luckyobserver.getafterit.metrics.SkiRun
import org.luckyobserver.getafterit.metrics.TrackPoint
import org.luckyobserver.getafterit.settings.ACTIVITY_PALETTE
import org.luckyobserver.getafterit.settings.Settings
import org.luckyobserver.getafterit.settings.ActivitySection
import org.luckyobserver.getafterit.settings.SummaryStat
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import org.luckyobserver.getafterit.Alerts

private const val MAP_ASPECT = 1.5f
// The shared picture: square, CARD_PX across, laid out as CARD_DP so its text sizes don't follow the phone's.
internal const val CARD_PX = 1080
internal const val CARD_DP = 400
internal const val CARD_DENSITY = CARD_PX.toFloat() / CARD_DP
// The summary picture's map, and the part of it the route is fitted to, clear of the fade below.
internal const val SHARE_MAP_PX = 459
internal const val SHARE_MAP_FIT_PX = 378
private const val TRACK_RGB = 0x0060FF
// A ski day: lifts and the walks between runs thin and grey, each run in its own color.
private const val LIFT_RGB = 0x707070
private val RUN_COLORS = ACTIVITY_PALETTE.filter { it != ACTIVITY_PALETTE.last() }
// Charts draw at most this many points; more only blurs at phone widths.
private const val CHART_POINTS = 400
private val BOOKMARK_COLOR = Color(0xFF8E24AA)

/**
 * One activity: map, totals, charts sharing a scrub cursor with the map, splits, climbs, heart rate zones and pauses;
 * for skiing, its runs instead of splits and climbs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityScreen(
    run: RunSummary,
    /** A ski day's area, as Stats names it. */
    area: String?,
    /** The records it set when it was done. */
    records: List<SetRecord>,
    miles: Boolean,
    /** For the activity's name, whether it's a workout and whether it shows speed. */
    settings: Settings,
    tiles: TileStore,
    pistes: PisteMap,
    load: suspend () -> ActivityDetail,
    /** Its map picture, drawn the first time and saved; null without positions. */
    mapPicture: suspend () -> ImageBitmap?,
    onBack: () -> Unit,
    onShare: () -> Unit,
    /** Offers the picture of the activity that [ShareCard] draws. */
    onShareImage: (ActivityDetail?) -> Unit,
    onSaveAsRoute: () -> Unit,
    onRename: (String) -> Unit,
    /** Records it as another activity of the same kind, by id. */
    onChangeActivity: (String) -> Unit,
    /** Replaces its bookmarks. */
    onBookmarks: suspend (List<Bookmark>) -> Unit,
    onNotes: suspend (String) -> Unit,
    /** Sets when each lap after the first started. */
    onLaps: suspend (List<Long>) -> Unit,
    onRpe: (Int?) -> Unit,
    /** Asks for the distance at once, as a workout that asks for it does when it stops. */
    askDistance: Boolean,
    /** Sets the distance a workout covered, in m; null takes it away. */
    onDistance: (Double?) -> Unit,
    onNoDistance: () -> Unit,
    onDelete: () -> Unit,
    /** The files attached to it, and the photo shown in place of the map, if one is chosen. */
    attachments: List<FilePath>,
    cover: FilePath?,
    onAttach: () -> Unit,
    onTakePhoto: () -> Unit,
    onOpenAttachment: (FilePath) -> Unit,
    onDetach: (String) -> Unit,
    /** Shows the attachment of this name in place of the map, or the map when null. */
    onSetCover: (String?) -> Unit,
    snackbar: SnackbarHostState,
) {
    var reloads by remember { mutableIntStateOf(0) }  // counts note edits, so the detail is read again after each
    val detail by produceState<ActivityDetail?>(null, run.file, reloads) { value = load() }
    var editing by remember { mutableStateOf<BookmarkAt?>(null) }
    val scope = rememberCoroutineScope { Alerts.handler }
    var cursor by remember(run.file) { mutableStateOf<Int?>(null) }  // index into the samples, from the charts
    var renaming by remember { mutableStateOf(false) }
    var changing by remember { mutableStateOf(false) }
    var editingNotes by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    BackHandler(onBack = onBack)
    var shownRun by remember(run.file) { mutableStateOf<SkiRun?>(null) }
    val workout = settings.isWorkout(run.activity)
    val ski = settings.isSki(run.activity)
    val rate: (Int?) -> String = { p -> formatPace(p, miles) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = { IconButton(onClick = onBack) { Icon(painterResource(Res.drawable.ic_arrow_back), "Back") } },
                actions = {
                    OverflowMenu(
                        "More",
                        activityMenuItems(
                            run = run,
                            settings = settings,
                            onShare = onShare,
                            onShareImage = { onShareImage(detail) },
                            onSaveAsRoute = onSaveAsRoute,
                            onAttach = onAttach,
                            onTakePhoto = onTakePhoto,
                            onChangeActivity = { changing = true },
                        ),
                    )
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
            val splitM = if (miles) METERS_PER_MILE else 1000.0
            // A workout records where it was done, so its map is that spot; one recorded on the watch
            // alone has no position, and no map.
            val hasMap = detail?.samples?.any { it.point.position != null } != false
            var showMap by remember(cover) { mutableStateOf(cover == null) }
            val mapImage by produceState<ImageBitmap?>(null, run.file) { value = mapPicture() }
            val coverImage by produceState<ImageBitmap?>(null, cover) { value = cover?.let { withContext(Dispatchers.IO) { decodeImage(it, COVER_PX) } } }
            if (hasMap || cover != null) {
                Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().aspectRatio(MAP_ASPECT)
                    .clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                    val image = coverImage
                    if (!showMap && image != null) {
                        Image(image, cover!!.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    } else {
                        detail?.let { d ->
                            if (hasMap) ActivityMap(d, mapImage, splitM.takeIf { !ski && !workout }, ski, shownRun, cursor?.let { d.samples[it] }, topAt(run, ski, d),
                                settings, tiles, pistes, Modifier.fillMaxSize())
                        }
                    }
                    if (cover != null && hasMap) {
                        FilledTonalButton(onClick = { showMap = !showMap }, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                            Text(if (showMap) "Photo" else "Map")
                        }
                    }
                }
            }
            // Any activity's distance can be corrected, and a workout's entered, as on a treadmill.
            val entersDistance = !workout || settings.asksDistance(run.activity) || run.distM > 0
            var entering by remember(askDistance) { mutableStateOf(askDistance) }
            if (entering) {
                DistanceDialog(run.distM, miles, onDismiss = { entering = false; onNoDistance() }) {
                    entering = false
                    onDistance(it)
                }
            }
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(run.title, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
                Text(
                    listOfNotNull(formatDateTime(run.startMs, full = true), settings.nameOf(run.activity), area).filter { it.isNotEmpty() }.joinToString(" · "),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { renaming = true }, modifier = Modifier.weight(1f)) {
                        Icon(painterResource(Res.drawable.ic_edit), null, Modifier.size(18.dp))
                        Text("Rename", Modifier.padding(start = 6.dp))
                    }
                    if (entersDistance) FilledTonalButton(onClick = { entering = true }, modifier = Modifier.weight(1f)) {
                        Icon(painterResource(Res.drawable.ic_route), null, Modifier.size(18.dp))
                        Text("Distance", Modifier.padding(start = 6.dp))
                    }
                }
            }
            val summary = settings.summaryOf(run.activity)
            SummaryGrid(run, if (workout && entersDistance && SummaryStat.DISTANCE !in summary) summary + SummaryStat.DISTANCE else summary, miles,
                onDistance = { entering = true }.takeIf { entersDistance }) {
                detail?.let { d -> topAt(run, ski, d)?.let { cursor = d.samples.indexOf(it) } }
            }
            val d = detail
            // Sections in the activity's order; those from the track wait for it to load, under one spinner.
            if (d == null) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(32.dp))
            for (section in settings.sectionsOf(run.activity)) when (section) {
                ActivitySection.RECORDS -> if (records.isNotEmpty()) Records(records, miles)
                ActivitySection.CLIMBING -> if (settings.effortsOf(run.activity).climbsM.isNotEmpty()) Climbing(run, miles)
                ActivitySection.EFFORT -> if (workout) {
                    var rating by remember { mutableStateOf(false) }
                    ListItem(
                        overlineContent = { Text("Effort") },
                        headlineContent = { Text(run.rpe?.let { "$it of 10" } ?: "Tap to rate how hard it felt") },
                        modifier = Modifier.clickable { rating = true },
                    )
                    if (rating) {
                        ChoiceDialog("Effort", listOf("Not rated") + (1..10).map { "$it of 10" }, run.rpe ?: 0, onDismiss = { rating = false }) {
                            rating = false
                            onRpe(it.takeIf { it > 0 })
                        }
                    }
                }
                ActivitySection.ATTACHMENTS -> if (attachments.isNotEmpty()) Attachments(attachments, cover, onOpenAttachment, onDetach, onSetCover)
                else -> if (d != null) when (section) {
                    ActivitySection.NOTES -> ListItem(
                        overlineContent = { Text("Notes") },
                        headlineContent = { Text(d.notes.ifEmpty { "Tap to add notes" }) },
                        modifier = Modifier.clickable { editingNotes = true },
                    )
                    ActivitySection.CHARTS -> {
                        val summary = settings.summaryOf(run.activity)
                        // Speed first where the summary shows speed ahead of pace, as on a bike or a ski day.
                        val speedFirst = summary.indexOf(SummaryStat.AVG_PACE).let { pace ->
                            pace < 0 || summary.indexOfFirst { it == SummaryStat.AVG_SPEED || it == SummaryStat.MAX_SPEED }.let { it in 0..<pace }
                        }
                        Charts(d, run, workout, miles, speedFirst, rate, shownRun?.let { d.skiRuns.indexOf(it) }, cursor) { cursor = it }
                    }
                    ActivitySection.BOOKMARKS -> Bookmarks(d.bookmarks, workout, miles, cursor?.let { d.samples[it].point.timeMs }, onEdit = {
                        cursor = d.samples.indexOf(it.at)
                        editing = it
                    }) { marks ->
                        scope.launch {
                            onBookmarks(marks)
                            reloads++
                        }
                    }
                    ActivitySection.RUNS -> if (ski) {
                        if (d.skiRuns.isNotEmpty()) SkiRuns(d.skiRuns, d.samples.map { it.point }, miles, shownRun) { shownRun = it.takeIf { it != shownRun } }
                        if (d.skiLifts.isNotEmpty()) Lifts(d.skiLifts, run.elapsedMs, miles)
                    }
                    ActivitySection.LAPS -> if (!ski) {
                        d.timer?.let { TimerRounds(it) }
                        if (d.timer == null) Laps(d, workout, miles, rate, cursor?.let { d.samples[it].point.timeMs }) { laps ->
                            scope.launch {
                                onLaps(laps)
                                reloads++
                            }
                        }
                    }
                    ActivitySection.SPLITS -> if (!ski && !workout && d.splits.isNotEmpty()) Splits(d, miles, rate)
                    ActivitySection.CLIMBS -> if (!ski && d.climbs.isNotEmpty()) Climbs(d, miles) { cursor = d.samples.indexOf(it) }
                    ActivitySection.ZONES -> if (d.zoneMs.any { it > 0 }) Zones(d.zoneMs, d.zoneStarts)
                    ActivitySection.PAUSES -> if (d.pauses.isNotEmpty()) Pauses(d, miles) { cursor = d.samples.indexOf(it) }
                }
            }
            OutlinedButton(
                onClick = { deleting = true },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            ) {
                Icon(painterResource(Res.drawable.ic_delete), null, Modifier.size(18.dp))
                Text("Delete activity", Modifier.padding(start = 6.dp))
            }
        }
    }
    if (changing) ChangeActivityDialog(run, settings, onDismiss = { changing = false }, onChange = onChangeActivity)
    editing?.let { b ->
        NoteDialog("Bookmark note", b.bookmark.note, onDismiss = { editing = null }) { note ->
            editing = null
            scope.launch {
                onBookmarks(detail!!.bookmarks.map { if (it == b) it.bookmark.copy(note = note) else it.bookmark })
                reloads++
            }
        }
    }
    if (editingNotes) {
        NoteDialog("Notes", detail?.notes.orEmpty(), onDismiss = { editingNotes = false }) { notes ->
            editingNotes = false
            scope.launch {
                onNotes(notes)
                reloads++
            }
        }
    }
    if (deleting) DeleteDialog(run, onDismiss = { deleting = false }, onDelete = onDelete)
    if (renaming) {
        RenameDialog("Rename activity", run.title, taken = emptyList(), onDismiss = { renaming = false }) {
            onRename(it)
            renaming = false
        }
    }
}

internal fun summaryIcon(stat: SummaryStat) = when (stat) {
    SummaryStat.DISTANCE -> Res.drawable.ic_route
    SummaryStat.MOVING_TIME, SummaryStat.TIME, SummaryStat.ELAPSED, SummaryStat.STOPPED, SummaryStat.ON_RUNS, SummaryStat.ON_LIFTS -> Res.drawable.ic_timer
    SummaryStat.AVG_PACE, SummaryStat.AVG_SPEED, SummaryStat.AVG_SPEED_STOPS, SummaryStat.MAX_SPEED, SummaryStat.TOP_SPEED, SummaryStat.RUN_SPEED -> Res.drawable.ic_speed
    SummaryStat.CLIMB -> Res.drawable.ic_trending_up
    SummaryStat.DESCENT, SummaryStat.VERTICAL, SummaryStat.DOWNHILL -> Res.drawable.ic_trending_down
    SummaryStat.MAX_ELEVATION, SummaryStat.MIN_ELEVATION -> Res.drawable.ic_landscape
    SummaryStat.AVG_HR, SummaryStat.MAX_HR -> Res.drawable.ic_favorite
    SummaryStat.RUNS, SummaryStat.LIFTS -> Res.drawable.ic_downhill_skiing
}

/**
 * The summary as the recording screen lays its stats out: the first big and centred, the rest in a ruled grid of two
 * columns, units in the labels. Tapping the distance changes it; tapping the top speed shows where it was.
 */
@Composable
private fun SummaryGrid(run: RunSummary, stats: List<SummaryStat>, miles: Boolean, onDistance: (() -> Unit)?, onTopSpeed: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    @Composable fun Cell(stat: SummaryStat, style: TextStyle, labelStyle: TextStyle, modifier: Modifier) {
        val (number, unit) = splitUnit(summaryValue(stat, run, miles))
        val tap = when {
            stat == SummaryStat.DISTANCE && onDistance != null -> Modifier.clickable(onClick = onDistance)
            stat == SummaryStat.TOP_SPEED || stat == SummaryStat.MAX_SPEED -> Modifier.clickable(onClick = onTopSpeed)
            else -> Modifier
        }
        Column(modifier.then(tap), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(summaryIcon(stat)), null, tint = colors.onSurfaceVariant,
                    modifier = Modifier.padding(end = 6.dp).size(with(LocalDensity.current) { labelStyle.fontSize.toDp() * 1.2f }))
                Text(if (unit == null) stat.label else "${stat.label} ($unit)", style = labelStyle, color = colors.onSurfaceVariant)
            }
            if (stat == SummaryStat.DISTANCE && run.distM <= 0 && onDistance != null) {
                Text("Tap to add", style = MaterialTheme.typography.titleLarge, color = colors.primary, modifier = Modifier.padding(vertical = 8.dp))
            } else {
                Text(number, style = style, maxLines = 1, autoSize = TextAutoSize.StepBased(maxFontSize = style.fontSize))
            }
        }
    }
    Column(Modifier.padding(horizontal = 16.dp)) {
        val big = MaterialTheme.typography.displayLarge
        Cell(stats.first(), big.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"), MaterialTheme.typography.titleMedium,
            Modifier.fillMaxWidth().padding(vertical = 12.dp))
        val number = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
        for (pair in stats.drop(1).chunked(2)) {
            HorizontalDivider(color = colors.outlineVariant)
            Row(Modifier.height(IntrinsicSize.Min)) {
                pair.forEachIndexed { i, stat ->
                    if (i == 1) VerticalDivider(color = colors.outlineVariant)
                    Cell(stat, number, MaterialTheme.typography.labelLarge, Modifier.weight(1f).padding(vertical = 10.dp))
                }
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
    }
}

/** Asks for a distance in miles or km; blank takes it away. */
@Composable
private fun DistanceDialog(fromM: Double, miles: Boolean, onDismiss: () -> Unit, onSave: (Double?) -> Unit) {
    val unitM = if (miles) METERS_PER_MILE else 1000.0
    var text by remember { mutableStateOf(if (fromM > 0) ((fromM / unitM * 100).roundToInt() / 100.0).toString() else "") }
    val value = text.trim().toDoubleOrNull()?.takeIf { it > 0 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Distance") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(if (miles) "Miles" else "Kilometres") },
                singleLine = true,
                isError = text.isNotBlank() && value == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        },
        confirmButton = {
            TextButton(enabled = text.isBlank() || value != null, onClick = { onSave(value?.times(unitM)) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Each record the activity set, as "Fastest 5 km: 24:10". */
@Composable
private fun Records(records: List<SetRecord>, miles: Boolean) {
    Heading("Records")
    for (r in records) {
        val (what, value) = when (r.of) {
            RecordOf.DISTANCE_TIME -> "Fastest ${distanceLabel(r.target).replaceFirstChar { it.lowercase() }}" to formatDuration(r.value.toLong() / 1000)
            RecordOf.CLIMB_TIME -> "Fastest ${formatElevation(r.target.toLong(), miles)} climb" to formatDuration(r.value.toLong() / 1000)
            RecordOf.FARTHEST -> "Farthest in ${formatMinutes(r.target)}" to formatDistance(r.value, miles)
            RecordOf.DISTANCE -> "Longest" to formatDistance(r.value, miles)
            RecordOf.CLIMB -> "Most climb" to "+" + formatElevation(r.value.roundToLong(), miles)
            RecordOf.MOVING_TIME -> "Longest time" to formatDuration(r.value.toLong() / 1000)
            RecordOf.TOP_SPEED -> "Top speed" to formatSpeedMps(r.value, miles)
            RecordOf.VERTICAL -> "Most vertical" to formatElevation(r.value.roundToLong(), miles)
            RecordOf.RUNS -> "Most runs" to "${r.value.toInt()}"
            RecordOf.LONGEST_RUN -> "Longest run" to formatDistance(r.value, miles)
            RecordOf.TALLEST_RUN -> "Tallest run" to formatElevation(r.value.roundToLong(), miles)
            RecordOf.PEAK_ALTITUDE -> "Peak altitude" to formatElevation(r.value.roundToLong(), miles)
            RecordOf.WORKOUT_TIME -> "Longest workout" to formatDuration(r.value.toLong() / 1000)
            RecordOf.AVG_HR -> "Highest average HR" to "${r.value.toInt()} bpm"
        }
        ListItem(headlineContent = { Text(what) }, trailingContent = { Text(value, style = MaterialTheme.typography.titleMedium) })
    }
}

/** A hike's best climb rate held for [CLIMB_RATE_MINUTES] minutes and its heart rate while climbing. */
@Composable
private fun Climbing(run: RunSummary, miles: Boolean) {
    if (run.bestClimbRateMh == null && run.climbingHr == null) return
    Heading("Climbing")
    run.bestClimbRateMh?.let {
        ListItem(
            headlineContent = { Text("Best climb rate") },
            supportingContent = { Text("Held for $CLIMB_RATE_MINUTES minutes") },
            trailingContent = { Text("${formatElevation(it.roundToLong(), miles)}/h", style = MaterialTheme.typography.titleMedium) },
        )
    }
    run.climbingHr?.let {
        ListItem(headlineContent = { Text("Average HR climbing") }, trailingContent = { Text("$it bpm", style = MaterialTheme.typography.titleMedium) })
    }
}

/** How [stat] reads for [run], as its summary and History show it. */
internal fun summaryValue(stat: SummaryStat, run: RunSummary, miles: Boolean): String {
    fun speed(m: Double, ms: Long) = if (ms > 0) formatSpeedMps(m * 1000 / ms, miles) else "--"
    fun ele(m: Double?) = m?.let { formatElevation(it.roundToLong(), miles) } ?: "--"
    return when (stat) {
        SummaryStat.DISTANCE -> formatDistance(run.distM, miles)
        SummaryStat.MOVING_TIME -> formatDuration(run.movingMs / 1000)
        SummaryStat.TIME -> formatDuration(run.timeMs / 1000)
        SummaryStat.ELAPSED -> formatDuration(run.elapsedMs / 1000)
        SummaryStat.STOPPED -> formatDuration((run.elapsedMs - run.movingMs) / 1000)
        SummaryStat.AVG_PACE -> formatPace(if (run.distM > 0) (run.movingMs / run.distM).roundToInt() else null, miles)
        SummaryStat.AVG_SPEED -> speed(run.distM, run.movingMs)
        SummaryStat.AVG_SPEED_STOPS -> speed(run.distM, run.elapsedMs)
        SummaryStat.MAX_SPEED -> formatSpeedMps(run.maxSpeedMps, miles)
        SummaryStat.CLIMB -> "+" + formatElevation(run.gainM.roundToLong(), miles)
        SummaryStat.DESCENT -> "-" + formatElevation(run.lossM.roundToLong(), miles)
        SummaryStat.MAX_ELEVATION -> ele(run.maxEleM)
        SummaryStat.MIN_ELEVATION -> ele(run.minEleM)
        SummaryStat.AVG_HR -> run.avgHr?.toString() ?: "--"
        SummaryStat.MAX_HR -> run.maxHr?.toString() ?: "--"
        SummaryStat.RUNS -> "${run.skiRuns}"
        SummaryStat.VERTICAL -> formatElevation(run.descentM.roundToLong(), miles)
        SummaryStat.DOWNHILL -> formatDistance(run.downhillM, miles)
        SummaryStat.TOP_SPEED -> formatSpeedMps(run.topSpeedMps, miles)
        SummaryStat.RUN_SPEED -> speed(run.downhillM, run.downhillMs)
        SummaryStat.ON_RUNS -> formatDuration(run.downhillMs / 1000)
        SummaryStat.ON_LIFTS -> formatDuration(run.liftMs / 1000)
        SummaryStat.LIFTS -> "${run.lifts}"
    }
}

/** The pictures Share image offers: the totals over the map, the charts, and the laps or rounds. */
internal enum class ShareKind(val label: String) { SUMMARY("Summary"), CHARTS("Charts"), LAPS("Laps") }

/** The kinds of picture [d] has something for. */
internal fun shareKinds(d: ActivityDetail): List<ShareKind> = buildList {
    add(ShareKind.SUMMARY)
    if (d.samples.any { it.point.hr != null || it.point.eleM != null || it.paceSKm != null }) add(ShareKind.CHARTS)
    if (lapTimesMs(d).size > 1) add(ShareKind.LAPS)
}

/** The rounds a workout timer recorded, else the laps: each one's time. */
private fun lapTimesMs(d: ActivityDetail): List<Long> = d.timer?.roundWorkMs ?: d.laps.map { it.movingMs }

private val CARD_BG = Color(0xFF111111)
private val CARD_MUTED = Color.White.copy(alpha = 0.7f)

/**
 * The shared picture of [kind], white on near black in the activity's colour: the name, date and notes, then the totals
 * over [map] (a workout's rounds or laps in place of a map), the charts, or the laps.
 */
@Composable
internal fun ShareCard(
    kind: ShareKind, run: RunSummary, d: ActivityDetail, settings: Settings, miles: Boolean, map: MapPicture?,
    ends: Pair<TrackPoint, TrackPoint>?, sources: List<MapSource>,
) {
    val accent = Color(settings.colorOf(run.activity))
    val workout = settings.kindOf(run.activity) == Kind.WORKOUT
    // The first four of the activity's summary, as set in Settings.
    val stats = settings.summaryOf(run.activity).take(4)
    Column(Modifier.size(CARD_DP.dp).background(CARD_BG)) {
        if (kind == ShareKind.SUMMARY && map != null) Box(Modifier.fillMaxWidth().height((SHARE_MAP_PX / CARD_DENSITY).dp)) {
            Image(remember(map) { imageOf(map.argb, map.view.width, map.view.height) }, null, Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize()) {
                if (ends != null) for ((p, fill) in listOf(ends.first to Color(0xFF2E7D32), ends.second to Color(0xFFC62828))) {
                    val c = map.view.at(p) ?: continue
                    drawCircle(Color.White, 8.dp.toPx(), c)
                    drawCircle(fill, 6.dp.toPx(), c)
                }
            }
            // A short fade into the card, below the route, which the map keeps clear of it.
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(36.dp).background(Brush.verticalGradient(listOf(Color.Transparent, CARD_BG))))
            // A picture can't link, so each credit carries its licence or where to read it.
            Text(sources.joinToString(" · ") { "${it.credit} ${it.licence}" }, fontSize = 7.sp, color = Color.Black,
                modifier = Modifier.align(Alignment.TopEnd).background(Color.White.copy(alpha = 0.7f)).padding(horizontal = 4.dp, vertical = 1.dp))
        }
        Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
            Text(run.title, lineHeight = 28.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 24.sp))
            Text(listOf(formatDateTime(run.startMs, full = true), settings.nameOf(run.activity)).filter { it.isNotEmpty() }.joinToString(" · "),
                fontSize = 12.sp, lineHeight = 16.sp, color = CARD_MUTED)
            if (d.notes.isNotBlank()) Text(d.notes.trim(), fontSize = 13.sp, lineHeight = 17.sp, fontStyle = FontStyle.Italic, color = Color.White.copy(alpha = 0.85f),
                maxLines = if (kind == ShareKind.SUMMARY && map != null) 1 else 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(10.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (kind) {
                    ShareKind.SUMMARY -> ShareSummary(run, d, stats, miles, accent, big = map == null)
                    ShareKind.CHARTS -> ShareCharts(run, d, stats, miles, workout, accent)
                    ShareKind.LAPS -> ShareLaps(d, miles, workout, accent)
                }
            }
            Text("Get After It", fontSize = 10.sp, lineHeight = 12.sp, color = CARD_MUTED, modifier = Modifier.align(Alignment.End).padding(top = 2.dp))
        }
    }
}

/**
 * The pictures to share, each shown small: a tap on one shares it; a long press starts picking several, which a tap
 * then adds or takes away, to share together.
 */
@Composable
private fun ShareDialog(kinds: List<ShareKind>, onDismiss: () -> Unit, onShare: (List<ShareKind>) -> Unit, card: @Composable (ShareKind) -> Unit) {
    var picked by remember { mutableStateOf(emptyList<ShareKind>()) }
    fun toggle(kind: ShareKind) {
        picked = if (kind in picked) picked - kind else kinds.filter { it in picked || it == kind }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (picked.isEmpty()) "Share image" else "${picked.size} picked") },
        text = {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (kind in kinds) Column(
                    Modifier.combinedClickable(onLongClick = { toggle(kind) }) { if (picked.isEmpty()) onShare(listOf(kind)) else toggle(kind) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // The picture laid out at its own size, shrunk to fit.
                    val shown = 200.dp
                    val ring = if (kind in picked) Modifier.border(4.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium) else Modifier
                    Box(Modifier.size(shown).then(ring).clip(MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) {
                        Box(Modifier.requiredSize(CARD_DP.dp).graphicsLayer { scaleX = shown / CARD_DP.dp; scaleY = shown / CARD_DP.dp }) { card(kind) }
                    }
                    Text(kind.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                }
            }
        },
        confirmButton = { if (picked.isNotEmpty()) TextButton(onClick = { onShare(picked) }) { Text("Share ${picked.size}") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A total with its icon and label above it, at most [size] sp, smaller to fit its width. */
@Composable
private fun ShareStat(stat: SummaryStat, run: RunSummary, miles: Boolean, accent: Color, size: Int, modifier: Modifier = Modifier) = Column(modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(painterResource(summaryIcon(stat)), null, tint = accent, modifier = Modifier.size(14.dp))
        Text(stat.label, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, color = CARD_MUTED, maxLines = 1)
    }
    Text(summaryValue(stat, run, miles), lineHeight = (size + 2).sp, fontWeight = FontWeight.Bold, color = Color.White,
        maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = size.sp))
}

/** The totals two by two under a map; without one, big in a row, with a workout's rounds or laps under them. */
@Composable
private fun ShareSummary(run: RunSummary, d: ActivityDetail, stats: List<SummaryStat>, miles: Boolean, accent: Color, big: Boolean) {
    if (!big) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (row in stats.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                for (stat in row) ShareStat(stat, run, miles, accent, 24, Modifier.weight(1f))
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        return
    }
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            for (stat in stats) ShareStat(stat, run, miles, accent, 36, Modifier.weight(1f))
        }
        val times = lapTimesMs(d)
        if (times.size > 1) {
            Text(if (d.timer != null) "Rounds" else "Laps", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = CARD_MUTED,
                modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
            // Four to a row, numbered, as many as fit.
            for (row in times.withIndex().toList().take(16).chunked(4)) Row(Modifier.padding(vertical = 3.dp)) {
                for ((i, ms) in row) Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom) {
                    Text("${i + 1}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = accent, modifier = Modifier.width(20.dp))
                    Text(formatDuration(ms / 1000), fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, softWrap = false,
                        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 18.sp))
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
            if (times.size > 16) Text("and ${times.size - 16} more", fontSize = 12.sp, color = CARD_MUTED)
        }
    }
}

/** The totals in a row, then a chart each for pace, elevation and heart rate, as the activity has them. */
@Composable
private fun ShareCharts(run: RunSummary, d: ActivityDetail, stats: List<SummaryStat>, miles: Boolean, workout: Boolean, accent: Color) = Column {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (stat in stats) ShareStat(stat, run, miles, accent, 18, Modifier.weight(1f))
    }
    val samples = d.samples
    val xs = samples.map { (it.point.timeMs - samples.first().point.timeMs).toDouble() }
    val laps = lapMarkers(samples, d.lapTimes, overTime = true, timeScale = 1.0)
    val charts = buildList {
        if (!workout) {
            val pace = samples.map { it.paceSKm?.toDouble()?.takeIf { p -> p > 0 } }
            val avgPace = if (run.distM > 0) run.movingMs / run.distM else null
            add(ShareSeries("Pace", Res.drawable.ic_speed, pace, avgPace) { formatPace(it.roundToInt(), miles) })
            val ele = samples.map { it.point.eleM }
            add(ShareSeries("Elevation", Res.drawable.ic_landscape, ele, ele.filterNotNull().average()) { formatElevation(it.roundToLong(), miles) })
        }
        add(ShareSeries("Heart rate", Res.drawable.ic_favorite, samples.map { it.point.hr?.toDouble() }, run.avgHr?.toDouble()) { "${it.roundToInt()} bpm" })
    }.filter { c -> c.ys.any { it != null } }
    for (c in charts) {
        ShareChart(c, xs, laps, invert = c.title == "Pace", if (c.title == "Heart rate") Color(0xFFFF5252) else accent, times = c == charts.last(),
            Modifier.weight(1f).padding(top = 10.dp))
    }
}

/** A chart's values, one per sample, and their [average], which the activity's own total gives where it has one. */
private class ShareSeries(val title: String, val icon: DrawableResource, val ys: List<Double?>, val average: Double?, val format: (Double) -> String)

/**
 * A filled line of [series] over [xs], ms from the start, its range beside the title, a dashed line at its average and
 * its peak labelled; faint lines mark round minutes, which [times] labels below. [invert] puts low values (a fast pace)
 * at the top, where the peak is the lowest.
 */
@Composable
private fun ShareChart(series: ShareSeries, xs: List<Double>, laps: List<Pair<Double, Int>>, invert: Boolean, color: Color, times: Boolean, modifier: Modifier) = Column(modifier) {
    val ys = series.ys
    val format = series.format
    val values = ys.filterNotNull().sorted()
    // Pace near a stop runs off toward an hour a km; the slowest 5% would flatten the rest.
    val low = values.first()
    val high = if (invert) values[(values.size * 0.95).toInt().coerceAtMost(values.size - 1)] else values.last()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(painterResource(series.icon), null, tint = color, modifier = Modifier.size(14.dp))
        Text(series.title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = CARD_MUTED)
        Spacer(Modifier.weight(1f))
        Text(if (invert) "${format(high)} – ${format(low)}" else "${format(low)} – ${format(high)}", fontSize = 12.sp, color = CARD_MUTED)
    }
    val measurer = rememberTextMeasurer()
    val peakIndex = peakIndex(ys, invert)
    val peakText = measurer.measure(format(ys[peakIndex]!!), TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White))
    val averageText = series.average?.let { measurer.measure(format(it), TextStyle(fontSize = 10.sp, color = Color.White.copy(alpha = 0.8f))) }
    val span = xs.last().takeIf { it > 0 } ?: 1.0
    val marks = roundMarks(span, MINUTE_STEPS.map { it * 60_000.0 })
    val markStyle = TextStyle(fontSize = 9.sp, color = Color.White.copy(alpha = 0.45f))
    val markTexts = if (times) marks.map { measurer.measure(formatDuration((it / 1000).toLong()), markStyle) } else emptyList()
    val lapStyle = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.75f))
    val lapTexts = laps.map { (x, n) -> x to measurer.measure("$n", lapStyle) }
    Canvas(Modifier.fillMaxWidth().weight(1f).padding(top = 4.dp)) {
        val range = (high - low).takeIf { it > 0 } ?: 1.0
        // The peak is always at the top, so the line starts below room for its label; the times go under it.
        val top = peakText.size.height + 4.dp.toPx()
        val bottom = size.height - (markTexts.firstOrNull()?.let { it.size.height + 2.dp.toPx() } ?: 0f)
        fun y(v: Double): Float {
            val f = ((v.coerceIn(low, high) - low) / range).toFloat()
            return top + (bottom - top) * (if (invert) f else 1 - f)
        }
        fun x(i: Int) = (xs[i] / span * size.width).toFloat()
        val lapCanvas = lapTexts.map { (lx, label) -> (lx / span * size.width).toFloat() to label }
        drawMarks(marks.map { (it / span * size.width).toFloat() }, markTexts, top, bottom, Color.White.copy(alpha = 0.08f))
        drawLapLines(lapCanvas.map { it.first }, top, bottom, Color.White.copy(alpha = 0.3f))
        val line = Path()
        var started = false
        for (i in xs.indices) {
            val v = ys[i] ?: continue
            if (!started) line.moveTo(x(i), y(v)) else line.lineTo(x(i), y(v))
            started = true
        }
        val area = Path().apply {
            addPath(line)
            lineTo(size.width, bottom)
            lineTo(0f, bottom)
            close()
        }
        drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.45f), color.copy(alpha = 0.05f))))
        drawPath(line, color, style = Stroke(2.dp.toPx()))
        drawLapLabels(lapCanvas, top, CARD_BG)
        drawAverageAndPeak(series.average?.let(::y), averageText, Color.White.copy(alpha = 0.7f), CARD_BG, Offset(x(peakIndex), y(ys[peakIndex]!!)),
            peakText, Color.White)
    }
}

private val MINUTE_STEPS = listOf(1, 2, 5, 10, 15, 20, 30, 60, 120, 240)

/** Round points along [span], every first of [steps] that gives at most five. */
private fun roundMarks(span: Double, steps: List<Double>): List<Double> {
    val step = steps.firstOrNull { span / it <= 5 } ?: (span / 5)
    return generateSequence(step) { it + step }.takeWhile { it < span }.toList()
}

/** Where each lap or round starts on a chart's x axis, paired with its 1-based number; empty without laps in range. */
internal fun lapMarkers(samples: List<Sample>, lapTimes: List<Long>, overTime: Boolean, timeScale: Double = 1000.0): List<Pair<Double, Int>> {
    if (lapTimes.isEmpty() || samples.isEmpty()) return emptyList()
    val t0 = samples.first().point.timeMs
    val tEnd = samples.last().point.timeMs
    val boundaries = lapTimes.mapIndexedNotNull { i, t ->
        if (t <= t0 || t > tEnd) return@mapIndexedNotNull null
        val x = if (overTime) (t - t0) / timeScale else samples.firstOrNull { it.point.timeMs >= t }?.distM ?: return@mapIndexedNotNull null
        x to (i + 2)
    }
    if (boundaries.isEmpty()) return emptyList()
    return listOf((if (overTime) 0.0 else samples.first().distM) to 1) + boundaries
}

/** Where [ys] peaks: its highest, or with [invert] its lowest. */
private fun peakIndex(ys: List<Double?>, invert: Boolean): Int =
    ys.indices.filter { ys[it] != null }.let { i -> if (invert) i.minBy { ys[it]!! } else i.maxBy { ys[it]!! } }

/** Faint lines at [xs] from [top] to [bottom], each with its label, if [labels] has one, centred below. */
private fun DrawScope.drawMarks(xs: List<Float>, labels: List<TextLayoutResult>, top: Float, bottom: Float, color: Color) {
    for ((i, x) in xs.withIndex()) {
        drawLine(color, Offset(x, top), Offset(x, bottom), 1.dp.toPx())
        labels.getOrNull(i)?.let { drawText(it, topLeft = Offset(x - it.size.width / 2, bottom + 2.dp.toPx())) }
    }
}

/** Dashed vertical lines marking lap or round boundaries after the start. */
private fun DrawScope.drawLapLines(xs: List<Float>, top: Float, bottom: Float, color: Color) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
    for (x in xs) {
        if (x > 0f) drawLine(color, Offset(x, top), Offset(x, bottom), 1.dp.toPx(), pathEffect = dash)
    }
}

/** Numbered lap or round badges along the top of the plot, skipping any that would overlap the previous badge. */
private fun DrawScope.drawLapLabels(laps: List<Pair<Float, TextLayoutResult>>, top: Float, background: Color) {
    val padX = 2.dp.toPx()
    val padY = 1.dp.toPx()
    val gap = 2.dp.toPx()
    val y = top + 2.dp.toPx()
    var lastRight = Float.NEGATIVE_INFINITY
    for ((x, label) in laps) {
        val labelX = (x + padX).coerceIn(0f, (size.width - label.size.width - padX).coerceAtLeast(0f))
        val pillLeft = (labelX - padX).coerceAtLeast(0f)
        if (pillLeft < lastRight + gap) continue
        val pillW = label.size.width + 2 * padX
        drawRoundRect(background.copy(alpha = 0.75f), Offset(pillLeft, y - padY), Size(pillW, label.size.height + 2 * padY), CornerRadius(padX))
        drawText(label, topLeft = Offset(labelX, y))
        lastRight = pillLeft + pillW
    }
}

/**
 * A dashed line across at [averageY] with [averageLabel] on it at the left, on [background] so the line can't cross it,
 * and a dot at [peak] with [label] above it, kept inside the width.
 */
private fun DrawScope.drawAverageAndPeak(
    averageY: Float?, averageLabel: TextLayoutResult?, lineColor: Color, background: Color, peak: Offset, label: TextLayoutResult, dotColor: Color,
) {
    averageY?.let { y ->
        drawLine(lineColor, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
        averageLabel?.let {
            val pad = 3.dp.toPx()
            val topLeft = Offset(pad, y - it.size.height / 2)
            drawRoundRect(background, Offset(0f, topLeft.y), Size(it.size.width + 2 * pad, it.size.height.toFloat()), CornerRadius(pad))
            drawText(it, topLeft = topLeft)
        }
    }
    drawCircle(dotColor, 3.dp.toPx(), peak)
    val labelX = (peak.x - label.size.width / 2).coerceIn(0f, size.width - label.size.width)
    drawText(label, topLeft = Offset(labelX, peak.y - label.size.height - 3.dp.toPx()))
}

/** Each lap or round as a bar as long as its time, with the time, and a run's pace. */
@Composable
private fun ShareLaps(d: ActivityDetail, miles: Boolean, workout: Boolean, accent: Color) = Column {
    val times = lapTimesMs(d)
    val shown = times.take(20)
    val longest = times.max().coerceAtLeast(1)
    Text(if (d.timer != null) "Rounds" else "Laps", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = CARD_MUTED,
        modifier = Modifier.padding(bottom = 6.dp))
    for ((i, ms) in shown.withIndex()) Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("${i + 1}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = accent, modifier = Modifier.width(22.dp))
        Box(Modifier.weight(1f).fillMaxHeight(0.7f)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(ms.toFloat() / longest).clip(RoundedCornerShape(4.dp)).background(accent.copy(alpha = 0.85f)))
        }
        Text(formatDuration(ms / 1000), fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 14.sp),
            modifier = Modifier.padding(start = 8.dp).width(56.dp), textAlign = TextAlign.End)
        val lap = d.laps.getOrNull(i)
        if (!workout && d.timer == null && lap != null) Text(formatPace(if (lap.distM > 0) (lap.movingMs / lap.distM).roundToInt() else null, miles),
            fontSize = 12.sp, color = CARD_MUTED, modifier = Modifier.width(72.dp), textAlign = TextAlign.End)
    }
    if (times.size > shown.size) Text("and ${times.size - shown.size} more", fontSize = 12.sp, color = CARD_MUTED)
}

/**
 * Elevation, pace (or speed, through [rate]) and heart rate against distance (time for a workout), their averages
 * those of [summary] (or of the ski run shown); a touch on any moves the shared cursor.
 */
@Composable
private fun Charts(
    d: ActivityDetail, summary: RunSummary, workout: Boolean, miles: Boolean, speedFirst: Boolean, rate: (Int?) -> String,
    skiRun: Int?,  // index in d.skiRuns: the charts cover that run, over time
    cursor: Int?, onCursor: (Int) -> Unit,  // index into d.samples
) {
    var speed by remember(speedFirst) { mutableStateOf(speedFirst) }
    val run = skiRun?.let { d.skiRuns[it] }
    val shown = if (run == null) d.samples.indices
        else d.samples.indexOfFirst { it.point.timeMs >= run.start.timeMs }..d.samples.indexOfLast { it.point.timeMs <= run.end.timeMs }
    val samples = d.samples.slice(shown)
    val overTime = workout || run != null
    val t0 = samples.first().point.timeMs
    val xs = samples.map { if (overTime) (it.point.timeMs - t0) / 1000.0 else it.distM }
    val xLabel: (Double) -> String = if (overTime) { x -> formatDuration(x.toLong()) } else { x -> formatDistance(x, miles) }
    val unitM = if (miles) METERS_PER_MILE else 1000.0
    val grid = roundMarks(xs.last(), if (overTime) MINUTE_STEPS.map { it * 60.0 } else listOf(0.1, 0.2, 0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 50.0, 100.0).map { it * unitM })
    val ele = samples.map { it.point.eleM }
    val pace = samples.map { it.paceSKm?.toDouble() }
    val hr = samples.map { it.point.hr?.toDouble() }
    val marks = d.bookmarks.map { d.samples.indexOf(it.at) - shown.first }.filter { it in samples.indices }
    val laps = if (run != null) emptyList() else lapMarkers(samples, d.lapTimes, overTime, timeScale = 1000.0)
    val at = cursor?.minus(shown.first)?.takeIf { it in samples.indices }
    val moveTo = { i: Int -> onCursor(i + shown.first) }
    if (skiRun != null) Text("Run ${skiRun + 1}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
    if (!workout && ele.any { it != null }) {
        Chart("Elevation", xs, ele, ele.filterNotNull().average(), xLabel, grid, laps, { formatElevation(it.roundToLong(), miles) },
            MaterialTheme.colorScheme.tertiary, invert = false, marks, at, moveTo)
    }
    if (!workout && pace.any { it != null }) {
        val speeds = pace.map { p -> p?.takeIf { it > 0 }?.let { 1000 / it } }
        val hasSpeed = speeds.any { it != null }
        // As the totals give it: distance over moving time.
        val avgSpeed = run?.avgMps ?: (if (summary.movingMs > 0) summary.distM * 1000 / summary.movingMs else null)
        val onSwitch = { speed = !speed }
        if (speed && hasSpeed) {
            // A pace that rounds to 0 s/km is a GPS jump, too fast to have a speed.
            Chart("Speed", xs, speeds, avgSpeed, xLabel, grid, laps, { formatSpeedMps(it, miles) }, MaterialTheme.colorScheme.primary,
                invert = false, marks, at, moveTo, "Show pace" to onSwitch)
        } else {
            Chart("Pace", xs, pace, avgSpeed?.let { 1000 / it }, xLabel, grid, laps, { rate(it.roundToInt()) }, MaterialTheme.colorScheme.primary,
                invert = true, marks, at, moveTo, if (hasSpeed) "Show speed" to onSwitch else null)
        }
    }
    if (hr.any { it != null }) {
        Chart("Heart rate", xs, hr, if (run == null) summary.avgHr?.toDouble() else hr.filterNotNull().average(), xLabel, grid, laps, { "${it.roundToInt()} bpm" }, MaterialTheme.colorScheme.error,
            invert = false, marks, at, moveTo)
    }
}

/** One chart: a dashed line at [average], its peak labelled, and faint lines at the [grid] points along the x axis. */
@Composable
private fun Chart(
    title: String, xs: List<Double>, ys: List<Double?>, average: Double?, xLabel: (Double) -> String, grid: List<Double>, laps: List<Pair<Double, Int>>, format: (Double) -> String,
    color: Color, invert: Boolean, marks: List<Int>, cursor: Int?, onCursor: (Int) -> Unit,  // marks: bookmarks' sample indexes
    switch: Pair<String, () -> Unit>? = null,  // a tap on the title switches to another view, which the pair names
) {
    val values = ys.filterNotNull().sorted()
    if (values.isEmpty() || xs.isEmpty()) return
    // Pace near a stop runs off toward an hour a km; the slowest 5% would flatten the rest.
    val top = if (invert) values[(values.size * 0.95).toInt().coerceAtMost(values.size - 1)] else values.last()
    val bottom = values.first()
    val range = (top - bottom).coerceAtLeast(1.0)
    val xMax = xs.last().coerceAtLeast(1.0)
    fun nearest(px: Float, width: Int): Int {
        val x = px / width * xMax
        val i = xs.binarySearch(x).let { if (it < 0) -it - 1 else it }
        return i.coerceIn(0, xs.size - 1)
    }

    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row {
            Text(title, style = MaterialTheme.typography.titleSmall, color = if (switch != null) MaterialTheme.colorScheme.primary else Color.Unspecified,
                modifier = Modifier.weight(1f).then(switch?.let { (label, onClick) -> Modifier.clickable(onClickLabel = label, onClick = onClick) } ?: Modifier))
            Text(
                cursor?.let { i -> ys[i]?.let { "${format(it)} at ${xLabel(xs[i])}" } ?: "-- at ${xLabel(xs[i])}" }
                    ?: "${format(if (invert) top else bottom)} – ${format(if (invert) bottom else top)}",
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val axis = MaterialTheme.colorScheme.outlineVariant
        val cursorColor = MaterialTheme.colorScheme.onSurface
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        val measurer = rememberTextMeasurer()
        val peakIndex = peakIndex(ys, invert)
        val peakText = measurer.measure(format(ys[peakIndex]!!), MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = cursorColor))
        val gridStyle = MaterialTheme.typography.labelSmall.copy(color = muted.copy(alpha = 0.7f))
        val averageText = average?.let { measurer.measure(format(it), MaterialTheme.typography.labelSmall.copy(color = muted)) }
        val background = MaterialTheme.colorScheme.background
        val gridTexts = grid.map { measurer.measure(xLabel(it), gridStyle) }
        val lapStyle = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = muted)
        val lapTexts = laps.map { (x, n) -> x to measurer.measure("$n", lapStyle) }
        Canvas(
            Modifier.fillMaxWidth().height(140.dp).padding(vertical = 8.dp)
                .pointerInput(xs) { detectTapGestures { onCursor(nearest(it.x, size.width)) } }
                .pointerInput(xs) {
                    detectHorizontalDragGestures(onDragStart = { onCursor(nearest(it.x, size.width)) }) { change, _ ->
                        onCursor(nearest(change.position.x, size.width))
                    }
                },
        ) {
            // Room above for the peak's label and below for the grid's.
            val plotTop = peakText.size.height + 4.dp.toPx()
            val plotBottom = size.height - (gridTexts.firstOrNull()?.let { it.size.height + 2.dp.toPx() } ?: 0f)
            fun y(v: Double): Float {
                val f = ((v.coerceIn(bottom, top) - bottom) / range).toFloat()
                return plotTop + (plotBottom - plotTop) * (if (invert) f else 1 - f)
            }
            val lapCanvas = lapTexts.map { (lx, label) -> (lx / xMax * size.width).toFloat() to label }
            drawMarks(grid.map { (it / xMax * size.width).toFloat() }, gridTexts, plotTop, plotBottom, axis.copy(alpha = 0.5f))
            drawLapLines(lapCanvas.map { it.first }, plotTop, plotBottom, muted.copy(alpha = 0.45f))
            drawLine(axis, Offset(0f, plotBottom), Offset(size.width, plotBottom))
            val path = Path()
            var drawing = false
            val step = (xs.size / CHART_POINTS).coerceAtLeast(1)
            for (i in xs.indices step step) {
                val v = ys[i]
                if (v == null) {
                    drawing = false
                    continue
                }
                val px = (xs[i] / xMax * size.width).toFloat()
                if (drawing) path.lineTo(px, y(v)) else path.moveTo(px, y(v))
                drawing = true
            }
            drawPath(path, color, style = Stroke(width = 2.dp.toPx()))
            drawLapLabels(lapCanvas, plotTop, background)
            drawAverageAndPeak(average?.let(::y), averageText, muted, background, Offset((xs[peakIndex] / xMax * size.width).toFloat(), y(ys[peakIndex]!!)),
                peakText, cursorColor)
            for (i in marks) {
                val px = (xs[i] / xMax * size.width).toFloat()
                drawLine(BOOKMARK_COLOR, Offset(px, plotTop), Offset(px, plotBottom), strokeWidth = 2.dp.toPx())
            }
            cursor?.let { i ->
                val px = (xs[i] / xMax * size.width).toFloat()
                drawLine(cursorColor, Offset(px, plotTop), Offset(px, plotBottom), strokeWidth = 1.dp.toPx())
            }
        }
    }
}

/** Laps of the route followed: time, distance and average pace or speed. */
@Composable
private fun Attachments(files: List<FilePath>, cover: FilePath?, onOpen: (FilePath) -> Unit, onDetach: (String) -> Unit, onSetCover: (String?) -> Unit) {
    Heading("Attachments")
    for (file in files) {
        val thumb by produceState<ImageBitmap?>(null, file) { value = withContext(Dispatchers.IO) { decodeImage(file, THUMB_PX) } }
        ListItem(
            leadingContent = thumb?.let { t ->
                { Image(t, null, Modifier.size(56.dp).clip(MaterialTheme.shapes.small), contentScale = ContentScale.Crop) }
            },
            headlineContent = { Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            supportingContent = { Text(formatFileSize(SystemFileSystem.metadataOrNull(file)?.size ?: 0)) },
            trailingContent = {
                OverflowMenu("More for ${file.name}", buildList {
                    if (file == cover) add("Show the map instead" to { onSetCover(null) })
                    else if (thumb != null) add("Show in place of the map" to { onSetCover(file.name) })
                    add("Remove" to { onDetach(file.name) })
                })
            },
            modifier = Modifier.clickable { onOpen(file) },
        )
    }
}

/**
 * The laps: time (moving time, or for a workout all of it), distance and average pace or speed; each lap after the
 * first can be merged into the one before or start at the chart's cursor ([cursorMs]), where a lap can also be added.
 */
@Composable
private fun Laps(d: ActivityDetail, workout: Boolean, miles: Boolean, rate: (Int?) -> String, cursorMs: Long?, onLaps: (List<Long>) -> Unit) {
    val laps = d.laps
    val canAdd = cursorMs != null && cursorMs != d.samples.first().point.timeMs && cursorMs !in d.lapTimes
    if (laps.isEmpty() && !canAdd) return
    Heading("Laps")
    val style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
    @Composable
    fun Cells(a: String, b: String, c: String, e: String, menu: (@Composable () -> Unit)?, weight: FontWeight = FontWeight.Normal) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp).heightIn(min = 36.dp)) {
            Text(a, style = style, fontWeight = weight, modifier = Modifier.width(40.dp))
            Text(b, style = style, fontWeight = weight, modifier = Modifier.weight(1f))
            if (!workout) {
                Text(c, style = style, fontWeight = weight, modifier = Modifier.weight(1f))
                Text(e, style = style, fontWeight = weight, modifier = Modifier.weight(1f))
            }
            Box(Modifier.width(48.dp)) { menu?.invoke() }
        }
    }
    Cells("Lap", "Time", "Distance", "Average", null, FontWeight.Bold)
    var merging by remember { mutableStateOf<Int?>(null) }  // the lap asked about, by index
    merging?.let { i ->
        ConfirmDialog("Merge lap ${i + 1} into lap $i?", "Lap ${i + 1} no longer starts a lap; its time and distance join lap $i.", "Merge",
            onDismiss = { merging = null }) { onLaps(d.lapTimes - d.lapTimes[i - 1]) }
    }
    val starts = listOf(d.samples.first().point.timeMs) + d.lapTimes
    val ends = d.lapTimes + d.samples.last().point.timeMs
    laps.forEachIndexed { i, lap ->
        val menu: (@Composable () -> Unit)? = if (i == 0) null else { {
            OverflowMenu("More for lap ${i + 1}", buildList {
                add("Merge into lap $i" to { merging = i })
                if (cursorMs != null && cursorMs > starts[i - 1] && cursorMs < ends[i]) {
                    add("Start it at the cursor" to { onLaps(d.lapTimes.map { if (it == d.lapTimes[i - 1]) cursorMs else it }) })
                }
            })
        } }
        Cells(
            "${i + 1}",
            formatDuration((if (workout) ends[i] - starts[i] else lap.movingMs) / 1000),
            formatDistance(lap.distM, miles),
            if (lap.distM > 0) rate((lap.movingMs / lap.distM).roundToInt()) else "--",
            menu,
        )
    }
    if (canAdd) TextButton(onClick = { onLaps(d.lapTimes + cursorMs) }, modifier = Modifier.padding(horizontal = 8.dp)) {
        Text("Start a lap at the cursor")
    }
}

/** The timer the workout ran, its score and each round's work. */
@Composable
private fun TimerRounds(timer: TimerRecord) {
    val (setup, work) = timer
    Heading("Timer")
    val score = when (setup.mode) {
        TimerMode.COUNTER -> "${work.size} rounds"
        TimerMode.INTERVALS, TimerMode.COUNTDOWN -> "${work.size} of ${setup.rounds} rounds"
        TimerMode.WINDOW -> "${formatDuration(work.sum() / 1000)} of work"
    }
    ListItem(headlineContent = { Text(score, style = MaterialTheme.typography.titleLarge) }, supportingContent = { Text(timerText(setup)) })
    val style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
    @Composable
    fun Cells(a: String, b: String, weight: FontWeight = FontWeight.Normal) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            Text(a, style = style, fontWeight = weight, modifier = Modifier.width(72.dp))
            Text(b, style = style, fontWeight = weight, modifier = Modifier.weight(1f))
        }
    }
    Cells("Round", if (setup.mode.lapEndsRound) "Time" else "Work", FontWeight.Bold)
    work.forEachIndexed { i, ms -> Cells("${i + 1}", formatDuration(ms / 1000)) }
}

@Composable
private fun Splits(d: ActivityDetail, miles: Boolean, rate: (Int?) -> String) {
    Heading("Splits")
    val unit = if (miles) "Mile" else "Km"
    val style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
    @Composable
    fun Cells(a: String, b: String, c: String, e: String, weight: FontWeight = FontWeight.Normal) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            Text(a, style = style, fontWeight = weight, modifier = Modifier.width(56.dp))
            Text(b, style = style, fontWeight = weight, modifier = Modifier.weight(1f))
            Text(c, style = style, fontWeight = weight, modifier = Modifier.weight(1f))
            Text(e, style = style, fontWeight = weight, modifier = Modifier.width(56.dp))
        }
    }
    Cells(unit, "Average", "Climb / descent", "HR", FontWeight.Bold)
    val splitM = if (miles) METERS_PER_MILE else 1000.0
    d.splits.forEachIndexed { i, s ->
        val label = if (s.distM < splitM - 1) (i + s.distM / splitM).fixed(2) else "${i + 1}"
        Cells(
            label,
            rate((s.movingMs / s.distM).roundToInt()),
            "+${formatElevation(s.gainM.roundToLong(), miles)} / -${formatElevation(s.lossM.roundToLong(), miles)}",
            s.avgHr?.toString() ?: "--",
        )
    }
}

@Composable
private fun Climbs(d: ActivityDetail, miles: Boolean, onShow: (Sample) -> Unit) {
    Heading("Climbs")
    for (c in d.climbs) {
        val rate = if (miles) "${(c.verticalSpeed * 3.28084).roundToInt()} ft/h" else "${c.verticalSpeed.roundToInt()} m/h"
        ListItem(
            headlineContent = { Text("+${formatElevation(c.gainM.roundToLong(), miles)} over ${formatDistance(c.end.distM - c.start.distM, miles)}") },
            supportingContent = { Text("From ${formatDistance(c.start.distM, miles)} · $rate") },
            modifier = Modifier.clickable { onShow(c.start) },
        )
    }
}

/**
 * The fastest run by average speed and the average drop, then each ski run in the color it has on the map, with its
 * heart rate from [points]; tapping one picks it out on the map.
 */
@Composable
private fun SkiRuns(runs: List<SkiRun>, points: List<TrackPoint>, miles: Boolean, shown: SkiRun?, onShow: (SkiRun) -> Unit) {
    Heading("Runs")
    val fastest = runs.indices.maxBy { runs[it].avgMps }
    Text(
        "Fastest: run ${fastest + 1}, ${formatSpeedMps(runs[fastest].avgMps, miles)} average · " +
            "${formatElevation((runs.sumOf { it.dropM } / runs.size).roundToLong(), miles)} a run on average",
        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp),
    )
    runs.forEachIndexed { i, r ->
        val hr = hrBetween(points, r.start.timeMs, r.end.timeMs)?.let { (avg, max) -> " · HR $avg avg, $max max" } ?: ""
        ListItem(
            leadingContent = { Box(Modifier.width(12.dp).height(32.dp).background(Color(RUN_COLORS[i % RUN_COLORS.size]), MaterialTheme.shapes.extraSmall)) },
            overlineContent = { Text("Run ${i + 1} · ${formatTime(r.start.timeMs)}") },
            headlineContent = { Text("${formatElevation(r.dropM.roundToLong(), miles)} over ${formatDistance(r.distM, miles)}") },
            supportingContent = {
                Text("${formatDuration((r.end.timeMs - r.start.timeMs) / 1000)} · avg ${formatSpeedMps(r.avgMps, miles)} · top ${formatSpeedMps(r.topMps, miles)}$hr")
            },
            tonalElevation = if (r == shown) 4.dp else 0.dp,
            modifier = Modifier.clickable { onShow(r) },
        )
    }
}

/** Each lift ride's time and climb, and the share of the day spent on them. */
@Composable
private fun Lifts(lifts: List<SkiLift>, dayMs: Long, miles: Boolean) {
    Heading("Lifts")
    val onLifts = lifts.sumOf { it.end.timeMs - it.start.timeMs }
    if (dayMs > 0) {
        Text("${formatDuration(onLifts / 1000)} on lifts, ${(onLifts * 100 / dayMs)}% of the day",
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp))
    }
    lifts.forEachIndexed { i, l ->
        ListItem(
            overlineContent = { Text("Lift ${i + 1} · ${formatTime(l.start.timeMs)}") },
            headlineContent = { Text("+${formatElevation(l.gainM.roundToLong(), miles)} in ${formatDuration((l.end.timeMs - l.start.timeMs) / 1000)}") },
        )
    }
}

/** Zone [z]'s heart rates, the zones starting at [starts] bpm. */
internal fun zoneBpm(z: Int, starts: List<Int>) = when (z) {
    0 -> "under ${starts[1]}"
    starts.lastIndex -> "${starts[z]}+"
    else -> "${starts[z]}-${starts[z + 1] - 1}"
}

@Composable
internal fun Zones(zoneMs: LongArray, starts: List<Int>) {
    Heading("Heart rate zones")
    val total = zoneMs.sum().coerceAtLeast(1)
    for (z in starts.indices.reversed()) {
        val bpm = zoneBpm(z, starts)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            Text("Z${z + 1} $bpm", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(120.dp))
            Box(Modifier.weight(1f).height(16.dp)) {
                Box(Modifier.fillMaxWidth(zoneMs[z].toFloat() / total).fillMaxHeight()
                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.3f + 0.15f * z), MaterialTheme.shapes.extraSmall))
            }
            Text(formatDuration(zoneMs[z] / 1000), style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                modifier = Modifier.width(64.dp).padding(start = 8.dp))
        }
    }
}

/**
 * Each bookmark's note and where it was made; tapping one shows it and edits its note. Each can be moved to the
 * chart's cursor at [cursorMs] or deleted, and one added there, all through [onBookmarks].
 */
@Composable
private fun Bookmarks(
    bookmarks: List<BookmarkAt>, workout: Boolean, miles: Boolean, cursorMs: Long?, onEdit: (BookmarkAt) -> Unit,
    onBookmarks: (List<Bookmark>) -> Unit,
) {
    val marks = bookmarks.map { it.bookmark }
    val canPlace = cursorMs != null && marks.none { it.timeMs == cursorMs }
    if (marks.isEmpty() && !canPlace) return
    Heading("Bookmarks")
    var deleting by remember { mutableStateOf<Bookmark?>(null) }
    deleting?.let { b ->
        ConfirmDialog("Delete bookmark?", "The bookmark at ${formatTime(b.timeMs)}${if (b.note.isEmpty()) "" else " and its note"} is deleted.", "Delete",
            onDismiss = { deleting = null }) { onBookmarks(marks - b) }
    }
    for (b in bookmarks) {
        val time = formatTime(b.bookmark.timeMs)
        ListItem(
            leadingContent = { Box(Modifier.size(12.dp).background(BOOKMARK_COLOR, CircleShape)) },
            headlineContent = { Text(b.bookmark.note.ifEmpty { "Tap to add a note" }) },
            supportingContent = { Text(if (workout) time else "$time · at ${formatDistance(b.at.distM, miles)}") },
            trailingContent = {
                OverflowMenu("More for the bookmark at $time", buildList {
                    if (canPlace) add("Move to the cursor" to { onBookmarks(marks.map { if (it == b.bookmark) it.copy(timeMs = cursorMs) else it }) })
                    add("Delete" to { deleting = b.bookmark })
                })
            },
            modifier = Modifier.clickable { onEdit(b) },
        )
    }
    if (canPlace) TextButton(onClick = { onBookmarks(marks + Bookmark(cursorMs, "")) }, modifier = Modifier.padding(horizontal = 8.dp)) {
        Text("Add a bookmark at the cursor")
    }
}

@Composable
private fun Pauses(d: ActivityDetail, miles: Boolean, onShow: (Sample) -> Unit) {
    Heading("Pauses: ${d.pauses.size}, ${formatDuration(d.pauses.sumOf { it.durationMs } / 1000)} in all")
    for (p in d.pauses) {
        ListItem(
            headlineContent = { Text(formatDuration(p.durationMs / 1000)) },
            supportingContent = { Text("At ${formatDistance(p.at.distM, miles)}") },
            modifier = Modifier.clickable { onShow(p.at) },
        )
    }
}

@Composable
private fun Heading(text: String) {
    HorizontalDivider(Modifier.padding(top = 16.dp))
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp))
}

// Decoded at least this big, in pixels: a thumbnail, and the photo in place of the map.
internal const val THUMB_PX = 168
internal const val COVER_PX = 1080

/** The saved map picture's size: the activity page's map shape, about a phone's width in pixels. */
internal const val MAP_PX_W = 1050
internal const val MAP_PX_H = 700

/** The zoom and centre that fit an activity's track in a map picture [width] by [height], and where a point falls on it. */
internal class MapView(val zoom: Int, val center: World, val width: Int, val height: Int) {
    fun at(p: TrackPoint): Offset? {
        val lat = p.lat ?: return null
        val lon = p.lon ?: return null
        val w = worldPixel(lat, lon, zoom)
        return Offset((w.x - center.x + width / 2).toFloat(), (w.y - center.y + height / 2).toFloat())
    }
}

/** The view of positioned [samples] at the closest zoom that fits them, centred on them; null without positions. */
private fun mapView(samples: List<Sample>, width: Int, height: Int, fitHeight: Int): MapView? {
    val zoom = fitZoom(samples, width, fitHeight) ?: return null
    val world = samples.mapNotNull { it.point.position }.map { worldPixel(it.lat, it.lon, zoom) }
    // The track centred in the top [fitHeight].
    return MapView(zoom, World((world.maxOf { it.x } + world.minOf { it.x }) / 2,
        (world.maxOf { it.y } + world.minOf { it.y }) / 2 + (height - fitHeight) / 2.0), width, height)
}

/** An activity's map picture as ARGB pixels, the size of its [view]; [complete] when every tile was there to draw it. */
internal class MapPicture(val argb: IntArray, val view: MapView, val complete: Boolean)

/**
 * The whole track drawn over the map at the closest zoom that fits it; for [ski], over the pistes with each run in
 * its color. Null without positions.
 */
internal fun drawMapPicture(
    store: TileStore, settings: Settings, samples: List<Sample>, ski: Boolean, runs: List<SkiRun>,
    width: Int = MAP_PX_W, height: Int = MAP_PX_H,
    // As thick as on a screen 400dp wide, about how wide the activity page shows it.
    density: Float = MAP_PX_W / 400f,
    /** The track fits in the top [fitHeight] pixels. */
    fitHeight: Int = height,
): MapPicture? {
    val view = mapView(samples, width, height, fitHeight) ?: return null
    val zoom = view.zoom
    fun dp(n: Int) = (n * density).roundToInt()
    val world = samples.mapNotNull { it.point.position }.map { worldPixel(it.lat, it.lon, zoom) }
    val wanted = viewTiles(view.center, 0.0, width, height)
    val tiles = wanted.mapNotNull { t -> store.tile(settings, zoom, t.x, t.y, ski)?.let { t to it } }.toMap()
    val lines = if (!ski) listOf(Line(world, TRACK_RGB, dp(3))) else {
        listOf(Line(world, LIFT_RGB, dp(1))) + runs.mapIndexed { i, r ->
            Line(runPoints(samples, r).map { worldPixel(it.lat!!, it.lon!!, zoom) }, RUN_COLORS[i % RUN_COLORS.size] and 0xFFFFFF, dp(2))
        }
    }
    val rgb = composeView(view.center, 0.0, width, height, tiles, lines)
    for (i in rgb.indices) rgb[i] = rgb[i] or (0xFF shl 24)
    return MapPicture(rgb, view, tiles.size == wanted.size)
}

/**
 * The activity's map [picture] (null while it's drawn) with markers each [splitM] (none when null), at pauses,
 * the start and finish, and [cursor]; for [ski], with [shownRun] picked out.
 */
@Composable
private fun ActivityMap(
    d: ActivityDetail, picture: ImageBitmap?, splitM: Double?, ski: Boolean, shownRun: SkiRun?, cursor: Sample?, top: Sample?,
    settings: Settings, tiles: TileStore, pistes: PisteMap, modifier: Modifier,
) {
    val uris = LocalUriHandler.current
    val runs = if (ski) d.skiRuns else emptyList()
    var size by remember { mutableStateOf(IntSize.Zero) }
    // The picture is drawn at a fixed size and shown at the map's.
    val scale = size.width / MAP_PX_W.toFloat()
    val view = remember(d) { mapView(d.samples, MAP_PX_W, MAP_PX_H, MAP_PX_H) } ?: return
    val labels by produceState(emptyList<MapLabel>(), view) {
        if (ski) value = withContext(Dispatchers.IO) { pisteLabels(pistes, view.center, view.zoom, MAP_PX_W, MAP_PX_H) }
    }
    val allOffline by produceState(false, view, settings) {
        value = withContext(Dispatchers.IO) {
            viewTiles(view.center, 0.0, MAP_PX_W, MAP_PX_H).all { tiles.offline(settings, view.zoom, it.x, it.y) }
        }
    }
    val measurer = rememberTextMeasurer()
    val positioned = remember(d) { d.samples.filter { it.point.position != null } }
    val markers = remember(positioned, splitM) {
        if (splitM == null) return@remember emptyList()
        generateSequence(1) { it + 1 }.map { k -> positioned.firstOrNull { it.distM >= k * splitM } }.takeWhile { it != null }.filterNotNull().toList()
    }
    val start = positioned.firstOrNull()?.point
    val end = positioned.lastOrNull()?.point
    // A pin at the start, in whatever app handles map links.
    Box(modifier.onSizeChanged { size = it }.clickable(enabled = start != null) { start?.let { uris.openUri("geo:0,0?q=${it.lat},${it.lon}") } }) {
        if (picture == null) {
            Text("Loading map…", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.align(Alignment.Center))
            return@Box
        }
        Image(picture, "Map of the activity", contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
        MapLabels(labels.map { MapLabel(it.text, it.x * scale, it.y * scale, it.rgb) }, Modifier.fillMaxSize())
        val cursorColor = MaterialTheme.colorScheme.primary
        fun at(p: TrackPoint) = view.at(p)?.times(scale)
        Canvas(Modifier.fillMaxSize()) {
            fun dot(p: TrackPoint, fill: Color, radius: Float) {
                val c = at(p) ?: return
                drawCircle(Color.White, radius + 2.dp.toPx(), c)
                drawCircle(fill, radius, c)
            }
            shownRun?.let { r ->
                val pts = runPoints(d.samples, r).mapNotNull { at(it) }
                if (pts.size >= 2) {
                    val path = Path()
                    pts.forEachIndexed { i, pt -> if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y) }
                    drawPath(path, Color.White, style = Stroke(width = 8.dp.toPx()))
                    drawPath(path, Color(RUN_COLORS[runs.indexOf(r) % RUN_COLORS.size]), style = Stroke(width = 4.dp.toPx()))
                }
            }
            for (p in d.pauses) dot(p.at.point, Color(0xFFFFA000), 5.dp.toPx())
            for (b in d.bookmarks) dot(b.at.point, BOOKMARK_COLOR, 5.dp.toPx())
            markers.forEachIndexed { i, s ->
                val c = at(s.point) ?: return@forEachIndexed
                drawCircle(Color.White, 9.dp.toPx(), c)
                drawCircle(Color.Black, 9.dp.toPx(), c, style = Stroke(1.dp.toPx()))
                val label = measurer.measure("${i + 1}", TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.Black))
                drawText(label, topLeft = Offset(c.x - label.size.width / 2, c.y - label.size.height / 2))
            }
            start?.let { dot(it, Color(0xFF2E7D32), 6.dp.toPx()) }
            end?.let { dot(it, Color(0xFFC62828), 6.dp.toPx()) }
            top?.let { s ->
                val c = at(s.point) ?: return@let
                dot(s.point, TOP_SPEED_COLOR, 5.dp.toPx())
                val label = measurer.measure("Top", TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TOP_SPEED_COLOR))
                drawText(label, topLeft = Offset(c.x - label.size.width / 2, c.y - 8.dp.toPx() - label.size.height))
            }
            cursor?.let { s ->
                // A pin whose point is where the chart's cursor is.
                val tip = at(s.point) ?: return@let
                val r = 8.dp.toPx()
                val head = Offset(tip.x, tip.y - 2.6f * r)
                val pin = Path().apply {
                    moveTo(tip.x, tip.y)
                    lineTo(head.x - 0.8f * r, head.y + 0.6f * r)
                    lineTo(head.x + 0.8f * r, head.y + 0.6f * r)
                    close()
                }
                drawPath(pin, Color.White, style = Stroke(4.dp.toPx()))
                drawCircle(Color.White, r + 2.dp.toPx(), head)
                drawPath(pin, cursorColor)
                drawCircle(cursorColor, r, head)
                drawCircle(Color.White, r * 0.4f, head)
            }
        }
        MapCredit(mapSources(settings, ski, pistes), allOffline, Modifier.align(Alignment.BottomEnd))
    }
}

/** Where the activity's top speed was: the ski top speed for [ski], else the max speed; null when there's none. */
private fun topAt(run: RunSummary, ski: Boolean, d: ActivityDetail): Sample? =
    (if (ski) run.topSpeedAtMs else run.maxSpeedAtMs)?.let { t -> d.samples.firstOrNull { it.point.timeMs == t } }

private val TOP_SPEED_COLOR = Color(0xFF6A1B9A)

private fun runPoints(samples: List<Sample>, run: SkiRun) =
    samples.map { it.point }.filter { it.position != null && it.timeMs in run.start.timeMs..run.end.timeMs }

/** The closest zoom in 2..17 where positioned [samples] plus a margin fit in [width] by [height], or 2 if none fits, or null without positions. */
internal fun fitZoom(samples: List<Sample>, width: Int, height: Int): Int? {
    val positioned = samples.mapNotNull { it.point.position }
    if (positioned.isEmpty()) return null
    return (17 downTo 2).firstOrNull { z ->
        val w = positioned.map { worldPixel(it.lat, it.lon, z) }
        (w.maxOf { it.x } - w.minOf { it.x }) * 1.2 <= width && (w.maxOf { it.y } - w.minOf { it.y }) * 1.2 <= height
    } ?: 2
}


private fun sameKindActivities(settings: Settings, activity: String) =
    settings.activities.filter { it.kind == settings.kindOf(activity) }

/** The overflow menu actions for [run], shared by the Activity and History screens. */
internal fun activityMenuItems(
    run: RunSummary,
    settings: Settings,
    onShare: () -> Unit,
    onShareImage: () -> Unit,
    onSaveAsRoute: () -> Unit,
    onAttach: () -> Unit,
    onTakePhoto: () -> Unit,
    onChangeActivity: () -> Unit,
    onDelete: (() -> Unit)? = null,
): List<Pair<String, () -> Unit>> = buildList {
    add("Share GPX" to onShare)
    add("Share image" to onShareImage)
    if (!settings.isWorkout(run.activity)) add("Save as route" to onSaveAsRoute)
    add("Attach photo or file" to onAttach)
    add("Take photo" to onTakePhoto)
    if (sameKindActivities(settings, run.activity).any { it.id != run.activity }) add("Change activity" to onChangeActivity)
    if (onDelete != null) add("Delete" to onDelete)
}

/** Loads [detail] if needed, lets the user pick share cards for [run], renders them offscreen, and delivers them to [onShare]. */
@Composable
internal fun ShareImages(
    run: RunSummary,
    detail: ActivityDetail?,
    load: suspend () -> ActivityDetail,
    miles: Boolean,
    settings: Settings,
    tiles: TileStore,
    pistes: PisteMap,
    onShare: (List<Pair<String, ImageBitmap>>) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope { Alerts.handler }
    var loaded by remember(run.file) { mutableStateOf<Pair<ActivityDetail, MapPicture?>?>(null) }
    var choosing by remember(run.file) { mutableStateOf(false) }
    var sharing by remember(run.file) { mutableStateOf(emptyList<ShareKind>()) }
    val workout = settings.isWorkout(run.activity)
    val ski = settings.isSki(run.activity)

    DisposableEffect(run.file) {
        val job = scope.launch {
            try {
                val d = detail ?: load()
                val map = if (!workout && d.samples.any { it.point.position != null }) withContext(Dispatchers.IO) {
                    drawMapPicture(tiles, settings, d.samples, ski, if (ski) d.skiRuns else emptyList(), CARD_PX, SHARE_MAP_PX,
                        CARD_DENSITY, SHARE_MAP_FIT_PX)
                } else null
                loaded = d to map
                choosing = true
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                onDismiss()
                throw t
            }
        }
        onDispose { job.cancel() }
    }

    val (shared, cardMap) = loaded ?: return
    val positioned = shared.samples.filter { it.point.position != null }
    val ends = positioned.firstOrNull()?.let { it.point to positioned.last().point }
    val sources = mapSources(settings, ski, pistes)
    if (choosing) {
        ShareDialog(shareKinds(shared), onDismiss = onDismiss, onShare = { choosing = false; sharing = it }) { kind ->
            ShareCard(kind, run, shared, settings, miles, cardMap, ends, sources)
        }
    }
    val kinds = sharing
    if (kinds.isNotEmpty()) {
        // Each drawn into a layer at its own size, never on screen, then captured once a frame has drawn it.
        val layers = kinds.map { kind ->
            val layer = rememberGraphicsLayer()
            Box(Modifier
                .layout { m, _ -> m.measure(Constraints.fixed(CARD_PX, CARD_PX)).let { p -> layout(0, 0) { p.place(0, 0) } } }
                .drawWithContent { layer.record { this@drawWithContent.drawContent() } }) {
                CompositionLocalProvider(LocalDensity provides Density(CARD_DENSITY)) {
                    ShareCard(kind, run, shared, settings, miles, cardMap, ends, sources)
                }
            }
            kind.label to layer
        }
        LaunchedEffect(kinds) {
            withFrameNanos {}
            onShare(layers.map { (name, layer) -> name to layer.toImageBitmap() })
            onDismiss()
        }
    }
}

/** Lets the user switch [run] to another activity of the same kind. */
@Composable
internal fun ChangeActivityDialog(run: RunSummary, settings: Settings, onDismiss: () -> Unit, onChange: (String) -> Unit) {
    val sameKind = sameKindActivities(settings, run.activity)
    ChoiceDialog("Activity", sameKind.map { it.name }, sameKind.indexOfFirst { it.id == run.activity }, onDismiss = onDismiss) {
        onChange(sameKind[it].name)
        onDismiss()
    }
}

/** Asks before [run] is deleted; either button closes it. */
@Composable
internal fun DeleteDialog(run: RunSummary, onDismiss: () -> Unit, onDelete: () -> Unit) =
    ConfirmDialog("Delete activity?", "${run.title} is deleted from this phone and the backup folder.", "Delete", onDismiss, onDelete)

/** Asks [title], explained by [text], before [onConfirm] is done; either button closes it. */
@Composable
private fun ConfirmDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onConfirm()
            }) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}


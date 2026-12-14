package org.luckyobserver.getafterit.ui

import kotlinx.io.files.Path as FilePath
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import kotlinx.io.files.SystemFileSystem
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.material3.HorizontalDivider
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
import org.luckyobserver.getafterit.metrics.BookmarkAt
import org.luckyobserver.getafterit.metrics.RunSummary
import org.luckyobserver.getafterit.metrics.Sample
import org.luckyobserver.getafterit.metrics.CLIMB_RATE_MINUTES
import org.luckyobserver.getafterit.metrics.EffortSet
import org.luckyobserver.getafterit.metrics.RecordOf
import org.luckyobserver.getafterit.metrics.SetRecord
import org.luckyobserver.getafterit.metrics.SkiLift
import org.luckyobserver.getafterit.metrics.hrBetween
import org.luckyobserver.getafterit.metrics.Split
import org.luckyobserver.getafterit.metrics.TimerRecord
import org.luckyobserver.getafterit.settings.TimerMode
import org.luckyobserver.getafterit.metrics.SkiRun
import org.luckyobserver.getafterit.metrics.TrackPoint
import org.luckyobserver.getafterit.settings.ACTIVITY_PALETTE
import org.luckyobserver.getafterit.settings.Settings
import org.luckyobserver.getafterit.settings.SummaryStat
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private const val MAP_ASPECT = 1.5f
// The shared picture: square, CARD_PX across, laid out as CARD_DP so its text sizes don't follow the phone's.
private const val CARD_PX = 1080
private const val CARD_DP = 400
private const val CARD_DENSITY = CARD_PX.toFloat() / CARD_DP
private const val CARD_MAP_PX = 648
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
    onBack: () -> Unit,
    onShare: () -> Unit,
    /** Offers the picture of the activity that [ShareCard] draws. */
    onShareImage: (ImageBitmap) -> Unit,
    onSaveAsRoute: () -> Unit,
    onRename: (String) -> Unit,
    /** Records it as another activity of the same kind, by id. */
    onChangeActivity: (String) -> Unit,
    /** Sets the note of the bookmark made at this time. */
    onBookmarkNote: suspend (Long, String) -> Unit,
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
    val scope = rememberCoroutineScope()
    var cursor by remember { mutableStateOf<Int?>(null) }  // index into the samples, from the charts
    var renaming by remember { mutableStateOf(false) }
    var changing by remember { mutableStateOf(false) }
    var editingNotes by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    BackHandler(onBack = onBack)
    val sameKind = settings.activities.filter { it.kind == settings.kindOf(run.activity) }
    var shownRun by remember { mutableStateOf<SkiRun?>(null) }
    val workout = settings.isWorkout(run.activity)
    val ski = settings.isSki(run.activity)
    val rate: (Int?) -> String = { p -> formatPace(p, miles) }
    var sharing by remember { mutableStateOf(false) }
    var cardMap by remember { mutableStateOf<Fitted?>(null) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(run.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(painterResource(Res.drawable.ic_arrow_back), "Back") } },
                actions = {
                    OverflowMenu("More", buildList {
                        add("Share GPX" to onShare)
                        detail?.let { d ->
                            add("Share image" to {
                                scope.launch {
                                    cardMap = if (workout || d.samples.any { it.point.position == null }) null else withContext(Dispatchers.IO) {
                                        fit(tiles, settings, d.samples, ski, if (ski) d.skiRuns else emptyList(), IntSize(CARD_PX, CARD_MAP_PX), CARD_DENSITY)
                                    }
                                    sharing = true
                                }
                            })
                        }
                        if (!workout) add("Save as route" to onSaveAsRoute)
                        add("Attach photo or file" to onAttach)
                        add("Take photo" to onTakePhoto)
                        add("Rename" to { renaming = true })
                        if (sameKind.any { it.id != run.activity }) add("Change activity" to { changing = true })
                        add("Delete" to { deleting = true })
                    })
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
            val shared = detail
            if (sharing && shared != null) {
                // Drawn into a layer at its own size, never on screen, then captured once a frame has drawn it.
                val layer = rememberGraphicsLayer()
                Box(Modifier
                    .layout { m, _ -> m.measure(Constraints.fixed(CARD_PX, CARD_PX)).let { p -> layout(0, 0) { p.place(0, 0) } } }
                    .drawWithContent { layer.record { this@drawWithContent.drawContent() } }) {
                    CompositionLocalProvider(LocalDensity provides Density(CARD_DENSITY)) {
                        ShareCard(run, settings, cardMap, shared.samples.first().point to shared.samples.last().point, cardStats(run, workout, ski, miles), mapSources(settings, ski, pistes))
                    }
                }
                LaunchedEffect(Unit) {
                    withFrameNanos {}
                    onShareImage(layer.toImageBitmap())
                    sharing = false
                }
            }
            val splitM = if (miles) METERS_PER_MILE else 1000.0
            // A workout records where it was done, so its map is that spot; one recorded on the watch
            // alone has no position, and no map.
            val hasMap = detail?.samples?.all { it.point.position != null } != false
            var showMap by remember(cover) { mutableStateOf(cover == null) }
            val coverImage by produceState<ImageBitmap?>(null, cover) { value = cover?.let { withContext(Dispatchers.IO) { decodeImage(it, COVER_PX) } } }
            if (hasMap || cover != null) {
                Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().aspectRatio(MAP_ASPECT)
                    .clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                    val image = coverImage
                    if (!showMap && image != null) {
                        Image(image, cover!!.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    } else {
                        detail?.let { d ->
                            if (hasMap) ActivityMap(d, splitM.takeIf { !ski && !workout }, ski, shownRun, cursor?.let { d.samples[it] }, topAt(run, ski, d),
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
            Text(
                listOfNotNull(formatDateTime(run.startMs, full = true), settings.nameOf(run.activity), area).filter { it.isNotEmpty() }.joinToString(" · "),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            Totals(run, settings.summaryOf(run.activity), miles) { detail?.let { d -> topAt(run, ski, d)?.let { cursor = d.samples.indexOf(it) } } }
            if (records.isNotEmpty()) Records(records, miles)
            if (settings.effortsOf(run.activity) == EffortSet.HIKE) Climbing(run, miles)
            val d = detail
            if (d == null) {
                CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(32.dp))
                return@Column
            }
            ListItem(
                overlineContent = { Text("Notes") },
                headlineContent = { Text(d.notes.ifEmpty { "Tap to add notes" }) },
                modifier = Modifier.clickable { editingNotes = true },
            )
            if (workout) {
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
            if (workout && (settings.asksDistance(run.activity) || run.distM > 0)) {
                var entering by remember(askDistance) { mutableStateOf(askDistance) }
                ListItem(
                    overlineContent = { Text("Distance") },
                    headlineContent = { Text(if (run.distM > 0) formatDistance(run.distM, miles) else "Tap to enter the distance") },
                    supportingContent = run.distM.takeIf { it > 0 && run.elapsedMs > 0 }?.let { m ->
                        { Text("${formatPace((run.elapsedMs / m).roundToInt(), miles)} · ${formatSpeedMps(m * 1000 / run.elapsedMs, miles)}") }
                    },
                    modifier = Modifier.clickable { entering = true },
                )
                if (entering) {
                    DistanceDialog(run.distM, miles, onDismiss = { entering = false; onNoDistance() }) {
                        entering = false
                        onDistance(it)
                    }
                }
            }
            val summary = settings.summaryOf(run.activity)
            // Speed first where the summary shows speed ahead of pace, as on a bike or a ski day.
            val speedFirst = summary.indexOf(SummaryStat.AVG_PACE).let { pace ->
                pace < 0 || summary.indexOfFirst { it == SummaryStat.AVG_SPEED || it == SummaryStat.MAX_SPEED }.let { it in 0..<pace }
            }
            Charts(d, workout, miles, speedFirst, rate, shownRun?.let { d.skiRuns.indexOf(it) }, cursor) { cursor = it }
            if (d.bookmarks.isNotEmpty()) {
                Bookmarks(d.bookmarks, workout, miles) {
                    cursor = d.samples.indexOf(it.at)
                    editing = it
                }
            }
            if (ski) {
                if (d.skiRuns.isNotEmpty()) SkiRuns(d.skiRuns, d.samples.map { it.point }, miles, shownRun) { shownRun = it.takeIf { it != shownRun } }
                if (d.skiLifts.isNotEmpty()) Lifts(d.skiLifts, run.elapsedMs, miles)
            } else {
                d.timer?.let { TimerRounds(it) }
                if (d.timer == null) Laps(d, workout, miles, rate, cursor?.let { d.samples[it].point.timeMs }) { laps ->
                    scope.launch {
                        onLaps(laps)
                        reloads++
                    }
                }
                if (!workout && d.splits.isNotEmpty()) Splits(d, miles, rate)
                if (d.climbs.isNotEmpty()) Climbs(d, miles) { cursor = d.samples.indexOf(it) }
            }
            if (d.zoneMs.any { it > 0 }) Zones(d.zoneMs, d.zoneStarts)
            if (d.pauses.isNotEmpty()) Pauses(d, miles) { cursor = d.samples.indexOf(it) }
            if (attachments.isNotEmpty()) Attachments(attachments, cover, onOpenAttachment, onDetach, onSetCover)
        }
    }
    if (changing) {
        ChoiceDialog("Activity", sameKind.map { it.name }, sameKind.indexOfFirst { it.id == run.activity },
            onDismiss = { changing = false }) {
            onChangeActivity(sameKind[it].name)
            changing = false
        }
    }
    editing?.let { b ->
        NoteDialog("Bookmark note", b.bookmark.note, onDismiss = { editing = null }) { note ->
            editing = null
            scope.launch {
                onBookmarkNote(b.bookmark.timeMs, note)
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
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Delete activity?") },
            text = { Text("${run.title} is deleted from this phone and the backup folder.") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    onDelete()
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
        )
    }
    if (renaming) {
        RenameDialog("Rename activity", run.title, taken = emptyList(), onDismiss = { renaming = false }) {
            onRename(it)
            renaming = false
        }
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
            RecordOf.VERTICAL -> "Most vertical" to "-" + formatElevation(r.value.roundToLong(), miles)
            RecordOf.RUNS -> "Most runs" to "${r.value.toInt()}"
            RecordOf.LONGEST_RUN -> "Longest run" to formatDistance(r.value, miles)
            RecordOf.TALLEST_RUN -> "Tallest run" to "-" + formatElevation(r.value.roundToLong(), miles)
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

@Composable
private fun Totals(run: RunSummary, stats: List<SummaryStat>, miles: Boolean, onTopSpeed: () -> Unit) {
    fun speed(m: Double, ms: Long) = if (ms > 0) formatSpeedMps(m * 1000 / ms, miles) else "--"
    fun ele(m: Double?) = m?.let { formatElevation(it.roundToLong(), miles) } ?: "--"
    val cells = stats.map { stat ->
        stat to when (stat) {
            SummaryStat.DISTANCE -> formatDistance(run.distM, miles)
            SummaryStat.MOVING_TIME -> formatDuration(run.movingMs / 1000)
            SummaryStat.TIME, SummaryStat.ELAPSED -> formatDuration(run.elapsedMs / 1000)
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
            SummaryStat.VERTICAL -> "-" + formatElevation(run.descentM.roundToLong(), miles)
            SummaryStat.DOWNHILL -> formatDistance(run.downhillM, miles)
            SummaryStat.TOP_SPEED -> formatSpeedMps(run.topSpeedMps, miles)
            SummaryStat.RUN_SPEED -> speed(run.downhillM, run.downhillMs)
            SummaryStat.ON_RUNS -> formatDuration(run.downhillMs / 1000)
            SummaryStat.ON_LIFTS -> formatDuration(run.liftMs / 1000)
            SummaryStat.LIFTS -> "${run.lifts}"
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
        for (row in cells.chunked(3)) {
            Row {
                for ((stat, value) in row) {
                    // Tapping the top speed shows where it was.
                    val top = stat == SummaryStat.TOP_SPEED || stat == SummaryStat.MAX_SPEED
                    Column(Modifier.weight(1f).then(if (top) Modifier.clickable(onClick = onTopSpeed) else Modifier)) {
                        Text(stat.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(value, style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"))
                    }
                }
            }
        }
    }
}

/** The few totals the shared picture shows, by kind. */
private fun cardStats(run: RunSummary, workout: Boolean, ski: Boolean, miles: Boolean) = when {
    workout -> listOf("Time" to formatDuration(run.elapsedMs / 1000), "Avg HR" to (run.avgHr?.toString() ?: "--"),
        "Max HR" to (run.maxHr?.toString() ?: "--"))
    ski -> listOf("Runs" to "${run.skiRuns}", "Vertical" to "-" + formatElevation(run.descentM.roundToLong(), miles),
        "Top speed" to formatSpeedMps(run.topSpeedMps, miles))
    else -> listOf(
        "Distance" to formatDistance(run.distM, miles),
        "Time" to formatDuration(run.elapsedMs / 1000),
        "Pace" to formatPace(if (run.distM > 0) (run.movingMs / run.distM).roundToInt() else null, miles),
        "Climb" to "+" + formatElevation(run.gainM.roundToLong(), miles),
    )
}

/** The shared picture: [map] (none for a workout) over the activity's name, date and [stats], on white. */
@Composable
private fun ShareCard(run: RunSummary, settings: Settings, map: Fitted?, ends: Pair<TrackPoint, TrackPoint>, stats: List<Pair<String, String>>, sources: List<MapSource>) {
    val grey = Color(0xFF616161)
    Column(Modifier.size(CARD_DP.dp).background(Color.White)) {
        if (map != null) Box(Modifier.fillMaxWidth().height((CARD_MAP_PX / CARD_DENSITY).dp)) {
            Image(map.image, null, Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize()) {
                for ((p, fill) in listOf(ends.first to Color(0xFF2E7D32), ends.second to Color(0xFFC62828))) {
                    drawCircle(Color.White, 8.dp.toPx(), map.at(p))
                    drawCircle(fill, 6.dp.toPx(), map.at(p))
                }
            }
            // A picture can't link, so each credit carries its licence or where to read it.
            Text(
                sources.joinToString(" · ") { "${it.credit} ${it.licence}" }, fontSize = 7.sp, color = Color.Black,
                modifier = Modifier.align(Alignment.BottomEnd).background(Color.White.copy(alpha = 0.7f)).padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
        Column(Modifier.weight(1f).padding(horizontal = 20.dp, vertical = 14.dp)) {
            Text(run.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(settings.colorOf(run.activity)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(formatDateTime(run.startMs, full = true), settings.nameOf(run.activity)).filter { it.isNotEmpty() }.joinToString(" · "),
                fontSize = 12.sp, color = grey)
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for ((label, value) in stats) Column(Modifier.weight(1f)) {
                    Text(label, fontSize = 11.sp, color = grey)
                    // Long values, like a 20-hour time, shrink to fit their column.
                    Text(value, fontWeight = FontWeight.Medium, color = Color.Black, maxLines = 1, softWrap = false,
                        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = if (map == null) 44.sp else 20.sp))
                }
            }
            Spacer(Modifier.weight(1f))
            Text("Get After It", fontSize = 10.sp, color = grey, modifier = Modifier.align(Alignment.End))
        }
    }
}

/**
 * Elevation, pace (or speed, through [rate]) and heart rate against distance (time for a workout);
 * a touch on any moves the shared cursor.
 */
@Composable
private fun Charts(
    d: ActivityDetail, workout: Boolean, miles: Boolean, speedFirst: Boolean, rate: (Int?) -> String,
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
    val ele = samples.map { it.point.eleM }
    val pace = samples.map { it.paceSKm?.toDouble() }
    val hr = samples.map { it.point.hr?.toDouble() }
    val marks = d.bookmarks.map { d.samples.indexOf(it.at) - shown.first }.filter { it in samples.indices }
    val at = cursor?.minus(shown.first)?.takeIf { it in samples.indices }
    val moveTo = { i: Int -> onCursor(i + shown.first) }
    if (skiRun != null) Text("Run ${skiRun + 1}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
    if (!workout && ele.any { it != null }) {
        Chart("Elevation", xs, ele, xLabel, { formatElevation(it.roundToLong(), miles) }, MaterialTheme.colorScheme.tertiary,
            invert = false, marks, at, moveTo)
    }
    if (!workout && pace.any { it != null }) {
        val onSwitch = { speed = !speed }
        if (speed) {
            // A pace that rounds to 0 s/km is a GPS jump, too fast to have a speed.
            Chart("Speed", xs, pace.map { p -> p?.takeIf { it > 0 }?.let { 1000 / it } }, xLabel, { formatSpeedMps(it, miles) }, MaterialTheme.colorScheme.primary,
                invert = false, marks, at, moveTo, "Show pace" to onSwitch)
        } else {
            Chart("Pace", xs, pace, xLabel, { rate(it.roundToInt()) }, MaterialTheme.colorScheme.primary,
                invert = true, marks, at, moveTo, "Show speed" to onSwitch)
        }
    }
    if (hr.any { it != null }) {
        Chart("Heart rate", xs, hr, xLabel, { "${it.roundToInt()} bpm" }, MaterialTheme.colorScheme.error,
            invert = false, marks, at, moveTo)
    }
}

@Composable
private fun Chart(
    title: String, xs: List<Double>, ys: List<Double?>, xLabel: (Double) -> String, format: (Double) -> String,
    color: Color, invert: Boolean, marks: List<Int>, cursor: Int?, onCursor: (Int) -> Unit,  // marks: bookmarks' sample indexes
    switch: Pair<String, () -> Unit>? = null,  // a tap on the title switches to another view, which the pair names
) {
    val values = ys.filterNotNull().sorted()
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
        Canvas(
            Modifier.fillMaxWidth().height(120.dp).padding(vertical = 8.dp)
                .pointerInput(xs) { detectTapGestures { onCursor(nearest(it.x, size.width)) } }
                .pointerInput(xs) {
                    detectHorizontalDragGestures(onDragStart = { onCursor(nearest(it.x, size.width)) }) { change, _ ->
                        onCursor(nearest(change.position.x, size.width))
                    }
                },
        ) {
            fun y(v: Double): Float {
                val f = ((v.coerceIn(bottom, top) - bottom) / range).toFloat()
                return if (invert) f * size.height else (1 - f) * size.height
            }
            drawLine(axis, Offset(0f, size.height), Offset(size.width, size.height))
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
            for (i in marks) {
                val px = (xs[i] / xMax * size.width).toFloat()
                drawLine(BOOKMARK_COLOR, Offset(px, 0f), Offset(px, size.height), strokeWidth = 2.dp.toPx())
            }
            cursor?.let { i ->
                val px = (xs[i] / xMax * size.width).toFloat()
                drawLine(cursorColor, Offset(px, 0f), Offset(px, size.height), strokeWidth = 1.dp.toPx())
            }
        }
        Row {
            Text("0", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
            Text(xLabel(xs.last()), style = MaterialTheme.typography.labelSmall)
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
    val starts = listOf(d.samples.first().point.timeMs) + d.lapTimes
    val ends = d.lapTimes + d.samples.last().point.timeMs
    laps.forEachIndexed { i, lap ->
        val menu: (@Composable () -> Unit)? = if (i == 0) null else { {
            OverflowMenu("More for lap ${i + 1}", buildList {
                add("Merge into lap $i" to { onLaps(d.lapTimes - d.lapTimes[i - 1]) })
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
            "-${formatElevation((runs.sumOf { it.dropM } / runs.size).roundToLong(), miles)} a run on average",
        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp),
    )
    runs.forEachIndexed { i, r ->
        val hr = hrBetween(points, r.start.timeMs, r.end.timeMs)?.let { (avg, max) -> " · HR $avg avg, $max max" } ?: ""
        ListItem(
            leadingContent = { Box(Modifier.width(12.dp).height(32.dp).background(Color(RUN_COLORS[i % RUN_COLORS.size]), MaterialTheme.shapes.extraSmall)) },
            overlineContent = { Text("Run ${i + 1} · ${formatTime(r.start.timeMs)}") },
            headlineContent = { Text("-${formatElevation(r.dropM.roundToLong(), miles)} over ${formatDistance(r.distM, miles)}") },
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

@Composable
internal fun Zones(zoneMs: LongArray, starts: List<Int>) {
    Heading("Heart rate zones")
    val total = zoneMs.sum().coerceAtLeast(1)
    for (z in starts.indices.reversed()) {
        val bpm = when (z) {
            0 -> "under ${starts[1]}"
            starts.lastIndex -> "${starts[z]}+"
            else -> "${starts[z]}-${starts[z + 1] - 1}"
        }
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

/** Each bookmark's note and where it was made; tapping one shows it and edits its note. */
@Composable
private fun Bookmarks(bookmarks: List<BookmarkAt>, workout: Boolean, miles: Boolean, onEdit: (BookmarkAt) -> Unit) {
    Heading("Bookmarks")
    for (b in bookmarks) {
        val time = formatTime(b.bookmark.timeMs)
        ListItem(
            leadingContent = { Box(Modifier.size(12.dp).background(BOOKMARK_COLOR, CircleShape)) },
            headlineContent = { Text(b.bookmark.note.ifEmpty { "Tap to add a note" }) },
            supportingContent = { Text(if (workout) time else "$time · at ${formatDistance(b.at.distM, miles)}") },
            modifier = Modifier.clickable { onEdit(b) },
        )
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
private const val THUMB_PX = 168
private const val COVER_PX = 1080

/** The map image and how to place a point on it; only drawn for tracks whose every point has a position. */
private class Fitted(val image: ImageBitmap, val zoom: Int, val center: World, val allOffline: Boolean) {
    fun at(p: TrackPoint): Offset {
        val w = worldPixel(p.lat!!, p.lon!!, zoom)
        return Offset((w.x - center.x + image.width / 2).toFloat(), (w.y - center.y + image.height / 2).toFloat())
    }
}

/**
 * The whole track at the closest zoom that fits it, with markers each [splitM] (none when null), at pauses,
 * the start and finish, and [cursor]; for [ski], over the pistes with each run in its color and [shownRun] picked out.
 */
@Composable
private fun ActivityMap(
    d: ActivityDetail, splitM: Double?, ski: Boolean, shownRun: SkiRun?, cursor: Sample?, top: Sample?, settings: Settings, tiles: TileStore,
    pistes: PisteMap, modifier: Modifier,
) {
    val uris = LocalUriHandler.current
    val runs = if (ski) d.skiRuns else emptyList()
    var size by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current.density
    // Read here, not in the producer, which would see the size the next launch is for and draw it twice.
    val drawSize = size
    val fitted by produceState<Fitted?>(null, d, drawSize) {
        if (drawSize.width > 0 && drawSize.height > 0) value = withContext(Dispatchers.IO) { fit(tiles, settings, d.samples, ski, runs, drawSize, density) }
    }
    val labels by produceState(emptyList<MapLabel>(), fitted) {
        val f = fitted ?: return@produceState
        if (ski) value = withContext(Dispatchers.IO) { pisteLabels(pistes, f.center, f.zoom, f.image.width, f.image.height) }
    }
    val measurer = rememberTextMeasurer()
    val markers = remember(d, splitM) {
        if (splitM == null) return@remember emptyList()
        generateSequence(1) { it + 1 }.map { k -> d.samples.firstOrNull { it.distM >= k * splitM } }.takeWhile { it != null }.filterNotNull().toList()
    }
    val start = d.samples.first().point
    // A pin at the start, in whatever app handles map links.
    Box(modifier.onSizeChanged { size = it }.clickable { uris.openUri("geo:0,0?q=${start.lat},${start.lon}") }) {
        val f = fitted
        if (f == null) {
            Text("Loading map…", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.align(Alignment.Center))
            return@Box
        }
        Image(f.image, "Map of the activity", modifier = Modifier.fillMaxSize())
        MapLabels(labels, Modifier.fillMaxSize())
        val cursorColor = MaterialTheme.colorScheme.primary
        Canvas(Modifier.fillMaxSize()) {
            fun dot(p: TrackPoint, fill: Color, radius: Float) {
                drawCircle(Color.White, radius + 2.dp.toPx(), f.at(p))
                drawCircle(fill, radius, f.at(p))
            }
            shownRun?.let { r ->
                val path = Path()
                runPoints(d.samples, r).forEachIndexed { i, p -> f.at(p).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) } }
                drawPath(path, Color.White, style = Stroke(width = 8.dp.toPx()))
                drawPath(path, Color(RUN_COLORS[runs.indexOf(r) % RUN_COLORS.size]), style = Stroke(width = 4.dp.toPx()))
            }
            for (p in d.pauses) dot(p.at.point, Color(0xFFFFA000), 5.dp.toPx())
            for (b in d.bookmarks) dot(b.at.point, BOOKMARK_COLOR, 5.dp.toPx())
            markers.forEachIndexed { i, s ->
                val c = f.at(s.point)
                drawCircle(Color.White, 9.dp.toPx(), c)
                drawCircle(Color.Black, 9.dp.toPx(), c, style = Stroke(1.dp.toPx()))
                val label = measurer.measure("${i + 1}", TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.Black))
                drawText(label, topLeft = Offset(c.x - label.size.width / 2, c.y - label.size.height / 2))
            }
            dot(d.samples.first().point, Color(0xFF2E7D32), 6.dp.toPx())
            dot(d.samples.last().point, Color(0xFFC62828), 6.dp.toPx())
            top?.let {
                dot(it.point, TOP_SPEED_COLOR, 5.dp.toPx())
                val label = measurer.measure("Top", TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TOP_SPEED_COLOR))
                val c = f.at(it.point)
                drawText(label, topLeft = Offset(c.x - label.size.width / 2, c.y - 8.dp.toPx() - label.size.height))
            }
            cursor?.let {
                // A pin whose point is where the chart's cursor is.
                val tip = f.at(it.point)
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
        MapCredit(mapSources(settings, ski, pistes), f.allOffline, Modifier.align(Alignment.BottomEnd))
    }
}

/** Where the activity's top speed was: the ski top speed for [ski], else the max speed; null when there's none. */
private fun topAt(run: RunSummary, ski: Boolean, d: ActivityDetail): Sample? =
    (if (ski) run.topSpeedAtMs else run.maxSpeedAtMs)?.let { t -> d.samples.firstOrNull { it.point.timeMs == t } }

private val TOP_SPEED_COLOR = Color(0xFF6A1B9A)

private fun runPoints(samples: List<Sample>, run: SkiRun) =
    samples.map { it.point }.filter { it.timeMs in run.start.timeMs..run.end.timeMs }

private fun fit(
    store: TileStore, settings: Settings, samples: List<Sample>, ski: Boolean, runs: List<SkiRun>, size: IntSize, density: Float,
): Fitted {
    val width = size.width
    val height = size.height
    // The closest zoom where the track's extent, plus a margin, fits the image.
    val zoom = (17 downTo 2).first { z ->
        val w = samples.map { worldPixel(it.point.lat!!, it.point.lon!!, z) }
        (w.maxOf { it.x } - w.minOf { it.x }) * 1.2 <= width && (w.maxOf { it.y } - w.minOf { it.y }) * 1.2 <= height
    }
    fun dp(n: Int) = (n * density).roundToInt()
    val world = samples.map { worldPixel(it.point.lat!!, it.point.lon!!, zoom) }
    val center = World((world.maxOf { it.x } + world.minOf { it.x }) / 2, (world.maxOf { it.y } + world.minOf { it.y }) / 2)
    val tiles = viewTiles(center, 0.0, width, height).mapNotNull { t -> store.tile(settings, zoom, t.x, t.y, ski)?.let { t to it } }.toMap()
    val lines = if (!ski) listOf(Line(world, TRACK_RGB, dp(3))) else {
        listOf(Line(world, LIFT_RGB, dp(1))) + runs.mapIndexed { i, r ->
            Line(runPoints(samples, r).map { worldPixel(it.lat!!, it.lon!!, zoom) }, RUN_COLORS[i % RUN_COLORS.size] and 0xFFFFFF, dp(2))
        }
    }
    val rgb = composeView(center, 0.0, width, height, tiles, lines)
    for (i in rgb.indices) rgb[i] = rgb[i] or (0xFF shl 24)
    val allOffline = viewTiles(center, 0.0, width, height).all { store.offline(settings, zoom, it.x, it.y) }
    return Fitted(imageOf(rgb, width, height), zoom, center, allOffline)
}

package org.luckyobserver.getafterit.ui

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.luckyobserver.getafterit.R
import org.luckyobserver.getafterit.map.Line
import org.luckyobserver.getafterit.map.PisteMap
import org.luckyobserver.getafterit.map.TileStore
import org.luckyobserver.getafterit.map.World
import org.luckyobserver.getafterit.map.composeView
import org.luckyobserver.getafterit.map.viewTiles
import org.luckyobserver.getafterit.map.worldPixel
import org.luckyobserver.getafterit.metrics.ActivityDetail
import org.luckyobserver.getafterit.metrics.RunSummary
import org.luckyobserver.getafterit.metrics.Sample
import org.luckyobserver.getafterit.metrics.Split
import org.luckyobserver.getafterit.metrics.SkiRun
import org.luckyobserver.getafterit.metrics.TrackPoint
import org.luckyobserver.getafterit.settings.ACTIVITY_PALETTE
import org.luckyobserver.getafterit.settings.Settings
import org.luckyobserver.getafterit.settings.SettingsStore
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val DATE = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.FULL, FormatStyle.SHORT).withZone(ZoneId.systemDefault())
private val TIME = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withZone(ZoneId.systemDefault())
private const val MAP_W = 720
private const val MAP_H = 480
private const val TRACK_RGB = 0x0060FF
// A ski day: lifts and the walks between runs thin and grey, each run in its own color.
private const val LIFT_RGB = 0x707070
private val RUN_COLORS = ACTIVITY_PALETTE.filter { it != ACTIVITY_PALETTE.last() }
// Charts draw at most this many points; more only blurs at phone widths.
private const val CHART_POINTS = 400

/**
 * One activity: map, totals, charts sharing a scrub cursor with the map, splits, climbs, heart rate zones and pauses;
 * for skiing, its runs instead of splits and climbs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityScreen(
    run: RunSummary,
    miles: Boolean,
    /** For the activity's name, whether it's a workout and whether it shows speed. */
    settings: Settings,
    load: suspend () -> ActivityDetail,
    onBack: () -> Unit,
    onShare: () -> Unit,
    onSaveAsRoute: () -> Unit,
    onRename: (String) -> Unit,
    /** Records it as another activity of the same kind, by id. */
    onChangeActivity: (String) -> Unit,
    onDelete: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val detail by produceState<ActivityDetail?>(null, run.file) { value = load() }
    var cursor by remember { mutableStateOf<Int?>(null) }  // index into the samples, from the charts
    var renaming by remember { mutableStateOf(false) }
    var changing by remember { mutableStateOf(false) }
    val sameKind = settings.activities.filter { it.kind == settings.kindOf(run.activity) }
    var shownRun by remember { mutableStateOf<SkiRun?>(null) }
    val workout = settings.isWorkout(run.activity)
    val ski = settings.isSki(run.activity)
    val rate: (Int?) -> String = if (settings.usesSpeed(run.activity)) { p -> formatSpeed(p, miles) } else { p -> formatPace(p, miles) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(run.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), "Back") } },
                actions = {
                    OverflowMenu("More", buildList {
                        add("Share GPX" to onShare)
                        if (!workout) add("Save as route" to onSaveAsRoute)
                        add("Rename" to { renaming = true })
                        if (sameKind.any { it.id != run.activity }) add("Change activity" to { changing = true })
                        add("Delete" to onDelete)
                    })
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
            val splitM = if (miles) METERS_PER_MILE else 1000.0
            // A workout records where it was done, so its map is that spot.
            Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().aspectRatio(MAP_W.toFloat() / MAP_H)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.large)) {
                detail?.let { d ->
                    ActivityMap(d, splitM.takeIf { !ski && !workout }, ski, shownRun, cursor?.let { d.samples[it] }, Modifier.fillMaxSize())
                }
            }
            Text(
                listOf(DATE.format(Instant.ofEpochMilli(run.startMs)), settings.nameOf(run.activity)).filter { it.isNotEmpty() }.joinToString(" · "),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            Totals(run, workout, ski, miles, rate)
            val d = detail
            if (d == null) {
                CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(32.dp))
                return@Column
            }
            Charts(d, workout, miles, if (settings.usesSpeed(run.activity)) "Speed" else "Pace", rate, cursor) { cursor = it }
            if (ski) {
                if (d.skiRuns.isNotEmpty()) SkiRuns(d.skiRuns, miles, shownRun) { shownRun = it.takeIf { it != shownRun } }
            } else {
                if (d.laps.isNotEmpty()) Laps(d.laps, miles, rate)
                if (!workout && d.splits.isNotEmpty()) Splits(d, miles, rate)
                if (d.climbs.isNotEmpty()) Climbs(d, miles) { cursor = d.samples.indexOf(it) }
            }
            if (d.zoneMs.any { it > 0 }) Zones(d.zoneMs, d.zoneStarts)
            if (d.pauses.isNotEmpty()) Pauses(d, miles) { cursor = d.samples.indexOf(it) }
        }
    }
    if (changing) {
        ChoiceDialog("Activity", sameKind.map { it.name }, sameKind.indexOfFirst { it.id == run.activity },
            onDismiss = { changing = false }) {
            onChangeActivity(sameKind[it].id)
            changing = false
        }
    }
    if (renaming) {
        RenameDialog("Rename activity", run.title, taken = emptyList(), onDismiss = { renaming = false }) {
            onRename(it)
            renaming = false
        }
    }
}

@Composable
private fun Totals(run: RunSummary, workout: Boolean, ski: Boolean, miles: Boolean, rate: (Int?) -> String) {
    val cells = if (workout) {
        listOf("Time" to formatDuration(run.elapsedMs / 1000), "Avg HR" to (run.avgHr?.toString() ?: "--"),
            "Max HR" to (run.maxHr?.toString() ?: "--"))
    } else if (ski) {
        listOf(
            "Runs" to "${run.skiRuns}",
            "Vertical" to "-" + formatElevation(run.descentM.roundToLong(), miles),
            "Downhill" to formatDistance(run.downhillM, miles),
            "Top speed" to formatSpeedMps(run.topSpeedMps, miles),
            "Avg speed" to if (run.downhillMs > 0) formatSpeedMps(run.downhillM * 1000 / run.downhillMs, miles) else "--",
            "Max altitude" to (run.maxEleM?.let { formatElevation(it.roundToLong(), miles) } ?: "--"),
            "On runs" to formatDuration(run.downhillMs / 1000),
            "On lifts" to formatDuration(run.liftMs / 1000),
            "Elapsed" to formatDuration(run.elapsedMs / 1000),
        )
    } else {
        listOf(
            "Distance" to formatDistance(run.distM, miles),
            "Moving time" to formatDuration(run.movingMs / 1000),
            "Climb" to "+" + formatElevation(run.gainM.roundToLong(), miles),
            "Elapsed" to formatDuration(run.elapsedMs / 1000),
            "Average" to rate(if (run.distM > 0) (run.movingMs / run.distM).roundToInt() else null),
            "Avg HR" to (run.avgHr?.toString() ?: "--"),
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
        for (row in cells.chunked(3)) {
            Row {
                for ((label, value) in row) {
                    Column(Modifier.weight(1f)) {
                        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(value, style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"))
                    }
                }
            }
        }
    }
}

/**
 * Elevation, pace (or speed, through [rate]) and heart rate against distance (time for a workout);
 * a touch on any moves the shared cursor.
 */
@Composable
private fun Charts(
    d: ActivityDetail, workout: Boolean, miles: Boolean, rateTitle: String, rate: (Int?) -> String, cursor: Int?, onCursor: (Int) -> Unit,
) {
    val t0 = d.samples.first().point.timeMs
    val xs = d.samples.map { if (workout) (it.point.timeMs - t0) / 1000.0 else it.distM }
    val xLabel: (Double) -> String = if (workout) { x -> formatDuration(x.toLong()) } else { x -> formatDistance(x, miles) }
    val ele = d.samples.map { it.point.eleM }
    val pace = d.samples.map { it.paceSKm?.toDouble() }
    val hr = d.samples.map { it.point.hr?.toDouble() }
    if (!workout && ele.any { it != null }) {
        Chart("Elevation", xs, ele, xLabel, { formatElevation(it.roundToLong(), miles) }, MaterialTheme.colorScheme.tertiary,
            invert = false, cursor, onCursor)
    }
    if (!workout && pace.any { it != null }) {
        Chart(rateTitle, xs, pace, xLabel, { rate(it.roundToInt()) }, MaterialTheme.colorScheme.primary,
            invert = true, cursor, onCursor)
    }
    if (hr.any { it != null }) {
        Chart("Heart rate", xs, hr, xLabel, { "${it.roundToInt()} bpm" }, MaterialTheme.colorScheme.error,
            invert = false, cursor, onCursor)
    }
}

@Composable
private fun Chart(
    title: String, xs: List<Double>, ys: List<Double?>, xLabel: (Double) -> String, format: (Double) -> String,
    color: Color, invert: Boolean, cursor: Int?, onCursor: (Int) -> Unit,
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
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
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
private fun Laps(laps: List<Split>, miles: Boolean, rate: (Int?) -> String) {
    Heading("Laps")
    val style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
    @Composable
    fun Cells(a: String, b: String, c: String, e: String, weight: FontWeight = FontWeight.Normal) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            Text(a, style = style, fontWeight = weight, modifier = Modifier.width(56.dp))
            Text(b, style = style, fontWeight = weight, modifier = Modifier.weight(1f))
            Text(c, style = style, fontWeight = weight, modifier = Modifier.weight(1f))
            Text(e, style = style, fontWeight = weight, modifier = Modifier.weight(1f))
        }
    }
    Cells("Lap", "Time", "Distance", "Average", FontWeight.Bold)
    laps.forEachIndexed { i, lap ->
        Cells(
            "${i + 1}",
            formatDuration(lap.movingMs / 1000),
            formatDistance(lap.distM, miles),
            if (lap.distM > 0) rate((lap.movingMs / lap.distM).roundToInt()) else "--",
        )
    }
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
        val label = if (s.distM < splitM - 1) String.format(java.util.Locale.US, "%.2f", i + s.distM / splitM) else "${i + 1}"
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

/** Each ski run in the color it has on the map; tapping one picks it out on the map. */
@Composable
private fun SkiRuns(runs: List<SkiRun>, miles: Boolean, shown: SkiRun?, onShow: (SkiRun) -> Unit) {
    Heading("Runs")
    runs.forEachIndexed { i, r ->
        ListItem(
            leadingContent = { Box(Modifier.width(12.dp).height(32.dp).background(Color(RUN_COLORS[i % RUN_COLORS.size]), MaterialTheme.shapes.extraSmall)) },
            overlineContent = { Text("Run ${i + 1} · ${TIME.format(Instant.ofEpochMilli(r.start.timeMs))}") },
            headlineContent = { Text("-${formatElevation(r.dropM.roundToLong(), miles)} over ${formatDistance(r.distM, miles)}") },
            supportingContent = { Text("${formatDuration((r.end.timeMs - r.start.timeMs) / 1000)} · top ${formatSpeedMps(r.topMps, miles)}") },
            tonalElevation = if (r == shown) 4.dp else 0.dp,
            modifier = Modifier.clickable { onShow(r) },
        )
    }
}

@Composable
private fun Zones(zoneMs: LongArray, starts: List<Int>) {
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

/** The map image and how to place a point on it. */
private class Fitted(val image: ImageBitmap, val zoom: Int, val center: World) {
    fun at(p: TrackPoint, scale: Float): Offset {
        val w = worldPixel(p.lat, p.lon, zoom)
        return Offset(((w.x - center.x + MAP_W / 2) * scale).toFloat(), ((w.y - center.y + MAP_H / 2) * scale).toFloat())
    }
}

/**
 * The whole track at the closest zoom that fits it, with markers each [splitM] (none when null), at pauses,
 * the start and finish, and [cursor]; for [ski], over the pistes with each run in its color and [shownRun] picked out.
 */
@Composable
private fun ActivityMap(d: ActivityDetail, splitM: Double?, ski: Boolean, shownRun: SkiRun?, cursor: Sample?, modifier: Modifier) {
    val context = LocalContext.current
    val runs = if (ski) d.skiRuns else emptyList()
    val fitted by produceState<Fitted?>(null, d) {
        value = withContext(Dispatchers.IO) { fit(TileStore(context), SettingsStore.get(context), d.samples, ski, runs) }
    }
    val measurer = rememberTextMeasurer()
    val markers = remember(d, splitM) {
        if (splitM == null) return@remember emptyList()
        generateSequence(1) { it + 1 }.map { k -> d.samples.firstOrNull { it.distM >= k * splitM } }.takeWhile { it != null }.filterNotNull().toList()
    }
    val start = d.samples.first().point
    // A pin at the start, in whatever app handles map links.
    Box(modifier.clickable { context.startActivity(Intent(Intent.ACTION_VIEW, "geo:0,0?q=${start.lat},${start.lon}".toUri())) }) {
        val f = fitted
        if (f == null) {
            Text("Loading map…", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.align(Alignment.Center))
            return@Box
        }
        Image(f.image, "Map of the activity", contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
        val cursorColor = MaterialTheme.colorScheme.primary
        Canvas(Modifier.fillMaxSize()) {
            val scale = size.width / MAP_W
            fun dot(p: TrackPoint, fill: Color, radius: Float) {
                drawCircle(Color.White, radius + 2.dp.toPx(), f.at(p, scale))
                drawCircle(fill, radius, f.at(p, scale))
            }
            shownRun?.let { r ->
                val path = Path()
                runPoints(d.samples, r).forEachIndexed { i, p -> f.at(p, scale).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) } }
                drawPath(path, Color.White, style = Stroke(width = 8.dp.toPx()))
                drawPath(path, Color(RUN_COLORS[runs.indexOf(r) % RUN_COLORS.size]), style = Stroke(width = 4.dp.toPx()))
            }
            for (p in d.pauses) dot(p.at.point, Color(0xFFFFA000), 5.dp.toPx())
            markers.forEachIndexed { i, s ->
                val c = f.at(s.point, scale)
                drawCircle(Color.White, 9.dp.toPx(), c)
                drawCircle(Color.Black, 9.dp.toPx(), c, style = Stroke(1.dp.toPx()))
                val label = measurer.measure("${i + 1}", TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.Black))
                drawText(label, topLeft = Offset(c.x - label.size.width / 2, c.y - label.size.height / 2))
            }
            dot(d.samples.first().point, Color(0xFF2E7D32), 6.dp.toPx())
            dot(d.samples.last().point, Color(0xFFC62828), 6.dp.toPx())
            cursor?.let { dot(it.point, cursorColor, 7.dp.toPx()) }
        }
        Text(
            SettingsStore.get(context).attribution + if (ski) "\n" + PisteMap.attribution(context) else "",
            style = MaterialTheme.typography.labelSmall,
            color = Color.Black,
            modifier = Modifier.align(Alignment.BottomStart).background(Color.White.copy(alpha = 0.7f)).padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

private fun runPoints(samples: List<Sample>, run: SkiRun) =
    samples.map { it.point }.filter { it.timeMs in run.start.timeMs..run.end.timeMs }

private fun fit(store: TileStore, settings: Settings, samples: List<Sample>, ski: Boolean, runs: List<SkiRun>): Fitted {
    // The closest zoom where the track's extent, plus a margin, fits the image.
    val zoom = (17 downTo 2).first { z ->
        val w = samples.map { worldPixel(it.point.lat, it.point.lon, z) }
        (w.maxOf { it.x } - w.minOf { it.x }) * 1.2 <= MAP_W && (w.maxOf { it.y } - w.minOf { it.y }) * 1.2 <= MAP_H
    }
    val world = samples.map { worldPixel(it.point.lat, it.point.lon, zoom) }
    val center = World((world.maxOf { it.x } + world.minOf { it.x }) / 2, (world.maxOf { it.y } + world.minOf { it.y }) / 2)
    val tiles = viewTiles(center, 0.0, MAP_W, MAP_H).mapNotNull { t -> store.tile(settings, zoom, t.x, t.y, ski)?.let { t to it } }.toMap()
    val lines = if (!ski) listOf(Line(world, TRACK_RGB, 6)) else {
        listOf(Line(world, LIFT_RGB, 2)) + runs.mapIndexed { i, r ->
            Line(runPoints(samples, r).map { worldPixel(it.lat, it.lon, zoom) }, RUN_COLORS[i % RUN_COLORS.size] and 0xFFFFFF, 5)
        }
    }
    val rgb = composeView(center, 0.0, MAP_W, MAP_H, tiles, lines)
    for (i in rgb.indices) rgb[i] = rgb[i] or (0xFF shl 24)
    return Fitted(Bitmap.createBitmap(rgb, MAP_W, MAP_H, Bitmap.Config.ARGB_8888).asImageBitmap(), zoom, center)
}

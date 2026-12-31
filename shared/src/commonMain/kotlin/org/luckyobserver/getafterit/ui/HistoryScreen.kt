package org.luckyobserver.getafterit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import org.luckyobserver.getafterit.course.LatLon
import kotlin.math.PI
import kotlin.math.cos
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.luckyobserver.getafterit.resources.Res
import org.luckyobserver.getafterit.resources.ic_chevron_right
import org.luckyobserver.getafterit.resources.ic_history
import org.luckyobserver.getafterit.resources.ic_route
import org.luckyobserver.getafterit.resources.ic_timer
import org.luckyobserver.getafterit.resources.ic_trending_up
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDivider
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.luckyobserver.getafterit.metrics.Calendar
import org.luckyobserver.getafterit.metrics.Period
import org.luckyobserver.getafterit.metrics.Records
import org.luckyobserver.getafterit.metrics.RunSummary
import org.luckyobserver.getafterit.settings.Settings
import org.luckyobserver.getafterit.settings.SummaryStat
import org.luckyobserver.getafterit.metrics.totals
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.plus
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import org.luckyobserver.getafterit.resources.ic_close
import org.luckyobserver.getafterit.resources.ic_search
import androidx.compose.material3.OutlinedTextField


/**
 * The activities in the period or range shown, newest first; All shows every recorded and imported one.
 * Picking activity types narrows everything on the screen to those types.
 * [importProblems] lists files the last import couldn't read.
 */
@Composable
fun HistoryScreen(
    runs: List<RunSummary>,
    miles: Boolean,
    /** Activity types' names, colors and kinds. */
    settings: Settings,
    importProblems: String?,
    onImportFolder: () -> Unit,
    onShareRun: (RunSummary) -> Unit,
    onShareImage: (RunSummary) -> Unit,
    onAttach: (RunSummary) -> Unit,
    onTakePhoto: (RunSummary) -> Unit,
    onSaveAsRoute: (RunSummary) -> Unit,
    onChangeActivity: (RunSummary, String) -> Unit,
    onDelete: (RunSummary) -> Unit,
    onOpen: (RunSummary) -> Unit,
    /** An activity's map picture, small, for its thumbnail; null without positions. */
    mapPicture: suspend (RunSummary) -> ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    if (runs.isEmpty() && importProblems == null) {
        EmptyState(
            Res.drawable.ic_history, "No activities yet",
            "Each activity is saved here when it stops. Import past ones from OpenTracks (export each track as a file " +
                "into a folder) or any GPX, KML or KMZ files.",
            "Import folder", onImportFolder, modifier,
        )
        return
    }
    val cal = remember(settings.weekStart) { calendar(settings) }
    var shown by rememberSaveable(stateSaver = SHOWN_SAVER) { mutableStateOf(Shown(Period.WEEK, cal.start(Period.WEEK, cal.today()))) }
    val types = remember(runs) { runs.map { it.activity }.distinct() }
    var picked by rememberSaveable { mutableStateOf(emptySet<String>()) }  // none picked: every type
    val kept = if (picked.isEmpty()) runs else runs.filter { it.activity in picked }
    var query by rememberSaveable { mutableStateOf("") }
    val words = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    // A search looks through every activity of the picked types, whatever the period.
    val listed = if (words.isNotEmpty()) {
        kept.filter { run -> words.all { w -> listOf(run.title, run.notes, settings.nameOf(run.activity)).any { it.contains(w, ignoreCase = true) } } }
    } else {
        shown.span(cal)?.let { (from, until) -> cal.between(kept, from, until) } ?: kept
    }
    var deleting by remember { mutableStateOf<RunSummary?>(null) }
    deleting?.let { run -> DeleteDialog(run, onDismiss = { deleting = null }, onDelete = { onDelete(run) }) }
    var changing by remember { mutableStateOf<RunSummary?>(null) }
    changing?.let { run -> ChangeActivityDialog(run, settings, onDismiss = { changing = null }, onChange = { onChangeActivity(run, it) }) }
    LazyColumn(modifier) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search names and notes") },
                leadingIcon = { Icon(painterResource(Res.drawable.ic_search), null) },
                trailingIcon = if (query.isEmpty()) null else {
                    { IconButton(onClick = { query = "" }) { Icon(painterResource(Res.drawable.ic_close), "Clear the search") } }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp),
            )
        }
        if (types.size > 1) {
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 16.dp),
                ) {
                    types.forEach { type ->
                        FilterChip(
                            selected = type in picked,
                            onClick = { picked = if (type in picked) picked - type else picked + type },
                            label = { Text(settings.nameOf(type).ifEmpty { "No type" }) },
                            leadingIcon = { Box(Modifier.size(10.dp).clip(CircleShape).background(Color(settings.colorOf(type)))) },
                        )
                    }
                }
            }
        }
        if (words.isEmpty()) item { Summary(kept, miles, settings, onOpen, mapPicture, cal, shown) { shown = it } }
        else item {
            Text(if (listed.isEmpty()) "Nothing matches." else "${listed.size} found", style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(16.dp))
        }
        importProblems?.let {
            item {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp))
            }
        }
        items(listed, key = { it.file }) { run ->
            RunItem(run, miles, settings, mapPicture, onClick = { onOpen(run) }) {
                OverflowMenu(
                    "More for ${run.title}",
                    activityMenuItems(
                        run = run,
                        settings = settings,
                        onShare = { onShareRun(run) },
                        onShareImage = { onShareImage(run) },
                        onSaveAsRoute = { onSaveAsRoute(run) },
                        onAttach = { onAttach(run) },
                        onTakePhoto = { onTakePhoto(run) },
                        onChangeActivity = { changing = run },
                        onDelete = { deleting = run },
                    ),
                )
            }
        }
    }
}

/** The period's totals in a ruled grid of two columns, units in the labels, as the recording screen shows its stats. */
@Composable
private fun Totals(totals: List<Triple<DrawableResource, String, String>>) {
    val colors = MaterialTheme.colorScheme
    Column {
        for (pair in totals.chunked(2)) {
            HorizontalDivider(color = colors.outlineVariant)
            Row(Modifier.height(IntrinsicSize.Min)) {
                pair.forEachIndexed { i, (icon, label, value) ->
                    if (i == 1) VerticalDivider(color = colors.outlineVariant)
                    val (number, unit) = splitUnit(value)
                    Column(Modifier.weight(1f).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(icon), null, tint = colors.onSurfaceVariant, modifier = Modifier.padding(end = 4.dp).size(16.dp))
                            Text(if (unit == null) label else "$label ($unit)", style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant, maxLines = 1)
                        }
                        Text(number, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                            maxLines = 1)
                    }
                }
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
    }
}

/**
 * An activity on a card edged in its activity's colour: name, date and outline, and the summary's first three stats,
 * each by its icon.
 */
@Composable
internal fun RunItem(
    run: RunSummary, miles: Boolean, settings: Settings, mapPicture: suspend (RunSummary) -> ImageBitmap?, onClick: () -> Unit,
    trailing: @Composable (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val muted = colors.onSurfaceVariant
    val color = Color(settings.colorOf(run.activity))
    val bold = FontWeight.Bold
    Surface(onClick = onClick, color = colors.surfaceContainerLow, shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(6.dp).fillMaxHeight().background(color))
            Column(Modifier.weight(1f).padding(12.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(run.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = bold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(listOf(formatDateTime(run.startMs, full = false), settings.nameOf(run.activity)).filter { it.isNotEmpty() }.joinToString(" · "),
                            style = MaterialTheme.typography.labelMedium, color = muted)
                    }
                    if (run.outline.size > 1) {
                        // The outline while the map picture is read, or drawn the first time.
                        val picture by produceState<ImageBitmap?>(null, run.file, run.parts.size) { value = mapPicture(run) }
                        picture?.let { Image(it, null, Modifier.size(THUMB_W, THUMB_H).clip(MaterialTheme.shapes.small), contentScale = ContentScale.Crop) }
                            ?: Outline(run.outline, color)
                    }
                    // In a thumbnail's place, so the cards line up.
                    else Box(Modifier.size(THUMB_W, THUMB_H).clip(MaterialTheme.shapes.small).background(colors.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(color))
                    }
                }
                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    settings.summaryOf(run.activity).take(3).forEach { stat ->
                        val (number, unit) = splitUnit(summaryValue(stat, run, miles))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(summaryIcon(stat)), stat.label, tint = muted, modifier = Modifier.padding(end = 4.dp).size(16.dp))
                            Text(number, style = MaterialTheme.typography.titleMedium.copy(fontWeight = bold, fontFeatureSettings = "tnum"))
                            (unit ?: COUNTED[stat])?.let { Text(" $it", style = MaterialTheme.typography.labelMedium, color = muted) }
                        }
                    }
                }
            }
            trailing?.let { Box(Modifier.padding(top = 4.dp)) { it() } }
        }
    }
}

// What a number with no unit counts, where its icon alone doesn't say: an average and a maximum share the heart.
private val COUNTED = mapOf(SummaryStat.AVG_HR to "avg", SummaryStat.MAX_HR to "max", SummaryStat.RUNS to "runs", SummaryStat.LIFTS to "lifts")

// The map picture's shape.
private val THUMB_W = 84.dp
private val THUMB_H = 56.dp

/** A small picture of the route [places] trace, in the activity's [color]. */
@Composable
private fun Outline(places: List<LatLon>, color: Color) {
    val background = MaterialTheme.colorScheme.surfaceContainerHigh
    Canvas(Modifier.size(THUMB_W, THUMB_H).clip(MaterialTheme.shapes.small).background(background).padding(6.dp)) {
        // Longitude narrows away from the equator, so it's scaled to match latitude.
        val xScale = cos(places.map { it.lat }.average() * PI / 180)
        val xs = places.map { it.lon * xScale }
        val ys = places.map { -it.lat }
        val spanX = (xs.max() - xs.min()).coerceAtLeast(1e-9)
        val spanY = (ys.max() - ys.min()).coerceAtLeast(1e-9)
        val scale = minOf(size.width / spanX, size.height / spanY)
        // Centred in the square, whichever way it's long.
        val dx = (size.width - spanX * scale) / 2
        val dy = (size.height - spanY * scale) / 2
        val path = Path()
        places.indices.forEach { i ->
            val x = (dx + (xs[i] - xs.min()) * scale).toFloat()
            val y = (dy + (ys[i] - ys.min()) * scale).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private const val WEEK_LABEL = "MMM d"
private const val MONTH_LABEL = "MMM"
private const val MONTH_YEAR_LABEL = "MMMM yyyy"
private const val RANGE_MONTH_LABEL = "MMM yyyy"
private const val DAY_MS = 86_400_000L
private const val RANGE_LABEL = "MMM d, yyyy"
private const val YEAR_LABEL = "yyyy"

/** What History shows: the [period] beginning [start] or, when [range] (first and last day) is set, that range. */
private val SHOWN_SAVER = listSaver<Shown, String?>(
    save = { listOf(it.period.name, it.start.toString(), it.range?.first?.toString(), it.range?.second?.toString()) },
    restore = { (period, start, from, to) ->
        Shown(Period.valueOf(period!!), LocalDate.parse(start!!), from?.let { LocalDate.parse(it) to LocalDate.parse(to!!) })
    },
)

private data class Shown(val period: Period, val start: LocalDate, val range: Pair<LocalDate, LocalDate>? = null) {
    /** The first day shown and the day after the last; null for All. */
    fun span(cal: Calendar): Pair<LocalDate, LocalDate>? = when {
        range != null -> range.first to range.second.plus(1, DateTimeUnit.DAY)
        period == Period.ALL -> null
        else -> start to cal.next(period, start)
    }
}

/**
 * Totals for the period shown and its calendar;
 * All shows records instead of a calendar. A custom range shows its totals and the weeks, months or mini
 * months that cover it, or nothing above the list when it's one day.
 * Tapping a day opens its activity, or lists them when there are several.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Summary(
    runs: List<RunSummary>,
    miles: Boolean,
    settings: Settings,
    onOpen: (RunSummary) -> Unit,
    mapPicture: suspend (RunSummary) -> ImageBitmap?,
    cal: Calendar,
    shown: Shown,
    onShown: (Shown) -> Unit,
) {
    val (period, start, range) = shown
    val today = cal.today()
    val isCurrent = start == cal.start(period, today)
    val oneDay = range != null && range.first == range.second
    val current = remember(runs, shown, settings) {
        totals(when {
            range != null -> cal.between(runs, range.first, range.second.plus(1, DateTimeUnit.DAY))
            period == Period.ALL -> runs
            else -> cal.between(runs, start, cal.next(period, start))
        }, settings::isWorkout)
    }
    val records = remember(runs, settings) { Records(runs, settings::isWorkout, settings::isSki) }
    val byDay = remember(runs) { runs.groupBy { cal.day(it) } }
    var dayRuns by remember { mutableStateOf<List<RunSummary>?>(null) }
    val pick = { day: List<RunSummary> -> if (day.size == 1) onOpen(day.single()) else dayRuns = day }
    var picking by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(16.dp)) {
        // No check icons: five segments with them don't fit a phone's width.
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            HISTORY_PERIODS.forEachIndexed { i, p ->
                SegmentedButton(
                    selected = range == null && p == period,
                    onClick = { onShown(Shown(p, cal.start(p, today))) },
                    shape = SegmentedButtonDefaults.itemShape(i, HISTORY_PERIODS.size + 1),
                    icon = {},
                ) {
                    Text(p.name.lowercase().replaceFirstChar { it.uppercase() })
                }
            }
            SegmentedButton(
                selected = range != null,
                onClick = { picking = true },
                shape = SegmentedButtonDefaults.itemShape(HISTORY_PERIODS.size, HISTORY_PERIODS.size + 1),
                icon = {},
            ) { Text("Custom") }
        }
        if (range != null) {
            Text(
                if (oneDay) formatDay(range.first, full = true) else "${formatDate(range.first, RANGE_LABEL)} – ${formatDate(range.second, RANGE_LABEL)}",
                style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clickable { picking = true }.padding(vertical = 12.dp),
            )
        } else if (period != Period.ALL) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onShown(shown.copy(start = cal.previous(period, start))) }) {
                    Icon(painterResource(Res.drawable.ic_chevron_right), "Previous ${period.name.lowercase()}", Modifier.rotate(180f))
                }
                Text(
                    periodTitle(period, start),
                    style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                )
                IconButton(enabled = !isCurrent, onClick = { onShown(shown.copy(start = cal.next(period, start))) }) {
                    Icon(painterResource(Res.drawable.ic_chevron_right), "Next ${period.name.lowercase()}")
                }
            }
        }
        if (oneDay) return@Column
        Totals(listOf(
            Triple(Res.drawable.ic_history, "Activities", current.count.toString()),
            Triple(Res.drawable.ic_timer, "Time", formatDuration(current.movingMs / 1000)),
            Triple(Res.drawable.ic_route, "Distance", formatDistance(current.distM, miles)),
            Triple(Res.drawable.ic_trending_up, "Climb", formatElevation(current.gainM.roundToLong(), miles)),
        ))
        val days = Days(byDay, settings::colorOf, today, range?.let { it.first..it.second }, pick)
        when {
            range != null -> {
                val (from, to) = range
                val months = generateSequence(LocalDate(from.year, from.month, 1)) { it.plus(1, DateTimeUnit.MONTH) }.takeWhile { it <= to }.toList()
                when {
                    to < from.plus(1, DateTimeUnit.WEEK) -> Weeks(
                        generateSequence(cal.start(Period.WEEK, from)) { it.plus(1, DateTimeUnit.WEEK) }.takeWhile { it <= to }.toList(),
                        null, compact = false, days,
                    )
                    to < from.plus(1, DateTimeUnit.MONTH) -> months.forEach { month ->
                        Text(formatDate(month, MONTH_YEAR_LABEL), style = MaterialTheme.typography.labelMedium)
                        Weeks(weeksOf(month, cal), month.month, compact = false, days)
                    }
                    else -> MiniMonths(months, RANGE_MONTH_LABEL, cal, days)
                }
            }
            period == Period.WEEK -> Weeks(listOf(start), null, compact = false, days)
            period == Period.MONTH -> Weeks(weeksOf(start, cal), start.month, compact = false, days)
            period == Period.YEAR -> MiniMonths((0L until 12L).map { start.plus(it, DateTimeUnit.MONTH) }, MONTH_LABEL, cal, days)
        }
        shown.span(cal)?.let { (from, until) ->
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                cal.between(runs, from, until).map { it.activity }.distinct().forEach { type ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(Color(settings.colorOf(type))))
                        Text(settings.nameOf(type).ifEmpty { "No type" }, style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }
        }
    }
    if (picking) {
        // The picker's dates are midnight UTC in millis.
        val state = rememberDateRangePickerState(range?.first?.let { it.toEpochDays() * DAY_MS }, range?.second?.let { it.toEpochDays() * DAY_MS })
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(enabled = state.selectedStartDateMillis != null, onClick = {
                    val from = LocalDate.fromEpochDays(state.selectedStartDateMillis!! / DAY_MS)
                    onShown(shown.copy(range = from to (state.selectedEndDateMillis?.let { LocalDate.fromEpochDays(it / DAY_MS) } ?: from)))
                    picking = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        ) {
            DateRangePicker(state, Modifier.weight(1f))
        }
    }
    dayRuns?.let { day ->
        ModalBottomSheet(onDismissRequest = { dayRuns = null }) {
            Text(formatDay(cal.day(day.first()), full = true), style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp))
            day.forEach { run ->
                RunItem(run, miles, settings, mapPicture, onClick = {
                    dayRuns = null
                    onOpen(run)
                })
            }
        }
    }
    if (range != null || period != Period.ALL) {
        HorizontalDivider()
        return
    }
    Text("Records", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp))
    recordItems(records, miles).forEach { (label, run, value) ->
        ListItem(
            overlineContent = { Text(label) },
            headlineContent = { Text(value) },
            supportingContent = { Text(formatDateTime(run.startMs, full = false)) },
            modifier = Modifier.clickable { onOpen(run) },
        )
    }
    HorizontalDivider()
}

/** Each record there is: what it is, its activity and its value, in words. */
internal fun recordItems(records: Records, miles: Boolean): List<Triple<String, RunSummary, String>> = listOfNotNull(
    records.longest?.let { Triple("Longest", it, formatDistance(it.distM, miles)) },
    records.mostClimb?.let { Triple("Most climb", it, formatElevation(it.gainM.roundToLong(), miles)) },
    records.longestTime?.let { Triple("Longest time", it, formatDuration(it.movingMs / 1000)) },
    records.fastest?.let { Triple("Fastest (5 km+)", it, formatPace((it.movingMs / it.distM).roundToInt(), miles)) },
    records.longestWorkout?.let { Triple("Longest workout", it, formatDuration(it.timeMs / 1000)) },
    records.highestAvgHr?.let { Triple("Highest workout avg HR", it, "${it.avgHr} bpm") },
    records.topSpeed?.let { Triple("Top speed skiing", it, formatSpeedMps(it.topSpeedMps, miles)) },
    records.mostVertical?.let { Triple("Most vertical in a ski day", it, formatElevation(it.descentM.roundToLong(), miles)) },
    records.mostRuns?.let { Triple("Most runs in a ski day", it, "${it.skiRuns}") },
    records.longestRun?.let { Triple("Longest ski run", it, formatDistance(it.longestRunM, miles)) },
    records.tallestRun?.let { Triple("Tallest ski run", it, formatElevation(it.tallestRunM.roundToLong(), miles)) },
    records.peakAltitude?.let { Triple("Peak altitude skiing", it, formatElevation(it.maxEleM!!.roundToLong(), miles)) },
)

/** The week, month, year or season beginning [start], as "Dec 6 – Dec 12", "December 2026", "2026" or "2026–27 season". */
internal fun periodTitle(period: Period, start: LocalDate) = when (period) {
    Period.WEEK -> "${formatDate(start, WEEK_LABEL)} – ${formatDate(start.plus(6, DateTimeUnit.DAY), WEEK_LABEL)}"
    Period.MONTH -> formatDate(start, MONTH_YEAR_LABEL)
    Period.YEAR, Period.ALL -> formatDate(start, YEAR_LABEL)
    Period.SEASON -> if (start.month == Month.JANUARY) "${start.year} season" else "${start.year}–${(start.year + 1) % 100} season"
}

/** History has no ski seasons; Stats shows them for skiing. */
private val HISTORY_PERIODS = listOf(Period.WEEK, Period.MONTH, Period.YEAR, Period.ALL)

/** The weeks, by their first day, that hold a day of [month]. */
private fun weeksOf(month: LocalDate, cal: Calendar) =
    generateSequence(cal.start(Period.WEEK, month)) { it.plus(1, DateTimeUnit.WEEK) }.takeWhile { it < month.plus(1, DateTimeUnit.MONTH) }.toList()

/**
 * What every day cell needs: each day's activities, their colors, which day is today, the custom range
 * (days outside it are greyed out) and what tapping does.
 */
private class Days(
    val byDay: Map<LocalDate, List<RunSummary>>,
    val colorOf: (String) -> Int,
    val today: LocalDate,
    val range: ClosedRange<LocalDate>?,
    val onPick: (List<RunSummary>) -> Unit,
)

/** Small month calendars, three across, each under its name in [label]. */
@Composable
private fun MiniMonths(months: List<LocalDate>, label: String, cal: Calendar, days: Days) {
    months.chunked(3).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { month ->
                Column(Modifier.weight(1f)) {
                    Text(formatDate(month, label), style = MaterialTheme.typography.labelSmall)
                    Weeks(weeksOf(month, cal), month.month, compact = true, days)
                }
            }
            // Keep a short last row's months the same width as the rest.
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** A row of days per week in [weeks], under weekday initials unless [compact]; with [month], days outside it stay blank. */
@Composable
private fun Weeks(weeks: List<LocalDate>, month: Month?, compact: Boolean, days: Days) {
    Column {
        if (!compact) {
            Row {
                (0L until 7L).forEach {
                    Text(formatDate(weeks.first().plus(it, DateTimeUnit.DAY), "EEEEE"),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                }
            }
        }
        weeks.forEach { week ->
            Row {
                (0L until 7L).map { week.plus(it, DateTimeUnit.DAY) }.forEach { d ->
                    if (month == null || d.month == month) DayCell(d, days, compact, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** One day: a stripe per activity type done that day, stacked top to bottom; an empty day is outlined. */
@Composable
private fun DayCell(day: LocalDate, days: Days, compact: Boolean, modifier: Modifier) {
    val runs = days.byDay[day].orEmpty()
    val inRange = days.range?.contains(day) ?: true
    val stripes = runs.map { it.activity }.distinct().map { Color(days.colorOf(it)) }
    val outline = MaterialTheme.colorScheme.outlineVariant
    val ring = MaterialTheme.colorScheme.onSurface
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.aspectRatio(1f).padding(if (compact) 1.dp else 2.dp).alpha(if (inRange) 1f else 0.3f).clip(RoundedCornerShape(3.dp))
            .clickable(enabled = inRange && runs.isNotEmpty()) { days.onPick(runs) }
            .drawBehind {
                if (stripes.isEmpty()) {
                    drawRect(outline, style = Stroke(1.dp.toPx()))
                } else {
                    val h = size.height / stripes.size
                    stripes.forEachIndexed { i, c -> drawRect(c, Offset(0f, i * h), Size(size.width, h)) }
                }
                if (day == days.today) drawRect(ring, style = Stroke(2.dp.toPx()))
            },
    ) {
        if (!compact) {
            Text(
                day.day.toString(),
                style = MaterialTheme.typography.labelMedium.copy(shadow = if (stripes.isEmpty()) null else Shadow(Color.Black, blurRadius = 4f)),
                color = if (stripes.isEmpty()) MaterialTheme.colorScheme.onSurface else Color.White,
            )
        }
    }
}

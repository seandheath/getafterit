package org.luckyobserver.getafterit.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.luckyobserver.getafterit.R
import org.luckyobserver.getafterit.metrics.Calendar
import org.luckyobserver.getafterit.metrics.Period
import org.luckyobserver.getafterit.metrics.Records
import org.luckyobserver.getafterit.metrics.RunSummary
import org.luckyobserver.getafterit.metrics.Totals
import org.luckyobserver.getafterit.metrics.buckets
import org.luckyobserver.getafterit.metrics.periodTotals
import org.luckyobserver.getafterit.settings.Settings
import org.luckyobserver.getafterit.metrics.totals
import org.luckyobserver.getafterit.metrics.weekStreak
import java.io.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val DATE = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withZone(ZoneId.systemDefault())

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
    onSaveAsRoute: (RunSummary) -> Unit,
    onDelete: (RunSummary) -> Unit,
    onOpen: (RunSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (runs.isEmpty() && importProblems == null) {
        EmptyState(
            R.drawable.ic_history, "No activities yet",
            "Each activity is saved here when it stops. Import past ones from OpenTracks (export each track as a file " +
                "into a folder) or any GPX, KML or KMZ files.",
            "Import folder", onImportFolder, modifier,
        )
        return
    }
    val cal = remember { Calendar(ZoneId.systemDefault(), WeekFields.of(Locale.getDefault()).firstDayOfWeek) }
    var shown by rememberSaveable { mutableStateOf(Shown(Period.WEEK, cal.start(Period.WEEK, LocalDate.now(cal.zone)))) }
    val types = remember(runs) { runs.map { it.activity }.distinct() }
    var picked by rememberSaveable { mutableStateOf(emptySet<String>()) }  // none picked: every type
    val kept = if (picked.isEmpty()) runs else runs.filter { it.activity in picked }
    val listed = shown.span(cal)?.let { (from, until) -> cal.between(kept, from, until) } ?: kept
    LazyColumn(modifier) {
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
        item { Summary(kept, miles, settings, onOpen, cal, shown) { shown = it } }
        importProblems?.let {
            item {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp))
            }
        }
        items(listed, key = { it.file }) { run ->
            RunItem(run, miles, settings, onClick = { onOpen(run) }) {
                OverflowMenu("More for ${run.title}", buildList {
                    add("Share GPX" to { onShareRun(run) })
                    if (!settings.isWorkout(run.activity)) add("Save as route" to { onSaveAsRoute(run) })
                    add("Delete" to { onDelete(run) })
                })
            }
        }
    }
}

@Composable
private fun RunItem(run: RunSummary, miles: Boolean, settings: Settings, onClick: () -> Unit, trailing: @Composable (() -> Unit)? = null) {
    ListItem(
        headlineContent = {
            Text(
                if (settings.isWorkout(run.activity)) {
                    "${formatDuration(run.elapsedMs / 1000)} · avg HR ${run.avgHr ?: "--"}"
                } else if (settings.isSki(run.activity)) {
                    "${run.skiRuns} runs · -${formatElevation(run.descentM.roundToLong(), miles)} · top ${formatSpeedMps(run.topSpeedMps, miles)}"
                } else {
                    "${formatDistance(run.distM, miles)} · ${formatDuration(run.movingMs / 1000)} · " +
                        "+${formatElevation(run.gainM.toLong(), miles)}"
                },
            )
        },
        overlineContent = {
            Text(listOf(DATE.format(Instant.ofEpochMilli(run.startMs)), settings.nameOf(run.activity))
                .filter { it.isNotEmpty() }.joinToString(" · "))
        },
        supportingContent = { Text(run.title) },
        trailingContent = trailing,
        modifier = Modifier.clickable(onClick = onClick),
    )
}

private val WEEK_LABEL = DateTimeFormatter.ofPattern("MMM d")
private val MONTH_LABEL = DateTimeFormatter.ofPattern("MMM")
private val MONTH_YEAR_LABEL = DateTimeFormatter.ofPattern("MMMM yyyy")
private val RANGE_MONTH_LABEL = DateTimeFormatter.ofPattern("MMM yyyy")
private const val DAY_MS = 86_400_000L
private val DAY_LABEL = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)
private val RANGE_LABEL = DateTimeFormatter.ofPattern("MMM d, yyyy")
private val YEAR_LABEL = DateTimeFormatter.ofPattern("yyyy")

/** What History shows: the [period] beginning [start] or, when [range] (first and last day) is set, that range. */
private data class Shown(val period: Period, val start: LocalDate, val range: Pair<LocalDate, LocalDate>? = null) : Serializable {
    /** The first day shown and the day after the last; null for All. */
    fun span(cal: Calendar): Pair<LocalDate, LocalDate>? = when {
        range != null -> range.first to range.second.plusDays(1)
        period == Period.ALL -> null
        else -> start to cal.next(period, start)
    }
}

/**
 * Totals for the period shown against the one before, its calendar, a bar per period and the streak;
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
    cal: Calendar,
    shown: Shown,
    onShown: (Shown) -> Unit,
) {
    val (period, start, range) = shown
    val now = System.currentTimeMillis()
    val today = LocalDate.now(cal.zone)
    val isCurrent = start == cal.start(period, today)
    val oneDay = range != null && range.first == range.second
    val (current, previous) = remember(runs, shown, settings) {
        range?.let { totals(cal.between(runs, it.first, it.second.plusDays(1)), settings::isWorkout) to null }
            ?: periodTotals(runs, settings::isWorkout, period, start, now, cal)
    }
    val bars = remember(runs, period, start, settings) { buckets(runs, settings::isWorkout, period, start, cal) }
    val streak = remember(runs) { weekStreak(runs, today, cal) }
    val records = remember(runs, settings) { Records(runs, settings::isWorkout, settings::isSki) }
    val byDay = remember(runs) { runs.groupBy { cal.day(it) } }
    var dayRuns by remember { mutableStateOf<List<RunSummary>?>(null) }
    val pick = { day: List<RunSummary> -> if (day.size == 1) onOpen(day.single()) else dayRuns = day }
    var picking by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(16.dp)) {
        // No check icons: five segments with them don't fit a phone's width.
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Period.entries.forEachIndexed { i, p ->
                SegmentedButton(
                    selected = range == null && p == period,
                    onClick = { onShown(Shown(p, cal.start(p, today))) },
                    shape = SegmentedButtonDefaults.itemShape(i, Period.entries.size + 1),
                    icon = {},
                ) {
                    Text(p.name.lowercase().replaceFirstChar { it.uppercase() })
                }
            }
            SegmentedButton(
                selected = range != null,
                onClick = { picking = true },
                shape = SegmentedButtonDefaults.itemShape(Period.entries.size, Period.entries.size + 1),
                icon = {},
            ) { Text("Custom") }
        }
        if (range != null) {
            Text(
                if (oneDay) DAY_LABEL.format(range.first) else "${RANGE_LABEL.format(range.first)} – ${RANGE_LABEL.format(range.second)}",
                style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clickable { picking = true }.padding(vertical = 12.dp),
            )
        } else if (period != Period.ALL) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onShown(shown.copy(start = cal.previous(period, start))) }) {
                    Icon(painterResource(R.drawable.ic_chevron_right), "Previous ${period.name.lowercase()}", Modifier.rotate(180f))
                }
                Text(
                    when (period) {
                        Period.WEEK -> "${WEEK_LABEL.format(start)} – ${WEEK_LABEL.format(start.plusDays(6))}"
                        Period.MONTH -> MONTH_YEAR_LABEL.format(start)
                        Period.YEAR, Period.ALL -> YEAR_LABEL.format(start)
                    },
                    style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                )
                IconButton(enabled = !isCurrent, onClick = { onShown(shown.copy(start = cal.next(period, start))) }) {
                    Icon(painterResource(R.drawable.ic_chevron_right), "Next ${period.name.lowercase()}")
                }
            }
        }
        if (oneDay) return@Column
        Row {
            Total("Activities", current.count.toString(), previous?.let { change(current.count.toDouble(), it.count.toDouble()) }, Modifier.weight(1f))
            Total("Time", formatDuration(current.movingMs / 1000), previous?.let { change(current.movingMs.toDouble(), it.movingMs.toDouble()) }, Modifier.weight(1f))
        }
        Row {
            Total("Distance", formatDistance(current.distM, miles), previous?.let { change(current.distM, it.distM) }, Modifier.weight(1f))
            Total("Climb", formatElevation(current.gainM.roundToLong(), miles), previous?.let { change(current.gainM, it.gainM) }, Modifier.weight(1f))
        }
        if (previous != null) {
            Text(
                if (isCurrent) "Changes are against the same point last ${period.name.lowercase()}."
                else "Changes are against the ${period.name.lowercase()} before.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val days = Days(byDay, settings::colorOf, today, range?.let { it.first..it.second }, pick)
        when {
            range != null -> {
                val (from, to) = range
                val months = generateSequence(from.withDayOfMonth(1)) { it.plusMonths(1) }.takeWhile { it <= to }.toList()
                when {
                    to < from.plusWeeks(1) -> Weeks(
                        generateSequence(cal.start(Period.WEEK, from)) { it.plusWeeks(1) }.takeWhile { it <= to }.toList(),
                        null, compact = false, days,
                    )
                    to < from.plusMonths(1) -> months.forEach { month ->
                        Text(MONTH_YEAR_LABEL.format(month), style = MaterialTheme.typography.labelMedium)
                        Weeks(weeksOf(month, cal), month.month, compact = false, days)
                    }
                    else -> MiniMonths(months, RANGE_MONTH_LABEL, cal, days)
                }
            }
            period == Period.WEEK -> Weeks(listOf(start), null, compact = false, days)
            period == Period.MONTH -> Weeks(weeksOf(start, cal), start.month, compact = false, days)
            period == Period.YEAR -> MiniMonths((0L until 12L).map { start.plusMonths(it) }, MONTH_LABEL, cal, days)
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
        if (range == null) Bars(bars, period, miles)
        if (streak > 0) Text("$streak-week streak", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
    if (picking) {
        // The picker's dates are midnight UTC in millis.
        val state = rememberDateRangePickerState(range?.first?.let { it.toEpochDay() * DAY_MS }, range?.second?.let { it.toEpochDay() * DAY_MS })
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(enabled = state.selectedStartDateMillis != null, onClick = {
                    val from = LocalDate.ofEpochDay(state.selectedStartDateMillis!! / DAY_MS)
                    onShown(shown.copy(range = from to (state.selectedEndDateMillis?.let { LocalDate.ofEpochDay(it / DAY_MS) } ?: from)))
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
            Text(DAY_LABEL.format(cal.day(day.first())), style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp))
            day.forEach { run ->
                RunItem(run, miles, settings, onClick = {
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
    listOfNotNull(
        records.longest?.let { "Longest" to it to formatDistance(it.distM, miles) },
        records.mostClimb?.let { "Most climb" to it to formatElevation(it.gainM.roundToLong(), miles) },
        records.longestTime?.let { "Longest time" to it to formatDuration(it.movingMs / 1000) },
        records.fastest?.let {
            val secPerKm = (it.movingMs / it.distM).roundToInt()
            "Fastest (5 km+)" to it to if (settings.usesSpeed(it.activity)) formatSpeed(secPerKm, miles) else formatPace(secPerKm, miles)
        },
        records.topSpeed?.let { "Top speed skiing" to it to formatSpeedMps(it.topSpeedMps, miles) },
        records.mostVertical?.let { "Most vertical in a ski day" to it to "-" + formatElevation(it.descentM.roundToLong(), miles) },
    ).forEach { (labelRun, value) ->
        val (label, run) = labelRun
        ListItem(
            overlineContent = { Text(label) },
            headlineContent = { Text(value) },
            supportingContent = { Text(DATE.format(Instant.ofEpochMilli(run.startMs))) },
            modifier = Modifier.clickable { onOpen(run) },
        )
    }
    HorizontalDivider()
}

/** The weeks, by their first day, that hold a day of [month]. */
private fun weeksOf(month: LocalDate, cal: Calendar) =
    generateSequence(cal.start(Period.WEEK, month)) { it.plusWeeks(1) }.takeWhile { it < month.plusMonths(1) }.toList()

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
private fun MiniMonths(months: List<LocalDate>, label: DateTimeFormatter, cal: Calendar, days: Days) {
    months.chunked(3).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { month ->
                Column(Modifier.weight(1f)) {
                    Text(label.format(month), style = MaterialTheme.typography.labelSmall)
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
                    Text(weeks.first().plusDays(it).dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                }
            }
        }
        weeks.forEach { week ->
            Row {
                (0L until 7L).map { week.plusDays(it) }.forEach { d ->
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
                day.dayOfMonth.toString(),
                style = MaterialTheme.typography.labelMedium.copy(shadow = if (stripes.isEmpty()) null else Shadow(Color.Black, blurRadius = 4f)),
                color = if (stripes.isEmpty()) MaterialTheme.colorScheme.onSurface else Color.White,
            )
        }
    }
}

/** "+12%" or "-5%" from [before] to [now]; null when there's nothing to compare with. */
private fun change(now: Double, before: Double): String? {
    if (before <= 0) return null
    val pct = ((now - before) / before * 100).roundToInt()
    return if (pct >= 0) "+$pct%" else "$pct%"
}

@Composable
private fun Total(label: String, value: String, change: String?, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"))
        change?.let {
            Text(it, style = MaterialTheme.typography.labelMedium,
                color = if (it.startsWith("-")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        }
    }
}

/** Distance per period, or time when nothing in view has distance (workouts only); the current period is highlighted. */
@Composable
private fun Bars(bars: List<Pair<LocalDate, Totals>>, period: Period, miles: Boolean) {
    val byDistance = bars.any { it.second.distM > 0 }
    val values = bars.map { if (byDistance) it.second.distM else it.second.movingMs.toDouble() }
    val max = values.maxOrNull()?.takeIf { it > 0 } ?: return
    val format = when (period) {
        Period.WEEK -> WEEK_LABEL
        Period.MONTH -> MONTH_LABEL
        Period.YEAR, Period.ALL -> YEAR_LABEL
    }
    val bar = MaterialTheme.colorScheme.primary
    val past = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
    Column {
        Text(
            (if (byDistance) "Distance, most " + formatDistance(max, miles) else "Time, most " + formatDuration(max.toLong() / 1000)),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Canvas(Modifier.fillMaxWidth().height(96.dp).padding(top = 4.dp)) {
            val slot = size.width / bars.size
            values.forEachIndexed { i, v ->
                val h = (v / max * size.height).toFloat()
                drawRect(if (i == bars.lastIndex) bar else past, Offset(i * slot + slot * 0.15f, size.height - h), Size(slot * 0.7f, h))
            }
        }
        Row {
            Text(format.format(bars.first().first), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
            Text(format.format(bars.last().first), style = MaterialTheme.typography.labelSmall)
        }
    }
}

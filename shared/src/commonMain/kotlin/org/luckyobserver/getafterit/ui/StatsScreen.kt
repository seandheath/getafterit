package org.luckyobserver.getafterit.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import org.luckyobserver.getafterit.metrics.GAP_MIN_MS
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.VerticalDivider
import androidx.compose.ui.text.font.FontWeight
import org.luckyobserver.getafterit.resources.ic_timer
import org.luckyobserver.getafterit.resources.ic_route
import org.luckyobserver.getafterit.resources.ic_trending_up
import org.luckyobserver.getafterit.resources.ic_trending_down
import org.luckyobserver.getafterit.resources.ic_downhill_skiing
import org.luckyobserver.getafterit.resources.ic_history
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.luckyobserver.getafterit.resources.Res
import org.luckyobserver.getafterit.resources.ic_add
import org.luckyobserver.getafterit.resources.ic_chevron_right
import org.luckyobserver.getafterit.resources.ic_stats
import org.jetbrains.compose.resources.painterResource
import org.luckyobserver.getafterit.metrics.Calendar
import org.luckyobserver.getafterit.metrics.Metric
import org.luckyobserver.getafterit.metrics.AreaDays
import org.luckyobserver.getafterit.metrics.Efforts
import org.luckyobserver.getafterit.metrics.SkiArea
import org.luckyobserver.getafterit.metrics.skiAreaDays
import org.luckyobserver.getafterit.metrics.FARTHEST_MINUTES
import org.luckyobserver.getafterit.metrics.Period
import org.luckyobserver.getafterit.metrics.ranked
import org.luckyobserver.getafterit.metrics.Records
import org.luckyobserver.getafterit.metrics.RunSummary
import org.luckyobserver.getafterit.metrics.Scope
import org.luckyobserver.getafterit.metrics.buckets
import org.luckyobserver.getafterit.metrics.Consistency
import org.luckyobserver.getafterit.metrics.byWeekday
import org.luckyobserver.getafterit.metrics.change
import org.luckyobserver.getafterit.metrics.consistency
import org.luckyobserver.getafterit.metrics.cumulative
import org.luckyobserver.getafterit.metrics.rangeWindow
import org.luckyobserver.getafterit.metrics.window
import org.luckyobserver.getafterit.settings.Kind
import org.luckyobserver.getafterit.settings.Settings
import org.luckyobserver.getafterit.settings.StatsSection
import org.luckyobserver.getafterit.settings.StatsGroup
import kotlin.math.abs
import kotlin.math.absoluteValue
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** A total for the period: [change] is the percentage on the period compared, when there's one. */
private class Total(val metric: Metric, val label: String, val value: String, val change: Int?)

private fun metricIcon(m: Metric) = when (m) {
    Metric.COUNT -> Res.drawable.ic_history
    Metric.TIME -> Res.drawable.ic_timer
    Metric.DISTANCE -> Res.drawable.ic_route
    Metric.CLIMB -> Res.drawable.ic_trending_up
    Metric.RUNS -> Res.drawable.ic_downhill_skiing
    Metric.VERTICAL, Metric.DOWNHILL -> Res.drawable.ic_trending_down
}

/** The totals in a ruled grid of two columns, as History shows them, each with an arrow for its change on [compared]. */
@Composable
private fun Totals(totals: List<Total>, compared: String?) {
    val colors = MaterialTheme.colorScheme
    val muted = colors.onSurfaceVariant
    Column {
        for (pair in totals.chunked(2)) {
            HorizontalDivider(color = colors.outlineVariant)
            Row(Modifier.height(IntrinsicSize.Min)) {
                pair.forEachIndexed { i, t ->
                    if (i == 1) VerticalDivider(color = colors.outlineVariant)
                    val (number, unit) = splitUnit(t.value)
                    Column(Modifier.weight(1f).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(metricIcon(t.metric)), null, tint = muted, modifier = Modifier.padding(end = 4.dp).size(16.dp))
                            Text(if (unit == null) t.label else "${t.label} ($unit)", style = MaterialTheme.typography.labelMedium, color = muted, maxLines = 1)
                        }
                        Text(number, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                            maxLines = 1)
                        t.change?.let { pct ->
                            Text("${if (pct >= 0) "▲" else "▼"} ${pct.absoluteValue}%", style = MaterialTheme.typography.labelSmall, color = muted)
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
        compared?.let { Text("Changes on $it", style = MaterialTheme.typography.labelSmall, color = muted, modifier = Modifier.padding(top = 4.dp)) }
    }
}

/**
 * How the activities of one type, a group of types, one kind or all of them add up over a week, month, year,
 * ski season, all time or a custom range: the totals against the period before, and a bar chart of one of them
 * whose bars list their activities. Only the totals that mean something for the kind are shown: no distance for
 * workouts, nor across kinds.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    runs: List<RunSummary>,
    /** OpenSkiMap's ski areas, to name ski days' areas. */
    skiAreas: List<SkiArea>,
    miles: Boolean,
    settings: Settings,
    onSettings: (Settings) -> Unit,
    onImportFolder: () -> Unit,
    onOpen: (RunSummary) -> Unit,
    /** An activity's map picture, small, for its thumbnail; null without positions. */
    mapPicture: suspend (RunSummary) -> ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    if (runs.isEmpty()) {
        EmptyState(Res.drawable.ic_stats, "No stats yet",
            "Stats add up your activities by week, month and year once there's one saved.", "Import folder", onImportFolder, modifier)
        return
    }
    val cal = remember(settings.weekStart, settings.skiSeasonMonth) { calendar(settings) }
    val today = cal.today()
    // Kept as text, which every platform can save.
    var kindName by rememberSaveable { mutableStateOf<String?>(null) }
    var typesText by rememberSaveable { mutableStateOf<String?>(null) }  // one type a line
    var groupName by rememberSaveable { mutableStateOf<String?>(null) }
    var periodName by rememberSaveable { mutableStateOf(Period.MONTH.name) }
    var startText by rememberSaveable { mutableStateOf(cal.start(Period.MONTH, today).toString()) }
    var rangeText by rememberSaveable { mutableStateOf<String?>(null) }  // first and last day, as "from/to"
    var metricName by rememberSaveable { mutableStateOf<String?>(null) }
    var picked by rememberSaveable { mutableStateOf<Int?>(null) }
    var pickingRange by remember { mutableStateOf(false) }
    val scope = Scope(kindName?.let(Kind::valueOf), typesText?.lines()?.toSet())
    val kind = scope.kind
    val period = Period.valueOf(periodName)
    val start = LocalDate.parse(startText)
    val range = rangeText?.split("/")?.let { (from, to) -> LocalDate.parse(from) to LocalDate.parse(to).plus(1, DateTimeUnit.DAY) }
    val metrics = Metric.of(kind)
    val metric = metricName?.let(Metric::valueOf)?.takeIf { it in metrics } ?: metrics.first()
    val periods = periodsFor(kind)

    val inScope = remember(runs, scope, settings) { scope.of(runs, settings::kindOf) }
    val window = when {
        range != null -> rangeWindow(range.first, range.second, today)
        period == Period.ALL -> null
        else -> cal.window(period, start, today)
    }
    val shown = window?.let { cal.between(inScope, it.from, it.until) } ?: inScope
    val before = window?.let { cal.between(inScope, it.beforeFrom, it.beforeUntil) }
    val buckets = if (range != null) cal.buckets(range.first, range.second)
        else cal.buckets(period, start, cal.day(runs.minBy { it.startMs }), today)
    val bars = buckets.map { (from, until) -> cal.between(inScope, from, until) }
    val title = if (range == null) periodTitle(period, start) else range.second.minus(1, DateTimeUnit.DAY).let { last ->
        if (range.first == last) formatDay(last, full = true) else "${formatDate(range.first, RANGE_LABEL)} – ${formatDate(last, RANGE_LABEL)}"
    }
    val compared = when {
        range != null -> if (window!!.partial) "as many days before" else "the ${range.first.daysUntil(range.second)} days before"
        window?.partial == true -> "this point last ${period.name.lowercase()}"
        else -> "last ${period.name.lowercase()}"
    }

    LazyColumn(modifier) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(16.dp)) {
                ScopeChips(runs, settings, scope, groupName, onSettings) { picks, g ->
                    kindName = picks.kind?.name
                    typesText = picks.types?.joinToString("\n")
                    groupName = g
                    picked = null
                    if (period !in periodsFor(picks.kind)) {
                        val swapped = if (period == Period.SEASON) Period.YEAR else Period.SEASON
                        periodName = swapped.name
                        startText = cal.start(swapped, today).toString()
                    }
                }
                // No check icons: five segments with them don't fit a phone's width.
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    periods.forEachIndexed { i, p ->
                        SegmentedButton(
                            selected = range == null && p == period,
                            onClick = {
                                periodName = p.name
                                startText = cal.start(p, today).toString()
                                rangeText = null
                                picked = null
                            },
                            shape = SegmentedButtonDefaults.itemShape(i, periods.size + 1),
                            icon = {},
                        ) { Text(p.name.lowercase().replaceFirstChar { it.uppercase() }, maxLines = 1) }
                    }
                    SegmentedButton(
                        selected = range != null,
                        onClick = { pickingRange = true },
                        shape = SegmentedButtonDefaults.itemShape(periods.size, periods.size + 1),
                        icon = {},
                    ) { Text("Custom", maxLines = 1) }
                }
                if (range != null) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().clickable { pickingRange = true }.padding(vertical = 12.dp),
                    )
                } else if (period != Period.ALL) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { startText = cal.previous(period, start).toString(); picked = null }) {
                            Icon(painterResource(Res.drawable.ic_chevron_right), "Previous ${period.name.lowercase()}", Modifier.rotate(180f))
                        }
                        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f))
                        IconButton(enabled = start != cal.start(period, today), onClick = { startText = cal.next(period, start).toString(); picked = null }) {
                            Icon(painterResource(Res.drawable.ic_chevron_right), "Next ${period.name.lowercase()}")
                        }
                    }
                }
                if (shown.isEmpty()) {
                    Text(when {
                        range != null -> "No activities in these days."
                        period == Period.ALL -> "No activities."
                        else -> "No activities this ${period.name.lowercase()}."
                    }, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    return@Column
                }
                Totals(metrics.map { m ->
                    val now = m.sum(shown, settings::kindOf)
                    Total(m, m.label(kind), m.format(now, miles), before?.let { change(now, m.sum(it, settings::kindOf)) })
                }, compared.takeIf { before != null })
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    metrics.forEach { m ->
                        FilterChip(selected = m == metric, onClick = { metricName = m.name }, label = { Text(m.label(kind)) })
                    }
                }
                val pickedBar = picked?.takeIf { it in buckets.indices && it in bars.indices }
                val sums = bars.map { metric.sum(it, settings::kindOf) }
                val (from0, until0) = buckets.first()
                Text("${metric.label(kind)}${metric.barUnit(miles)?.let { " ($it)" } ?: ""} each ${barSpan(period.takeIf { range == null }, from0, until0)}",
                    style = MaterialTheme.typography.titleSmall)
                Bars(buckets.zip(sums) { (from, until), sum -> barLabel(period.takeIf { range == null }, from, until) to sum }, pickedBar,
                    sums.map { if (it > 0) metric.onBar(it, miles) else "" }) { picked = it }
                pickedBar?.let { i ->
                    val (from, until) = buckets[i]
                    val r = bars[i]
                    Text("${barTitle(period.takeIf { range == null }, from, until)} · ${metric.format(metric.sum(r, settings::kindOf), miles)}",
                        style = MaterialTheme.typography.titleSmall)
                    if (r.isEmpty()) Text("No activities.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        picked?.takeIf { it in bars.indices }?.let { i -> items(bars[i].sortedByDescending { it.startMs }, key = { it.file }) { RunItem(it, miles, settings, mapPicture, onClick = { onOpen(it) }) } }
        // The sections in the order set, each only when it has something.
        val year = (range?.first ?: start.takeIf { period != Period.ALL } ?: today).year
        // Best efforts show when the scope's types share one set, as "All" does when every type is a run.
        val efforts = inScope.map { settings.effortsOf(it.activity) }.distinct().singleOrNull()?.takeIf { kind == Kind.GPS }
        for (section in settings.statsSections) when (section) {
            StatsSection.PACE_AT_HR -> {
                val gpsRuns = inScope.filter { settings.kindOf(it.activity) == Kind.GPS }
                if (gpsRuns.isNotEmpty()) item { PaceAtHeartRate(gpsRuns, gpsRuns.first().zoneStarts, cal, today, miles) }
            }
            StatsSection.ZONES -> item {
                // Every summary's zones are the current ones: the library makes them again when the zones change.
                val zoneMs = shown.map { it.zoneMs }.reduceOrNull { a, b -> a.zip(b, Long::plus) }
                if (zoneMs != null && zoneMs.sum() > 0) Column(Modifier.padding(vertical = 8.dp)) { Zones(zoneMs.toLongArray(), shown.first().zoneStarts) }
            }
            StatsSection.CONSISTENCY -> if (shown.isNotEmpty()) item {
                val activeDays = shown.map(cal::day).distinct().size
                val days = (window?.let { it.from.daysUntil(it.until) } ?: cal.day(inScope.minBy { it.startMs }).daysUntil(today.plus(1, DateTimeUnit.DAY))).coerceAtLeast(1)
                ConsistencyFacts(activeDays, days, remember(inScope, cal) { cal.consistency(inScope) }, cal.byWeekday(shown), cal)
            }
            StatsSection.RECORDS -> item {
                val all = remember(inScope, settings) { Records(inScope, settings::isWorkout, settings::isSki) }
                val inPeriod = remember(shown, settings) { Records(shown, settings::isWorkout, settings::isSki) }
                RecordTable(all, inPeriod.takeIf { window != null }, title, miles, onOpen)
            }
            StatsSection.AREAS -> if (kind == Kind.SKI && shown.isNotEmpty()) item {
                val areas = remember(shown, skiAreas, settings.areaNames) { skiAreaDays(shown, skiAreas, settings.areaNames) }
                Areas(areas, miles, onOpen) { key, name ->
                    onSettings(settings.copy(areaNames = if (name.isEmpty()) settings.areaNames - key else settings.areaNames + (key to name)))
                }
            }
            StatsSection.BEST_EFFORTS -> if (efforts != null) item {
                BestEfforts(efforts, inScope, inScope.filter { cal.day(it).year == year }, year, miles, onOpen)
            }
            StatsSection.FARTHEST -> if (efforts?.distancesM?.isNotEmpty() == true) item { Farthest(inScope, miles, onOpen) }
            StatsSection.YEAR_OVER_YEAR -> item {
                val byPeriod = if (kind == Kind.SKI) Period.SEASON else Period.YEAR
                val years = remember(inScope, byPeriod, metric, cal) { cal.cumulative(inScope, byPeriod, metric, settings::kindOf, today) }
                YearOverYear(years, byPeriod, metric.label(kind)) { metric.format(it, miles) }
            }
        }
    }
    if (pickingRange) {
        // The picker's dates are midnight UTC in millis.
        val state = rememberDateRangePickerState(range?.first?.let { it.toEpochDays() * DAY_MS }, range?.second?.let { (it.toEpochDays() - 1) * DAY_MS })
        DatePickerDialog(
            onDismissRequest = { pickingRange = false },
            confirmButton = {
                TextButton(enabled = state.selectedStartDateMillis != null, onClick = {
                    val from = LocalDate.fromEpochDays(state.selectedStartDateMillis!! / DAY_MS)
                    val to = state.selectedEndDateMillis?.let { LocalDate.fromEpochDays(it / DAY_MS) } ?: from
                    rangeText = "$from/$to"
                    picked = null
                    pickingRange = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickingRange = false }) { Text("Cancel") } },
        ) {
            DateRangePicker(state, Modifier.weight(1f))
        }
    }
}

/** Skiing goes by season instead of year. */
private fun periodsFor(kind: Kind?) =
    listOf(Period.WEEK, Period.MONTH, if (kind == Kind.SKI) Period.SEASON else Period.YEAR, Period.ALL)

/**
 * All, each kind that has more than one type, the saved groups, and each type, of the activities there are;
 * then a chip to save a new group. The picked group can be deleted.
 */
@Composable
private fun ScopeChips(
    runs: List<RunSummary>, settings: Settings, scope: Scope, groupName: String?, onSettings: (Settings) -> Unit,
    onPick: (Scope, String?) -> Unit,  // and the group's name, when it's a group
) {
    val types = remember(runs) { runs.map { it.activity }.distinct() }
    val kinds = types.groupBy(settings::kindOf).filterValues { it.size > 1 }.keys.sorted()
    var adding by remember { mutableStateOf(false) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        @Composable
        fun dot(type: String) = Box(Modifier.size(10.dp).clip(CircleShape).background(Color(settings.colorOf(type))))
        FilterChip(selected = scope.kind == null, onClick = { onPick(Scope(), null) }, label = { Text("All") })
        kinds.forEach { k ->
            FilterChip(selected = scope.kind == k && scope.types == null, onClick = { onPick(Scope(k), null) }, label = {
                Text(when (k) { Kind.GPS -> "All GPS"; Kind.WORKOUT -> "All workouts"; Kind.SKI -> "All skiing" })
            })
        }
        settings.statsGroups.forEach { g ->
            FilterChip(selected = groupName == g.name, onClick = { onPick(g.scope(settings), g.name) }, label = { Text(g.name) },
                leadingIcon = { dot(g.types.first()) })
        }
        types.forEach { t ->
            FilterChip(selected = groupName == null && scope.types == setOf(t), onClick = { onPick(Scope(settings.kindOf(t), setOf(t)), null) },
                label = { Text(settings.nameOf(t).ifEmpty { "No type" }) }, leadingIcon = { dot(t) })
        }
        AssistChip(onClick = { adding = true }, label = { Text("Group") },
            leadingIcon = { Icon(painterResource(Res.drawable.ic_add), null) })
    }
    if (groupName != null) {
        TextButton(onClick = {
            onPick(Scope(), null)
            onSettings(settings.copy(statsGroups = settings.statsGroups.filter { it.name != groupName }))
        }) { Text("Delete the group $groupName") }
    }
    if (adding) GroupDialog(types, settings, onDismiss = { adding = false }) { g ->
        adding = false
        onSettings(settings.copy(statsGroups = settings.statsGroups + g))
        onPick(g.scope(settings), g.name)
    }
}

private fun StatsGroup.scope(settings: Settings) = Scope(settings.kindOf(types.first()), types.toSet())

/** A new group: a name not yet taken and some of [types], all of one kind. */
@Composable
private fun GroupDialog(types: List<String>, settings: Settings, onDismiss: () -> Unit, onSave: (StatsGroup) -> Unit) {
    var name by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf(emptyList<String>()) }
    val kind = chosen.firstOrNull()?.let(settings::kindOf)
    val taken = settings.statsGroups.any { it.name == name.trim() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New group") },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, isError = taken,
                    supportingText = { if (taken) Text("There's a group by that name.") })
                Text("Types of one kind", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
                types.forEach { t ->
                    val enabled = kind == null || settings.kindOf(t) == kind
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().toggleable(
                        t in chosen, enabled = enabled, role = Role.Checkbox) { on -> chosen = if (on) chosen + t else chosen - t }) {
                        Checkbox(t in chosen, null, enabled = enabled)
                        Text(settings.nameOf(t).ifEmpty { "No type" },
                            color = if (enabled) Color.Unspecified else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && !taken && chosen.isNotEmpty(), onClick = { onSave(StatsGroup(name.trim(), chosen)) }) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * The period's [activeDays] of its [days], and its activities by weekday; and, over all time, the most days and weeks
 * in a row with an activity and the longest break. Facts only: no nudges.
 */
@Composable
private fun ConsistencyFacts(activeDays: Int, days: Int, all: Consistency, weekdays: List<Int>, cal: Calendar) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
        Text("Consistency", style = MaterialTheme.typography.titleMedium)
        fun plural(n: Int, one: String) = "$n $one${if (n == 1) "" else "s"}"
        val perWeek = activeDays * 7.0 / days
        listOf(
            "Days with an activity" to "$activeDays of the period's ${plural(days, "day")} · ${(perWeek * 10).roundToLong() / 10.0} days a week",
            "Most days in a row with an activity, all time" to plural(all.streakDays, "day"),
            "Most weeks in a row with an activity, all time" to plural(all.streakWeeks, "week"),
            "Longest gap between activities, all time" to plural(all.breakDays, "day"),
        ).forEach { (label, value) ->
            Column {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.bodyLarge)
            }
        }
        Text("By day of the week", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val first = cal.start(Period.WEEK, LocalDate(2026, 1, 1))
        Bars(weekdays.mapIndexed { i, n -> formatDate(first.plus(i, DateTimeUnit.DAY), "EEEEE") to n.toDouble() }, null, weekdays.map { it.toString() }) {}
    }
}

/** Each record of the scope, all time and, unless the period is all time, the period's best beside it; each opens its activity. */
/** The period's ski days by area, each with its days, vertical and best day, which opens it; each can be renamed. */
@Composable
private fun Areas(areas: List<AreaDays>, miles: Boolean, onOpen: (RunSummary) -> Unit, onRename: (key: String, name: String) -> Unit) {
    var renaming by remember { mutableStateOf<AreaDays?>(null) }
    Column(Modifier.padding(vertical = 16.dp)) {
        Text("Areas", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp))
        for (area in areas) {
            val best = area.days.maxBy { it.descentM }
            ListItem(
                headlineContent = { Text(area.name) },
                supportingContent = {
                    Text("${area.days.size} day" + (if (area.days.size > 1) "s" else "") +
                        " · -${formatElevation(area.days.sumOf { it.descentM }.roundToLong(), miles)}")
                },
                trailingContent = { OverflowMenu("More for ${area.name}", listOf("Rename" to { renaming = area })) },
            )
            Text("Best day: ${formatDateTime(best.startMs, full = false)}, -${formatElevation(best.descentM.roundToLong(), miles)}",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth().clickable { onOpen(best) }.padding(start = 16.dp, bottom = 12.dp))
        }
    }
    renaming?.let { area ->
        NoteDialog("Rename ${area.name}", area.name, onDismiss = { renaming = null }) {
            renaming = null
            onRename(area.key, it)
        }
    }
}

@Composable
private fun RecordTable(all: Records, period: Records?, periodTitle: String, miles: Boolean, onOpen: (RunSummary) -> Unit) {
    val items = recordItems(all, miles)
    if (items.isEmpty()) return
    val inPeriod = period?.let { recordItems(it, miles).associateBy { (label) -> label } }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
        Text("Records", style = MaterialTheme.typography.titleMedium)
        @Composable
        fun Cell(record: Triple<String, RunSummary, String>?, modifier: Modifier) = Column(
            modifier.then(record?.let { Modifier.clickable { onOpen(it.second) } } ?: Modifier)) {
            Text(record?.third ?: "--", style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"))
            record?.let { Text(formatDateTime(it.second.startMs, full = false), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (inPeriod != null) Row {
            Text("All time", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
            Text(periodTitle, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
        }
        items.forEach { record ->
            Column {
                Text(record.first, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row {
                    Cell(record, Modifier.weight(1f))
                    if (inPeriod != null) Cell(inPeriod[record.first], Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * The fastest time over each standard distance and climb any of [runs] covers, each opening its top 3 of all time
 * and the top 10 of [year] ([ofYear]); each of those opens its activity.
 */
@Composable
private fun BestEfforts(set: Efforts, runs: List<RunSummary>, ofYear: List<RunSummary>, year: Int, miles: Boolean, onOpen: (RunSummary) -> Unit) {
    val distances = set.distancesM.map { m -> Effort(distanceLabel(m), m) { r: RunSummary -> r.bestDistances } }
    val climbs = set.climbsM.map { m -> Effort("${formatElevation(m.toLong(), miles)} climb", m) { r: RunSummary -> r.bestClimbs } }
    val efforts = (distances + climbs).filter { e -> runs.any { e.of(it).containsKey(e.target) } }
    if (efforts.isEmpty()) return
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    Column(Modifier.padding(vertical = 16.dp)) {
        Text("Best efforts", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp))
        efforts.forEach { e ->
            val (best, ms) = ranked(runs, e.target, 1, e.of).single()
            ListItem(
                overlineContent = { Text(e.label) },
                headlineContent = { Text(formatDuration(ms / 1000)) },
                supportingContent = { Text(formatDateTime(best.startMs, full = false)) },
                modifier = Modifier.clickable { open = e.label.takeIf { it != open } },
            )
            if (open == e.label) {
                @Composable
                fun Ranked(title: String, ranks: List<Pair<RunSummary, Long>>) {
                    Text(title, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 32.dp, top = 8.dp))
                    ranks.forEachIndexed { i, (run, t) ->
                        Text("${i + 1}. ${formatDuration(t / 1000)} · ${formatDateTime(run.startMs, full = false)}",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.fillMaxWidth().clickable { onOpen(run) }.padding(start = 32.dp, top = 6.dp, bottom = 6.dp))
                    }
                }
                Ranked("All time", ranked(runs, e.target, 3, e.of))
                val inYear = ranked(ofYear, e.target, 10, e.of)
                if (inYear.isNotEmpty()) Ranked("$year", inYear)
            }
        }
    }
}

/** The farthest any of [runs] went in each of [FARTHEST_MINUTES], as a curve and a list; each opens its activity. */
@Composable
private fun Farthest(runs: List<RunSummary>, miles: Boolean, onOpen: (RunSummary) -> Unit) {
    val best = FARTHEST_MINUTES.mapNotNull { min -> runs.filter { min in it.farthestM }.maxByOrNull { it.farthestM[min]!! }?.let { Triple(min, it, it.farthestM[min]!!) } }
    if (best.size < 2) return
    Column(Modifier.padding(vertical = 16.dp)) {
        Text("Farthest in a time", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp))
        val line = MaterialTheme.colorScheme.primary
        val measurer = rememberTextMeasurer()
        val style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
        val top = best.maxOf { it.third }
        // The times evenly spaced, as their spread (1 min to 2 hours) would bunch the short ones on a time axis.
        Canvas(Modifier.fillMaxWidth().height(160.dp).padding(16.dp)) {
            val labelH = measurer.measure("0", style).size.height
            fun at(i: Int, m: Double) = Offset(i / (FARTHEST_MINUTES.size - 1f) * size.width, (size.height - labelH) * (1 - (m / top).toFloat()))
            val path = Path()
            best.forEachIndexed { k, (min, _, m) ->
                val p = at(FARTHEST_MINUTES.indexOf(min), m)
                if (k == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                drawCircle(line, 3.dp.toPx(), p)
                val text = measurer.measure(formatMinutes(min).replace(" hour", " h").removeSuffix("s"), style)
                drawText(text, topLeft = Offset((p.x - text.size.width / 2).coerceIn(0f, size.width - text.size.width), size.height - labelH))
            }
            drawPath(path, line, style = Stroke(width = 2.dp.toPx()))
        }
        best.forEach { (min, run, m) ->
            ListItem(
                overlineContent = { Text(formatMinutes(min)) },
                headlineContent = { Text(formatDistance(m, miles)) },
                supportingContent = { Text(formatDateTime(run.startMs, full = false)) },
                modifier = Modifier.clickable { onOpen(run) },
            )
        }
    }
}

private class Effort(val label: String, val target: Int, val of: (RunSummary) -> Map<Int, Long>)

/** A distance as runners name it: a race's name, whole km or miles, or else km to two places. */
internal fun distanceLabel(m: Int): String {
    val mi = m / METERS_PER_MILE
    return when {
        m == 21_098 -> "Half marathon"
        m == 42_195 -> "Marathon"
        m < 1000 -> "$m m"
        m % 1000 == 0 -> "${m / 1000} km"
        abs(mi - mi.roundToInt()) < 0.001 -> mi.roundToInt().let { if (it == 1) "1 mile" else "$it miles" }
        else -> "${(m / 10).toDouble() / 100} km"
    }
}

/**
 * Each year's (or season's) running total of a metric, as a line across it: the one under way bold, past ones thin
 * and labeled, each shown or hidden by its chip; the last two at first.
 */
@Composable
private fun YearOverYear(years: List<Pair<LocalDate, List<Double>>>, period: Period, label: String, format: (Double) -> String) {
    val name = if (period == Period.SEASON) "Season" else "Year"
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
        Text("$name over ${name.lowercase()} · $label", style = MaterialTheme.typography.titleMedium)
        if (years.size < 2) {
            Text("This compares ${name.lowercase()}s once there's a second one.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        fun title(start: LocalDate) = periodTitle(period, start).removeSuffix(" season")
        val (current, now) = years.last()
        val (_, last) = years[years.size - 2]
        Text("${format(now.last())} so far · ${format(last[minOf(now.lastIndex, last.lastIndex)])} by now in ${title(years[years.size - 2].first)}",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        var shown by remember(years.map { it.first }) { mutableStateOf(years.takeLast(2).map { it.first }.toSet()) }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            years.dropLast(1).asReversed().forEach { (start, _) ->
                FilterChip(selected = start in shown, onClick = { shown = if (start in shown) shown - start else shown + start },
                    label = { Text(title(start)) })
            }
        }
        val visible = years.filter { it.first in shown }
        val top = visible.maxOfOrNull { it.second.last() }?.takeIf { it > 0 } ?: 1.0
        val bold = MaterialTheme.colorScheme.primary
        val thin = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        val measurer = rememberTextMeasurer()
        val style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
        Canvas(Modifier.fillMaxWidth().height(180.dp)) {
            // 366 slots, so a leap year's last day fits.
            fun at(day: Int, value: Double) = Offset(day / 365f * size.width, size.height - (value / top * size.height).toFloat())
            for ((start, values) in visible) {
                val isCurrent = start == current
                val path = Path()
                values.forEachIndexed { i, v -> at(i, v).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) } }
                drawPath(path, if (isCurrent) bold else thin, style = Stroke(width = (if (isCurrent) 3.dp else 1.5.dp).toPx()))
                if (!isCurrent) {
                    val text = measurer.measure(title(start), style)
                    val end = at(values.lastIndex, values.last())
                    drawText(text, topLeft = Offset(minOf(end.x, size.width - text.size.width), maxOf(0f, end.y - text.size.height)))
                }
            }
        }
    }
}

/**
 * Each of [runs]' grade-adjusted pace over its minutes in a picked heart rate zone over the last 12 months, as a dot,
 * with a line through each month's median: the same effort getting faster shows as the line rising.
 */
@Composable
private fun PaceAtHeartRate(runs: List<RunSummary>, zoneStarts: List<Int>, cal: Calendar, today: LocalDate, miles: Boolean) {
    var zone by rememberSaveable { mutableStateOf(1) }  // zone 2: easy, and most runs spend a while in it
    val first = LocalDate(today.year, today.month, 1).minus(MONTHS - 1, DateTimeUnit.MONTH)
    val dots = runs.mapNotNull { r -> r.gapMps.getOrNull(zone)?.let { cal.day(r) to 1000 / it } }.filter { it.first >= first }  // s/km
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
        Text("Pace at a heart rate", style = MaterialTheme.typography.titleMedium)
        Text("Each dot is a run's pace over its minutes in the zone, adjusted for hills as if on flat ground; the line is each " +
            "month's middle run. Higher is faster.", style = MaterialTheme.typography.bodySmall, color = muted)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            zoneStarts.indices.forEach { z ->
                FilterChip(selected = z == zone, onClick = { zone = z }, label = { Text("Z${z + 1} ${zoneBpm(z, zoneStarts)}") })
            }
        }
        if (dots.size < 2) {
            Text("This shows once two runs in the last 12 months have spent ${GAP_MIN_MS / 60_000} minutes or more moving in this zone.",
                style = MaterialTheme.typography.bodyMedium, color = muted)
            return@Column
        }
        // Where in the 12 months a day falls, from 0 to 12: its month, and how far through it.
        fun along(day: LocalDate) = ((day.year - first.year) * 12 + day.month.ordinal - first.month.ordinal) + (day.day - 1) / 31f
        val medians = dots.groupBy { along(it.first).toInt() }.entries.sortedBy { it.key }.map { (month, at) ->
            month + 0.5f to at.map { it.second }.sorted()[at.size / 2]
        }
        val fast = dots.minOf { it.second }
        val slow = dots.maxOf { it.second }
        Text("${formatPace(medians.last().second.roundToInt(), miles)} latest month · ${formatPace(medians.first().second.roundToInt(), miles)} " +
            "in ${formatDate(first.plus(medians.first().first.toInt(), DateTimeUnit.MONTH), "MMMM")}", style = MaterialTheme.typography.bodyLarge)
        val line = MaterialTheme.colorScheme.primary
        Box(Modifier.fillMaxWidth().height(180.dp)) {
            Canvas(Modifier.fillMaxSize().padding(vertical = 6.dp)) {
                fun at(month: Float, s: Double) = Offset(month / MONTHS * size.width,
                    if (slow == fast) size.height / 2 else ((s - fast) / (slow - fast) * size.height).toFloat())
                for ((day, s) in dots) drawCircle(line.copy(alpha = 0.35f), 3.dp.toPx(), at(along(day), s))
                val path = Path()
                medians.forEachIndexed { i, (month, s) -> at(month, s).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) } }
                drawPath(path, line, style = Stroke(width = 2.5.dp.toPx()))
            }
            Text(formatPace(fast.roundToInt(), miles), style = MaterialTheme.typography.labelSmall, color = muted, modifier = Modifier.align(Alignment.TopStart))
            Text(formatPace(slow.roundToInt(), miles), style = MaterialTheme.typography.labelSmall, color = muted, modifier = Modifier.align(Alignment.BottomStart))
        }
        Row {
            repeat(MONTHS) { i ->
                Text(formatDate(first.plus(i, DateTimeUnit.MONTH), "MMMMM"), style = MaterialTheme.typography.labelSmall, color = muted,
                    textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        }
    }
}

private const val MONTHS = 12

/** A bar per value under its label; tapping one picks it, tapping it again lets go. */
@Composable
internal fun Bars(bars: List<Pair<String, Double>>, picked: Int?, values: List<String>? = null, onPick: (Int?) -> Unit) {
    if (bars.isEmpty()) return
    val most = bars.maxOf { it.second }
    val color = MaterialTheme.colorScheme.primary
    val faded = MaterialTheme.colorScheme.primaryContainer
    val measurer = rememberTextMeasurer()
    val countStyle = MaterialTheme.typography.labelMedium
    val onBar = MaterialTheme.colorScheme.onPrimary
    val offBar = MaterialTheme.colorScheme.onSurfaceVariant
    Column {
        Canvas(Modifier.fillMaxWidth().height(140.dp).pointerInput(bars.size, picked) {
            detectTapGestures { at ->
                val i = (at.x / size.width * bars.size).toInt().coerceIn(bars.indices)
                onPick(if (i == picked) null else i)
            }
        }) {
            val slot = size.width / bars.size
            bars.forEachIndexed { i, (_, value) ->
                // Even a zero gets a sliver, so every bar can be found and tapped.
                val h = maxOf(2.dp.toPx(), if (most > 0) (value / most * size.height).toFloat() else 0f)
                drawRoundRect(
                    if (picked == null || picked == i) color else faded,
                    Offset(i * slot + slot * 0.15f, size.height - h), Size(slot * 0.7f, h), CornerRadius(3.dp.toPx()),
                )
                if (values != null && values[i].isNotEmpty()) {
                    val full = measurer.measure(values[i], countStyle)
                    // Smaller where it's wider than its bar, as twelve months' hours are.
                    val room = slot * 0.64f  // the bar is 0.7 of its slot
                    val text = if (full.size.width <= room) full
                        else measurer.measure(values[i], countStyle.copy(fontSize = countStyle.fontSize * (room / full.size.width)))
                    // Inside the top of the bar, or just above it when the bar is too short to hold it.
                    val fits = h >= text.size.height + 8.dp.toPx()
                    val y = if (fits) size.height - h + 4.dp.toPx() else size.height - h - text.size.height - 2.dp.toPx()
                    drawText(text, if (fits) onBar else offBar, Offset(i * slot + (slot - text.size.width) / 2, y))
                }
            }
        }
        Row {
            bars.forEach { (label, _) ->
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.weight(1f))
            }
        }
    }
}

private fun Metric.label(kind: Kind?) = when (this) {
    Metric.COUNT -> when (kind) { Kind.SKI -> "Ski days"; Kind.WORKOUT -> "Sessions"; else -> "Activities" }
    Metric.TIME -> "Time"
    Metric.DISTANCE -> "Distance"
    Metric.CLIMB -> "Climb"
    Metric.RUNS -> "Runs"
    Metric.VERTICAL -> "Vertical"
    Metric.DOWNHILL -> "Downhill"
}

private fun Metric.format(value: Double, miles: Boolean) = when (this) {
    Metric.COUNT, Metric.RUNS -> value.roundToLong().toString()
    Metric.TIME -> formatDuration(value.roundToLong())
    Metric.DISTANCE, Metric.DOWNHILL -> formatDistance(value, miles)
    Metric.CLIMB -> formatElevation(value.roundToLong(), miles)
    Metric.VERTICAL -> "-" + formatElevation(value.roundToLong(), miles)
}

/** Under a bar: a weekday's initial, a week's first day, a month's initial or a year; in a custom range ([period] null), a day or a month. */
private fun barLabel(period: Period?, from: LocalDate, until: LocalDate) = when (period) {
    Period.WEEK -> formatDate(from, "EEEEE")
    Period.MONTH -> formatDate(from, "MMM d")
    Period.YEAR, Period.SEASON -> formatDate(from, "MMMMM")
    Period.ALL -> formatDate(from, "yyyy")
    null -> if (from.daysUntil(until) > 7) formatDate(from, "MMMMM") else formatDate(from, "d")
}

/** What one bar from [from] up to [until] covers, as a word. */
private fun barSpan(period: Period?, from: LocalDate, until: LocalDate) = when (period) {
    Period.WEEK -> "day"
    Period.MONTH -> "week"
    Period.YEAR, Period.SEASON -> "month"
    Period.ALL -> "year"
    null -> when (from.daysUntil(until)) { 1 -> "day"; 7 -> "week"; else -> "month" }
}

/** The unit of [Metric.onBar], or null for a count. */
private fun Metric.barUnit(miles: Boolean) = when (this) {
    Metric.COUNT, Metric.RUNS -> null
    Metric.TIME -> "h:mm"
    Metric.DISTANCE, Metric.DOWNHILL -> if (miles) "mi" else "km"
    Metric.CLIMB, Metric.VERTICAL -> if (miles) "ft" else "m"
}

/** A bar's total, short enough to sit on a bar: time in hours and minutes, others without their unit. */
private fun Metric.onBar(value: Double, miles: Boolean): String {
    if (this != Metric.TIME) return splitUnit(format(value, miles)).first
    val minutes = (value / 60).roundToLong()
    return "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}"
}

/** A picked bar, from [from] up to [until], in words. */
private fun barTitle(period: Period?, from: LocalDate, until: LocalDate) = when {
    period == Period.WEEK || from.plus(1, DateTimeUnit.DAY) == until -> formatDay(from, full = true)
    period == Period.YEAR || period == Period.SEASON -> formatDate(from, "MMMM yyyy")
    period == Period.ALL -> formatDate(from, "yyyy")
    else -> "${formatDate(from, "MMM d")} – ${formatDate(until.minus(1, DateTimeUnit.DAY), "MMM d")}"
}

private const val DAY_MS = 86_400_000L
private const val RANGE_LABEL = "MMM d, yyyy"

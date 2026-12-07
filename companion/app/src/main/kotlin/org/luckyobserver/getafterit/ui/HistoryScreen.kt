package org.luckyobserver.getafterit.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.luckyobserver.getafterit.R
import org.luckyobserver.getafterit.metrics.Calendar
import org.luckyobserver.getafterit.metrics.Period
import org.luckyobserver.getafterit.metrics.Records
import org.luckyobserver.getafterit.metrics.RunSummary
import org.luckyobserver.getafterit.metrics.Totals
import org.luckyobserver.getafterit.metrics.buckets
import org.luckyobserver.getafterit.metrics.periodTotals
import org.luckyobserver.getafterit.metrics.weekStreak
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val DATE = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withZone(ZoneId.systemDefault())

/** Every recorded and imported activity, newest first; [importProblems] lists files the last import couldn't read. */
@Composable
fun HistoryScreen(
    runs: List<RunSummary>,
    miles: Boolean,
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
    LazyColumn(modifier) {
        item { Summary(runs, miles, onOpen) }
        importProblems?.let {
            item {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp))
            }
        }
        items(runs, key = { it.file }) { run ->
            ListItem(
                headlineContent = {
                    Text(
                        if (run.activity == "workout") {
                            "${formatDuration(run.elapsedMs / 1000)} · avg HR ${run.avgHr ?: "--"}"
                        } else {
                            "${formatDistance(run.distM, miles)} · ${formatDuration(run.movingMs / 1000)} · " +
                                "+${formatElevation(run.gainM.toLong(), miles)}"
                        },
                    )
                },
                overlineContent = {
                    Text(listOf(DATE.format(Instant.ofEpochMilli(run.startMs)), activityName(run.activity))
                        .filter { it.isNotEmpty() }.joinToString(" · "))
                },
                supportingContent = { Text(run.title) },
                trailingContent = {
                    OverflowMenu("More for ${run.title}", buildList {
                        add("Share GPX" to { onShareRun(run) })
                        if (run.activity != "workout") add("Save as route" to { onSaveAsRoute(run) })
                        add("Delete" to { onDelete(run) })
                    })
                },
                modifier = Modifier.clickable { onOpen(run) },
            )
        }
    }
}

/** "trail_running" → "Trail running"; OpenTracks' "unknown" (no type chosen) shows nothing. */
fun activityName(id: String): String =
    if (id == "unknown") "" else id.replace('_', ' ').replaceFirstChar { it.uppercase() }

private val WEEK_LABEL = DateTimeFormatter.ofPattern("MMM d")
private val MONTH_LABEL = DateTimeFormatter.ofPattern("MMM")
private val YEAR_LABEL = DateTimeFormatter.ofPattern("yyyy")

/** Totals for the picked period against the same point in the one before, a bar per period, the streak and records. */
@Composable
private fun Summary(runs: List<RunSummary>, miles: Boolean, onOpen: (RunSummary) -> Unit) {
    var period by rememberSaveable { mutableStateOf(Period.WEEK) }
    val cal = remember { Calendar(ZoneId.systemDefault(), WeekFields.of(Locale.getDefault()).firstDayOfWeek) }
    val now = System.currentTimeMillis()
    val today = LocalDate.now(cal.zone)
    val (current, previous) = remember(runs, period) { periodTotals(runs, period, now, cal) }
    val bars = remember(runs, period) { buckets(runs, period, today, cal) }
    val streak = remember(runs) { weekStreak(runs, today, cal) }
    val records = remember(runs) { Records(runs) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(16.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Period.entries.forEachIndexed { i, p ->
                SegmentedButton(selected = p == period, onClick = { period = p }, shape = SegmentedButtonDefaults.itemShape(i, Period.entries.size)) {
                    Text(p.name.lowercase().replaceFirstChar { it.uppercase() })
                }
            }
        }
        Row {
            Total("Activities", current.count.toString(), previous?.let { change(current.count.toDouble(), it.count.toDouble()) }, Modifier.weight(1f))
            Total("Time", formatDuration(current.movingMs / 1000), previous?.let { change(current.movingMs.toDouble(), it.movingMs.toDouble()) }, Modifier.weight(1f))
        }
        Row {
            Total("Distance", formatDistance(current.distM, miles), previous?.let { change(current.distM, it.distM) }, Modifier.weight(1f))
            Total("Climb", formatElevation(current.gainM.roundToLong(), miles), previous?.let { change(current.gainM, it.gainM) }, Modifier.weight(1f))
        }
        if (previous != null) {
            Text("Changes are against the same point last ${period.name.lowercase()}.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Bars(bars, period, miles)
        if (streak > 0) Text("$streak-week streak", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
    Text("Records", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp))
    listOfNotNull(
        records.longest?.let { "Longest" to it to formatDistance(it.distM, miles) },
        records.mostClimb?.let { "Most climb" to it to formatElevation(it.gainM.roundToLong(), miles) },
        records.longestTime?.let { "Longest time" to it to formatDuration(it.movingMs / 1000) },
        records.fastest?.let { "Fastest pace (5 km+)" to it to formatPace((it.movingMs / it.distM).roundToInt(), miles) },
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

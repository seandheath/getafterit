package org.luckyobserver.getafterit.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.luckyobserver.getafterit.R
import org.luckyobserver.getafterit.metrics.RunSummary
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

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
            )
        }
    }
}

/** "trail_running" → "Trail running"; OpenTracks' "unknown" (no type chosen) shows nothing. */
fun activityName(id: String): String =
    if (id == "unknown") "" else id.replace('_', ' ').replaceFirstChar { it.uppercase() }

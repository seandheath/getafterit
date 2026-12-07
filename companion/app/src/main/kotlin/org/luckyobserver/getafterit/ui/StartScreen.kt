package org.luckyobserver.getafterit.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import org.luckyobserver.getafterit.R
import org.luckyobserver.getafterit.course.CourseStore
import org.luckyobserver.getafterit.settings.MODE_HIKE_RECORD
import org.luckyobserver.getafterit.settings.MODE_HIKE_TRACK
import org.luckyobserver.getafterit.settings.MODE_NAMES
import org.luckyobserver.getafterit.settings.MODE_RUN
import org.luckyobserver.getafterit.settings.MODE_RUN_RECORD
import org.luckyobserver.getafterit.settings.MODE_RUN_TRACK
import org.luckyobserver.getafterit.settings.MODE_WORKOUT
import org.luckyobserver.getafterit.settings.followsCourse

/** The activities grouped by sport for the two picker rows; the type labels are shared so a sport change keeps it. */
private val SPORTS = listOf(
    "Run" to listOf("Stats" to MODE_RUN, "Record" to MODE_RUN_RECORD, "Route" to MODE_RUN_TRACK),
    "Hike" to listOf("Record" to MODE_HIKE_RECORD, "Route" to MODE_HIKE_TRACK),
    "Workout" to listOf("Workout" to MODE_WORKOUT),
)

/** Before an activity: watch status, which activity, its route, and a big Start. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StartScreen(
    mode: Int,
    enabledModes: List<Int>,
    onModePicked: (Int) -> Unit,
    watchConnected: Boolean,
    course: CourseStore.Saved?,
    courseError: String?,
    miles: Boolean,
    savedRoutes: () -> List<CourseStore.Saved>,
    onPickRoute: (String) -> Unit,
    onImportRoute: () -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sports = SPORTS.map { (name, types) -> name to types.filter { it.second in enabledModes } }.filter { it.second.isNotEmpty() }
    val sport = sports.firstOrNull { (_, types) -> types.any { it.second == mode } } ?: sports.first()
    var picking by remember { mutableStateOf<List<CourseStore.Saved>?>(null) }

    Column(modifier.fillMaxSize()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
        ) {
            ListItem(
                headlineContent = { Text(if (watchConnected) "Watch connected" else "Watch not connected") },
                supportingContent = if (watchConnected) null else {
                    { Text("Open the Pebble app and check the watch is paired.") }
                },
                leadingContent = { Icon(painterResource(R.drawable.ic_watch), null) },
                colors = if (watchConnected) ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                         else ListItemDefaults.colors(
                             containerColor = MaterialTheme.colorScheme.errorContainer,
                             headlineColor = MaterialTheme.colorScheme.onErrorContainer,
                             supportingColor = MaterialTheme.colorScheme.onErrorContainer,
                             leadingIconColor = MaterialTheme.colorScheme.onErrorContainer,
                         ),
                modifier = Modifier.clip(MaterialTheme.shapes.large),
            )

            Choices(sports.map { it.first }, sports.indexOf(sport)) { i ->
                val types = sports[i].second
                val sameType = types.firstOrNull { (label, _) -> sport.second.any { it.second == mode && it.first == label } }
                onModePicked((sameType ?: types.first()).second)
            }
            if (sport.second.size > 1) {
                Choices(sport.second.map { it.first }, sport.second.indexOfFirst { it.second == mode }) { i ->
                    onModePicked(sport.second[i].second)
                }
            }

            if (followsCourse(mode)) {
                ListItem(
                    overlineContent = { Text("Route") },
                    headlineContent = { Text(course?.name ?: "Choose a route") },
                    supportingContent = course?.let { { Text(formatDistance(it.course.totalM, miles)) } },
                    leadingContent = { Icon(painterResource(R.drawable.ic_route), null) },
                    trailingContent = { Icon(painterResource(R.drawable.ic_chevron_right), null) },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.clip(MaterialTheme.shapes.large).clickable { picking = savedRoutes() },
                )
                courseError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }

            if (mode == MODE_WORKOUT) {
                Text("A workout records your heart rate over time and the place you start.",
                    style = MaterialTheme.typography.bodyLarge)
            } else {
                PhoneMap(if (followsCourse(mode)) course else null, trail = emptyList(),
                    Modifier.fillMaxWidth().height(240.dp).clip(MaterialTheme.shapes.large))
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(16.dp)) {
            Button(onClick = onStart, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                Text("Start ${MODE_NAMES[mode].lowercase()}", style = MaterialTheme.typography.titleLarge)
            }
            Text("Or pick the activity on the watch and hold Select.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    picking?.let { routes ->
        ModalBottomSheet(onDismissRequest = { picking = null }) {
            Text("Choose a route", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp))
            LazyColumn {
                items(routes, key = { it.name }) { route ->
                    ListItem(
                        headlineContent = { Text(route.name) },
                        supportingContent = { Text(formatDistance(route.course.totalM, miles)) },
                        leadingContent = { Icon(painterResource(R.drawable.ic_route), null) },
                        modifier = Modifier.clickable {
                            onPickRoute(route.name)
                            picking = null
                        },
                    )
                }
                item {
                    ListItem(
                        headlineContent = { Text("Import GPX") },
                        leadingContent = { Icon(painterResource(R.drawable.ic_add), null) },
                        modifier = Modifier.clickable {
                            picking = null
                            onImportRoute()
                        },
                    )
                }
            }
        }
    }
}

/** A row of mutually exclusive choices. */
@Composable
private fun Choices(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        labels.forEachIndexed { i, label ->
            SegmentedButton(
                selected = i == selected,
                onClick = { onSelect(i) },
                shape = SegmentedButtonDefaults.itemShape(i, labels.size),
            ) { Text(label) }
        }
    }
}

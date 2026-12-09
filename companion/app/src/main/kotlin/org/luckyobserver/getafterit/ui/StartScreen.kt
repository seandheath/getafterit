package org.luckyobserver.getafterit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import org.luckyobserver.getafterit.R
import org.luckyobserver.getafterit.course.CourseStore
import org.luckyobserver.getafterit.settings.Activity
import org.luckyobserver.getafterit.settings.Kind

/**
 * Before an activity: watch status, which activity (those on the watch), its route when it has GPS, and a big Start.
 * [followRoute] says whether the loaded [course] is followed or the activity just records its trail.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StartScreen(
    activities: List<Activity>,
    picked: Activity,
    onPick: (Activity) -> Unit,
    followRoute: Boolean,
    /** Laps of the route, null to repeat it until stopping. */
    routeLaps: Int?,
    onRouteLaps: (Int?) -> Unit,
    onNoRoute: () -> Unit,
    watchConnected: Boolean,
    course: CourseStore.Saved?,
    courseError: String?,
    miles: Boolean,
    savedRoutes: () -> List<CourseStore.Saved>,
    /** Picks a saved route and follows it. */
    onPickRoute: (String) -> Unit,
    onImportRoute: () -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gps = picked.kind != Kind.WORKOUT
    var picking by remember { mutableStateOf<List<CourseStore.Saved>?>(null) }
    var choosingLaps by remember { mutableStateOf(false) }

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

            var choosing by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(expanded = choosing, onExpandedChange = { choosing = it }) {
                OutlinedTextField(
                    value = picked.name,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Activity") },
                    leadingIcon = { ColorDot(picked.color) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(choosing) },
                    modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                )
                ExposedDropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                    activities.forEach { a ->
                        DropdownMenuItem(
                            text = { Text(a.name) },
                            leadingIcon = { ColorDot(a.color) },
                            onClick = {
                                onPick(a)
                                choosing = false
                            },
                        )
                    }
                }
            }

            if (gps) {
                val route = course?.takeIf { followRoute }
                ListItem(
                    overlineContent = { Text("Route") },
                    headlineContent = { Text(route?.name ?: "No route") },
                    supportingContent = { Text(route?.let { lapsText(it.course.totalM, routeLaps, miles) } ?: "Records your trail") },
                    leadingContent = { Icon(painterResource(R.drawable.ic_route), null) },
                    trailingContent = { Icon(painterResource(R.drawable.ic_chevron_right), null) },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.clip(MaterialTheme.shapes.large).clickable { picking = savedRoutes() },
                )
                if (route != null && route.course.closed) {
                    ListItem(
                        overlineContent = { Text("Laps") },
                        headlineContent = { Text(when (routeLaps) { null -> "Repeat until you stop"; 1 -> "Once"; else -> "$routeLaps laps" }) },
                        leadingContent = { Icon(painterResource(R.drawable.ic_repeat), null) },
                        trailingContent = { Icon(painterResource(R.drawable.ic_chevron_right), null) },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.clip(MaterialTheme.shapes.large).clickable { choosingLaps = true },
                    )
                }
                courseError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }

            if (!gps) {
                Text("A workout records your heart rate over time and the place you start.",
                    style = MaterialTheme.typography.bodyLarge)
            } else {
                Box {
                    PhoneMap(course?.takeIf { followRoute }, trail = emptyList(),
                        Modifier.fillMaxWidth().height(240.dp).clip(MaterialTheme.shapes.large))
                    if (followRoute && course?.course?.closed == true && routeLaps != 1) {
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.padding(12.dp)) {
                            Text(routeLaps?.let { "× $it" } ?: "Repeat", style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(16.dp)) {
            val color = Color(picked.color)
            Button(
                onClick = onStart,
                // Black or white, whichever contrasts more: at relative luminance 0.179 both give the same WCAG ratio.
                colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = if (color.luminance() > 0.179f) Color.Black else Color.White),
                modifier = Modifier.fillMaxWidth().height(64.dp),
            ) {
                Text("Start", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp))
            }
            Text("Or pick the activity on the watch and hold Select.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (choosingLaps) {
        LapsSheet(routeLaps, onDismiss = { choosingLaps = false }) {
            onRouteLaps(it)
            choosingLaps = false
        }
    }

    picking?.let { routes ->
        ModalBottomSheet(onDismissRequest = { picking = null }) {
            Text("Choose a route", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp))
            LazyColumn {
                item {
                    ListItem(
                        headlineContent = { Text("No route") },
                        supportingContent = { Text("Records your trail") },
                        modifier = Modifier.clickable {
                            onNoRoute()
                            picking = null
                        },
                    )
                }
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

@Composable
private fun ColorDot(color: Int) {
    Box(Modifier.size(12.dp).clip(CircleShape).background(Color(color)))
}

private fun lapsText(lapM: Double, laps: Int?, miles: Boolean) = when (laps) {
    null -> formatDistance(lapM, miles) + " · repeat"
    1 -> formatDistance(lapM, miles)
    else -> "${formatDistance(lapM, miles)} × $laps = ${formatDistance(lapM * laps, miles)}"
}

/** Once, a number of laps, or repeat until stopping. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LapsSheet(laps: Int?, onDismiss: () -> Unit, onPick: (Int?) -> Unit) {
    var count by remember { mutableStateOf(laps?.takeIf { it > 1 }?.toString() ?: "") }
    val number = count.toIntOrNull()?.takeIf { it >= 2 }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text("Laps", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp))
        ListItem(headlineContent = { Text("Once") }, modifier = Modifier.clickable { onPick(1) })
        ListItem(
            headlineContent = {
                OutlinedTextField(
                    value = count,
                    onValueChange = { count = it.filter(Char::isDigit) },
                    label = { Text("Number of laps") },
                    isError = count.isNotEmpty() && number == null,
                    supportingText = { Text("2 or more") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
            },
            trailingContent = { Button(onClick = { onPick(number) }, enabled = number != null) { Text("Set") } },
        )
        ListItem(
            headlineContent = { Text("Repeat until you stop") },
            supportingContent = { Text("Counts laps as you go") },
            modifier = Modifier.clickable { onPick(null) }.padding(bottom = 24.dp),
        )
    }
}

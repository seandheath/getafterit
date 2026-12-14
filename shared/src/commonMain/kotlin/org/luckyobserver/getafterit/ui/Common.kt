package org.luckyobserver.getafterit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.CircleShape
import kotlin.math.roundToLong
import org.jetbrains.compose.resources.DrawableResource
import org.luckyobserver.getafterit.recording.Gps
import org.jetbrains.compose.resources.painterResource
import org.luckyobserver.getafterit.resources.Res
import org.luckyobserver.getafterit.resources.ic_gps
import org.luckyobserver.getafterit.resources.ic_more_vert

/** A ⋮ button opening a menu of [items] (label to action); [description] names it for screen readers. */
@Composable
fun OverflowMenu(description: String, items: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(painterResource(Res.drawable.ic_more_vert), description) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for ((label, action) in items) {
                DropdownMenuItem(text = { Text(label) }, onClick = {
                    open = false
                    action()
                })
            }
        }
    }
}

/** Calls [onBack] instead of leaving when the user goes back, while [enabled]. */
@Composable
expect fun BackHandler(enabled: Boolean = true, onBack: () -> Unit)

/** What an empty list shows: what goes here and the action that adds the first one. */
@Composable
fun EmptyState(icon: DrawableResource, title: String, body: String, action: String, onAction: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        modifier = modifier.fillMaxSize().padding(32.dp),
    ) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(body, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        FilledTonalButton(onClick = onAction) { Text(action) }
    }
}

/** Asks for a new name for [from]; names in [taken] (other than [from]) are refused. [action] labels the confirm button. */
@Composable
fun RenameDialog(
    title: String, from: String, taken: List<String>, onDismiss: () -> Unit, action: String = "Rename", onRename: (String) -> Unit,
) {
    var to by remember { mutableStateOf(from) }
    val name = to.trim()
    val problem = when {
        name.isEmpty() -> "Enter a name."
        name != from && name in taken -> "That name is taken."
        else -> null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = to,
                onValueChange = { to = it },
                singleLine = true,
                label = { Text("Name") },
                isError = problem != null,
                supportingText = { problem?.let { Text(it) } },
            )
        },
        confirmButton = { TextButton(enabled = problem == null, onClick = { onRename(name) }) { Text(action) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A bookmark's note, which may be left empty; [action] names the button that keeps it. */
@Composable
fun NoteDialog(title: String, from: String, onDismiss: () -> Unit, action: String = "Save", onSave: (String) -> Unit) {
    var note by remember { mutableStateOf(from) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note") }) },
        confirmButton = { TextButton(onClick = { onSave(note.trim()) }) { Text(action) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Picks one of [options] by radio button; [selected] is marked, -1 for none. */
@Composable
fun ChoiceDialog(title: String, options: List<String>, selected: Int, onDismiss: () -> Unit, onSelect: (Int) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn {
                itemsIndexed(options) { i, name ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().selectable(selected = i == selected, role = Role.RadioButton) { onSelect(i) },
                    ) {
                        RadioButton(selected = i == selected, onClick = null, modifier = Modifier.padding(12.dp))
                        Text(name)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** What the GPS is doing: red while searching, yellow while acquiring (a fix too rough to record), green when locked. */
class GpsShown(val headline: String, val detail: String?, val color: Color, val searching: Boolean)

fun gpsShown(gps: Gps?, miles: Boolean): GpsShown {
    val accuracy = gps?.accuracyM?.let { "±" + formatElevation(it.roundToLong(), miles) }
    return when {
        gps == null -> GpsShown("Searching for GPS", "No fix yet", Status.BROKEN.color, searching = true)
        gps.usable -> GpsShown("GPS locked", "$accuracy accuracy", Status.WORKING.color, searching = false)
        else -> GpsShown("GPS acquiring", accuracy?.let { "$it accuracy" }, GPS_ROUGH, searching = false)
    }
}

private val GPS_ROUGH = Color(0xFFFBC02D)

/** Fades in and out while [on], for an icon that's still waiting. */
@Composable
fun Modifier.pulsing(on: Boolean): Modifier {
    val pulse by rememberInfiniteTransition().animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
    )
    return alpha(if (on) pulse else 1f)
}

/** The GPS as a symbol in its color, pulsing while searching. */
@Composable
fun GpsStatus(gps: Gps?, miles: Boolean, modifier: Modifier = Modifier) {
    val shown = gpsShown(gps, miles)
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = modifier.size(40.dp)) {
        Icon(
            painterResource(Res.drawable.ic_gps), listOfNotNull(shown.headline, shown.detail).joinToString(", "), tint = shown.color,
            modifier = Modifier.padding(8.dp).pulsing(shown.searching),
        )
    }
}

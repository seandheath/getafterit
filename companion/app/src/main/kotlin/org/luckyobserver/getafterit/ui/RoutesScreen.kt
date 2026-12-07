package org.luckyobserver.getafterit.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import org.luckyobserver.getafterit.R
import org.luckyobserver.getafterit.course.CourseStore

/** The saved routes: tap one to follow it; rename or delete from its menu. */
@Composable
fun RoutesScreen(
    routes: List<CourseStore.Saved>,
    loaded: String?,
    miles: Boolean,
    onImport: () -> Unit,
    onUse: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (routes.isEmpty()) {
        EmptyState(
            R.drawable.ic_route, "No routes yet",
            "Import a GPX file (plan one in OsmAnd, see the README), or save a recorded activity from History.",
            "Import GPX", onImport, modifier,
        )
        return
    }
    var renaming by remember { mutableStateOf<String?>(null) }
    LazyColumn(modifier) {
        items(routes, key = { it.name }) { route ->
            val inUse = route.name == loaded
            ListItem(
                headlineContent = { Text(route.name) },
                supportingContent = {
                    Text(formatDistance(route.course.totalM, miles) + if (inUse) " · Following" else "")
                },
                leadingContent = {
                    Icon(painterResource(R.drawable.ic_route), null,
                        tint = if (inUse) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                },
                trailingContent = {
                    OverflowMenu("More for ${route.name}", listOf(
                        "Rename" to { renaming = route.name },
                        "Delete" to { onDelete(route.name) },
                    ))
                },
                colors = if (inUse) ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                         else ListItemDefaults.colors(),
                modifier = Modifier.clickable { onUse(route.name) },
            )
        }
    }
    renaming?.let { from ->
        RenameDialog(from, taken = routes.map { it.name }, onDismiss = { renaming = null }) { to ->
            onRename(from, to)
            renaming = null
        }
    }
}

@Composable
private fun RenameDialog(from: String, taken: List<String>, onDismiss: () -> Unit, onRename: (String) -> Unit) {
    var to by remember { mutableStateOf(from) }
    val name = to.trim()
    val problem = when {
        name.isEmpty() -> "Enter a name."
        name != from && name in taken -> "A route already has that name."
        else -> null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename route") },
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
        confirmButton = { TextButton(enabled = problem == null, onClick = { onRename(name) }) { Text("Rename") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

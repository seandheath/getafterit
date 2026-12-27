package org.luckyobserver.getafterit.peripheral

import androidx.compose.runtime.Composable
import org.luckyobserver.getafterit.settings.Settings

/** A device the phone works with, such as a watch: what the app shows of it, and what the app tells it. */
interface Peripheral {
    /** What the app shows of it with the saved [settings], read while composing. */
    @Composable fun view(settings: Settings): PeripheralView
    /** The settings were saved, from the app or a restore. */
    fun settingsSaved(s: Settings)
    /** A run was set up or started from the app: the peripheral opens to show it. */
    fun started()
}

class PeripheralView(
    /** What Settings calls it. */
    val name: String,
    /** Its line on the Start screen, or null for none. */
    val status: PeripheralStatus?,
    /** Why it can't take these settings, or null when it can. */
    val problem: (Settings) -> String?,
    /** Its page in Settings, which changes the settings being edited through onEdit. */
    val settingsGroup: @Composable (s: Settings, onEdit: (Settings) -> Unit) -> Unit,
)

/** A peripheral's line on the Start screen: green when [working], else red, with what to do in [detail] and an optional [onAction] to fix it. */
class PeripheralStatus(val headline: String, val detail: String?, val working: Boolean, val onAction: (() -> Unit)? = null)

/** The application, holding the process's host, for a peripheral's platform parts (an Android service) to reach. */
interface PeripheralHostOwner {
    val host: PeripheralHost
}

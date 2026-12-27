package org.luckyobserver.getafterit.pebble

import androidx.compose.foundation.clickable
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.luckyobserver.getafterit.peripheral.PeripheralStatus
import org.luckyobserver.getafterit.peripheral.PeripheralView
import org.luckyobserver.getafterit.settings.Settings
import org.luckyobserver.getafterit.ui.Callout
import org.luckyobserver.getafterit.ui.Status
import org.luckyobserver.getafterit.ui.StatusDot
import org.luckyobserver.getafterit.ui.SwitchRow

/** Talk to a Pebble watch running the Get After It watch app; off until switched on. */
val Settings.pebble get() = peripherals["pebble"]?.get("on")?.jsonPrimitive?.boolean == true

fun Settings.withPebble(on: Boolean) = copy(peripherals = peripherals + ("pebble" to buildJsonObject { put("on", on) }))

/** The Pebble as the platform finds it, and the actions that set it up. */
class PebbleState(
    val bluetooth: Boolean,
    /** The watch has a companion association, so it can start runs while this app is closed. */
    val paired: Boolean,
    val connected: Boolean,
    /** Which app to update when the watch's and phone's don't work together. */
    val update: String?,
    /** The most bytes a message to the watch can hold, as it last said, or null before it has. */
    val inbox: Int?,
    /** The bytes of activities the watch last couldn't keep for lack of storage, or 0. */
    val storageShort: Int,
    /** The last tap on Pair found no Pebble paired with the phone over Bluetooth. */
    val noBondedPebble: Boolean,
    val onAllowBluetooth: () -> Unit,
    val onPair: () -> Unit,
)

/** What the app shows of the Pebble with the saved [settings]. */
fun pebbleView(settings: Settings, p: PebbleState) = PeripheralView(
    name = "Pebble",
    status = if (!settings.pebble) null else when {
        !p.bluetooth -> PeripheralStatus(
            "Bluetooth needed",
            "Tap to allow Bluetooth so Get After It can pair with your Pebble.",
            working = false,
            onAction = p.onAllowBluetooth,
        )
        !p.paired -> PeripheralStatus(
            "Watch not paired",
            if (p.noBondedPebble) "No Pebble among this phone's Bluetooth devices: pair the watch in the Pebble app, then tap here."
            else "Tap to pair the watch so it can start activities while this app is closed.",
            working = false,
            onAction = p.onPair,
        )
        p.update != null -> PeripheralStatus(p.update, "The watch app and the phone app don't match.", working = false)
        p.connected -> PeripheralStatus("Watch connected", null, working = true)
        else -> PeripheralStatus("Watch not connected", "Open the Pebble app and check the watch is paired.", working = false)
    },
    problem = { s ->
        p.inbox?.takeIf { s.pebble }?.let { max ->
            messageBytes(s.toWatch()).takeIf { it > max }
                ?.let { "Too much for the watch: $it bytes, and it takes $max. Remove activities or screens." }
        }
    },
    settingsGroup = { s, onEdit ->
        SwitchRow("Use a Pebble", "The Get After It watch app shows and controls your activities", s.pebble) {
            onEdit(s.withPebble(it))
        }
        if (s.pebble) {
            val (status, text, action) = when {
                !p.bluetooth -> Triple(Status.BROKEN, "Allow Bluetooth", p.onAllowBluetooth)
                !p.paired -> Triple(Status.BROKEN, "Pair the watch so it can start activities while this app is closed", p.onPair)
                p.update != null -> Triple(Status.BROKEN, p.update, null)
                p.connected -> Triple(Status.WORKING, "Watch connected", null)
                else -> Triple(Status.BROKEN, "Watch not connected: open the Pebble app and check the watch is paired", null)
            }
            ListItem(
                headlineContent = { Text(text) },
                leadingContent = { StatusDot(status) },
                modifier = if (action != null) Modifier.clickable(onClick = action) else Modifier,
            )
            if (!p.paired && p.noBondedPebble) {
                Callout("No Pebble among this phone's Bluetooth devices: turn Bluetooth on and pair the watch in the Pebble app, then tap again")
            }
            if (p.storageShort > 0) Callout("The watch's storage is full: its activities take ${p.storageShort} bytes. Remove activities")
        }
    },
)

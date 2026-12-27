package org.luckyobserver.getafterit.pebble

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import android.util.Log
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.rebble.pebblekit2.client.DefaultPebbleInfoRetriever
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.plus
import org.luckyobserver.getafterit.Alerts
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.luckyobserver.getafterit.peripheral.Peripheral
import org.luckyobserver.getafterit.peripheral.PeripheralHost
import org.luckyobserver.getafterit.peripheral.PeripheralView
import org.luckyobserver.getafterit.settings.Settings

/** The Pebble watch, running the Get After It watch app, as a peripheral of [host]. */
class Pebble(private val context: Context, private val host: PeripheralHost) : Peripheral {

    private val scope = MainScope() + Alerts.handler
    // Answers only while the app is in the foreground, which is when the screens ask.
    private val infoRetriever by lazy { DefaultPebbleInfoRetriever(context) }

    private fun granted(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private val bluetoothGranted get() = Build.VERSION.SDK_INT < 31 || granted(Manifest.permission.BLUETOOTH_CONNECT)

    @Composable
    override fun view(settings: Settings): PeripheralView {
        val update by PebbleMessenger.watchUpdate.collectAsState()
        var bluetooth by remember { mutableStateOf(bluetoothGranted) }
        var paired by remember { mutableStateOf(WatchPairing.isPaired(context)) }
        var connected by remember { mutableStateOf(false) }
        var inbox by remember { mutableStateOf(PebbleMessenger.inboxBytes(context)) }
        var storageShort by remember { mutableIntStateOf(PebbleMessenger.storageShortBytes(context)) }
        var noBondedPebble by remember { mutableStateOf(false) }
        var bluetoothBlocked by remember { mutableStateOf(false) }
        val activity = LocalActivity.current
        val allowBluetooth = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            bluetooth = granted
            bluetoothBlocked = !granted && activity?.shouldShowRequestPermissionRationale(Manifest.permission.BLUETOOTH_CONNECT) == false
        }
        val pairing = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
            paired = WatchPairing.isPaired(context)
        }
        // What the watch, the Pebble app and the user in Android's settings can change, read each second; whether
        // the watch is connected every 5 s, and at once when the phone's Bluetooth turns on or off.
        LaunchedEffect(settings.pebble) {
            var tick = 0
            var wasOn: Boolean? = null
            while (settings.pebble) {
                bluetooth = bluetoothGranted
                paired = WatchPairing.isPaired(context)
                inbox = PebbleMessenger.inboxBytes(context)
                storageShort = PebbleMessenger.storageShortBytes(context)
                val on = context.getSystemService(BluetoothManager::class.java).adapter?.isEnabled == true
                if (on != wasOn || tick++ % 5 == 0) connected = on && connected()
                wasOn = on
                delay(1000)
            }
        }
        return pebbleView(settings, PebbleState(
            bluetooth = bluetooth,
            paired = paired,
            connected = connected,
            update = update,
            inbox = inbox,
            storageShort = storageShort,
            noBondedPebble = noBondedPebble,
            onAllowBluetooth = {
                if (bluetoothBlocked) {
                    context.startActivity(
                        Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                } else {
                    allowBluetooth.launch(Manifest.permission.BLUETOOTH_CONNECT)
                }
            },
            onPair = { noBondedPebble = !WatchPairing.requestPairing(context) { pairing.launch(it) } },
        ))
    }

    private suspend fun connected(): Boolean = try {
        withContext(Dispatchers.IO) { infoRetriever.getConnectedWatches().firstOrNull().orEmpty() }.isNotEmpty()
    } catch (e: Exception) {
        // Thrown when the Pebble app can't be reached, which is the same as no watch for the user.
        Log.d(TAG, "getConnectedWatches failed (Pebble app not reachable?)", e)
        false
    }

    /** With the Pebble off, the Pebble app can't reach the listener, which sends the watch each settings change. */
    override fun settingsSaved(s: Settings) {
        val enabled = if (s.pebble) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        context.packageManager.setComponentEnabledSetting(ComponentName(context, PebbleListenerService::class.java), enabled, PackageManager.DONT_KILL_APP)
    }

    /** Opens the watchapp to show the run. */
    override fun started() {
        if (host.settings.value.pebble) scope.launch { PebbleMessenger.startWatchapp(context) }
    }

    private companion object {
        const val TAG = "Pebble"
    }
}

package org.luckyobserver.getafterit.pebble

import android.Manifest
import android.bluetooth.BluetoothManager
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.activity.result.IntentSenderRequest

/**
 * The watch's CompanionDeviceManager (CDM) association. An active one exempts the app from Android 12+'s ban on
 * starting a foreground service from the background, which is what a run started from the watch while the app is
 * closed does.
 *
 * Filter shape — load-bearing. AOSP's `CompanionDeviceDiscoveryService.checkBoundDevicesIfNeeded()` takes the
 * "no scan required" fast path that surfaces the watch even when it isn't BLE-advertising only when **all** of:
 * (a) at least one classic [BluetoothDeviceFilter] is present, (b) the filter has `setAddress(...)` set, (c)
 * `setSingleDevice(true)`. The address it matches against is whatever `BluetoothDevice.getAddress()` returns for
 * entries in `BluetoothAdapter.getBondedDevices()` — the **BR/EDR public address**, not the LE random static address
 * PebbleKit's `WatchIdentifier` exposes. So the Pebble is found among the bonded devices by name, and that record's
 * address is used.
 */
object WatchPairing {

    private const val TAG = "WatchPairing"

    /** True when a bonded Pebble has a companion association; false without Bluetooth permission. */
    fun isPaired(context: Context): Boolean {
        val pebbles = bondedPebbles(context)
        val cdm = context.getSystemService(CompanionDeviceManager::class.java)
        val associated = if (Build.VERSION.SDK_INT >= 33) {
            cdm.myAssociations.mapNotNull { it.deviceMacAddress?.toString() }
        } else {
            @Suppress("DEPRECATION") cdm.associations
        }
        return associated.any { a -> pebbles.any { it.equals(a, ignoreCase = true) } }
    }

    /** The BR/EDR addresses of the bonded Pebbles, which the Pebble app pairs. */
    private fun bondedPebbles(context: Context): List<String> {
        if (Build.VERSION.SDK_INT >= 31 &&
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return emptyList()
        val adapter = context.getSystemService(BluetoothManager::class.java).adapter ?: return emptyList()
        return adapter.bondedDevices.filter { it.name?.startsWith("Pebble", ignoreCase = true) == true }.map { it.address }
    }

    /**
     * Asks for the association: Android shows the bonded-device dialog (no scan) through [launch], and once the
     * user allows it, grants `REQUEST_COMPANION_RUN_IN_BACKGROUND` and
     * `REQUEST_COMPANION_START_FOREGROUND_SERVICES_FROM_BACKGROUND`. False when no Pebble is bonded yet, as the
     * dialog would scan for a watch that doesn't advertise.
     */
    fun requestPairing(context: Context, launch: (IntentSenderRequest) -> Unit): Boolean {
        val address = bondedPebbles(context).firstOrNull()
        if (address == null) {
            Log.w(TAG, "No bonded Pebble: pair the watch in the Pebble app first")
            return false
        }
        // setDeviceProfile(...) is deliberately not used: DEVICE_PROFILE_WATCH skips the bonded check and scans for
        // watches, which never finds a Pebble that isn't advertising.
        val request = AssociationRequest.Builder()
            .addDeviceFilter(BluetoothDeviceFilter.Builder().setAddress(address).build())
            .setSingleDevice(true)
            .build()
        val cdm = context.getSystemService(CompanionDeviceManager::class.java)
        if (Build.VERSION.SDK_INT >= 33) {
            cdm.associate(request, { it.run() }, object : CompanionDeviceManager.Callback() {
                override fun onAssociationPending(intentSender: IntentSender) = launch(IntentSenderRequest.Builder(intentSender).build())
                override fun onAssociationCreated(associationInfo: AssociationInfo) {}
                override fun onFailure(error: CharSequence?) {
                    Log.w(TAG, "associate failed: $error")
                }
            })
        } else {
            @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
            cdm.associate(request, object : CompanionDeviceManager.Callback() {
                override fun onDeviceFound(intentSender: IntentSender) = launch(IntentSenderRequest.Builder(intentSender).build())
                override fun onFailure(error: CharSequence?) {
                    Log.w(TAG, "associate failed: $error")
                }
            }, null)
        }
        return true
    }
}

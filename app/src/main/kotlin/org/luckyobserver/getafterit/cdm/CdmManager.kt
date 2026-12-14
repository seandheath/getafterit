package org.luckyobserver.getafterit.cdm

import android.companion.AssociationRequest
import android.companion.BluetoothLeDeviceFilter
import android.annotation.SuppressLint
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.content.Intent
import android.os.ParcelUuid
import org.luckyobserver.getafterit.hr.HeartRateStrap
import android.companion.CompanionDeviceManager
import android.content.Context
import android.content.IntentSender
import android.os.Build
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest

/** The chest strap's CompanionDeviceManager (CDM) association, made through Android's device picker. */
object CdmManager {

    private const val TAG = "CdmManager"

    /**
     * Opens Android's picker for Bluetooth devices offering the Heart Rate
     * service (a chest strap). No scan permission needed: the system scans.
     * On Android 13+ the chosen device arrives in [onChosen]; before that the
     * caller reads it from the launcher's result ([strapFromResult]).
     */
    fun requestStrapPairing(
        activity: ComponentActivity,
        launcher: ActivityResultLauncher<IntentSenderRequest>,
        onChosen: (address: String, name: String?) -> Unit,
    ) {
        val cdm = activity.getSystemService(Context.COMPANION_DEVICE_SERVICE) as CompanionDeviceManager
        val filter = BluetoothLeDeviceFilter.Builder()
            .setScanFilter(ScanFilter.Builder().setServiceUuid(ParcelUuid(HeartRateStrap.HEART_RATE_SERVICE)).build())
            .build()
        val request = AssociationRequest.Builder().addDeviceFilter(filter).setSingleDevice(false).build()
        if (Build.VERSION.SDK_INT >= 33) {
            cdm.associate(request, { it.run() }, object : CompanionDeviceManager.Callback() {
                override fun onAssociationPending(intentSender: IntentSender) {
                    launcher.launch(IntentSenderRequest.Builder(intentSender).build())
                }
                override fun onAssociationCreated(associationInfo: android.companion.AssociationInfo) {
                    val address = associationInfo.deviceMacAddress?.toString() ?: return
                    onChosen(address, associationInfo.displayName?.toString())
                }
                override fun onFailure(error: CharSequence?) {
                    Log.w(TAG, "strap association failed: $error")
                }
            })
        } else {
            @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
            cdm.associate(request, object : CompanionDeviceManager.Callback() {
                override fun onDeviceFound(intentSender: IntentSender) {
                    launcher.launch(IntentSenderRequest.Builder(intentSender).build())
                }
                override fun onFailure(error: CharSequence?) {
                    Log.w(TAG, "strap association failed: $error")
                }
            }, null)
        }
    }

    /** Before Android 13, the chosen strap comes back in the picker's result intent. */
    @SuppressLint("MissingPermission")
    fun strapFromResult(data: Intent?): Pair<String, String?>? {
        if (Build.VERSION.SDK_INT >= 33) return null
        @Suppress("DEPRECATION")
        val result = data?.getParcelableExtra<ScanResult>(CompanionDeviceManager.EXTRA_DEVICE) ?: return null
        return result.device.address to result.device.name
    }
}

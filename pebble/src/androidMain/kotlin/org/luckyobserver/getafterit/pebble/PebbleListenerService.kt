package org.luckyobserver.getafterit.pebble

import android.util.Log
import io.rebble.pebblekit2.client.BasePebbleListenerService
import io.rebble.pebblekit2.common.model.PebbleDictionary
import io.rebble.pebblekit2.common.model.PebbleDictionaryItem
import io.rebble.pebblekit2.common.model.ReceiveResult
import io.rebble.pebblekit2.common.model.WatchIdentifier
import kotlinx.coroutines.cancel
import org.luckyobserver.getafterit.peripheral.PeripheralHostOwner
import java.util.UUID

/**
 * PebbleKitAndroid2's bound service, which the Pebble app binds while the watchapp is open: hands the watch's
 * messages to a [PebbleSession] and sends its own through [PebbleMessenger].
 */
class PebbleListenerService : BasePebbleListenerService() {

    private val session by lazy {
        PebbleSession(
            (application as PeripheralHostOwner).host, coroutineScope,
            send = { PebbleMessenger.send(this, it) },
            paired = { WatchPairing.isPaired(this) },
        ) { update, inbox, storageShort ->
            PebbleMessenger.watchUpdate.value = update
            inbox?.let { PebbleMessenger.setInboxBytes(this, it) }
            storageShort?.let { PebbleMessenger.setStorageShortBytes(this, it) }
        }
    }

    override fun onCreate() {
        super.onCreate()
        session
    }

    override fun onDestroy() {
        PebbleMessenger.close()
        // PebbleKit's scope outlives the service; left running, this instance's collectors
        // would keep sending to the watch alongside the next instance's.
        coroutineScope.cancel()
        super.onDestroy()
    }

    override suspend fun onMessageReceived(watchappUUID: UUID, data: PebbleDictionary, watch: WatchIdentifier): ReceiveResult {
        if (watchappUUID != PebbleMessenger.WATCHAPP_UUID) {
            Log.w(TAG, "Ignoring message for wrong UUID: $watchappUUID")
            return ReceiveResult.Nack
        }
        return if (session.receive(data.toMessage())) ReceiveResult.Ack else ReceiveResult.Nack
    }

    override fun onAppOpened(watchappUUID: UUID, watch: WatchIdentifier) {
        if (watchappUUID == PebbleMessenger.WATCHAPP_UUID) session.opened()
    }

    override fun onAppClosed(watchappUUID: UUID, watch: WatchIdentifier) {
        if (watchappUUID == PebbleMessenger.WATCHAPP_UUID) session.closed()
    }

    private companion object {
        const val TAG = "PebbleListenerService"
    }
}

/** PebbleKit hands over every number the watch sent as an Int32 or UInt32, whatever width it was written in. */
private fun PebbleDictionary.toMessage(): Message = mapValues { (_, v) ->
    when (v) {
        is PebbleDictionaryItem.Int32 -> Value.Int32(v.value)
        is PebbleDictionaryItem.UInt32 -> Value.UInt32(v.value.toLong())
        is PebbleDictionaryItem.Bytes -> Value.Bytes(v.value)
        is PebbleDictionaryItem.Text -> Value.Text(v.value)
        else -> throw IllegalArgumentException("PebbleKit gave the watch's number as $v")
    }
}

package org.luckyobserver.getafterit.pebble

import org.luckyobserver.getafterit.settings.Settings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PebbleViewTest {
    private val enabled = Settings().withPebble(true)

    @Test fun missingBluetoothShowsBrokenEvenWhenConnected() {
        var asked = false
        val status = pebbleView(
            enabled,
            PebbleState(
                bluetooth = false, paired = false, connected = true, update = null, inbox = null,
                storageShort = 0, noBondedPebble = false, onAllowBluetooth = { asked = true }, onPair = {},
            ),
        ).status!!
        assertFalse(status.working)
        assertEquals("Bluetooth needed", status.headline)
        status.onAction!!.invoke()
        assertTrue(asked)
    }

    @Test fun missingCompanionPairingShowsBrokenEvenWhenConnected() {
        var paired = false
        val status = pebbleView(
            enabled,
            PebbleState(
                bluetooth = true, paired = false, connected = true, update = null, inbox = null,
                storageShort = 0, noBondedPebble = false, onAllowBluetooth = {}, onPair = { paired = true },
            ),
        ).status!!
        assertFalse(status.working)
        assertEquals("Watch not paired", status.headline)
        status.onAction!!.invoke()
        assertTrue(paired)
    }

    @Test fun readyAndConnectedShowsWorkingWithoutAction() {
        val status = pebbleView(
            enabled,
            PebbleState(
                bluetooth = true, paired = true, connected = true, update = null, inbox = null,
                storageShort = 0, noBondedPebble = false, onAllowBluetooth = {}, onPair = {},
            ),
        ).status!!
        assertTrue(status.working)
        assertEquals("Watch connected", status.headline)
        assertNull(status.onAction)
    }
}

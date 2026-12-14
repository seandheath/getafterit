package org.luckyobserver.getafterit.pebble

import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.Test
import org.luckyobserver.getafterit.settings.STARTER_ACTIVITIES
import org.luckyobserver.getafterit.settings.Settings
import kotlinx.datetime.LocalDate

class SettingsMessageTest {

    /** The watch's activity records: each the name, NUL, then the kind. */
    private fun records(msg: Map<UInt, Value>): List<ByteArray> {
        val bytes = (msg[Keys.SET_ACTIVITIES] as Value.Bytes).value
        val out = mutableListOf<ByteArray>()
        var i = 0
        while (i < bytes.size) {
            val end = (i until bytes.size).first { bytes[it] == 0.toByte() } + 2
            out += bytes.copyOfRange(i, end)
            i = end
        }
        return out
    }

    @Test fun everyActivityGoesWithItsKindAndThePickedOnesIndex() {
        val msg = Settings(activity = "Snowboard").toWatch()
        val records = records(msg)
        assertEquals(STARTER_ACTIVITIES.size, records.size)
        assertContentEquals("RUN".toByteArray() + byteArrayOf(0, 0), records.first())
        assertContentEquals("SNOWBOARD".toByteArray() + byteArrayOf(0, 2), records.last())
        assertEquals(Value.Int32(records.lastIndex), msg[Keys.SET_MODE])
    }

    @Test fun messageCarriesOnlyWhatThePhoneOwns() {
        val msg = Settings(miles = false, maxHr = 180, stopHoldMs = 3500).toWatch(LocalDate.parse("2026-12-10"))
        assertEquals(Value.Int32(0), msg[Keys.SET_MILES])
        assertEquals(Value.Int32(180), msg[Keys.SET_MAX_HR])
        assertEquals(listOf(90, 108, 126, 144, 162), (msg[Keys.SET_ZONES] as Value.Bytes).value.map { it.toInt() and 0xFF })
        assertEquals(Value.UInt16(Protocol.VERSION), msg[Keys.SET_PROTOCOL])
        assertEquals(Value.Int32(3500), msg[Keys.SET_STOP_HOLD])
        assertEquals(7, msg.size)
    }

    @Test fun messageBytesCountEachValueWithItsHeader() {
        val msg = mapOf(1u to Value.Int32(1), 2u to Value.Bytes(ByteArray(10)))
        assertEquals(1 + 7 + 4 + 7 + 10, messageBytes(msg))
    }
}

package org.luckyobserver.getafterit.pebble

import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.Test
import org.luckyobserver.getafterit.settings.STARTER_ACTIVITIES
import org.luckyobserver.getafterit.settings.Settings
import kotlinx.datetime.LocalDate

class SettingsMessageTest {

    /** The watch's activity records: each the name, NUL, the kind, the color, the base, NUL, copied from, NUL. */
    private fun records(msg: Map<UInt, Value>): List<ByteArray> {
        val bytes = (msg[Keys.SET_ACTIVITIES] as Value.Bytes).value
        fun nul(from: Int) = (from until bytes.size).first { bytes[it] == 0.toByte() }
        val out = mutableListOf<ByteArray>()
        var i = 0
        while (i < bytes.size) {
            val end = nul(nul(nul(i) + 3) + 1) + 1
            out += bytes.copyOfRange(i, end)
            i = end
        }
        return out
    }

    @Test fun everyActivityGoesWithItsKindItsColorAndThePickedOnesIndex() {
        val msg = Settings(activity = "Snowboard").toWatch()
        val records = records(msg)
        assertEquals(STARTER_ACTIVITIES.size, records.size)
        // The nearest Pebble colors at two bits a channel: Run's 1E88E5 is 0b11_00_10_11, Snowboard's FDD835 0b11_11_11_01.
        assertContentEquals("RUN".toByteArray() + byteArrayOf(0, 0, 0xCB.toByte()) + "RUN".toByteArray() + byteArrayOf(0, 0), records.first())
        assertContentEquals("SNOWBOARD".toByteArray() + byteArrayOf(0, 2, 0xFD.toByte()) + "SNOWBOARD".toByteArray() + byteArrayOf(0, 0), records.last())
        assertEquals(Value.Int32(records.lastIndex), msg[Keys.SET_MODE])
    }

    @Test fun aCopyGoesWithItsBaseAndWhatItWasCopiedFrom() {
        val copy = STARTER_ACTIVITIES.first().copy(id = "Trail", name = "Trail", copiedFrom = "Run")
        val record = records(Settings(activities = listOf(copy)).toWatch()).single()
        assertContentEquals("TRAIL".toByteArray() + byteArrayOf(0, 0, 0xCB.toByte()) + "RUN".toByteArray() + 0 + "RUN".toByteArray() + 0, record)
    }

    @Test fun messageCarriesOnlyWhatThePhoneOwns() {
        val msg = Settings(miles = false, maxHr = 180).toWatch(LocalDate.parse("2026-12-10"))
        assertEquals(Value.Int32(0), msg[Keys.SET_MILES])
        assertEquals(Value.Int32(180), msg[Keys.SET_MAX_HR])
        assertEquals(listOf(90, 108, 126, 144, 162), (msg[Keys.SET_ZONES] as Value.Bytes).value.map { it.toInt() and 0xFF })
        assertEquals(Value.UInt16(Protocol.VERSION), msg[Keys.SET_PROTOCOL])
        assertEquals(6, msg.size)
    }

    @Test fun messageBytesCountEachValueWithItsHeader() {
        val msg = mapOf(1u to Value.Int32(1), 2u to Value.Bytes(ByteArray(10)))
        assertEquals(1 + 7 + 4 + 7 + 10, messageBytes(msg))
    }
}

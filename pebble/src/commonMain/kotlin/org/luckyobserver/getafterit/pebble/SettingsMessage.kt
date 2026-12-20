package org.luckyobserver.getafterit.pebble

import org.luckyobserver.getafterit.settings.Settings
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock

/** The watch's settings message (keys 140-160), with heart rates as on [today]. */
fun Settings.toWatch(today: LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault())): Message = mapOf(
    Keys.SET_PROTOCOL to Value.UInt16(Protocol.VERSION),
    Keys.SET_MILES to Value.Int32(if (miles) 1 else 0),
    Keys.SET_MAX_HR to Value.Int32(maxHrOn(today)),
    Keys.SET_ZONES to Value.Bytes(zoneStarts(today).map { it.toByte() }.toByteArray()),
    Keys.SET_ACTIVITIES to Value.Bytes(activities.flatMap { a ->
        // The watch shows names in capitals, NUL-terminated; it keeps its settings by them.
        fun text(t: String?) = (t.orEmpty().uppercase().encodeToByteArray() + 0).toList()
        text(a.name) + a.kind.ordinal.toByte() + pebbleColor(a.color) + text(a.base) + text(a.copiedFrom)
    }.toByteArray()),
    Keys.SET_MODE to Value.Int32(activities.indexOf(current)),
)

/** The Pebble color nearest an ARGB [color]: two bits a channel, under the top two bits set for opaque. */
private fun pebbleColor(color: Int): Byte {
    fun channel(shift: Int) = ((color shr shift and 0xFF) + 42) / 85
    return (0xC0 or (channel(16) shl 4) or (channel(8) shl 2) or channel(0)).toByte()
}

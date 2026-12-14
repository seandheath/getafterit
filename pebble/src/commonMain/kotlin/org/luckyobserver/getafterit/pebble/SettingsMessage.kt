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
        // The watch shows names in capitals, NUL-terminated.
        (a.name.uppercase().encodeToByteArray() + byteArrayOf(0, a.kind.ordinal.toByte())).toList()
    }.toByteArray()),
    Keys.SET_MODE to Value.Int32(activities.indexOf(current)),
    Keys.SET_STOP_HOLD to Value.Int32(stopHoldMs),
)

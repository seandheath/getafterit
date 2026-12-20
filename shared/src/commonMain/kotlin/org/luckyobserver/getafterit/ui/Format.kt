package org.luckyobserver.getafterit.ui

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.time.Instant

const val METERS_PER_MILE = 1609.344
const val FEET_PER_METER = 3.28084

/** This number with [decimals] places, rounded half up, with no minus sign when it rounds to zero. */
fun Double.fixed(decimals: Int): String {
    val digits = (abs(this) * 10.0.pow(decimals)).roundToLong().toString().padStart(decimals + 1, '0')
    val sign = if (this < 0 && digits.any { it != '0' }) "-" else ""
    return if (decimals == 0) sign + digits else sign + digits.dropLast(decimals) + "." + digits.takeLast(decimals)
}

/** This number with at least two digits, as "%02d" writes it. */
fun Long.twoDigits(): String = toString().padStart(2, '0')

fun formatDuration(secs: Long): String {
    val s = secs.coerceAtLeast(0)
    return if (s >= 3600) "${s / 3600}:${(s / 60 % 60).twoDigits()}:${(s % 60).twoDigits()}"
    else "${s / 60}:${(s % 60).twoDigits()}"
}

/** A whole number of minutes, as "20 min" or, in whole hours, "1 hour". */
fun formatMinutes(min: Int): String = if (min % 60 == 0) "${min / 60} hour" + (if (min > 60) "s" else "") else "$min min"

/** The local time of day at [ms], as 13:05 or 1:05 PM. */
fun formatClock(ms: Long, hours24: Boolean): String {
    val t = Instant.fromEpochMilliseconds(ms).toLocalDateTime(TimeZone.currentSystemDefault())
    val minutes = t.minute.toLong().twoDigits()
    if (hours24) return "${t.hour.toLong().twoDigits()}:$minutes"
    return "${(t.hour + 11) % 12 + 1}:$minutes ${if (t.hour < 12) "AM" else "PM"}"
}

fun formatDistance(m: Double, miles: Boolean): String =
    "${(m / if (miles) METERS_PER_MILE else 1000.0).fixed(2)} ${if (miles) "mi" else "km"}"

/** Pace per mile or km; "--" when stopped or slower than an hour per unit. */
fun formatPace(secPerKm: Int?, miles: Boolean): String {
    if (secPerKm == null || secPerKm <= 0) return "--"
    val perUnit = if (miles) (secPerKm * METERS_PER_MILE / 1000).toLong() else secPerKm.toLong()
    if (perUnit >= 3600) return "--"
    return formatDuration(perUnit) + if (miles) " /mi" else " /km"
}

/** Speed from a pace in seconds per km, as "12.3 km/h" or "7.6 mph". */
fun formatSpeed(secPerKm: Int?, miles: Boolean): String {
    if (secPerKm == null || secPerKm <= 0) return "--"
    return formatSpeedMps(1000.0 / secPerKm, miles)
}

fun formatSpeedMps(mps: Double, miles: Boolean): String {
    val kmh = mps * 3.6
    return if (miles) "${(kmh * 1000 / METERS_PER_MILE).fixed(1)} mph" else "${kmh.fixed(1)} km/h"
}

/** A file size as Android writes it short: base 1000, as "900 B", "1.2 MB" or "17 MB". */
fun formatFileSize(bytes: Long): String {
    val units = listOf("B", "kB", "MB", "GB", "TB", "PB")
    var value = bytes.toDouble()
    var unit = 0
    while (value > 900 && unit < units.lastIndex) {
        value /= 1000
        unit++
    }
    val decimals = when {
        unit == 0 || value >= 10 -> 0
        value >= 1 -> 1
        else -> 2
    }
    return "${value.fixed(decimals)} ${units[unit]}"
}

fun formatElevation(m: Long, miles: Boolean): String =
    if (miles) "${(m * FEET_PER_METER).toLong()} ft" else "$m m"

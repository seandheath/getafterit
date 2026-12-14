package org.luckyobserver.getafterit.ui

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import org.luckyobserver.getafterit.metrics.Calendar
import org.luckyobserver.getafterit.settings.Settings

// kotlinx-datetime has no month or weekday names, so dates are written by the platform, in the phone's language.

/** [day] by an LDML [pattern] such as "MMM d", in the phone's language. */
expect fun formatDate(day: LocalDate, pattern: String): String

/** [day] in full, as "Tuesday, December 8, 2026" in English, else medium, as "Dec 8, 2026". */
expect fun formatDay(day: LocalDate, full: Boolean): String

/** The date and time at [epochMs], the date written in full when [full], else in short. */
expect fun formatDateTime(epochMs: Long, full: Boolean): String

/** The time of day at [epochMs], as "7:15 AM" in English. */
expect fun formatTime(epochMs: Long): String

/** The day weeks start on where the phone is. */
expect fun firstDayOfWeek(): DayOfWeek

/** Weeks and ski seasons as [settings] start them, in the phone's time zone. */
internal fun calendar(settings: Settings) =
    Calendar(TimeZone.currentSystemDefault(), settings.weekStart?.let { DayOfWeek(it) } ?: firstDayOfWeek(), settings.skiSeasonMonth)

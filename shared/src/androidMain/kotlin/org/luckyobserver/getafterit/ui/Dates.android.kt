package org.luckyobserver.getafterit.ui

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinDayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.WeekFields
import java.util.Locale

actual fun formatDate(day: LocalDate, pattern: String): String = DateTimeFormatter.ofPattern(pattern).format(day.toJavaLocalDate())

actual fun formatDay(day: LocalDate, full: Boolean): String =
    DateTimeFormatter.ofLocalizedDate(if (full) FormatStyle.FULL else FormatStyle.MEDIUM).format(day.toJavaLocalDate())

actual fun formatDateTime(epochMs: Long, full: Boolean): String =
    DateTimeFormatter.ofLocalizedDateTime(if (full) FormatStyle.FULL else FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(epochMs))

actual fun formatTime(epochMs: Long): String =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(epochMs))

actual fun firstDayOfWeek(): DayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek.toKotlinDayOfWeek()

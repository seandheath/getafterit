package org.luckyobserver.getafterit.ui

import kotlinx.io.readByteArray
import kotlinx.io.buffered
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.Path
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toNSDate
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import platform.Foundation.NSCalendar
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterFullStyle
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSDateFormatterShortStyle
import platform.Foundation.NSDateFormatterStyle
import platform.Foundation.dateWithTimeIntervalSince1970

// iOS has no back button or gesture that reaches the app's screens; each has its own way back.
@Composable
actual fun BackHandler(enabled: Boolean, onBack: () -> Unit) = Unit

actual fun imageOf(argb: IntArray, width: Int, height: Int): ImageBitmap = skiaImage(argb, width, height).toComposeImageBitmap()

actual fun pngOf(argb: IntArray, width: Int, height: Int): ByteArray =
    skiaImage(argb, width, height).encodeToData(EncodedImageFormat.PNG)!!.bytes

private fun skiaImage(argb: IntArray, width: Int, height: Int): Image {
    // Little-endian ARGB ints are B, G, R, A bytes.
    val bytes = ByteArray(argb.size * 4)
    for ((i, c) in argb.withIndex()) {
        bytes[i * 4] = c.toByte()
        bytes[i * 4 + 1] = (c shr 8).toByte()
        bytes[i * 4 + 2] = (c shr 16).toByte()
        bytes[i * 4 + 3] = (c ushr 24).toByte()
    }
    return Image.makeRaster(ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL), bytes, width * 4)
}

private fun NSDate.written(date: NSDateFormatterStyle, time: NSDateFormatterStyle) =
    NSDateFormatter().also { it.dateStyle = date; it.timeStyle = time }.stringFromDate(this)

private fun LocalDate.toNSDate() = atStartOfDayIn(TimeZone.currentSystemDefault()).toNSDate()

private fun epoch(ms: Long) = NSDate.dateWithTimeIntervalSince1970(ms / 1000.0)

actual fun formatDate(day: LocalDate, pattern: String): String =
    NSDateFormatter().also { it.dateFormat = pattern }.stringFromDate(day.toNSDate())

actual fun formatDay(day: LocalDate, full: Boolean): String =
    day.toNSDate().written(if (full) NSDateFormatterFullStyle else NSDateFormatterMediumStyle, NSDateFormatterNoStyle)

actual fun formatDateTime(epochMs: Long, full: Boolean): String =
    epoch(epochMs).written(if (full) NSDateFormatterFullStyle else NSDateFormatterMediumStyle, NSDateFormatterShortStyle)

actual fun formatTime(epochMs: Long): String = epoch(epochMs).written(NSDateFormatterNoStyle, NSDateFormatterShortStyle)

// NSCalendar counts weekdays from Sunday = 1; ISO from Monday = 1.
actual fun firstDayOfWeek(): DayOfWeek = DayOfWeek((NSCalendar.currentCalendar.firstWeekday.toInt() + 5) % 7 + 1)

// Full size and as saved: iOS photos come through the app's own picker, still to be written.
actual fun decodeImage(file: Path, minPx: Int): ImageBitmap? = try {
    Image.makeFromEncoded(SystemFileSystem.source(file).buffered().use { it.readByteArray() }).toComposeImageBitmap()
} catch (e: IllegalArgumentException) {
    null  // not an image Skia reads
}

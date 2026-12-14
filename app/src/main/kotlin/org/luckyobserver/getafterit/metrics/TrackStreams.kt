package org.luckyobserver.getafterit.metrics

import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * The GPX or KML text of the file [fileName], with the name to read it by: a KMZ's KML is unzipped here,
 * as shared code has no zip.
 */
fun trackText(fileName: String, input: InputStream): Pair<String, String> {
    if (!fileName.endsWith(".kmz", ignoreCase = true)) return fileName to input.readBytes().decodeToString()
    // A KMZ is a zip holding doc.kml and the track's pictures.
    val zip = ZipInputStream(input)
    while (true) {
        val entry = zip.nextEntry ?: throw IllegalArgumentException("$fileName has no KML inside")
        if (entry.name.endsWith(".kml", ignoreCase = true)) return entry.name to zip.readBytes().decodeToString()
    }
}

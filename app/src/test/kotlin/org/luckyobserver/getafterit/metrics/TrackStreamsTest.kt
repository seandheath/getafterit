package org.luckyobserver.getafterit.metrics

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class TrackStreamsTest {

    private fun read(name: String, bytes: ByteArray): List<Track> =
        mutableListOf<Track>().also { tracks ->
            val (file, xml) = trackText(name, bytes.inputStream())
            readTracks(file, xml) { tracks += it }
        }

    private val kml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <kml xmlns="http://www.opengis.net/kml/2.3"><Document><Placemark><name>Morning trail</name>
        <MultiTrack><Track><when>2024-05-01T07:00:00.000-04:00</when><coord>-70.0 44.0 100.5</coord></Track></MultiTrack>
        </Placemark></Document></kml>
    """.trimIndent().toByteArray()

    @Test fun readsKmlInsideKmz() {
        val zip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use {
                it.putNextEntry(ZipEntry("images/1.jpg"))
                it.write(byteArrayOf(1, 2, 3))
                it.putNextEntry(ZipEntry("doc.kml"))
                it.write(kml)
            }
        }.toByteArray()
        assertEquals("Morning trail", read("OpenTracks-Backup.KMZ", zip).single().name)
    }

    @Test fun readsGpxFromAStream() {
        val gpx = """<gpx><trk><name>x</name><trkseg><trkpt lat="44.0" lon="-70.0"><time>2024-05-01T11:00:00Z</time></trkpt></trkseg></trk></gpx>"""
        assertEquals("x", read("x.GPX", gpx.toByteArray()).single().name)
    }
}

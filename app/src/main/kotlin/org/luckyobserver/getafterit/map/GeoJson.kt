package org.luckyobserver.getafterit.map

import android.content.Context
import android.net.Uri
import android.util.JsonReader
import android.util.JsonToken
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.metrics.SkiArea
import org.luckyobserver.getafterit.pisteMap
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.util.concurrent.CancellationException
import java.util.zip.GZIPInputStream

/**
 * Keeps the runs and lifts of a picked GeoJSON file as a trail map named after it. The file is read as it
 * streams in, so any size will do: Android's streaming JSON reader, as resort files can be hundreds of MB.
 */
fun importTrailMap(context: Context, uri: Uri) =
    import(context, OfflineMap.displayName(context, uri).substringBeforeLast('.')) { context.contentResolver.openInputStream(uri)!! }

/** When OpenSkiMap last built its files, from its metadata. */
fun openSkiMapBuiltMs(): Long {
    val url = "$OPENSKIMAP/metadata.json"
    val conn = connect(url)
    try {
        if (conn.responseCode != 200) throw IOException("$url HTTP ${conn.responseCode}")
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        return Instant.parse(JSONObject(body).getJSONObject("run").getString("finishedAt")).toEpochMilli()
    } finally {
        conn.disconnect()
    }
}

/**
 * OpenSkiMap's [file] as downloaded, gzip-compressed, kept whole for the details the trail maps leave out
 * (names, resorts, other kinds of trail).
 */
private fun kept(context: Context, file: String) = File(context.filesDir, "$OPENSKIMAP_DIR/$file.geojson.gz")

/** When OpenSkiMap's [file] was downloaded, or null when it hasn't been. */
fun openSkiMapSavedMs(context: Context, file: String): Long? = kept(context, file).takeIf { it.exists() }?.lastModified()

/** Bytes the kept OpenSkiMap files take. */
fun openSkiMapKeptBytes(context: Context): Long =
    File(context.filesDir, OPENSKIMAP_DIR).listFiles()?.sumOf { it.length() } ?: 0

/**
 * Downloads OpenSkiMap's [file], keeping it compressed as it comes and reporting the bytes read to [onBytes];
 * it stops with a CancellationException once [active] turns false. It's written aside first, so a cut-off
 * download never replaces the one kept, and the next download goes on from where it was cut off.
 */
fun downloadOpenSkiMap(context: Context, file: String, onBytes: (Long) -> Unit, active: () -> Boolean) {
    val target = kept(context, file)
    val part = File("$target.part")
    // The ETag of the file the part is of: a part of an older build is started over.
    val partEtag = File("$part.etag")
    target.parentFile!!.mkdirs()
    val url = "$OPENSKIMAP/geojson/$file.geojson"
    fun fetch(allowRange: Boolean): Boolean {
        val conn = connect(url)
        try {
            // Asked for by name, the compressed bytes are handed over as they are instead of undone.
            conn.setRequestProperty("Accept-Encoding", "gzip")
            val sentRange = allowRange && part.exists() && partEtag.exists()
            if (sentRange) {
                conn.setRequestProperty("Range", "bytes=${part.length()}-")
                conn.setRequestProperty("If-Range", partEtag.readText())
            }
            val code = conn.responseCode
            if (code == 416 && sentRange) {
                part.delete()
                partEtag.delete()
                return true
            }
            val resumed = when (code) {
                206 -> true
                200 -> false
                else -> throw IOException("$url HTTP $code")
            }
            if (conn.contentEncoding != "gzip") throw IOException("$url came uncompressed")
            if (!resumed) partEtag.writeText(conn.getHeaderField("ETag") ?: throw IOException("$url came without an ETag"))
            conn.inputStream.use { input ->
                FileOutputStream(part, resumed).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var read = if (resumed) part.length() else 0L
                    while (true) {
                        if (!active()) throw CancellationException("$file download cancelled")
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        read += n
                        onBytes(read)
                    }
                }
            }
            return false
        } finally {
            conn.disconnect()
        }
    }
    if (fetch(allowRange = true)) fetch(allowRange = false)
    if (!part.renameTo(target)) throw IOException("couldn't keep $target")
    partEtag.delete()
}

/** Keeps the runs and lifts of the kept OpenSkiMap [file] as trail map [name]. */
fun importOpenSkiMap(context: Context, file: String, name: String) =
    import(context, name) { GZIPInputStream(kept(context, file).inputStream()) }

/** OpenSkiMap's named ski areas from the kept file, with their outlines where they have them; none before it's downloaded. */
fun openSkiMapAreas(context: Context): List<SkiArea> {
    val file = kept(context, "ski_areas").takeIf { it.exists() } ?: return emptyList()
    return GZIPInputStream(file.inputStream()).use { input -> skiAreas(input) }
}

/** The named ski areas of a GeoJSON feature collection. */
internal fun skiAreas(input: InputStream): List<SkiArea> = features(input).mapNotNull { f ->
    val id = f.props?.get("id") ?: return@mapNotNull null
    val name = f.props["name"] ?: return@mapNotNull null
    // Each polygon's outer ring, leaving out empty ones.
    val polygons = when (f.type) {
        "Polygon" -> listOf(f.coordinates)
        "MultiPolygon" -> each(f.coordinates)
        else -> emptyList()
    }
    val outlines = polygons.mapNotNull { each(it).firstOrNull() }.map(::points).filter { it.isNotEmpty() }
    val at = if (f.type == "Point") point(f.coordinates) else outlines.firstOrNull()?.let { ring -> LatLon(ring.map { it.lat }.average(), ring.map { it.lon }.average()) }
    at?.let { SkiArea(id, name, outlines, it) }
}.toList()

private const val OPENSKIMAP = "https://tiles.openskimap.org"
private const val OPENSKIMAP_DIR = "openskimap"
private const val CONNECT_TIMEOUT_MS = 10_000
private const val READ_TIMEOUT_MS = 30_000

private fun connect(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
    setRequestProperty("User-Agent", USER_AGENT)
    connectTimeout = CONNECT_TIMEOUT_MS
    // A stalled connection fails, rather than leaving the download waiting for the system to drop it.
    readTimeout = READ_TIMEOUT_MS
}

private fun import(context: Context, name: String, open: () -> InputStream) {
    try {
        open().use { input -> context.pisteMap.import(name, features(input).flatMap(::pistes)) }
    } catch (e: CancellationException) {
        throw e  // an IllegalStateException too, but not a format problem
    } catch (e: IllegalStateException) {
        throw IllegalArgumentException("$name isn't GeoJSON: ${e.message}", e)
    } catch (e: ClassCastException) {
        throw IllegalArgumentException("$name isn't GeoJSON: ${e.message}", e)
    }
}

/** A GeoJSON feature as read: its properties as text, and its geometry's type and coordinates. */
private class Feature(val props: Map<String, String>?, val type: String?, val coordinates: Any?)

/** The features of a GeoJSON feature collection, as they're read. */
private fun features(input: InputStream): Sequence<Feature> = sequence {
    val r = JsonReader(input.bufferedReader())
    r.beginObject()
    while (r.hasNext()) {
        if (r.nextName() != "features") {
            r.skipValue()
            continue
        }
        r.beginArray()
        while (r.hasNext()) yield(feature(r))
        r.endArray()
    }
    r.endObject()
}

private fun feature(r: JsonReader): Feature {
    var props: Map<String, String>? = null
    var type: String? = null
    var coordinates: Any? = null
    r.beginObject()
    while (r.hasNext()) {
        val key = r.nextName()
        if (r.peek() == JsonToken.NULL) {
            r.skipValue()
            continue
        }
        when (key) {
            "properties" -> props = properties(r)
            "geometry" -> {
                r.beginObject()
                while (r.hasNext()) {
                    when (r.nextName()) {
                        "type" -> type = r.nextString()
                        "coordinates" -> coordinates = value(r)
                        else -> r.skipValue()
                    }
                }
                r.endObject()
            }
            else -> r.skipValue()
        }
    }
    r.endObject()
    return Feature(props, type, coordinates)
}

/** A feature's lines with its color and name, or none when it isn't a run or lift. */
private fun pistes(f: Feature): List<Piste> {
    val rgb = f.props?.let(::pisteRgb) ?: return emptyList()
    return lines(f.type, f.coordinates).filter { it.isNotEmpty() }.map { Piste(rgb, it, f.props["name"]) }
}

/** Properties as text, a list joined with commas; nested objects are left out. */
private fun properties(r: JsonReader): Map<String, String> {
    fun scalar(): String? = when (r.peek()) {
        JsonToken.STRING, JsonToken.NUMBER -> r.nextString()
        JsonToken.BOOLEAN -> r.nextBoolean().toString()
        else -> null.also { r.skipValue() }
    }
    val props = HashMap<String, String>()
    r.beginObject()
    while (r.hasNext()) {
        val key = r.nextName()
        val value = if (r.peek() == JsonToken.BEGIN_ARRAY) {
            r.beginArray()
            buildList { while (r.hasNext()) scalar()?.let(::add) }.joinToString(",").also { r.endArray() }
        } else {
            scalar()
        }
        if (value != null) props[key] = value
    }
    r.endObject()
    return props
}

/** Coordinates: nested lists of numbers. */
private fun value(r: JsonReader): Any? = when (r.peek()) {
    JsonToken.BEGIN_ARRAY -> {
        r.beginArray()
        buildList { while (r.hasNext()) add(value(r)) }.also { r.endArray() }
    }
    JsonToken.NUMBER -> r.nextDouble()
    else -> null.also { r.skipValue() }
}

private fun each(a: Any?) = a as List<*>
private fun point(a: Any?) = each(a).let { LatLon(it[1] as Double, it[0] as Double) }
private fun points(a: Any?) = each(a).map(::point)

/** A line string's points, or each ring of a polygon (a run drawn as an area) as a line. */
private fun lines(type: String?, coordinates: Any?): List<List<LatLon>> {
    return when (type) {
        "LineString" -> listOf(points(coordinates))
        "MultiLineString", "Polygon" -> each(coordinates).map(::points)
        "MultiPolygon" -> each(coordinates).flatMap { each(it).map(::points) }
        else -> emptyList()
    }
}

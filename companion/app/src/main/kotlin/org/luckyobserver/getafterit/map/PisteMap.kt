package org.luckyobserver.getafterit.map

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import org.luckyobserver.getafterit.course.LatLon
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

/** A ski run or lift from an imported trail map, in its map color. */
class PisteLine(val rgb: Int, val points: List<LatLon>)

private const val LIFT_RGB = 0x404040
private const val EASY_RGB = 0x2E9E3E
private const val INTERMEDIATE_RGB = 0x1E5BD8
private const val ADVANCED_RGB = 0x111111
private const val FREERIDE_RGB = 0xF08000
private const val UNRATED_RGB = 0x8E24AA

/**
 * The color a GeoJSON feature with [p] (its properties, lists joined with commas) is drawn in, or null
 * when it's neither a downhill run nor a lift. Reads OpenStreetMap tags (`piste:type`, `piste:difficulty`,
 * `aerialway`), as an Overpass export has them, and OpenSkiMap's (`uses`, `difficulty`, `type`).
 * Difficulty colors are North America's: green, blue, black.
 */
fun pisteRgb(p: Map<String, String>): Int? {
    val aerialway = p["aerialway"]
    if (p["type"] == "lift" || (aerialway != null && aerialway != "station" && aerialway != "pylon")) return LIFT_RGB
    val downhill = p["piste:type"] == "downhill" || p["uses"]?.split(',')?.contains("downhill") == true
    if (!downhill) return null
    return when (p["piste:difficulty"] ?: p["difficulty"]) {
        "novice", "easy" -> EASY_RGB
        "intermediate" -> INTERMEDIATE_RGB
        "advanced", "expert" -> ADVANCED_RGB
        "freeride", "extreme" -> FREERIDE_RGB
        else -> UNRATED_RGB
    }
}

/**
 * Ski runs and lifts the user imported as GeoJSON (a resort from OpenSkiMap or an Overpass query),
 * drawn over the map for ski activities. Without one, ski maps use OpenSnowMap's online piste tiles.
 */
object PisteMap {

    /** Bumped on every import so drawn maps know to redraw. */
    @Volatile var version = 0
        private set

    private var loaded: List<PisteLine>? = null
    private var loadedVersion = -1

    // The whole file is parsed at once; a resort is a few MB, the world's runs are gigabytes.
    private const val MAX_BYTES = 50L shl 20

    private fun dir(context: Context) = File(context.filesDir, "pistes")
    private fun linesFile(context: Context) = File(dir(context), "lines.txt")

    /** The imported trail map, or null when there is none. */
    fun stored(context: Context): OfflineMap.Stored? {
        val name = File(dir(context), "name").takeIf { linesFile(context).exists() && it.exists() } ?: return null
        return OfflineMap.Stored(name.readText(), linesFile(context).length(), linesFile(context).lastModified())
    }

    /** Credit for the pistes drawn on a ski map. */
    fun attribution(context: Context) =
        if (stored(context) != null) "Pistes © OpenStreetMap contributors" else "Pistes © www.opensnowmap.org (CC BY-SA)"

    /** Keeps the runs and lifts of a picked GeoJSON file, one line each as "rgb lat,lon lat,lon ...". */
    @Synchronized
    fun import(context: Context, uri: Uri) {
        val name = OfflineMap.displayName(context, uri)
        val text = context.contentResolver.openInputStream(uri)!!.use { input ->
            val bytes = ByteArrayOutputStream()
            val chunk = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(chunk)
                if (n < 0) break
                bytes.write(chunk, 0, n)
                require(bytes.size() <= MAX_BYTES) { "$name is over ${MAX_BYTES shr 20} MB: export just the resort" }
            }
            bytes.toString(Charsets.UTF_8.name())
        }
        val features = JSONObject(text).optJSONArray("features") ?: throw IllegalArgumentException("$name is not GeoJSON")
        val out = StringBuilder()
        var count = 0
        for (i in 0 until features.length()) {
            val f = features.getJSONObject(i)
            val props = f.optJSONObject("properties") ?: continue
            val rgb = pisteRgb(props.keys().asSequence().associateWith { k ->
                props.optJSONArray(k)?.let { a -> (0 until a.length()).joinToString(",") { a.get(it).toString() } } ?: props.get(k).toString()
            }) ?: continue
            val geometry = f.optJSONObject("geometry") ?: continue
            for (line in lines(geometry)) {
                out.append(rgb).append(line.joinToString(" ", " ") { "${it.lat},${it.lon}" }).append('\n')
                count++
            }
        }
        require(count > 0) { "$name has no ski runs or lifts" }
        val target = linesFile(context)
        target.parentFile!!.mkdirs()
        val tmp = File(target.path + ".part")
        tmp.writeText(out.toString())
        if (!tmp.renameTo(target)) throw IOException("could not save $target")
        File(dir(context), "name").writeText(name.substringBeforeLast('.'))
        version++
    }

    @Synchronized
    fun clear(context: Context) {
        dir(context).deleteRecursively()
        version++
    }

    /** The imported runs and lifts, or none. */
    @Synchronized
    fun lines(context: Context): List<PisteLine> {
        if (loadedVersion != version) {
            val file = linesFile(context)
            loaded = if (!file.exists()) emptyList() else file.readLines().map { row ->
                val parts = row.split(' ')
                PisteLine(parts[0].toInt(), parts.drop(1).map { p -> p.split(',').let { LatLon(it[0].toDouble(), it[1].toDouble()) } })
            }
            loadedVersion = version
        }
        return loaded!!
    }

    /** A line string's points, or each ring of a polygon (a run drawn as an area) as a line. */
    private fun lines(geometry: JSONObject): List<List<LatLon>> {
        fun points(a: JSONArray) = (0 until a.length()).map { a.getJSONArray(it).let { c -> LatLon(c.getDouble(1), c.getDouble(0)) } }
        fun each(a: JSONArray) = (0 until a.length()).map { a.getJSONArray(it) }
        val c = geometry.getJSONArray("coordinates")
        return when (geometry.getString("type")) {
            "LineString" -> listOf(points(c))
            "MultiLineString", "Polygon" -> each(c).map(::points)
            "MultiPolygon" -> each(c).flatMap { each(it).map(::points) }
            else -> emptyList()
        }
    }
}

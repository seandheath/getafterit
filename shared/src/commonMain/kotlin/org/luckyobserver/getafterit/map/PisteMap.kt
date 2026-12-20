package org.luckyobserver.getafterit.map

import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.delete
import org.luckyobserver.getafterit.exists
import org.luckyobserver.getafterit.lastModifiedMs
import org.luckyobserver.getafterit.list
import org.luckyobserver.getafterit.mkdirs
import org.luckyobserver.getafterit.synchronized
import org.luckyobserver.getafterit.useLines
import kotlin.concurrent.Volatile
import kotlin.math.floor

/** A ski run or lift to import: its map color, its line and its name, if it has one. */
class Piste(val rgb: Int, val points: List<LatLon>, val name: String? = null)

/** A ski run or lift from an imported trail map, in its map color. */
class PisteLine(val rgb: Int, val points: List<LatLon>, val bounds: Bounds, val name: String?)

/** A box of latitude and longitude. */
data class Bounds(val south: Double, val west: Double, val north: Double, val east: Double) {
    /** Whether it reaches tile [x], [y] at zoom [z], or within [pad] pixels of it. */
    fun touches(z: Int, x: Int, y: Int, pad: Double): Boolean {
        val nw = worldPixel(north, west, z)
        val se = worldPixel(south, east, z)
        return nw.x <= (x + 1) * TILE + pad && se.x >= x * TILE - pad && nw.y <= (y + 1) * TILE + pad && se.y >= y * TILE - pad
    }

    override fun toString() = "$south,$west,$north,$east"

    companion object {
        fun of(points: List<LatLon>) = Bounds(points.minOf { it.lat }, points.minOf { it.lon }, points.maxOf { it.lat }, points.maxOf { it.lon })
        fun parse(s: String) = s.split(',').map { it.toDouble() }.let { Bounds(it[0], it[1], it[2], it[3]) }
    }
}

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
 * Ski runs and lifts the user imported as GeoJSON (resorts from OpenSkiMap or an Overpass query), any number
 * of them, drawn over the map for ski activities. Without one, ski maps use OpenSnowMap's online piste tiles.
 * Each is kept in [dir] as <name>.txt: its name, its bounds, an index of its groups ("x,y,offset,length ...",
 * see [Index]), then a line per run or lift, "rgb south,west,north,east lat,lon lat,lon ...", and a tab and its
 * name when it has one, grouped by region. [onSaved] and [onDeleted] get each file written or removed,
 * to back it up.
 */
class PisteMap(private val dir: Path, private val onSaved: (Path) -> Unit, private val onDeleted: (String) -> Unit) {

    init {
        // An import the app was closed during; none can be running yet.
        if (dir.exists()) dir.list().filter { it.name.endsWith(".part") || it.name.endsWith(".new") }.forEach { it.delete() }
    }

    /** Bumped on every change so drawn maps know to redraw. */
    @Volatile var version = 0
        private set

    /** An imported trail map: its name, file and where it is. */
    class TrailMap(val name: String, val file: Path, val bounds: Bounds)

    private var maps: List<TrailMap>? = null
    // A trail map can cover the world, too much to hold at once: only the runs and lifts of the few regions
    // (tiles at REGION_Z, or the tile itself when zoomed out further) drawn last are kept, keyed by zoom, x and y,
    // along with the pad they were loaded with so a wider pad reloads instead of returning truncated lines.
    private val loaded = HashMap<Triple<Int, Int, Int>, Pair<Double, List<PisteLine>>>()
    private val indexes = HashMap<Path, Index>()
    private var loadedVersion = -1

    private fun file(name: String): Path {
        dir.mkdirs()
        return Path(dir, name.replace(Regex("[^A-Za-z0-9 ._-]"), "_") + ".txt")
    }

    /** The files were put back from a backup, so they're read again. */
    fun restored() = changed()

    /** The imported trail maps, newest first. */
    fun all(): List<TrailMap> = synchronized(this) {
        if (loadedVersion != version) {
            loaded.clear()
            indexes.clear()
            maps = (if (dir.exists()) dir.list().filter { it.name.endsWith(".txt") } else emptyList())
                .sortedByDescending { it.lastModifiedMs() }
                .map { f -> f.useLines { it.take(2).toList() }.let { (name, bounds) -> TrailMap(name, f, Bounds.parse(bounds)) } }
            loadedVersion = version
        }
        maps!!
    }

    /** Whether a ski map's pistes come from OpenSnowMap's tiles, there being no trail maps imported. */
    fun fromOpenSnowMap() = all().isEmpty()

    /**
     * Keeps the runs and lifts in [features], each with its color, as a trail map named [name], replacing one of
     * that name. They're written as they come, so any size will do, sorted into groups by region in [BUCKETS]
     * files on the way, so drawing reads only the groups near the view.
     */
    fun import(name: String, features: Sequence<Piste>) {
        val target = file(name)
        val buckets = (0 until BUCKETS).map { Path("$target.$it.part") }
        val body = Path("$target.part")
        val new = Path("$target.new")
        var bounds: Bounds? = null
        try {
            val sinks = buckets.map { SystemFileSystem.sink(it).buffered() }
            try {
                for (piste in features) {
                    val line = piste.points
                    val b = Bounds.of(line)
                    val group = group(b)
                    val out = sinks[(group.hashCode() and Int.MAX_VALUE) % BUCKETS]
                    out.writeString("${group.x},${group.y} ${piste.rgb} $b")
                    for (p in line) out.writeString(" ${p.lat},${p.lon}")
                    // Tabs and line breaks in a name would end its field or its row.
                    piste.name?.let { out.writeString("\t" + it.replace(Regex("[\t\r\n]"), " ")) }
                    out.writeString("\n")
                    bounds = bounds?.let { Bounds(minOf(it.south, b.south), minOf(it.west, b.west), maxOf(it.north, b.north), maxOf(it.east, b.east)) } ?: b
                }
            } finally {
                sinks.forEach { it.close() }
            }
            requireNotNull(bounds) { "$name has no ski runs or lifts" }
            // Each bucket holds whole groups, so it's read and its groups written one after another.
            val index = mutableListOf<String>()
            var offset = 0L
            SystemFileSystem.sink(body).buffered().use { out ->
                for (bucket in buckets) {
                    val groups = bucket.useLines { rows -> rows.groupBy({ it.substringBefore(' ') }, { it.substringAfter(' ') }) }
                    for ((group, rows) in groups) {
                        val length = rows.sumOf { it.encodeToByteArray().size + 1L }
                        for (row in rows) out.writeString("$row\n")
                        index += "$group,$offset,$length"
                        offset += length
                    }
                    bucket.delete()
                }
            }
            // The header comes first so listing reads only the top of each file; it's known only at the end.
            SystemFileSystem.sink(new).buffered().use { out ->
                out.writeString("$name\n$bounds\n${index.joinToString(" ")}\n")
                SystemFileSystem.source(body).buffered().use { it.transferTo(out) }
            }
            SystemFileSystem.atomicMove(new, target)
        } finally {
            new.delete()
            body.delete()
            buckets.forEach { it.delete() }
        }
        changed()
        onSaved(target)
    }

    /** The group a row with [b] is kept in: the region its north-west corner is in, or [SPANNING] when it's wider. */
    private fun group(b: Bounds): TileXY {
        val nw = worldPixel(b.north, b.west, REGION_Z)
        val se = worldPixel(b.south, b.east, REGION_Z)
        if (se.x - nw.x > MAX_ROW_REGIONS * TILE || se.y - nw.y > MAX_ROW_REGIONS * TILE) return SPANNING
        return TileXY((nw.x / TILE).toInt(), (nw.y / TILE).toInt())
    }

    fun rename(from: String, to: String) = synchronized(this) {
        if (from == to) return@synchronized
        val old = all().first { it.name == from }.file
        val new = file(to)
        val tmp = Path("$new.new")
        try {
            SystemFileSystem.sink(tmp).buffered().use { out ->
                out.writeString("$to\n")
                old.useLines { rows -> rows.drop(1).forEach { out.writeString("$it\n") } }
            }
            SystemFileSystem.atomicMove(tmp, new)
        } finally {
            tmp.delete()
        }
        if (new != old) old.delete()  // names differing only in characters a file name can't hold share a file
        changed()
        if (new != old) onDeleted(old.name)
        onSaved(new)
    }

    fun delete(name: String) = synchronized(this) {
        val f = all().first { it.name == name }.file
        f.delete()
        changed()
        onDeleted(f.name)
    }

    private fun changed() = synchronized(this) {
        version++
    }

    /** The runs and lifts that reach tile [x], [y] at zoom [z], or come within [pad] pixels of it. */
    fun lines(z: Int, x: Int, y: Int, pad: Double): List<PisteLine> = synchronized(this) {
        val rz = minOf(z, REGION_Z)
        val region = TileXY(x shr (z - rz), y shr (z - rz))
        val maps = all()
        val key = Triple(rz, region.x, region.y)
        val cached = loaded[key]
        val lines = if (cached != null && cached.first >= pad) {
            cached.second
        } else {
            if (loaded.size >= REGIONS && key !in loaded) loaded.clear()
            maps.filter { it.bounds.touches(rz, region.x, region.y, pad) }
                .flatMap { map -> read(map, rz, region, pad) }
                .also { loaded[key] = pad to it }
        }
        lines.filter { it.bounds.touches(z, x, y, pad) }
    }

    /** [map]'s runs and lifts that reach tile [region] at zoom [rz] or come within [pad] pixels of it. */
    private fun read(map: TrailMap, rz: Int, region: TileXY, pad: Double): List<PisteLine> {
        val index = indexes.getOrPut(map.file) { Index.read(map.file) }
        // The groups a row reaching the tile can be in: its own regions, and those a row's width west and north.
        val scale = (1 shl (REGION_Z - rz)).toDouble()
        val margin = pad / TILE * scale + MAX_ROW_REGIONS
        val xs = floor(region.x * scale - margin).toInt()..floor((region.x + 1) * scale + pad / TILE * scale).toInt()
        val ys = floor(region.y * scale - margin).toInt()..floor((region.y + 1) * scale + pad / TILE * scale).toInt()
        val wanted = index.groups.filterKeys { it == SPANNING || (it.x in xs && it.y in ys) }.values.sortedBy { it.first }
        val rows = mutableListOf<PisteLine>()
        SystemFileSystem.source(map.file).buffered().use { source ->
            var at = -index.bodyStart
            for ((offset, length) in wanted) {
                source.skip(offset - at)
                for (line in source.readString(length).removeSuffix("\n").split('\n')) {
                    val row = line.substringBefore('\t')
                    val rgbEnd = row.indexOf(' ')
                    val boundsEnd = row.indexOf(' ', rgbEnd + 1)
                    val bounds = Bounds.parse(row.substring(rgbEnd + 1, boundsEnd))
                    if (bounds.touches(rz, region.x, region.y, pad)) {
                        val name = line.substringAfter('\t', "").ifEmpty { null }
                        rows += PisteLine(row.substring(0, rgbEnd).toInt(), row.substring(boundsEnd + 1).split(' ').map(::latLon), bounds, name)
                    }
                }
                at = offset + length
            }
        }
        return rows
    }

    /**
     * Where each group of a trail map's rows is: by the region at [REGION_Z] its north-west corner is in, its
     * byte offset after the header and its length; [SPANNING] for rows wider than a region. [bodyStart] is
     * the header's length.
     */
    private class Index(val groups: Map<TileXY, Pair<Long, Long>>, val bodyStart: Long) {
        companion object {
            fun read(file: Path): Index = file.useLines { lines ->
                val (name, bounds, index) = lines.take(3).toList()
                val groups = index.split(' ').associate { g ->
                    val (gx, gy, offset, length) = g.split(',').map { it.toLong() }
                    TileXY(gx.toInt(), gy.toInt()) to (offset to length)
                }
                Index(groups, listOf(name, bounds, index).sumOf { it.encodeToByteArray().size + 1L })
            }
        }
    }

    private fun latLon(p: String) = p.split(',').let { LatLon(it[0].toDouble(), it[1].toDouble()) }

    private companion object {
        // About 50 km across at ski latitudes.
        const val REGION_Z = 9
        const val REGIONS = 4
        // A row up to this many regions wide is grouped by its corner, so a view reads the groups this far around it.
        const val MAX_ROW_REGIONS = 0.9
        val SPANNING = TileXY(-1, -1)
        const val BUCKETS = 64
    }
}

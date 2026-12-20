package org.luckyobserver.getafterit.map

import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import org.luckyobserver.getafterit.delete
import org.luckyobserver.getafterit.exists
import org.luckyobserver.getafterit.mkdirs
import org.luckyobserver.getafterit.settings.Kind
import org.luckyobserver.getafterit.settings.Settings
import org.luckyobserver.getafterit.settings.TILES_OFFLINE
import kotlin.random.Random

private const val OPENSNOWMAP_URL = "https://tiles.opensnowmap.org/pistes/{z}/{x}/{y}.png"
private const val PISTE_WIDTH = 3

/** What [TileStore] needs from the platform. */
interface TilePlatform {
    /** The body of [url]; throws an IOException without signal or on an HTTP error. */
    fun download(url: String): ByteArray
    /** A 256x256 PNG's pixels, as ARGB; throws an IOException when it isn't one. */
    fun decode(png: ByteArray): IntArray
    /** Tile [z]/[x]/[y] of the imported offline map, as ARGB; throws an IOException when it can't be rendered. */
    fun renderOffline(z: Int, x: Int, y: Int): IntArray
    /** Whether the imported offline map has tile [z]/[x]/[y] in its area; false without one. */
    fun offlineCovers(z: Int, x: Int, y: Int): Boolean
    /** Bumped on every offline map import, so drawn maps redraw. */
    val offlineVersion: Int
}

/**
 * Map tiles, downloaded ones cached as files in [cacheDir]. The platform limits that dir per app and clears it
 * itself when storage runs low, so the cache needs no size management of its own.
 */
class TileStore(private val cacheDir: Path, private val platform: TilePlatform, private val pistes: PisteMap) {

    /** Identifies what tiles are drawn from, so a change of source, offline map file or trail map redraws. */
    fun key(settings: Settings): String =
        (if (settings.tileSource == TILES_OFFLINE) "offline-${platform.offlineVersion}" else settings.tileUrl) +
            if (settings.current.kind == Kind.SKI) " pistes-${pistes.version}" else ""

    /**
     * Decoded 256x256 ARGB tile from the source [settings] pick, or null when it
     * can't be had (no signal, or a render failure); the caller draws it grey.
     * With [pistes], ski runs and lifts are drawn on it: the imported trail map's, else OpenSnowMap's,
     * which are left off when they can't be downloaded.
     */
    fun tile(settings: Settings, z: Int, x: Int, y: Int, pistes: Boolean): IntArray? {
        val base = base(settings, z, x, y) ?: return null
        if (!pistes) return base
        if (this.pistes.all().isNotEmpty()) {
            val lines = this.pistes.lines(z, x, y, PISTE_WIDTH.toDouble())
            val center = World(x * TILE + TILE / 2.0, y * TILE + TILE / 2.0)
            return composeView(center, 0.0, TILE, TILE, mapOf(TileXY(x, y) to base),
                lines.map { l -> Line(l.points.map { worldPixel(it.lat, it.lon, z) }, l.rgb, PISTE_WIDTH) })
        }
        val overlay = downloaded(OPENSNOWMAP_URL, z, x, y) ?: return base
        // A copy: offline tiles come from a cache.
        val out = base.copyOf()
        for (i in out.indices) {
            val a = overlay[i] ushr 24
            if (a == 0) continue
            var px = 0
            for (shift in intArrayOf(0, 8, 16)) {
                val c = ((overlay[i] shr shift and 0xFF) * a + (base[i] shr shift and 0xFF) * (255 - a)) / 255
                px = px or (c shl shift)
            }
            out[i] = px
        }
        return out
    }

    /**
     * Whether tile [z]/[x]/[y] is drawn from the offline map: it's picked and covers the tile. Elsewhere the online
     * tiles stand in, so a place the offline map doesn't reach still has a map.
     */
    fun offline(settings: Settings, z: Int, x: Int, y: Int) =
        settings.tileSource == TILES_OFFLINE && platform.offlineCovers(z, x, y)

    private fun base(settings: Settings, z: Int, x: Int, y: Int): IntArray? {
        if (!offline(settings, z, x, y)) return downloaded(settings.tileUrl, z, x, y)
        return try {
            platform.renderOffline(z, x, y)
        } catch (e: IOException) {
            null
        }
    }

    private fun downloaded(urlTemplate: String, z: Int, x: Int, y: Int): IntArray? {
        // Cached per tile URL so switching providers never mixes their tiles.
        val provider = urlTemplate.hashCode().toUInt().toString(16)
        val file = Path(cacheDir, "tiles/$provider/$z/$x/$y.png")
        if (file.exists()) {
            try {
                return platform.decode(SystemFileSystem.source(file).buffered().use { it.readByteArray() })
            } catch (_: IOException) {
                // Evict corrupt cached PNGs so a fresh download can replace them.
                file.delete()
            }
        }
        return try {
            val url = urlTemplate.replace("{z}", "$z").replace("{x}", "$x").replace("{y}", "$y")
            val bytes = platform.download(url)
            val pixels = platform.decode(bytes)
            writeCache(file, bytes)
            pixels
        } catch (_: IOException) {
            // Usually no signal on the trail or a non-image response; the tile is drawn grey.
            null
        }
    }

    private fun writeCache(file: Path, bytes: ByteArray) {
        file.parent!!.mkdirs()
        // Unique temp file per fetch so concurrent downloads never collide on one .part file.
        val tmp = Path("$file.${Random.nextLong().toULong().toString(16)}.part")
        try {
            SystemFileSystem.sink(tmp).buffered().use { it.write(bytes) }
            SystemFileSystem.atomicMove(tmp, file)
        } finally {
            tmp.delete()
        }
    }
}

package org.luckyobserver.getafterit.map

import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.writeString
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.settings.Activity
import org.luckyobserver.getafterit.settings.Kind
import org.luckyobserver.getafterit.settings.Settings
import org.luckyobserver.getafterit.settings.TILES_OFFLINE
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val WHITE = 0xFFFFFFFF.toInt()

class TileStoreTest {
    private val dir = Path(SystemTemporaryDirectory, "tiles-${Random.nextLong()}").also { SystemFileSystem.createDirectories(it) }

    @AfterTest fun deleteDir() {
        fun remove(p: Path) {
            if (SystemFileSystem.metadataOrNull(p)?.isDirectory == true) SystemFileSystem.list(p).forEach(::remove)
            SystemFileSystem.delete(p)
        }
        remove(dir)
    }

    private class FakePlatform : TilePlatform {
        val downloads = mutableListOf<String>()
        var online = true
        var offline: IntArray? = IntArray(TILE * TILE) { WHITE }
        override fun download(url: String): ByteArray {
            if (!online) throw IOException("no signal")
            downloads += url
            return url.encodeToByteArray()
        }
        // Each "PNG" is its URL; a tile of one grey level stands for it.
        var badPayload = false
        override fun decode(png: ByteArray): IntArray {
            val text = png.decodeToString()
            if (text == "corrupt" || badPayload) throw IOException("not a png")
            return IntArray(TILE * TILE) { if ("opensnowmap" in text) 0 else WHITE }
        }
        override fun renderOffline(z: Int, x: Int, y: Int) = offline ?: throw IOException("can't render")
        var covers = true
        override fun offlineCovers(z: Int, x: Int, y: Int) = covers
        override var offlineVersion = 0
    }

    private val platform = FakePlatform()
    private val pistes = PisteMap(Path(dir, "pistes"), {}, {})
    private val store = TileStore(Path(dir, "cache"), platform, pistes)
    private val ski = Settings(activities = listOf(Activity("Ski", "Ski", 0, Kind.SKI)))

    @Test fun downloadedTilesAreCachedAndMissingOnesAreNull() {
        val s = Settings()
        assertEquals(WHITE, store.tile(s, 14, 1, 2, pistes = false)!![0])
        store.tile(s, 14, 1, 2, pistes = false)
        assertEquals(listOf("https://tile.openstreetmap.org/14/1/2.png"), platform.downloads)
        platform.online = false
        assertNull(store.tile(s, 14, 1, 3, pistes = false))
    }

    @Test fun anOfflineTileThatWontRenderIsNull() {
        val s = Settings(tileSource = TILES_OFFLINE)
        assertEquals(WHITE, store.tile(s, 14, 1, 2, pistes = false)!![0])
        platform.offline = null
        assertNull(store.tile(s, 14, 1, 2, pistes = false))
    }

    @Test fun whereTheOfflineMapEndsOnlineTilesStandIn() {
        val s = Settings(tileSource = TILES_OFFLINE)
        platform.offline = IntArray(TILE * TILE)  // black, unlike the online tiles' white
        assertEquals(0, store.tile(s, 14, 1, 2, pistes = false)!![0])
        assertEquals(true, store.offline(s, 14, 1, 2))
        platform.covers = false
        assertEquals(WHITE, store.tile(s, 14, 1, 2, pistes = false)!![0])
        assertEquals(listOf("https://tile.openstreetmap.org/14/1/2.png"), platform.downloads)
        assertEquals(false, store.offline(s, 14, 1, 2))
    }

    @Test fun theKeyChangesWithTheOfflineMapAndTheTrailMaps() {
        val offline = Settings(tileSource = TILES_OFFLINE, activities = ski.activities)
        val before = store.key(offline)
        platform.offlineVersion++
        val afterMap = store.key(offline)
        pistes.import("Hill", sequenceOf(Piste(0x2E9E3E, listOf(LatLon(46.0, 7.0), LatLon(46.01, 7.0)))))
        assertEquals(3, setOf(before, afterMap, store.key(offline)).size)
        assertEquals(store.key(Settings()), store.key(Settings()))
    }

    @Test fun anImportedTrailMapIsDrawnOnSkiTilesInsteadOfOpenSnowMap() {
        val run = listOf(LatLon(46.0, 7.0), LatLon(46.01, 7.0))
        val p = worldPixel(46.005, 7.0, 14)
        val x = (p.x / TILE).toInt()
        val y = (p.y / TILE).toInt()
        // Without a trail map, OpenSnowMap's overlay (here fully transparent) leaves the tile as it was.
        assertContentEquals(IntArray(TILE * TILE) { WHITE }, store.tile(ski, 14, x, y, pistes = true))
        pistes.import("Hill", sequenceOf(Piste(0x2E9E3E, run)))
        val drawn = store.tile(ski, 14, x, y, pistes = true)!!
        val px = drawn[((p.y - y * TILE).toInt()) * TILE + (p.x - x * TILE).toInt()]
        assertEquals(0x2E9E3E, px and 0xFFFFFF)
        assertEquals(1, platform.downloads.count { "opensnowmap" in it }, "the trail map replaces OpenSnowMap")
    }

    @Test fun corruptCachedTileIsEvictedAndRefetched() {
        val s = Settings()
        val provider = s.tileUrl.hashCode().toUInt().toString(16)
        val cached = Path(dir, "cache/tiles/$provider/14/5/6.png")
        SystemFileSystem.createDirectories(cached.parent!!)
        SystemFileSystem.sink(cached).buffered().use { it.writeString("corrupt") }
        assertEquals(WHITE, store.tile(s, 14, 5, 6, pistes = false)!![0])
        assertEquals(listOf("https://tile.openstreetmap.org/14/5/6.png"), platform.downloads)
    }

    @Test fun undecodableDownloadReturnsNullWithoutCaching() {
        val s = Settings()
        platform.badPayload = true
        assertNull(store.tile(s, 14, 7, 8, pistes = false))
        platform.badPayload = false
        assertEquals(WHITE, store.tile(s, 14, 7, 8, pistes = false)!![0])
        assertEquals(2, platform.downloads.size)
    }
}

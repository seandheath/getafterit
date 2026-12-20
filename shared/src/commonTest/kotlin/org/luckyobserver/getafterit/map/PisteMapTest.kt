package org.luckyobserver.getafterit.map

import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import org.luckyobserver.getafterit.course.LatLon
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PisteMapTest {

    @Test fun osmTagsAndOpenSkiMapPropertiesGiveTheSameColors() {
        assertEquals(pisteRgb(mapOf("piste:type" to "downhill", "piste:difficulty" to "easy")),
            pisteRgb(mapOf("type" to "run", "uses" to "nordic,downhill", "difficulty" to "easy")))
        assertEquals(pisteRgb(mapOf("aerialway" to "chair_lift")), pisteRgb(mapOf("type" to "lift", "liftType" to "chair_lift")))
    }

    @Test fun difficultiesAndLiftsDiffer() {
        val colors = listOf("easy", "intermediate", "advanced", "freeride")
            .map { pisteRgb(mapOf("piste:type" to "downhill", "piste:difficulty" to it)) } + pisteRgb(mapOf("aerialway" to "gondola"))
        assertEquals(colors.size, colors.toSet().size)
        assertNotEquals(null, pisteRgb(mapOf("piste:type" to "downhill")))
    }

    @Test fun otherFeaturesAreLeftOut() {
        assertNull(pisteRgb(mapOf("piste:type" to "nordic")))
        assertNull(pisteRgb(mapOf("aerialway" to "station")))
        assertNull(pisteRgb(mapOf("highway" to "path")))
    }

    @Test fun boundsReachOnlyTheTilesTheyCover() {
        val run = Bounds.of(listOf(LatLon(46.0, 7.0), LatLon(46.01, 7.02)))
        val z = 14
        val inside = worldPixel(46.005, 7.01, z)
        val x = (inside.x / TILE).toInt()
        val y = (inside.y / TILE).toInt()
        assertTrue(run.touches(z, x, y, 0.0))
        assertFalse(run.touches(z, x + 10, y, 0.0))
        assertFalse(run.touches(z, x, y - 10, 0.0))
    }
}

class PisteMapStoreTest {
    private val dir = Path(SystemTemporaryDirectory, "pistes-${Random.nextLong()}")
    private val saved = mutableListOf<String>()
    private val deleted = mutableListOf<String>()
    private val maps = PisteMap(dir, { saved += it.name }, { deleted += it })

    @AfterTest fun deleteDir() {
        if (SystemFileSystem.exists(dir)) SystemFileSystem.list(dir).forEach { SystemFileSystem.delete(it) }
        SystemFileSystem.delete(dir, mustExist = false)
    }

    private val run = listOf(LatLon(46.0, 7.0), LatLon(46.01, 7.02))

    @Test fun importedRunsAreFoundAgainByTheTilesTheyReach() {
        maps.import("Zermatt / Matterhorn", sequenceOf(Piste(0x2E9E3E, run), Piste(0x404040, listOf(LatLon(46.0, 7.0), LatLon(46.0, 7.001)))))
        val map = PisteMap(dir, {}, {}).all().single()
        assertEquals("Zermatt / Matterhorn", map.name)
        assertEquals(Bounds.of(run), map.bounds)
        val p = worldPixel(46.005, 7.01, 14)
        assertEquals(listOf(0x2E9E3E), maps.lines(14, (p.x / TILE).toInt(), (p.y / TILE).toInt(), 0.0).map { it.rgb })
        assertEquals(listOf("Zermatt _ Matterhorn.txt"), saved)
    }

    @Test fun aFileWithoutRunsIsRefusedAndLeavesNothing() {
        assertFailsWith<IllegalArgumentException> { maps.import("Empty", emptySequence()) }
        assertEquals(emptyList(), maps.all())
        assertEquals(emptyList(), SystemFileSystem.list(dir).map { it.name })
    }

    @Test fun runsFarApartAreEachFoundByTheirOwnTilesAtAnyZoom() {
        val alps = listOf(LatLon(46.0, 7.0), LatLon(46.01, 7.02))
        val rockies = listOf(LatLon(39.6, -106.0), LatLon(39.61, -106.02))
        maps.import("World", sequenceOf(Piste(0x2E9E3E, alps), Piste(0x404040, rockies)))
        for (z in listOf(6, 12, 16)) for ((at, rgb) in listOf(LatLon(46.005, 7.01) to 0x2E9E3E, LatLon(39.605, -106.01) to 0x404040)) {
            val p = worldPixel(at.lat, at.lon, z)
            assertEquals(listOf(rgb), maps.lines(z, (p.x / TILE).toInt(), (p.y / TILE).toInt(), 0.0).map { it.rgb }, "zoom $z")
        }
    }

    @Test fun namesAreKeptWhateverTheirLetters() {
        val far = listOf(LatLon(46.5, 8.0), LatLon(46.51, 8.02))
        maps.import("Alps", sequenceOf(Piste(0x2E9E3E, run, "Piste de l'Été\tnoire"), Piste(0x404040, far, "Täschalp"), Piste(0x1E5BD8, run)))
        fun names(at: LatLon) = worldPixel(at.lat, at.lon, 14).let { p ->
            maps.lines(14, (p.x / TILE).toInt(), (p.y / TILE).toInt(), 0.0).map { it.name }.toSet()
        }
        assertEquals(setOf("Piste de l'Été noire", null), names(run.first()))
        assertEquals(setOf("Täschalp"), names(far.first()))
    }

    @Test fun aTileFindsEveryRunThatReachesItWhereverItsGroupIs() {
        val random = Random(7)
        // Short runs and long ones (lifts, and a few wider than a region), around one ski area and far off.
        val runs = (0 until 2000).map { i ->
            val lat = 46.0 + random.nextDouble(-1.0, 1.0)
            val lon = 7.0 + random.nextDouble(-1.5, 1.5)
            val reach = if (i % 50 == 0) 0.8 else random.nextDouble(0.001, 0.05)
            i to listOf(LatLon(lat, lon), LatLon(lat + random.nextDouble(-reach, reach), lon + random.nextDouble(-reach, reach)))
        }
        maps.import("Alps", runs.asSequence().map { (i, line) -> Piste(i, line) })
        for (z in 5..16) repeat(20) {
            val at = worldPixel(46.0 + random.nextDouble(-1.0, 1.0), 7.0 + random.nextDouble(-1.5, 1.5), z)
            val x = (at.x / TILE).toInt()
            val y = (at.y / TILE).toInt()
            val expected = runs.filter { (_, line) -> Bounds.of(line).touches(z, x, y, 4.0) }.map { it.first }.toSet()
            assertEquals(expected, maps.lines(z, x, y, 4.0).map { it.rgb }.toSet(), "zoom $z tile $x,$y")
        }
    }

    @Test fun anImportTheAppWasClosedDuringIsClearedAway() {
        SystemFileSystem.createDirectories(dir)
        SystemFileSystem.sink(Path(dir, "Big.txt.part")).close()
        PisteMap(dir, {}, {})
        assertEquals(emptyList(), SystemFileSystem.list(dir).map { it.name })
    }

    @Test fun renameKeepsTheRunsAndDeleteRemovesThem() {
        maps.import("Old", sequenceOf(Piste(0x2E9E3E, run)))
        val version = maps.version
        maps.rename("Old", "New")
        assertEquals(listOf("New"), maps.all().map { it.name })
        assertEquals(Bounds.of(run), maps.all().single().bounds)
        assertTrue(maps.version > version)
        maps.delete("New")
        assertEquals(emptyList(), maps.all())
        assertEquals(listOf("Old.txt", "New.txt"), deleted)
    }

    @Test fun widerPadReloadsCachedRegionInsteadOfDroppingBorderLines() {
        val z = 9
        val p = worldPixel(46.0, 7.0, z)
        val x = (p.x / TILE).toInt()
        val y = (p.y / TILE).toInt()
        // Place a line just east of tile (x, y) at zoom 9 (about 2 px outside its right edge).
        val borderX = (x + 1) * TILE + 2.0
        val n = (1 shl z) * TILE.toDouble()
        val lon = borderX / n * 360.0 - 180.0
        val borderRun = listOf(LatLon(46.0, lon), LatLon(46.001, lon + 0.001))
        maps.import("Border", sequenceOf(Piste(0x2E9E3E, borderRun)))
        // Querying with pad=0 caches the region first; a wider pad must reload and include the border line.
        assertEquals(emptyList(), maps.lines(z, x, y, 0.0))
        assertEquals(listOf(0x2E9E3E), maps.lines(z, x, y, 5.0).map { it.rgb })
    }

    @Test fun renameKeepingSameFilenameSkipsBackupDelete() {
        maps.import("A/B", sequenceOf(Piste(0x2E9E3E, run)))
        saved.clear()
        deleted.clear()
        maps.rename("A/B", "A:B")
        assertEquals(listOf("A:B"), maps.all().map { it.name })
        assertEquals(emptyList(), deleted)
        assertEquals(listOf("A_B.txt"), saved)
    }
}

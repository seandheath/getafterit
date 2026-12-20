package org.luckyobserver.getafterit.metrics

import org.luckyobserver.getafterit.course.LatLon
import kotlin.test.Test
import kotlin.test.assertEquals

class SkiAreasTest {
    private fun day(file: String, at: LatLon?, startMs: Long = 0) =
        RunSummary(file, file, "Ski", startMs, 0, 0, 0.0, 0.0, 0.0, null, null, null, 0, 0.0, 0.0, 0.0, 0, 0, null, 0.0, null, null, 0, 0.0, 0.0,
            emptyMap(), emptyMap(), emptyList(), emptyList(), PaceFilter.STOPPED_MPS, null, emptyMap(), null, null, "", at, 0, efforts = STANDARD_EFFORTS)

    // A-Basin as an outline about 2 km across, and Keystone as a point 9 km off.
    private val basin = SkiArea("1", "Arapahoe Basin", listOf(listOf(LatLon(39.63, -105.89), LatLon(39.63, -105.86), LatLon(39.65, -105.86), LatLon(39.65, -105.89))), LatLon(39.64, -105.87))
    private val keystone = SkiArea("2", "Keystone", emptyList(), LatLon(39.60, -105.95))

    @Test fun aDayGoesToTheAreaHoldingItOrTheNearest() {
        val days = listOf(day("a", LatLon(39.64, -105.88)), day("b", LatLon(39.61, -105.95)), day("c", LatLon(39.645, -105.875)))
        val areas = skiAreaDays(days, listOf(basin, keystone), emptyMap())
        assertEquals(listOf("Arapahoe Basin" to listOf("a", "c"), "Keystone" to listOf("b")), areas.map { it.name to it.days.map { d -> d.file } })
    }

    @Test fun daysWithoutAnAreaGroupByPlaceUntilNamed() {
        val days = listOf(day("a", LatLon(46.0, 7.0), 1), day("b", LatLon(46.01, 7.01), 2), day("c", LatLon(47.0, 8.0), 3), day("d", null, 4))
        val areas = skiAreaDays(days, listOf(basin), mapOf("near:c" to "Engelberg"))
        assertEquals(listOf("near:a" to "Unnamed area 1", "near:c" to "Engelberg"), areas.map { it.key to it.name })
        assertEquals(listOf("a", "b"), areas.first().days.map { it.file })
        assertEquals("A-Basin", skiAreaDays(days.take(1).map { it.copy(centre = LatLon(39.64, -105.88)) }, listOf(basin), mapOf("osm:1" to "A-Basin")).single().name)
    }
}

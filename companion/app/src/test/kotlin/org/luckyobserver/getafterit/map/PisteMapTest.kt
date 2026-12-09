package org.luckyobserver.getafterit.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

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
}

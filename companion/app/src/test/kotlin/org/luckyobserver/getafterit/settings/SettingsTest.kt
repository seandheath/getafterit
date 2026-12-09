package org.luckyobserver.getafterit.settings

import io.rebble.pebblekit2.common.model.PebbleDictionaryItem
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.luckyobserver.getafterit.pebble.Keys
import java.time.LocalDate

class SettingsTest {

    @Test fun statNamesMatchTheWatchStats() {
        // Slots are sent by index, so the names must line up with the watch's Stat enum.
        val c = java.io.File("../../src/c/main.c").readText()
        val stats = Regex("""typedef enum \{\s*(STAT_NONE,.*?)STAT_COUNT,""", RegexOption.DOT_MATCHES_ALL).find(c)!!.groupValues[1]
        assertEquals(STAT_NAMES.size, stats.split(',').count { it.trim().startsWith("STAT_") })
    }

    @Test fun defaultsAreValid() {
        assertNull(Settings().problem())
    }

    @Test fun rejectsMaxHrOutOfRange() {
        assertNotNull(Settings(maxHr = 99).problem())
        assertNotNull(Settings(maxHr = 251).problem())
    }

    @Test fun rejectsCustomTileUrlWithoutPlaceholdersOrHttps() {
        assertNotNull(Settings(tileSource = TILES_CUSTOM, customTileUrl = "https://example.com/{z}/{x}.png").problem())
        assertNotNull(Settings(tileSource = TILES_CUSTOM, customTileUrl = "http://example.com/{z}/{x}/{y}.png").problem())
    }

    @Test fun customUrlOnlyUsedWhenChosen() {
        val custom = "https://example.com/{z}/{x}/{y}.png"
        assertEquals(custom, Settings(tileSource = TILES_CUSTOM, customTileUrl = custom).tileUrl)
        assertEquals("https://tile.openstreetmap.org/{z}/{x}/{y}.png", Settings(customTileUrl = custom).tileUrl)
    }

    @Test fun watchMessageCarriesEverySetting() {
        val msg = Settings(miles = false, maxHr = 180, activity = "cycling", forwardsUp = true).toWatch()
        assertEquals(PebbleDictionaryItem.Int32(0), msg[Keys.SET_MILES])
        assertEquals(PebbleDictionaryItem.Int32(180), msg[Keys.SET_MAX_HR])
        val acts = (msg[Keys.SET_ACTIVITIES] as PebbleDictionaryItem.Bytes).value
        assertEquals(STARTER_ACTIVITIES.count { it.onWatch } * ACTIVITY_RECORD_BYTES, acts.size)
        // Bike: name, GPS, map and speed flags, then its map slots.
        val bike = acts.copyOfRange(2 * ACTIVITY_RECORD_BYTES, 3 * ACTIVITY_RECORD_BYTES)
        assertArrayEquals("BIKE".toByteArray() + ByteArray(12), bike.copyOfRange(0, 16))
        assertArrayEquals(byteArrayOf(0, 3, 1, 2, 4, 6, 18), bike.copyOfRange(16, 23))
        assertEquals(PebbleDictionaryItem.Int32(2), msg[Keys.SET_MODE])
        assertEquals(PebbleDictionaryItem.Int32(1), msg[Keys.SET_FORWARDS_UP])
        assertEquals(listOf(90, 108, 126, 144, 162), (msg[Keys.SET_ZONES] as PebbleDictionaryItem.Bytes).value.map { it.toInt() and 0xFF })
        assertEquals(8, msg.size)
    }

    @Test fun maxHrFromAgeIs220LessFullYears() {
        val s = Settings(zoneMethod = ZoneMethod.AGE, birthDate = LocalDate.parse("1990-06-15"))
        assertEquals(36, s.age(LocalDate.parse("2026-12-08")))
        assertEquals(184, s.maxHrOn(LocalDate.parse("2026-12-08")))
        assertEquals(183, s.maxHrOn(LocalDate.parse("2027-06-15")))  // a year older on the birthday
        assertEquals(listOf(92, 110, 129, 147, 166), s.zoneStarts(LocalDate.parse("2026-12-08")))
        assertNull(s.problem(LocalDate.parse("2026-12-08")))
    }

    @Test fun maxHrFromAgeNeedsAPastBirthDate() {
        assertNotNull(Settings(zoneMethod = ZoneMethod.AGE).problem())
        assertNotNull(Settings(zoneMethod = ZoneMethod.AGE, birthDate = LocalDate.parse("2027-01-01")).problem(LocalDate.parse("2026-12-08")))
    }

    @Test fun zonesCanBeSetInBpm() {
        val s = Settings(zoneMethod = ZoneMethod.BPM, zoneBpm = listOf(100, 120, 140, 155, 170))
        assertEquals(listOf(100, 120, 140, 155, 170), s.zoneStarts(LocalDate.parse("2026-12-08")))
        assertNull(s.problem())
    }

    @Test fun rejectsZonesThatDontRiseOrReachMax() {
        assertNotNull(Settings(zoneMethod = ZoneMethod.BPM, zoneBpm = listOf(100, 120, 120, 155, 170)).problem())
        assertNotNull(Settings(zoneMethod = ZoneMethod.BPM, zoneBpm = listOf(100, 120, 140, 155, 190)).problem())
        assertNotNull(Settings(zonePercents = listOf(50, 70, 60, 80, 90)).problem())
        assertNotNull(Settings(zoneMethod = ZoneMethod.BPM, zoneBpm = listOf(20, 120, 140, 155, 170)).problem())
    }

    @Test fun watchGetsOnlyItsActivitiesAndThePickedIndexAmongThem() {
        val s = Settings(activities = STARTER_ACTIVITIES.map { if (it.id == "running") it.copy(onWatch = false) else it }, activity = "walking")
        val msg = s.toWatch()
        assertEquals((STARTER_ACTIVITIES.count { it.onWatch } - 1) * ACTIVITY_RECORD_BYTES, (msg[Keys.SET_ACTIVITIES] as PebbleDictionaryItem.Bytes).value.size)
        assertEquals(PebbleDictionaryItem.Int32(2), msg[Keys.SET_MODE])
    }

    @Test fun skiStartersAreOffTheWatchUntilTurnedOnAndGoAsSkiKindWithSpeed() {
        val s = Settings(activities = STARTER_ACTIVITIES.map { if (it.id == "skiing") it.copy(onWatch = true) else it }, activity = "skiing")
        val acts = (s.toWatch()[Keys.SET_ACTIVITIES] as PebbleDictionaryItem.Bytes).value
        val ski = acts.copyOfRange(acts.size - ACTIVITY_RECORD_BYTES, acts.size)
        assertArrayEquals(byteArrayOf(2, 3), ski.copyOfRange(16, 18))
    }

    @Test fun kindOfFallsBackForTypesWithNoActivity() {
        val s = Settings(activities = STARTER_ACTIVITIES + Activity("crossfit", "CrossFit", 0, kind = Kind.WORKOUT))
        assertEquals(Kind.WORKOUT, s.kindOf("crossfit"))
        assertEquals(Kind.SKI, s.kindOf("snowboarding"))
        assertEquals(Kind.WORKOUT, s.kindOf("workout"))
        assertEquals(Kind.GPS, s.kindOf("trail_running"))  // imported, no activity
    }

    @Test fun rejectsActivitiesTheWatchCantHold() {
        val nine = (1..9).map { Activity("a$it", "A$it", 0) }
        assertNotNull(Settings(activities = nine, activity = "a1").problem())
        assertNull(Settings(activities = nine.take(8), activity = "a1").problem())
        assertNotNull(Settings(activities = listOf(Activity("a", "Sixteen letters!", 0)), activity = "a").problem())
        assertNotNull(Settings(activities = listOf(Activity("a", "A", 0), Activity("a", "B", 0)), activity = "a").problem())
        assertNotNull(Settings(activities = STARTER_ACTIVITIES.map { it.copy(onWatch = false) }).problem())
        assertNotNull(Settings(activities = STARTER_ACTIVITIES.map { if (it.id == "running") it.copy(onWatch = false) else it }, activity = "running").problem())
    }

    @Test fun untilOneIsPickedTheTopActivityOnTheWatchIs() {
        val s = Settings(activities = STARTER_ACTIVITIES.map { if (it.id == "running") it.copy(onWatch = false) else it })
        assertNull(s.problem())
        assertEquals("hiking", s.current.id)
        assertEquals(PebbleDictionaryItem.Int32(0), s.toWatch()[Keys.SET_MODE])
    }

    @Test fun idComesFromTheName() {
        assertEquals("trail_running", activityId(" Trail running "))
        assertEquals("ski_touring", activityId("Ski-touring!"))
    }

    @Test fun unknownTypesGetATidyNameAndASteadyColor() {
        val s = Settings()
        assertEquals("Bike", s.nameOf("cycling"))
        assertEquals("Trail running", s.nameOf("trail_running"))
        assertEquals("", s.nameOf("unknown"))
        assertEquals(STARTER_ACTIVITIES[2].color, s.colorOf("cycling"))
        assertEquals(s.colorOf("trail_running"), Settings().colorOf("trail_running"))
        assertEquals(true, s.colorOf("trail_running") in ACTIVITY_PALETTE)
    }

    @Test fun workoutsAreKnownByKindOrTheirType() {
        val s = Settings(activities = STARTER_ACTIVITIES + Activity("yoga", "Yoga", 0, kind = Kind.WORKOUT))
        assertEquals(true, s.isWorkout("yoga"))
        assertEquals(true, s.isWorkout("workout"))
        assertEquals(false, s.isWorkout("cycling"))
        assertEquals(true, Settings(activities = STARTER_ACTIVITIES.filter { it.id != "workout" }).isWorkout("workout"))
    }
}

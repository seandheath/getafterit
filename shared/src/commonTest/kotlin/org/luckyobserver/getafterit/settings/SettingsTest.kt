package org.luckyobserver.getafterit.settings

import kotlinx.datetime.LocalDate
import org.luckyobserver.getafterit.metrics.EffortSet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SettingsTest {

    @Test fun onlyGpsActivitiesFollowTheRoute() {
        val following = Settings(followRoute = true)
        assertEquals(listOf("Run", "Hike", "Bike", "Walk"),
            following.activities.filter { following.copy(activity = it.id).routeFollowed }.map { it.id })
        assertEquals(false, Settings(activity = "Run").routeFollowed)
    }

    @Test fun bestEffortsFollowTheActivity() {
        val s = Settings()
        assertEquals(EffortSet.RUN, s.effortsOf("Run"))
        assertEquals(EffortSet.HIKE, s.effortsOf("Hike"))
        assertEquals(EffortSet.NONE, s.effortsOf("Workout"))
        assertEquals(EffortSet.NONE, s.effortsOf("trail_running"))  // an imported type with no activity
    }

    @Test fun defaultsAreValid() {
        assertNull(Settings().problem())
    }

    @Test fun rejectsAHoldToStopOutOfRange() {
        assertNotNull(Settings(stopHoldMs = 50).problem())
        assertNotNull(Settings(stopHoldMs = 10_001).problem())
    }

    @Test fun rejectsPhoneScreensThatAreMissingMisshapenOrOffKind() {
        fun with(screens: List<List<PhoneStat>>, kind: Kind = Kind.GPS) =
            Settings(activities = listOf(Activity("Run", "Run", 0, kind, phoneScreens = screens)))
        val five = List(PHONE_SCREEN_STATS) { PhoneStat.TIME }
        assertNull(with(listOf(five, five)).problem())
        assertNotNull(with(emptyList()).problem())
        assertNotNull(with(listOf(five.drop(1))).problem())
        assertNotNull(with(listOf(five.dropLast(1) + PhoneStat.RUNS)).problem())  // a ski stat on a GPS activity
        assertNotNull(with(listOf(five.dropLast(1) + PhoneStat.PACE), Kind.WORKOUT).problem())
    }

    @Test fun rejectsASummaryThatIsEmptyOrOffKind() {
        fun with(summary: List<SummaryStat>) = Settings(activities = listOf(Activity("Run", "Run", 0, Kind.GPS, summary = summary)))
        assertNull(with(listOf(SummaryStat.DISTANCE)).problem())
        assertNotNull(with(emptyList()).problem())
        assertNotNull(with(listOf(SummaryStat.RUNS)).problem())
    }

    @Test fun rejectsAStatsGroupMixingKindsOrEmpty() {
        assertNull(Settings(statsGroups = listOf(StatsGroup("Foot", listOf("Run", "Hike")))).problem())
        assertNotNull(Settings(statsGroups = listOf(StatsGroup("Mixed", listOf("Run", "Ski")))).problem())
        assertNotNull(Settings(statsGroups = listOf(StatsGroup("", listOf("Run")))).problem())
        assertNotNull(Settings(statsGroups = listOf(StatsGroup("None", emptyList()))).problem())
    }

    @Test fun renamingAnActivityRenamesItInStatsGroups() {
        val renamed = Settings(statsGroups = listOf(StatsGroup("Foot", listOf("Run", "Hike"))))
            .let { s -> s.copy(activities = s.activities.map { if (it.id == "Run") it.copy(name = "Jog") else it }) }
        assertEquals(listOf("Jog", "Hike"), renamed.namesAsIds().statsGroups.single().types)
    }

    @Test fun aSummaryFollowsItsActivityOrElseItsKind() {
        val settings = Settings()
        assertEquals(SummaryStat.AVG_SPEED, settings.summaryOf("Bike").first())
        assertEquals(defaultSummary(Kind.WORKOUT), settings.summaryOf("workout"))
        assertEquals(defaultSummary(Kind.GPS), settings.summaryOf("imported_type"))
    }

    @Test fun eachKindStartsWithScreensOfItsOwnStats() {
        for (kind in Kind.entries) assertNull(Settings(activities = listOf(Activity("A", "A", 0, kind))).problem(), kind.name)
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

    @Test fun mafIs180LessAgeAdjustedWithZone2ItsAerobicRange() {
        val today = LocalDate.parse("2026-12-08")
        val s = Settings(zoneMethod = ZoneMethod.MAF, birthDate = LocalDate.parse("1990-06-15"))  // 36
        assertEquals(listOf(134, 139, 144, 149), MAF_ADJUSTMENTS.map { s.copy(mafAdjustment = it).mafOn(today) })
        assertEquals(listOf(124, 134, 144, 154, 164), s.zoneStarts(today))
        assertEquals(184, s.maxHrOn(today))
        assertNull(s.problem(today))
        assertNotNull(s.copy(mafAdjustment = 3).problem(today))
        assertNotNull(Settings(zoneMethod = ZoneMethod.MAF).problem(today))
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

    @Test fun kindOfFallsBackForTypesWithNoActivity() {
        val s = Settings(activities = STARTER_ACTIVITIES + Activity("crossfit", "CrossFit", 0, kind = Kind.WORKOUT))
        assertEquals(Kind.WORKOUT, s.kindOf("crossfit"))
        assertEquals(Kind.SKI, s.kindOf("Snowboard"))
        assertEquals(Kind.WORKOUT, s.kindOf("workout"))
        assertEquals(Kind.GPS, s.kindOf("trail_running"))  // imported, no activity
    }

    @Test fun rejectsActivitiesWithoutDistinctNamesAndIds() {
        val many = (1..40).map { Activity("a$it", "A long activity name $it", 0) }
        assertNull(Settings(activities = many, activity = "a1").problem())
        assertNotNull(Settings(activities = listOf(Activity("a", "A", 0), Activity("a", "B", 0)), activity = "a").problem())
        assertNotNull(Settings(activities = listOf(Activity("a", "Run", 0), Activity("b", "run", 0)), activity = "a").problem())
    }

    @Test fun untilOneIsPickedTheTopActivityIs() {
        assertEquals("Run", Settings().current.id)
        assertEquals("Hike", Settings(activities = STARTER_ACTIVITIES.drop(1)).current.id)
    }

    @Test fun renamedActivitiesRetypeTheirRecordingsThenTakeTheNameAsId() {
        val s = Settings(activities = listOf(Activity("running", "Run", 0), Activity("Hike", "Hike", 0)), activity = "running")
        assertEquals(mapOf("running" to "Run"), s.renames())
        assertEquals("Run", s.nameOf("running"))  // recordings not yet retyped still find their activity
        val after = s.namesAsIds()
        assertEquals(listOf("Run", "Hike"), after.activities.map { it.id })
        assertEquals("Run", after.activity)
        assertEquals(emptyMap<String, String>(), after.renames())
    }

    @Test fun unknownTypesGetATidyNameAndASteadyColor() {
        val s = Settings()
        assertEquals("Bike", s.nameOf("Bike"))
        assertEquals("Trail running", s.nameOf("trail_running"))
        assertEquals("", s.nameOf("unknown"))
        assertEquals(STARTER_ACTIVITIES[2].color, s.colorOf("Bike"))
        assertEquals(s.colorOf("trail_running"), Settings().colorOf("trail_running"))
        assertEquals(true, s.colorOf("trail_running") in ACTIVITY_PALETTE)
    }

    @Test fun workoutsAreKnownByKindOrTheirType() {
        val s = Settings(activities = STARTER_ACTIVITIES + Activity("yoga", "Yoga", 0, kind = Kind.WORKOUT))
        assertEquals(true, s.isWorkout("yoga"))
        assertEquals(true, s.isWorkout("workout"))
        assertEquals(false, s.isWorkout("Bike"))
        assertEquals(true, Settings(activities = STARTER_ACTIVITIES.filter { it.id != "Workout" }).isWorkout("workout"))
    }
}

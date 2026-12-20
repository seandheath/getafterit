package org.luckyobserver.getafterit.settings

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlinx.datetime.yearsUntil
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import org.luckyobserver.getafterit.metrics.Efforts
import org.luckyobserver.getafterit.metrics.STANDARD_EFFORTS
import org.luckyobserver.getafterit.metrics.defaultEfforts
import org.luckyobserver.getafterit.metrics.LivePace
import org.luckyobserver.getafterit.metrics.PaceFilter
import kotlin.time.Clock

const val TILES_OSM = 0
const val TILES_OFFLINE = 1
const val TILES_CUSTOM = 2
val TILE_SOURCE_NAMES = listOf("OpenStreetMap (online)", "Offline map file", "Custom URL (online)")
private const val OSM_URL = "https://tile.openstreetmap.org/{z}/{x}/{y}.png"

/** What an [Activity] is built on; order matches the Kind enum in the watch app. */
enum class Kind { GPS, WORKOUT, SKI }

/** A stat a phone screen can show while recording, on the activity [kinds] it suits. */
enum class PhoneStat(val label: String, val kinds: Set<Kind>) {
    TIME("Time", Kind.entries.toSet()),
    ELAPSED("Elapsed time", Kind.entries.toSet()),
    CLOCK("Clock", Kind.entries.toSet()),
    MOVING_TIME("Moving time", setOf(Kind.GPS, Kind.SKI)),
    DISTANCE("Distance", setOf(Kind.GPS, Kind.SKI)),
    PACE("Pace", setOf(Kind.GPS)),
    AVG_PACE("Average pace", setOf(Kind.GPS)),
    AVG_SPEED("Average speed", setOf(Kind.GPS)),
    SPEED("Speed", setOf(Kind.GPS, Kind.SKI)),
    CLIMB("Climb", setOf(Kind.GPS, Kind.SKI)),
    DESCENT("Descent", setOf(Kind.GPS, Kind.SKI)),
    HEART_RATE("Heart rate", Kind.entries.toSet()),
    AVG_HR("Average HR", Kind.entries.toSet()),
    TO_GO("To go", setOf(Kind.GPS)),
    LAP("Lap", Kind.entries.toSet()),
    LAP_TIME("Lap time", Kind.entries.toSet()),
    LAP_DISTANCE("Lap distance", setOf(Kind.GPS)),
    LAP_PACE("Lap pace", setOf(Kind.GPS)),
    LAP_SPEED("Lap speed", setOf(Kind.GPS)),
    LAST_LAP_TIME("Last lap time", Kind.entries.toSet()),
    LAST_LAP_PACE("Last lap pace", setOf(Kind.GPS)),
    LAST_LAP_SPEED("Last lap speed", setOf(Kind.GPS)),
    LAP_TO_GO("Lap to go", setOf(Kind.GPS)),
    LAP_ETA("Lap ETA", setOf(Kind.GPS)),
    SPLIT_TIME("Split time", setOf(Kind.GPS)),
    SPLIT_PACE("Split pace", setOf(Kind.GPS)),
    LAST_SPLIT_TIME("Last split time", setOf(Kind.GPS)),
    LAST_SPLIT_PACE("Last split pace", setOf(Kind.GPS)),
    RUNS("Runs", setOf(Kind.SKI)),
    VERTICAL("Vertical", setOf(Kind.SKI)),
    TOP_SPEED("Top speed", setOf(Kind.SKI)),
    DOWNHILL("Downhill", setOf(Kind.SKI)),
    ZONE_NOW("Time in zone", Kind.entries.toSet()),
    ZONE_2_UP("Zone 2+ time", Kind.entries.toSet()),
    ZONE_3_UP("Zone 3+ time", Kind.entries.toSet()),
    ZONE_4_UP("Zone 4+ time", Kind.entries.toSet()),
    ZONE_5("Zone 5 time", Kind.entries.toSet()),
    MAX_SPEED("Max speed", setOf(Kind.GPS)),
    CLIMB_TO_GO("Climb to go", setOf(Kind.GPS)),
    DAYLIGHT("Daylight left", setOf(Kind.GPS, Kind.SKI)),
    LAST_RUN_VERTICAL("Last run vertical", setOf(Kind.SKI)),
    LAST_RUN_TIME("Last run time", setOf(Kind.SKI)),
    LAST_RUN_TOP_SPEED("Last run top speed", setOf(Kind.SKI)),
    LAST_RUN_SPEED("Last run avg speed", setOf(Kind.SKI)),
    LAST_RUN_DISTANCE("Last run distance", setOf(Kind.SKI)),
    LONGEST_RUN("Longest run", setOf(Kind.SKI)),
    TALLEST_RUN("Tallest run", setOf(Kind.SKI)),
    PEAK_ALTITUDE("Peak altitude", setOf(Kind.SKI)),
    AVG_VERTICAL("Avg vertical per run", setOf(Kind.SKI)),
    ON_RUNS("On runs", setOf(Kind.SKI)),
    ON_LIFTS("On lifts", setOf(Kind.SKI)),
    ABOVE_BASE("Above base", setOf(Kind.SKI)),
    EMPTY("Empty", Kind.entries.toSet()),
}


/** How a workout's timer runs its rounds. */
enum class TimerMode(val label: String) {
    /** Lap ends each round; optionally within a time cap. */
    COUNTER("Round counter"),
    /** Lap ends each of a set number of rounds, counted down; the last one stops the workout. */
    COUNTDOWN("Round countdown"),
    /** Rounds of fixed work then rest, switched by the timer. */
    INTERVALS("Fixed intervals"),
    /** Rounds of a fixed time: Lap marks the work done, and the rest of the round is rest. */
    WINDOW("Round window"),
    ;

    /** Lap ends each round, which nothing times. */
    val lapEndsRound: Boolean get() = this == COUNTER || this == COUNTDOWN
}

/** A workout's timer: [rounds], [workS] (the round time in a window), [restS] and [capS] as its [mode] uses them. */
@Serializable
data class WorkoutTimer(val mode: TimerMode, val rounds: Int = 0, val workS: Int = 0, val restS: Int = 0, val capS: Int? = null)

@Serializable
data class StatsGroup(val name: String, val types: List<String>)

/** A stat a finished activity's summary can show, on the activity [kinds] it suits. */
enum class SummaryStat(val label: String, val kinds: Set<Kind>) {
    DISTANCE("Distance", setOf(Kind.GPS)),
    MOVING_TIME("Moving time", setOf(Kind.GPS, Kind.SKI)),
    TIME("Time", Kind.entries.toSet()),
    ELAPSED("Elapsed", Kind.entries.toSet()),
    STOPPED("Stopped", setOf(Kind.GPS)),
    AVG_PACE("Average pace", setOf(Kind.GPS)),
    AVG_SPEED("Average speed", setOf(Kind.GPS)),
    AVG_SPEED_STOPS("Avg speed with stops", setOf(Kind.GPS)),
    MAX_SPEED("Max speed", setOf(Kind.GPS)),
    CLIMB("Climb", setOf(Kind.GPS)),
    DESCENT("Descent", setOf(Kind.GPS)),
    MAX_ELEVATION("Max elevation", setOf(Kind.GPS, Kind.SKI)),
    MIN_ELEVATION("Min elevation", setOf(Kind.GPS, Kind.SKI)),
    AVG_HR("Avg HR", Kind.entries.toSet()),
    MAX_HR("Max HR", Kind.entries.toSet()),
    RUNS("Runs", setOf(Kind.SKI)),
    VERTICAL("Vertical", setOf(Kind.SKI)),
    DOWNHILL("Downhill", setOf(Kind.SKI)),
    TOP_SPEED("Top speed", setOf(Kind.SKI)),
    RUN_SPEED("Avg speed on runs", setOf(Kind.SKI)),
    ON_RUNS("On runs", setOf(Kind.SKI)),
    ON_LIFTS("On lifts", setOf(Kind.SKI)),
    LIFTS("Lifts", setOf(Kind.SKI)),
}

/** The summary a new activity of [kind] starts with, Run's for GPS; its first three are also History's row. */
fun defaultSummary(kind: Kind): List<SummaryStat> = when (kind) {
    Kind.GPS -> listOf(SummaryStat.DISTANCE, SummaryStat.MOVING_TIME, SummaryStat.AVG_PACE, SummaryStat.AVG_HR, SummaryStat.CLIMB,
        SummaryStat.MAX_HR, SummaryStat.ELAPSED)
    Kind.WORKOUT -> listOf(SummaryStat.TIME, SummaryStat.AVG_HR, SummaryStat.MAX_HR, SummaryStat.ELAPSED)
    Kind.SKI -> listOf(SummaryStat.RUNS, SummaryStat.VERTICAL, SummaryStat.TOP_SPEED, SummaryStat.DOWNHILL, SummaryStat.ON_RUNS,
        SummaryStat.ON_LIFTS, SummaryStat.AVG_HR)
}

/** A section of a finished activity's page, below its map and summary; each shows only when it has something. */
enum class ActivitySection(val label: String) {
    RECORDS("Records set"),
    NOTES("Notes"),
    EFFORT("Effort rating"),
    SPLITS("Splits"),
    LAPS("Laps and rounds"),
    RUNS("Ski runs and lifts"),
    CHARTS("Charts"),
    ZONES("Heart rate zones"),
    CLIMBING("Climbing"),
    CLIMBS("Climbs"),
    BOOKMARKS("Bookmarks"),
    PAUSES("Pauses"),
    ATTACHMENTS("Photos and files"),
}

/** A section of the Stats screen, below its totals and chart; each shows only when it has something. */
enum class StatsSection(val label: String) {
    RECORDS("Records"),
    BEST_EFFORTS("Best efforts"),
    AREAS("Ski areas"),
    YEAR_OVER_YEAR("Year over year"),
    CONSISTENCY("Consistency"),
    FARTHEST("Farthest in a time"),
    ZONES("Heart rate zones"),
    PACE_AT_HR("Pace at a heart rate"),
}

/** Stats on one phone screen: the big one, then three rows of two. */
const val PHONE_SCREEN_STATS = 7

/** When a screen shows: always, or only while following a route, or only without one. */
enum class RouteShow(val label: String) {
    ALWAYS("Always"), WITH_ROUTE("Only with a route"), WITHOUT_ROUTE("Only without a route");

    fun shows(routed: Boolean) = when (this) {
        ALWAYS -> true
        WITH_ROUTE -> routed
        WITHOUT_ROUTE -> !routed
    }
}

/** A recording screen on the phone: its [stats], the big one first, when it [show]s, and whether it fills the screen in place of the map. */
@Serializable
data class PhoneScreen(val stats: List<PhoneStat>, val show: RouteShow = RouteShow.ALWAYS, val statsOnly: Boolean = false)

private fun screen(vararg stats: PhoneStat, show: RouteShow = RouteShow.ALWAYS, statsOnly: Boolean = false) = PhoneScreen(stats.toList(), show, statsOnly)

private val GPS_ROUTE_SCREEN = screen(
    PhoneStat.TO_GO, PhoneStat.LAP_TO_GO, PhoneStat.LAP_ETA, PhoneStat.CLIMB_TO_GO, PhoneStat.DAYLIGHT, PhoneStat.TIME,
    PhoneStat.DISTANCE, show = RouteShow.WITH_ROUTE,
)

/** The phone screens a new activity of [kind] starts with; Run's for GPS. */
fun defaultPhoneScreens(kind: Kind): List<PhoneScreen> = when (kind) {
    Kind.GPS -> listOf(
        screen(PhoneStat.TIME, PhoneStat.DISTANCE, PhoneStat.PACE, PhoneStat.AVG_PACE, PhoneStat.HEART_RATE, PhoneStat.AVG_HR, PhoneStat.CLIMB),
        screen(PhoneStat.LAP_TIME, PhoneStat.LAP, PhoneStat.LAP_DISTANCE, PhoneStat.LAP_PACE, PhoneStat.LAST_LAP_TIME,
            PhoneStat.LAST_LAP_PACE, PhoneStat.SPLIT_TIME, statsOnly = true),
        GPS_ROUTE_SCREEN,
    )
    // The timer's card shows the round's time, which is the lap's.
    Kind.WORKOUT -> listOf(screen(PhoneStat.TIME, PhoneStat.HEART_RATE, PhoneStat.AVG_HR, PhoneStat.LAP, PhoneStat.CLOCK,
        PhoneStat.LAST_LAP_TIME, PhoneStat.ZONE_NOW))
    Kind.SKI -> listOf(
        screen(PhoneStat.VERTICAL, PhoneStat.RUNS, PhoneStat.TOP_SPEED, PhoneStat.SPEED, PhoneStat.TIME, PhoneStat.DOWNHILL, PhoneStat.AVG_HR),
        screen(PhoneStat.LAST_RUN_VERTICAL, PhoneStat.LAST_RUN_TIME, PhoneStat.LAST_RUN_TOP_SPEED, PhoneStat.LAST_RUN_SPEED,
            PhoneStat.LAST_RUN_DISTANCE, PhoneStat.AVG_VERTICAL, PhoneStat.LONGEST_RUN, statsOnly = true),
    )
}

private val HIKE_SCREENS = listOf(
    screen(PhoneStat.TIME, PhoneStat.DISTANCE, PhoneStat.CLIMB, PhoneStat.PACE, PhoneStat.HEART_RATE, PhoneStat.DESCENT, PhoneStat.DAYLIGHT),
    screen(PhoneStat.TO_GO, PhoneStat.CLIMB_TO_GO, PhoneStat.DAYLIGHT, PhoneStat.DESCENT, PhoneStat.AVG_PACE, PhoneStat.TIME,
        PhoneStat.DISTANCE, show = RouteShow.WITH_ROUTE),
    defaultPhoneScreens(Kind.GPS)[1],
)

private val BIKE_SCREENS = listOf(
    screen(PhoneStat.SPEED, PhoneStat.DISTANCE, PhoneStat.TIME, PhoneStat.CLIMB, PhoneStat.HEART_RATE, PhoneStat.AVG_SPEED, PhoneStat.MAX_SPEED),
    screen(PhoneStat.AVG_SPEED, PhoneStat.MAX_SPEED, PhoneStat.MOVING_TIME, PhoneStat.ELAPSED, PhoneStat.DESCENT, PhoneStat.AVG_HR, PhoneStat.CLOCK),
    screen(PhoneStat.LAP_TIME, PhoneStat.LAP, PhoneStat.LAP_DISTANCE, PhoneStat.LAP_SPEED, PhoneStat.LAST_LAP_TIME,
        PhoneStat.LAST_LAP_SPEED, PhoneStat.SPLIT_TIME, statsOnly = true),
    GPS_ROUTE_SCREEN,
)

/** Swatches for activity colors, as ARGB. */
val ACTIVITY_PALETTE = listOf(
    0xFF1E88E5, 0xFF43A047, 0xFFE53935, 0xFFFB8C00, 0xFF8E24AA,
    0xFF00ACC1, 0xFFFDD835, 0xFF6D4C41, 0xFFD81B60, 0xFF546E7A,
).map { it.toInt() }

/**
 * Something the user records, such as a run or a bike ride, built on a [Kind]. Recordings are saved with its
 * name as the GPX `<type>`, so History groups by it. [id] is the type its recordings carry now: it differs
 * from the name after a rename until [Settings.namesAsIds], once the recordings are retyped.
 */
@Serializable
data class Activity(
    val id: String,
    val name: String,
    val color: Int,
    val kind: Kind = Kind.GPS,
    /** Auto-pause: below this speed you count as stopped, so moving time and distance pause; off by default. */
    val autoPauseMps: Double = PaceFilter.NEVER_STOPPED_MPS,
    /** GPS fixes implying a faster speed are dropped as glitches; unused by ski, which has its own. */
    val topSpeedMps: Double = PaceFilter.MAX_SPEED_MPS.toDouble(),
    /** Live pace shows stopped after this long under [stopMps] and within [stopDistM] (see [LivePace]). */
    val stopWindowS: Int = LivePace.STOP_WINDOW_S,
    val stopMps: Double = LivePace.STOP_MPS,
    val stopDistM: Double = LivePace.STOP_DIST_M,
    /** What the recording screen shows, a screen at a time, swiped between. */
    val screens: List<PhoneScreen> = defaultPhoneScreens(kind),
    /** What the finished activity's summary shows, in order. */
    val summary: List<SummaryStat> = defaultSummary(kind),
    /** A workout asks for the distance covered when it stops, as on a treadmill. */
    val askDistance: Boolean = false,
    /** The starter activity this one comes from, by its id, whose defaults the watch gives it. */
    val base: String = id,
    /** The name of the activity this one was copied from, whose watch settings the watch copies for it. */
    val copiedFrom: String? = null,
    /** The best efforts Stats lists for this type; GPS only. */
    val bestEfforts: Efforts = defaultEfforts(base),
    /** The sections its finished activities show, in order; the rest are hidden. */
    val sections: List<ActivitySection> = ActivitySection.entries,
)

val STARTER_ACTIVITIES = listOf(
    Activity("Run", "Run", ACTIVITY_PALETTE[0]),
    Activity("Hike", "Hike", ACTIVITY_PALETTE[1], screens = HIKE_SCREENS, summary = listOf(
        SummaryStat.DISTANCE, SummaryStat.MOVING_TIME, SummaryStat.CLIMB, SummaryStat.DESCENT, SummaryStat.MAX_ELEVATION,
        SummaryStat.AVG_PACE, SummaryStat.AVG_HR, SummaryStat.MAX_HR, SummaryStat.ELAPSED,
    )),
    Activity("Bike", "Bike", ACTIVITY_PALETTE[4], topSpeedMps = PaceFilter.FAST_MAX_SPEED_MPS.toDouble(), screens = BIKE_SCREENS, summary = listOf(
        SummaryStat.DISTANCE, SummaryStat.MOVING_TIME, SummaryStat.AVG_SPEED, SummaryStat.CLIMB, SummaryStat.MAX_SPEED,
        SummaryStat.AVG_HR, SummaryStat.MAX_HR, SummaryStat.ELAPSED,
    )),
    Activity("Walk", "Walk", ACTIVITY_PALETTE[5]),
    Activity("Workout", "Workout", ACTIVITY_PALETTE[3], kind = Kind.WORKOUT),
    // Standing in a lift line is stopped.
    Activity("Ski", "Ski", ACTIVITY_PALETTE[8], kind = Kind.SKI, autoPauseMps = PaceFilter.STOPPED_MPS),
    Activity("Snowboard", "Snowboard", ACTIVITY_PALETTE[6], kind = Kind.SKI, autoPauseMps = PaceFilter.STOPPED_MPS),
)

/**
 * How the heart rate zones are set: [AGE] starts each at a percent of 220 − age, from the birth date;
 * [PERCENT] at a percent of the max heart rate set by hand; [BPM] at the heart rates set by hand;
 * [MAF] 10 bpm apart around Maffetone's 180 − age, so zone 2 (MAF − 10 to MAF) is his aerobic range.
 */
enum class ZoneMethod { AGE, PERCENT, BPM, MAF }

/** How long Stop can be set to need holding, in milliseconds. */
val STOP_HOLD_MS = 100..10_000

/** Maffetone's adjustments to 180 − age, for how training and health have gone. */
val MAF_ADJUSTMENTS = listOf(-10, -5, 0, 5)
/** How long Bookmark waits for a note, in s; 0 waits for one. */
val BOOKMARK_NOTE_S = listOf(0, 3, 5, 10, 15)

const val HR_ZONES = 5

@Serializable
data class Settings(
    val miles: Boolean = true,
    /** Max heart rate set by hand, for [ZoneMethod.PERCENT] and [ZoneMethod.BPM]. */
    val maxHr: Int = 190,
    val zoneMethod: ZoneMethod = ZoneMethod.PERCENT,
    /** One of [MAF_ADJUSTMENTS], for [ZoneMethod.MAF]. */
    val mafAdjustment: Int = 0,
    val birthDate: LocalDate? = null,
    /** Where zones 1-5 start, in percent of max heart rate: the common 50/60/70/80/90 split. */
    val zonePercents: List<Int> = listOf(50, 60, 70, 80, 90),
    /** Where zones 1-5 start, in bpm, for [ZoneMethod.BPM]. */
    val zoneBpm: List<Int> = listOf(95, 114, 133, 152, 171),
    val tileSource: Int = TILES_OSM,
    val customTileUrl: String = OSM_URL,
    /** Show heart rate from the paired chest strap instead of the watch sensor while the watch app is open. */
    val strapHr: Boolean = false,
    val activities: List<Activity> = STARTER_ACTIVITIES,
    /**
     * The picked activity's id, or null until one is picked: then the top one.
     * Picked on the Start screen or a peripheral, whichever changed it last wins.
     */
    val activity: String? = null,
    /** GPS activities follow the loaded route. */
    val followRoute: Boolean = false,
    /** Laps of the followed route, or null to repeat it until stopping. */
    val routeLaps: Int? = 1,
    /** A followed route laps itself at each crossing of its start; otherwise only Lap does. */
    val routeLapsAuto: Boolean = true,
    /** The timer workouts run, or null for none. */
    val workoutTimer: WorkoutTimer? = null,
    /** The backup also holds the offline map, its style and the ski trail map, which can be large. */
    val backupMaps: Boolean = false,
    /** Files in the backup folder that weren't this app's last write are archived rather than replaced or deleted. */
    val protectBackup: Boolean = true,
    /** Each peripheral's own settings, by its id; core code never reads them. */
    val peripherals: Map<String, JsonObject> = emptyMap(),
    /** Seconds the bookmark note dialog waits before adding the bookmark without a note; 0 waits for the user. */
    val bookmarkNoteS: Int = 5,
    /** The clock stat in 24-hour time, else 12-hour. */
    val clock24h: Boolean = false,
    /** Milliseconds to hold Stop, on the phone and the watch, before an activity stops. */
    val stopHoldMs: Int = 2000,
    /** Milliseconds to hold Lap or Bookmark on the phone to undo the last one. */
    val undoHoldMs: Int = 2000,
    /** Ask GitHub for a newer release when the app opens. */
    val updateCheck: Boolean = true,
    /** The ISO number of the day weeks start on (1 Monday to 7 Sunday), or null for the phone's. */
    val weekStart: Int? = null,
    /** The month ski seasons start on the first of: July in the north, January in the south. */
    val skiSeasonMonth: Int = 7,
    /** Named sets of activity types of one kind, each a scope on Stats. */
    val statsGroups: List<StatsGroup> = emptyList(),
    /** The Stats screen's sections, in order; the rest are hidden. */
    val statsSections: List<StatsSection> = StatsSection.entries,
    /** Ski areas renamed, by [org.luckyobserver.getafterit.metrics.AreaDays.key]. */
    val areaNames: Map<String, String> = emptyMap(),
) {
    val current: Activity get() = activity?.let { id -> activities.first { it.id == id } } ?: activities.first()

    /** Whether the loaded route is followed: picked, and the activity a GPS one, as ski days and workouts have none. */
    val routeFollowed: Boolean get() = followRoute && current.kind == Kind.GPS

    /** The timer the activity in hand runs: a workout's, if one is set. */
    val timer: WorkoutTimer? get() = workoutTimer?.takeIf { current.kind == Kind.WORKOUT }

    private fun find(type: String) = activities.find { it.name == type } ?: activities.find { it.id == type }

    /** The recording types to change, old to new, for activities renamed since [namesAsIds]. */
    fun renames(): Map<String, String> = activities.filter { it.id != it.name }.associate { it.id to it.name }

    /** These settings once the recordings carry the [renames]. */
    fun namesAsIds() = copy(
        activities = activities.map { it.copy(id = it.name) },
        activity = activity?.let { id -> activities.first { it.id == id }.name },
        statsGroups = renames().let { names -> statsGroups.map { g -> g.copy(types = g.types.map { names[it] ?: it }) } },
    )

    /** The best efforts shown for a type: its activity's, none for types with no activity (imports). */
    fun effortsOf(type: String): Efforts = find(type)?.bestEfforts ?: Efforts.NONE

    fun sectionsOf(type: String): List<ActivitySection> = find(type)?.sections ?: ActivitySection.entries

    /** What summaries look for: the standard efforts and every activity's own. */
    val effortsLookedFor: Efforts get() = activities.fold(STANDARD_EFFORTS) { all, a -> all + a.bestEfforts }

    /** The speed a type moves at or above: its activity's auto-pause speed, none for types with no activity (imports). */
    fun stoppedMpsOf(type: String): Double = find(type)?.autoPauseMps ?: PaceFilter.NEVER_STOPPED_MPS

    /** The activity's color, or one chosen from the type's name for types with no activity (imports). */
    fun colorOf(type: String): Int = find(type)?.color ?: ACTIVITY_PALETTE[type.hashCode().mod(ACTIVITY_PALETTE.size)]

    /** The activity's name, or the type tidied up: "trail_running" → "Trail running"; OpenTracks' "unknown" is empty. */
    fun nameOf(type: String): String = find(type)?.name
        ?: if (type == "unknown") "" else type.replace('_', ' ').replaceFirstChar { it.uppercase() }

    /** Recordings of a workout-kind activity, or of the type "workout" when no activity has that id. */
    fun isWorkout(type: String): Boolean = find(type)?.let { it.kind == Kind.WORKOUT } ?: (type == "workout")

    fun isSki(type: String): Boolean = find(type)?.kind == Kind.SKI

    fun asksDistance(type: String): Boolean = find(type)?.askDistance == true

    /** The kind of the activity, or of the type as [isWorkout] and [isSki] read it when no activity has that id. */
    /** The stats the summary of a recording of [type] shows. */
    fun summaryOf(type: String): List<SummaryStat> = find(type)?.summary ?: defaultSummary(kindOf(type))

    fun kindOf(type: String): Kind = find(type)?.kind ?: if (type == "workout") Kind.WORKOUT else Kind.GPS

    /** Where online tiles come from; unused with [TILES_OFFLINE]. */
    val tileUrl: String get() = if (tileSource == TILES_CUSTOM) customTileUrl else OSM_URL

    /** Full years old on [today], or null without a birth date. */
    fun age(today: LocalDate): Int? = birthDate?.yearsUntil(today)

    /** Whether the zones come from the birth date. */
    val zonesFromAge get() = zoneMethod == ZoneMethod.AGE || zoneMethod == ZoneMethod.MAF

    private fun ageNeeded(today: LocalDate) = checkNotNull(age(today)) { "heart rate zones from age need a birth date" }

    /** Max heart rate on [today]: 220 − age (Fox and Haskell's estimate) from the birth date, or the one set by hand. */
    fun maxHrOn(today: LocalDate): Int = if (zonesFromAge) 220 - ageNeeded(today) else maxHr

    /** Maffetone's MAF number on [today]: 180 − age, adjusted. */
    fun mafOn(today: LocalDate): Int = 180 - ageNeeded(today) + mafAdjustment

    /** The bpm each of the [HR_ZONES] zones starts at on [today]; below zone 1 counts as zone 1. */
    fun zoneStarts(today: LocalDate): List<Int> = when (zoneMethod) {
        ZoneMethod.BPM -> zoneBpm
        ZoneMethod.MAF -> listOf(-20, -10, 0, 10, 20).map { mafOn(today) + it }
        else -> zonePercents.map { (maxHrOn(today) * it + 50) / 100 }
    }

    /** Why these settings can't be saved on [today], or null when they can. */
    fun problem(today: LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault())): String? = when {
        !zonesFromAge && maxHr !in 100..250 -> "Max heart rate must be 100-250."
        zonesFromAge && (birthDate == null || birthDate > today) -> "Enter your birth date for heart rate zones from age."
        stopHoldMs !in STOP_HOLD_MS -> "Hold to stop must be ${STOP_HOLD_MS.first}-${STOP_HOLD_MS.last} ms."
        undoHoldMs !in STOP_HOLD_MS -> "Hold to undo must be ${STOP_HOLD_MS.first}-${STOP_HOLD_MS.last} ms."
        mafAdjustment !in MAF_ADJUSTMENTS -> "The MAF adjustment must be one of ${MAF_ADJUSTMENTS.joinToString()}."
        maxHrOn(today) !in 100..250 -> "Max heart rate from age must be 100-250; check the birth date."
        zoneMethod == ZoneMethod.BPM && zoneBpm.size != HR_ZONES -> "There must be $HR_ZONES heart rate zones."
        (zoneMethod == ZoneMethod.PERCENT || zoneMethod == ZoneMethod.AGE) && zonePercents.size != HR_ZONES -> "There must be $HR_ZONES heart rate zones."
        zoneStarts(today).zipWithNext().any { (a, b) -> b <= a } -> "Each heart rate zone must start higher than the one before."
        zoneStarts(today).first() < 30 -> "Zone 1 must start at 30 bpm or more."
        zoneStarts(today).last() >= maxHrOn(today) -> "Zone 5 must start below max heart rate."
        weekStart != null && weekStart !in 1..7 -> "Weeks must start on a day 1-7."
        skiSeasonMonth !in 1..12 -> "Ski seasons must start in a month 1-12."
        bookmarkNoteS !in BOOKMARK_NOTE_S -> "Bookmark note must wait one of ${BOOKMARK_NOTE_S.joinToString()} s."
        tileSource !in TILE_SOURCE_NAMES.indices -> "Pick a map tile source."
        statsGroups.any { it.name.isBlank() || it.types.isEmpty() } -> "Every stats group needs a name and a type."
        statsGroups.any { g -> g.types.map(::kindOf).toSet().size > 1 } -> "A stats group's types must be of one kind."
        activities.isEmpty() -> "There must be at least one activity."
        activity != null && activities.none { it.id == activity } -> "The picked activity doesn't exist."
        activities.any { it.name.isBlank() } -> "Every activity needs a name."
        activities.map { it.name.trim().lowercase() }.toSet().size != activities.size -> "Two activities have the same name."
        activities.map { it.id }.toSet().size != activities.size -> "Two activities have the same id."
        activities.any { a -> listOf(true, false).any { routed -> a.screens.none { it.show.shows(routed) } } } ->
            "Every activity needs a phone screen with a route and one without."
        activities.any { a -> a.screens.any { it.stats.size != PHONE_SCREEN_STATS } } -> "Each phone screen has $PHONE_SCREEN_STATS stats."
        activities.any { a -> a.screens.flatMap { it.stats }.any { a.kind !in it.kinds } } -> "A phone screen shows a stat its activity doesn't have."
        activities.any { it.summary.isEmpty() } -> "Every activity's summary needs a stat."
        activities.any { a -> a.summary.any { a.kind !in it.kinds } } -> "A summary shows a stat its activity doesn't have."
        tileSource == TILES_CUSTOM &&
            (!customTileUrl.startsWith("https://") || listOf("{z}", "{x}", "{y}").any { it !in customTileUrl }) ->
            "Tile URL must start with https:// and contain {z}, {x} and {y}."
        else -> null
    }
}

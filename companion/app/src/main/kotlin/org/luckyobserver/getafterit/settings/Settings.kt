package org.luckyobserver.getafterit.settings

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import org.luckyobserver.getafterit.pebble.Keys
import io.rebble.pebblekit2.common.model.PebbleDictionary
import io.rebble.pebblekit2.common.model.PebbleDictionaryItem

/** Order matches the Stat enum in src/c/main.c. */
val STAT_NAMES = listOf(
    "None", "Distance", "Elapsed time", "Moving time", "Current pace", "Average pace",
    "Heart rate", "Average HR", "Max HR", "HR zone", "Elevation", "Elevation gain",
    "Elevation loss", "Distance to go", "ETA", "Lap time", "Lap pace", "Cadence",
    "Clock", "Battery", "Ski runs", "Vertical", "Top speed", "Downhill distance", "Lift or run",
    "Route lap", "Lap to go", "Lap ETA",
)

val OVERLAY_NAMES = listOf("Map only", "Bottom bar (2 fields)", "Corners and top centre (5 fields)")

const val TILES_OSM = 0
const val TILES_OFFLINE = 1
const val TILES_CUSTOM = 2
val TILE_SOURCE_NAMES = listOf("OpenStreetMap (online)", "Offline map file", "Custom URL (online)")
private const val OSM_URL = "https://tile.openstreetmap.org/{z}/{x}/{y}.png"

/** What an [Activity] is built on; order matches the Kind enum in src/c/main.c. */
enum class Kind { GPS, WORKOUT, SKI }

/** Swatches for activity colors, as ARGB. */
val ACTIVITY_PALETTE = listOf(
    0xFF1E88E5, 0xFF43A047, 0xFFE53935, 0xFFFB8C00, 0xFF8E24AA,
    0xFF00ACC1, 0xFFFDD835, 0xFF6D4C41, 0xFFD81B60, 0xFF546E7A,
).map { it.toInt() }

const val MAP_SCREENS = 3
const val STATS_SCREENS = 3
const val MAP_SLOTS = 5  // top left, top right, bottom left, bottom right, top centre
const val STAT_SLOTS = 6
/** The watch's limits: its picker and saved settings hold this many activities, and names this many bytes. */
const val MAX_WATCH_ACTIVITIES = 8
const val MAX_NAME_BYTES = 15
/** One activity in the watch's settings message: name, kind, flags and slots, as the Activity struct in src/c/main.c. */
const val ACTIVITY_RECORD_BYTES = MAX_NAME_BYTES + 1 + 2 + MAP_SCREENS * MAP_SLOTS + STATS_SCREENS * STAT_SLOTS

// The fifth field of each map screen is the top centre (18 = clock).
private val DEFAULT_MAP_SLOTS = listOf(1, 2, 4, 6, 18, 10, 11, 3, 5, 18, 0, 0, 0, 0, 0)
private val DEFAULT_STAT_SLOTS = listOf(1, 2, 4, 5, 6, 7, 15, 16, 17, 3, 11, 18, 0, 0, 0, 0, 0, 0)
// Speed, runs, vertical, top speed, clock; then elevation, downhill, time, lift or run.
private val SKI_MAP_SLOTS = listOf(4, 20, 21, 22, 18, 10, 23, 2, 24, 18, 0, 0, 0, 0, 0)
private val SKI_STAT_SLOTS = listOf(4, 22, 20, 21, 23, 6, 10, 24, 2, 3, 7, 18, 0, 0, 0, 0, 0, 0)

/**
 * Something the user records, such as a run or a bike ride, built on a [Kind].
 * [id] is the GPX `<type>` its recordings are saved with, so History groups by it; it doesn't change on rename.
 */
data class Activity(
    val id: String,
    val name: String,
    val color: Int,
    val kind: Kind = Kind.GPS,
    /** GPS only: map screens and a stats page; without, stats screens only. */
    val map: Boolean = true,
    /** Show speed instead of pace. */
    val speed: Boolean = false,
    /** Slow movement still counts as moving and pace is smoothed over longer; for hiking and walking. */
    val lowStop: Boolean = false,
    /** Listed on the watch and the Start screen. */
    val onWatch: Boolean = true,
    /** [MAP_SCREENS] x [MAP_SLOTS] Stat values. */
    val mapSlots: List<Int> = DEFAULT_MAP_SLOTS,
    /** [STATS_SCREENS] x [STAT_SLOTS] Stat values; with a map, the first screen is its stats page. */
    val statSlots: List<Int> = DEFAULT_STAT_SLOTS,
)

/** The id a new activity called [name] gets: "Trail running" → "trail_running". */
fun activityId(name: String) = name.trim().lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), "_").trim('_')

val STARTER_ACTIVITIES = listOf(
    Activity("running", "Run", ACTIVITY_PALETTE[0]),
    Activity("hiking", "Hike", ACTIVITY_PALETTE[1], lowStop = true),
    Activity("cycling", "Bike", ACTIVITY_PALETTE[4], speed = true),
    Activity("walking", "Walk", ACTIVITY_PALETTE[5], lowStop = true),
    Activity("workout", "Workout", ACTIVITY_PALETTE[3], kind = Kind.WORKOUT),
    Activity("skiing", "Ski", ACTIVITY_PALETTE[8], kind = Kind.SKI, speed = true, onWatch = false,
        mapSlots = SKI_MAP_SLOTS, statSlots = SKI_STAT_SLOTS),
    Activity("snowboarding", "Snowboard", ACTIVITY_PALETTE[6], kind = Kind.SKI, speed = true, onWatch = false,
        mapSlots = SKI_MAP_SLOTS, statSlots = SKI_STAT_SLOTS),
)

/**
 * How the heart rate zones are set: [AGE] starts each at a percent of 220 − age, from the birth date;
 * [PERCENT] at a percent of the max heart rate set by hand; [BPM] at the heart rates set by hand.
 */
enum class ZoneMethod { AGE, PERCENT, BPM }

const val HR_ZONES = 5

/** Defaults match s_settings in src/c/main.c. */
data class Settings(
    val miles: Boolean = true,
    val backlight: Boolean = false,
    /** Max heart rate set by hand, for [ZoneMethod.PERCENT] and [ZoneMethod.BPM]. */
    val maxHr: Int = 190,
    val zoneMethod: ZoneMethod = ZoneMethod.PERCENT,
    val birthDate: LocalDate? = null,
    /** Where zones 1-5 start, in percent of max heart rate: the common 50/60/70/80/90 split. */
    val zonePercents: List<Int> = listOf(50, 60, 70, 80, 90),
    /** Where zones 1-5 start, in bpm, for [ZoneMethod.BPM]. */
    val zoneBpm: List<Int> = listOf(95, 114, 133, 152, 171),
    val overlay: Int = 2,
    val forwardsUp: Boolean = false,
    val tileSource: Int = TILES_OSM,
    val customTileUrl: String = OSM_URL,
    /** Show heart rate from the paired chest strap instead of the watch sensor while the watch app is open. */
    val strapHr: Boolean = false,
    /** Vibrate and show OFF ROUTE on the watch when more than 50 m from the route. */
    val offCourseAlert: Boolean = false,
    val activities: List<Activity> = STARTER_ACTIVITIES,
    /**
     * The picked activity's id, or null until one is picked: then the top one on the watch.
     * Picked on the Start screen or the watch, whichever changed it last wins.
     */
    val activity: String? = null,
    /** GPS activities follow the loaded route. */
    val followRoute: Boolean = false,
    /** Laps of the followed route, or null to repeat it until stopping. */
    val routeLaps: Int? = 1,
) {
    val current: Activity get() = activity?.let { id -> activities.first { it.id == id } } ?: watchActivities.first()

    /** The activities on the watch, in order; the watch knows them by their index here. */
    val watchActivities: List<Activity> get() = activities.filter { it.onWatch }

    private fun find(type: String) = activities.find { it.id == type }

    /** The activity's color, or one chosen from the type's name for types with no activity (imports). */
    fun colorOf(type: String): Int = find(type)?.color ?: ACTIVITY_PALETTE[Math.floorMod(type.hashCode(), ACTIVITY_PALETTE.size)]

    /** The activity's name, or the type tidied up: "trail_running" → "Trail running"; OpenTracks' "unknown" is empty. */
    fun nameOf(type: String): String = find(type)?.name
        ?: if (type == "unknown") "" else type.replace('_', ' ').replaceFirstChar { it.uppercase() }

    /** Recordings of a workout-kind activity, or of the type "workout" when no activity has that id. */
    fun isWorkout(type: String): Boolean = find(type)?.let { it.kind == Kind.WORKOUT } ?: (type == "workout")

    fun isSki(type: String): Boolean = find(type)?.kind == Kind.SKI

    /** The kind of the activity, or of the type as [isWorkout] and [isSki] read it when no activity has that id. */
    fun kindOf(type: String): Kind = find(type)?.kind ?: if (type == "workout") Kind.WORKOUT else Kind.GPS

    fun usesSpeed(type: String): Boolean = find(type)?.speed ?: false

    /** Where online tiles come from; unused with [TILES_OFFLINE]. */
    val tileUrl: String get() = if (tileSource == TILES_CUSTOM) customTileUrl else OSM_URL

    /** Credit the map's source asks for. */
    val attribution: String get() = when (tileSource) {
        TILES_OFFLINE -> "Map © OpenAndroMaps (CC BY-SA), data © OpenStreetMap contributors"
        TILES_CUSTOM -> "Map data © OpenStreetMap contributors"
        else -> "© OpenStreetMap contributors"
    }

    /** Full years old on [today], or null without a birth date. */
    fun age(today: LocalDate): Int? = birthDate?.let { java.time.Period.between(it, today).years }

    /** Max heart rate on [today]: 220 − age (Fox and Haskell's estimate) from the birth date, or the one set by hand. */
    fun maxHrOn(today: LocalDate): Int =
        if (zoneMethod == ZoneMethod.AGE) 220 - checkNotNull(age(today)) { "max heart rate from age needs a birth date" } else maxHr

    /** The bpm each of the [HR_ZONES] zones starts at on [today]; below zone 1 counts as zone 1. */
    fun zoneStarts(today: LocalDate): List<Int> =
        if (zoneMethod == ZoneMethod.BPM) zoneBpm else zonePercents.map { (maxHrOn(today) * it + 50) / 100 }

    /** Why these settings can't be saved on [today], or null when they can. */
    fun problem(today: LocalDate = LocalDate.now()): String? = when {
        zoneMethod != ZoneMethod.AGE && maxHr !in 100..250 -> "Max heart rate must be 100-250."
        zoneMethod == ZoneMethod.AGE && (birthDate == null || birthDate.isAfter(today)) -> "Enter your birth date for max heart rate from age."
        maxHrOn(today) !in 100..250 -> "Max heart rate from age must be 100-250; check the birth date."
        zoneStarts(today).zipWithNext().any { (a, b) -> b <= a } -> "Each heart rate zone must start higher than the one before."
        zoneStarts(today).first() < 30 -> "Zone 1 must start at 30 bpm or more."
        zoneStarts(today).last() >= maxHrOn(today) -> "Zone 5 must start below max heart rate."
        watchActivities.isEmpty() -> "Put at least one activity on the watch."
        watchActivities.size > MAX_WATCH_ACTIVITIES -> "The watch holds at most $MAX_WATCH_ACTIVITIES activities."
        activities.any { it.name.isBlank() } -> "Every activity needs a name."
        activities.any { it.name.uppercase().toByteArray().size > MAX_NAME_BYTES } -> "Activity names can be at most $MAX_NAME_BYTES letters."
        activities.map { it.id }.toSet().size != activities.size -> "Two activities have the same id."
        activity != null && activities.none { it.id == activity && it.onWatch } -> "Pick an activity that's on the watch."
        tileSource == TILES_CUSTOM &&
            (!customTileUrl.startsWith("https://") || listOf("{z}", "{x}", "{y}").any { it !in customTileUrl }) ->
            "Tile URL must start with https:// and contain {z}, {x} and {y}."
        else -> null
    }

    /** The watch's settings message (keys 140-151), with heart rates as on [today]. */
    fun toWatch(today: LocalDate = LocalDate.now()): PebbleDictionary = mapOf(
        Keys.SET_MILES to PebbleDictionaryItem.Int32(if (miles) 1 else 0),
        Keys.SET_BACKLIGHT to PebbleDictionaryItem.Int32(if (backlight) 1 else 0),
        Keys.SET_MAX_HR to PebbleDictionaryItem.Int32(maxHrOn(today)),
        Keys.SET_ZONES to PebbleDictionaryItem.Bytes(zoneStarts(today).map { it.toByte() }.toByteArray()),
        Keys.SET_OVERLAY to PebbleDictionaryItem.Int32(overlay),
        Keys.SET_ACTIVITIES to PebbleDictionaryItem.Bytes(watchActivities.flatMap { a ->
            // The watch shows names in capitals in a NUL-terminated buffer.
            a.name.uppercase().toByteArray().copyOf(MAX_NAME_BYTES + 1).toList() +
                (listOf(a.kind.ordinal, (if (a.map) 1 else 0) or (if (a.speed) 2 else 0)) + a.mapSlots + a.statSlots).map { it.toByte() }
        }.toByteArray()),
        Keys.SET_MODE to PebbleDictionaryItem.Int32(watchActivities.indexOf(current)),
        Keys.SET_FORWARDS_UP to PebbleDictionaryItem.Int32(if (forwardsUp) 1 else 0),
    )
}

object SettingsStore {
    private const val PREFS = "getafterit"
    private const val REPEAT_LAPS = 0

    fun get(context: Context): Settings {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val d = Settings()
        return Settings(
            miles = p.getBoolean("miles", d.miles),
            backlight = p.getBoolean("backlight", d.backlight),
            maxHr = p.getInt("max_hr", d.maxHr),
            zoneMethod = p.getString("zone_method", null)?.let(ZoneMethod::valueOf) ?: d.zoneMethod,
            birthDate = p.getString("birth_date", null)?.let(LocalDate::parse),
            zonePercents = p.getString("zone_percents", null)?.split(',')?.map(String::toInt) ?: d.zonePercents,
            zoneBpm = p.getString("zone_bpm", null)?.split(',')?.map(String::toInt) ?: d.zoneBpm,
            overlay = p.getInt("overlay", d.overlay),
            forwardsUp = p.getBoolean("forwards_up", d.forwardsUp),
            tileSource = p.getInt("tile_source", d.tileSource),
            customTileUrl = p.getString("custom_tile_url", null) ?: d.customTileUrl,
            strapHr = p.getBoolean("strap_hr", d.strapHr),
            offCourseAlert = p.getBoolean("off_course_alert", d.offCourseAlert),
            activities = p.getString("activities", null)?.let { json ->
                val a = JSONArray(json)
                (0 until a.length()).map { i ->
                    val o = a.getJSONObject(i)
                    Activity(
                        id = o.getString("id"),
                        name = o.getString("name"),
                        color = o.getInt("color"),
                        kind = Kind.valueOf(o.getString("kind")),
                        map = o.getBoolean("map"),
                        speed = o.getBoolean("speed"),
                        lowStop = o.getBoolean("low_stop"),
                        onWatch = o.getBoolean("on_watch"),
                        mapSlots = o.getString("map_slots").split(',').map(String::toInt),
                        statSlots = o.getString("stat_slots").split(',').map(String::toInt),
                    )
                }
            } ?: d.activities,
            activity = p.getString("activity", null),
            followRoute = p.getBoolean("follow_route", d.followRoute),
            routeLaps = p.getInt("route_laps", 1).takeIf { it != REPEAT_LAPS },
        )
    }

    fun save(context: Context, s: Settings) {
        val activities = JSONArray(s.activities.map { a ->
            JSONObject()
                .put("id", a.id)
                .put("name", a.name)
                .put("color", a.color)
                .put("kind", a.kind.name)
                .put("map", a.map)
                .put("speed", a.speed)
                .put("low_stop", a.lowStop)
                .put("on_watch", a.onWatch)
                .put("map_slots", a.mapSlots.joinToString(","))
                .put("stat_slots", a.statSlots.joinToString(","))
        })
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("miles", s.miles)
            .putBoolean("backlight", s.backlight)
            .putInt("max_hr", s.maxHr)
            .putString("zone_method", s.zoneMethod.name)
            .putString("birth_date", s.birthDate?.toString())
            .putString("zone_percents", s.zonePercents.joinToString(","))
            .putString("zone_bpm", s.zoneBpm.joinToString(","))
            .putInt("overlay", s.overlay)
            .putBoolean("forwards_up", s.forwardsUp)
            .putInt("tile_source", s.tileSource)
            .putString("custom_tile_url", s.customTileUrl)
            .putBoolean("strap_hr", s.strapHr)
            .putBoolean("off_course_alert", s.offCourseAlert)
            .putString("activities", activities.toString())
            .putString("activity", s.activity)
            .putBoolean("follow_route", s.followRoute)
            .putInt("route_laps", s.routeLaps ?: REPEAT_LAPS)
            .apply()
    }
}

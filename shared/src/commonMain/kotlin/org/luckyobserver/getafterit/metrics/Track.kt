package org.luckyobserver.getafterit.metrics

import org.luckyobserver.getafterit.settings.WorkoutTimer

/**
 * An activity read from a file: its points split at pauses, plus what the file
 * says about it. [activity] is the GPX `<type>` or OpenTracks activity ID
 * (e.g. "running", "hiking"), empty when the file doesn't say.
 *
 * OpenTracks' own per-point gain/loss values are ignored: older exports hold
 * junk there (identical gain and loss arrays with jumps of 90 m in a second),
 * so climb is always worked out from the elevations.
 */
data class Track(
    val name: String,
    val activity: String,
    val segments: List<List<TrackPoint>>,
    /** When each lap of a followed route after the first started; saved in GPX as "Lap N" waypoints. */
    val laps: List<Long> = emptyList(),
    /** Moments marked during the activity, oldest first; saved in GPX as "Bookmark" waypoints. */
    val bookmarks: List<Bookmark> = emptyList(),
    /** What the user wrote about the activity; saved in GPX as the track's desc. */
    val notes: String = "",
    /** How hard it felt, 1 to 10, if rated (session RPE); saved in GPX as the track's gai:rpe extension. */
    val rpe: Int? = null,
    /** The workout timer it ran; saved in GPX as the track's gai:timer extension. */
    val timer: TimerRecord? = null,
    /** The distance entered after a workout, in m; saved in GPX as gai:distance. */
    val distanceM: Double? = null,
    /**
     * Readings taken during the activity that it didn't use, oldest first; saved in GPX in the track's gai:unused
     * extension, apart from the track points, so other apps leave them out too.
     */
    val unused: List<UnusedReading> = emptyList(),
) {
    val startMs get() = segments.first().first().timeMs
}

/** A reading the activity didn't use, and why: [ACCURACY], [PAUSED] or [WORKOUT]. */
data class UnusedReading(val point: TrackPoint, val reason: String) {
    companion object {
        /** A GPS fix too inaccurate to use. */
        const val ACCURACY = "accuracy"
        const val PAUSED = "paused"
        /** A GPS fix during a workout, which records no track. */
        const val WORKOUT = "workout"
    }
}

/** A workout timer as set, and each round's work in ms. */
data class TimerRecord(val setup: WorkoutTimer, val roundWorkMs: List<Long>)

/** A moment marked from the watch or the phone during an activity, with a note that can be added later. */
data class Bookmark(val timeMs: Long, val note: String)

/** The name of a bookmark's GPX waypoint. */
const val BOOKMARK = "Bookmark"

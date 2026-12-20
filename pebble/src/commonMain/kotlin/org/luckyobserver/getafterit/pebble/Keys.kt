package org.luckyobserver.getafterit.pebble

/**
 * AppMessage numeric keys. Numbers match the watch app's `src/c/main.c`.
 *
 * Per `BasePebbleListenerService.onMessageReceived`, **all received numbers
 * arrive as UInt32 or Int32 regardless of the wire size the watch used**, so
 * `data[KEY_CMD_STOP]` is a `PebbleDictionaryItem.UInt32` even though the
 * watch wrote it as uint8. When sending the other way we use the requested
 * wire size so the watch reads via `dict_find(iter, key)->value->uint16` etc.
 */
object Keys {
    // Wire keys are UInt on the Kotlin side (PebbleDictionary = Map<UInt, …>).

    // Watch → Companion
    const val RUN_AT:       UInt = 1u    // uint32, in every message while a run is under way on the watch: its start, Unix seconds
    const val CMD_STOP:     UInt = 2u
    const val ZOOM:         UInt = 3u    // int32, map zoom level
    const val SCROLL_X:     UInt = 4u    // int32, map dragged from the runner, screen pixels
    const val SCROLL_Y:     UInt = 5u    // int32
    const val MODE:         UInt = 6u    // index of the activity picked on the watch, among SET_ACTIVITIES
    const val HELLO:        UInt = 7u    // watchapp ready to receive; reply with syncWatch
    const val PAUSED:       UInt = 8u    // 1 to pause the run, 0 to resume; when the runner changes it on the watch
    const val WATCH_HR:     UInt = 10u   // wrist sensor heart rate, every 5 s while recording without a strap
    const val FORWARDS_UP:  UInt = 11u   // uint8, in every state message: 1 to draw the map forwards up
    const val BOOKMARK:     UInt = 12u   // uint8, Select pressed during a run to mark the moment
    const val INBOX:        UInt = 13u   // uint32, with HELLO: the most bytes a message to the watch can hold
    const val STORAGE:      UInt = 14u   // uint32, after new activities: the bytes of them the watch couldn't keep, 0 when it could
    const val WORKOUT:      UInt = 15u   // bytes: uint16 offset, then a piece of a watch workout record (parseWatchWorkout)
    const val WORKOUT_END:  UInt = 16u   // uint32: the record's length; acked once the workout is saved
    const val QUEUED:       UInt = 17u   // uint8, in every message while there are any: workouts the watch stopped while the phone was away, still to send
    const val LAP_PRESSED:  UInt = 18u   // uint8, Lap pressed during a run: a new lap starts now
    const val STOPPED:      UInt = 19u   // uint8, with WORKOUT_END: the run was stopped on the watch, not sent while in progress
    const val PROTOCOL:     UInt = 20u   // uint16, the watch's Protocol version, in every message
    const val WANTS_MAP:    UInt = 21u   // uint8, in every state message: the watch's activity has a map screen

    // Companion → Watch
    const val RUN_STARTED:  UInt = 110u
    const val RUN_STOPPED:  UInt = 111u  // no run, nor one set up: a run on the watch stops, and a ready one goes back to the list
    // With no run: set up on the phone and waiting for Start, which the watch can press away from the phone; with the
    // workout timer's TIMER_MODE, TIMER_SET_WORK_S, TIMER_SET_REST_S, TIMER_CAP_S and TIMER_ROUNDS when there is one.
    const val READY:        UInt = 201u  // uint8: to the watch, a run set up on the phone; from it, in every message while it's waiting for Start
    const val SKI_DOWN:     UInt = 112u  // uint32, downhill distance in meters
    const val SKI_STATE:    UInt = 113u  // uint8, SkiState ordinal
    const val LAP:          UInt = 114u  // uint16, in every stats message: the lap under way, from 1 (Lap presses or a route's laps)
    const val ROUTE_LAPS:   UInt = 115u  // uint16, laps to follow it for, 0 to repeat until stopping
    const val LAP_REMAIN:   UInt = 116u  // int32, meters to the end of the lap
    const val LAP_S:        UInt = 118u  // uint32, in every stats message: seconds into the lap, pauses left out
    const val LAP_START_M:  UInt = 119u  // uint32, in every stats message: meters by the lap's start
    const val LAP_START_MOVING_S: UInt = 162u  // uint32, in every stats message: moving seconds by the lap's start
    const val LAST_LAP_S:   UInt = 121u  // uint32, with the stats once a lap has ended: the last lap's seconds, pauses left out
    const val LAST_LAP_M:   UInt = 161u  // uint32, with LAST_LAP_S: the last lap's meters
    const val LAST_LAP_MOVING_S: UInt = 163u  // uint32, with LAST_LAP_S: the last lap's moving seconds
    const val SPLIT_START_MOVING_S: UInt = 164u  // uint32, in every stats message: moving seconds by the last whole mile or km
    const val LAST_SPLIT_S: UInt = 165u  // uint32, with the stats once a mile or km is done: the last one's moving seconds
    // With the stats while a workout timer runs: the round (from 1) of how many (0 for no limit), the phase (0 work,
    // 1 rest, 2 done), seconds left in it (-1 when nothing ends it), seconds into the round and the work so far.
    const val TIMER_ROUND:  UInt = 166u  // uint16
    const val TIMER_ROUNDS: UInt = 167u  // uint16
    const val TIMER_PHASE:  UInt = 168u  // uint8
    const val TIMER_LEFT_S: UInt = 169u  // int32
    const val TIMER_ROUND_S: UInt = 173u  // uint32
    const val TIMER_WORK_S: UInt = 172u  // uint32
    // With them, for the watch to run the timer on while it can't reach the phone: its mode (TimerMode ordinal),
    // work, rest and cap (0 for none) seconds as set, and the finished rounds' work in seconds.
    const val TIMER_MODE:   UInt = 192u  // uint8
    const val TIMER_SET_WORK_S: UInt = 193u  // uint32
    const val TIMER_SET_REST_S: UInt = 194u  // uint32
    const val TIMER_CAP_S:  UInt = 195u  // uint32
    const val TIMER_DONE_WORK_S: UInt = 196u  // uint32
    // In every stats message: seconds in the heart rate zone it's in now, then in zone 2 and above, 3 and above,
    // 4 and above, and 5; the top speed (cm/s); the sunset (Unix seconds), left out where the sun doesn't set.
    const val ZONE_NOW_S:   UInt = 174u  // uint32
    const val ZONE_2_UP_S:  UInt = 175u  // uint32
    const val ZONE_3_UP_S:  UInt = 176u  // uint32
    const val ZONE_4_UP_S:  UInt = 177u  // uint32
    const val ZONE_5_S:     UInt = 178u  // uint32
    const val MAX_SPEED:    UInt = 179u  // uint16, cm/s
    const val SUNSET:       UInt = 181u  // int32
    const val CLIMB_TO_GO:  UInt = 180u  // uint32, meters of climb left on the route, with the fix; left out when unknown
    // In every stats message, as if skiing: the last finished run's drop (m), time (s), top speed (cm/s) and
    // distance (m), once there is one; the longest run (m), the tallest (m), time on runs and on lifts (s); the
    // highest elevation so far and the height above the lowest (m), once there is an elevation.
    const val LAST_RUN_DROP: UInt = 182u  // uint32
    const val LAST_RUN_S:   UInt = 183u  // uint32
    const val LAST_RUN_TOP: UInt = 184u  // uint16
    const val LAST_RUN_M:   UInt = 185u  // uint32
    const val LONGEST_RUN:  UInt = 186u  // uint32
    const val TALLEST_RUN:  UInt = 187u  // uint32
    const val ON_RUNS_S:    UInt = 188u  // uint32
    const val ON_LIFTS_S:   UInt = 189u  // uint32
    const val PEAK_ALT:     UInt = 190u  // int32
    const val ABOVE_BASE:   UInt = 191u  // int32
    const val RUN_PAUSED:   UInt = 117u  // uint8, the run's pause state, which the watch shows: with RUN_STARTED and on each change
    const val PACE_CURRENT: UInt = 120u  // uint16, sec/km capped 3600
    const val TIME:         UInt = 122u  // uint32, moving time in seconds
    const val DISTANCE:     UInt = 123u  // uint32, meters
    const val GAIN:         UInt = 124u  // uint32, elevation gain in meters
    const val LOSS:         UInt = 125u  // uint32, elevation loss in meters

    // Companion → Watch, map (WatchMap)
    const val FIX:          UInt = 126u  // uint8, a GPS fix arrived
    const val ELEV:         UInt = 127u  // int32, current elevation in meters
    const val REMAIN:       UInt = 128u  // int32, meters to the end of the course, -1 without one
    const val OFF_COURSE:   UInt = 129u  // uint8, 1 when off the route; the watch decides whether to warn
    const val IMG_OFFSET:   UInt = 130u  // int32, byte offset into the 200x228 image, two 4-bit palette indices a byte
    const val IMG_DATA:     UInt = 131u  // bytes
    const val IMG_PALETTE:  UInt = 197u  // 16 GColor8 bytes, with the image's first piece
    const val TIME_S:       UInt = 198u  // uint32, in every stats message: seconds since the start, pauses left out, as the phone's screen shows them from its next tick
    const val TIME_NEXT_MS: UInt = 202u  // uint16, in every stats message: ms until the phone's screen next ticks, for the watch to tick with it
    const val MARKER_X:     UInt = 132u  // int32, position on the current image
    const val MARKER_Y:     UInt = 133u  // int32
    const val MARKER_DIR:   UInt = 134u  // int32, degrees clockwise from image up, -1 unknown
    const val ERROR:        UInt = 135u  // text
    const val HR:           UInt = 136u  // uint16, chest-strap heart rate, bpm
    const val SKI_RUNS:     UInt = 137u  // uint32
    const val SKI_VERT:     UInt = 138u  // uint32, vertical descent on runs in meters
    const val SKI_TOP:      UInt = 139u  // uint16, top speed on runs in cm/s

    // Companion → Watch, settings (int32 scalars). The watch's own settings come from its config page.
    const val SET_MILES:      UInt = 140u
    const val SET_MAX_HR:     UInt = 142u
    const val SET_ZONES:      UInt = 148u  // 5 bytes: the bpm each heart rate zone starts at, rising
    const val SET_ACTIVITIES: UInt = 145u  // every activity: name, NUL, kind, Pebble color, base, NUL, copied from (or nothing), NUL
    const val SET_MODE:       UInt = 146u  // index of the picked activity among them
    const val SET_PROTOCOL:   UInt = 153u  // uint16, the phone's Protocol version, with its settings
}

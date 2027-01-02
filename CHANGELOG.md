# Changelog

## release-0.3.18 (2027-01-01)

- Guard recording start against disabled device Location, AppOps denials, and restricted background battery usage to prevent location foreground service crashes on Android 14+ / GrapheneOS
- Prompt to turn on Location (and open app settings for AppOps-denied permissions) on the setup screen

## release-0.3.17 (2026-12-31)

- Give the History list three-dot menu all actions from the Activity screen menu (Share image, Take photo, and Change activity, alongside Share GPX, Save as route, Attach photo or file, and Delete)
- Show numbered vertical lap and round indicator lines on activity and share charts

## release-0.3.16 (2026-12-28)

- Fix Pebble reconnect race that sent run-started ahead of a queued watch stop, and stop watch events (HR, lap, bookmark) from triggering spurious state syncs
- Reconcile saved workout timer rounds and laps when a stopped watch copy arrives after the phone already stopped

## release-0.3.15 (2026-12-27)

- Setup checks app-level notifications, background battery restrictions, and Bluetooth when a Pebble or chest strap is enabled, and opens Android settings if a permission was permanently denied
- Start and Settings flag missing Pebble Bluetooth permission or companion pairing with a tap-to-fix banner instead of showing Watch connected, and chest strap settings flag missing Bluetooth
- Unpaired watch starts and in-progress backfills now tell the watch to pair in Pebble settings instead of trying to start recording in the background
- Crash alerts now include the underlying cause

## release-0.3.14 (2026-12-20)

- Ski vertical, run drops and the tallest run read as plain amounts, without a minus sign.
- New screenshots and README for Settings as a list of topics.

## release-0.3.13 (2026-12-20)

- Start screen: the phone, watch and GPS status as small pills, and the activity in a card tinted with its colour, with its route or timer; a workout's timer drawn to scale below
- GPS accuracy shown as just the distance, such as ±19 ft
- Settings opens as a list of topics, each saying how it's set, with the watch and backup showing whether they're working; each opens its own page
- The heart rate zone method buttons fit on one line
- The watch gets each activity's colour; update the watch app to 0.4.8 with it
- A workout stopped before its location was found is still saved, and a watch's workout recorded away from the phone is saved on its own

## release-0.3.12 (2026-12-15)

- The recording screen's timers (time, moving time, lap, split, heart rate zones and the workout timer) count up one second at a time, and stop at once on Pause.

## release-0.3.11 (2026-12-14)

- Live pace: GPS speed corrected by the last minute's distance; shows --:-- only when really stopped, with the stop speed, distance and time set per activity
- Recordings keep the raw GPS, barometer and heart rate readings in the GPX's standard fields, with the app's derived elevation and speed in gai: fields, a comment describing each field, and unused readings kept apart from the track
- OpenSkiMap downloads resume where they were cut off, a stalled download fails instead of hanging, and the trail map build after it is shown; a cut-off build is redone
- Hold to stop applies to the phone only; the watch has its own on its settings page (needs watch app release-0.4.6)

## release-0.3.9 (2026-12-14)

- Check GitHub for updates (Settings, General, on by default): Start shows a newer release with a link to its APK
- Share image: long stats such as a 20-hour time shrink to fit, and pace keeps its unit

## release-0.3.8 (2026-12-14)

- Faster release builds: the Nix store and Kotlin/Native toolchain are cached, the Gradle build cache is on, release tags build only the signed app, and the Android SDK holds only what the build uses

## release-0.3.7 (2026-12-14)

- Workout timer on Start: round counter, round countdown, fixed intervals or round window; rounds saved as laps with a score
- Laps on the phone and watch, automatic laps at a route's start line, and lap edits during and after an activity
- Stats tab: totals by week, month, year or all time; records; best efforts per activity type; year over year; consistency; heart rate zones; training load, fitness and fatigue
- Ski days: ski areas from OpenSkiMap, trail map downloads, run and lift names on maps, each run's speed and heart rate, lift rides
- More live stats: time in zone, max speed, climb to go, daylight left, and the ski day's last run and bests
- Workouts can take a distance afterwards; History searches names and notes
- Attach photos and files to an activity, and share an activity as a picture of its map and stats
- Pace and moving time come from the ground covered: live pace from the last minute of distance, moving time and distance from GPS positions
- Auto-pause is off by default and set per activity
- Backup to a folder, with a progress bar

## release-0.3.5 (2026-12-08)

- Updated release metadata for version 0.3.5
- Added keywords describing the app’s activities and features to improve discoverability

## release-0.3.4 (2026-12-08)

- Updated all README screenshots so the app is shown in its latest state.
- Improved the screenshot process so watch emulator sessions are closed automatically when finished.
- Made screenshot generation faster and more reliable, with emulators starting while data is seeded and watch screens reset cleanly between activities.
- Ensured elapsed time and heart-rate values in the screenshots read correctly.
- Noted in the README that the app is currently in alpha.

## release-0.3.3 (2026-12-08)

- Released version 0.3.3.
- History no longer shows the 12-period bar chart, week streak, or percentage change against the previous period.
- History list rows now show a colored dot for each activity.
- A saved activity’s type can now be changed to another type of the same kind.
- A new activity is saved when you tap Save, or discarded when you go Back.
- Activity pages now open at the top.
- Saved activity pages now lead with their map, including for workouts; tapping the map opens the start in the Maps app.

## release-0.3.2 (2026-12-08)

- Version 0.3.2
- Added `make release major`, `make release minor`, and `make release patch` to automatically bump the latest release tag and watch app version.

## release-0.3.1 (2026-12-08)

- Fixed run statistics being cleared after a second run.
- Fixed runs started in the same minute as an existing run overwriting each other; later same-minute runs are now saved with `-1`, `-2`, … suffixes.
- Added route lap support for loop and out-and-back routes, with Once, N laps, or Repeat options on the Start screen.
- Route lap tracking now preserves position across the start line from lap to lap.
- Added a lap line on the recording screen and Route lap, Lap to go, and Lap ETA fields on the watch.
- Added a double buzz and automatic lap split at the start of each new lap.
- Saved lap start locations as GPX waypoints and listed laps on the activity screen.
- Resumed runs now replay recorded positions so the lap and trail survive an app restart.

## release-0.3.0 (2026-12-08)

- Skiing: runs and lifts detected from elevation, ski totals and a per-run list on the phone, ski stats and a day summary on the watch, ski days merged in History, and a piste map from OpenSnowMap or an imported GeoJSON file.
- Activities are user-defined (GPS, workout or ski) and can be reordered by dragging.
- Heart rate zones from your birth date, a percentage of max, or fixed bpm.
- History has week, month and year views with a calendar, activity colors and filters.

## release-0.2.1 (2026-12-07)

- Pebble appstore listing, with a link to the phone app.

## release-0.2.0 (2026-12-07)

- History: totals over time and a screen for each activity with map, charts, splits and climbs.
- Fixed GPX import, a crash on first opening Routes, and a crash when recording without the Pebble app.
- README with install, setup and development guides and screenshots.

## release-0.1.1 (2026-12-07)

- Workouts record heart rate.
- The watch shows where heart rate comes from: the wrist or a Bluetooth strap.
- Redesigned phone app; hiking fixes.

## release-0.1.0 (2026-11-25)

- First release: a Pebble Time 2 watchapp and Android phone app that record runs, hikes and workouts with GPS, a live map, GPX routes with an off-course warning, a Bluetooth heart rate strap, and offline OpenAndroMaps maps.

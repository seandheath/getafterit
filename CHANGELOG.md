# Changelog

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

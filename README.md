<p align="center"><img src="docs/logo.svg" width="120" alt="Get After It logo: a goat"></p>

<h1 align="center">Get After It</h1>

> [!WARNING]
> Get After It is in alpha. Expect bugs and changes from one release to the next, and
> turn on **Settings → Backup** to keep a copy of your activities, routes and settings.

An open source run, hike, ski and workout tracker for Android that records your activities and keeps
your history on the phone, with a Pebble Time 2 watch app,
[Get After It for Pebble](https://github.com/seandheath/getafterit-pebble), that controls the
recording and shows a live map. No account and no cloud: everything stays on your phone.

<p align="center">
  <img src="docs/screenshots/phone-activity.png" width="240" alt="The finished run on the phone, with its map, elevation and pace">
</p>

## What it does

- **Activities**, picked on the watch or the phone: Run, Hike, Bike, Walk, Workout, Ski and
  Snowboard to start with, and any you add, each with its own name, color and screens. Each is built
  on one of three bases:
  - **GPS**: records a track, with live map and stats screens, following a GPX route or
    just your breadcrumb trail.
  - **Workout**: heart rate and time; the phone records heart rate at the place you started.
  - **Ski**: a GPS track split into runs and lifts, with runs, vertical, downhill distance and top
    speed, over a map of the pistes. See [Skiing](#skiing).
- **Get ready, then Start.** On the Start tab set up the activity, route and timer, then tap **Get ready**:
  the recording screen waits for **Start**, and the watch opens on the same activity, timer and all, waiting
  for a held Select. **Change setup** goes back.
- **The phone holds the recording**, but the watch can start and carry on without it: laps, bookmarks,
  pauses and resumes it can't send are kept with their times, the workout timer runs on the watch, and
  when they reconnect the phone records the run from the watch's start and places each at the moment it
  was pressed. A run started and stopped wholly away from the phone is saved from the watch's copy. Stopping
  asks first; confirmed, the watch stops, and the phone, which records on meanwhile, stops at that moment
  once they reconnect. While apart, or with the watch app closed (a background worker takes over), the
  watch keeps heart rate and fills the phone's gaps with it when they reconnect.
- **Recording** on the phone: distance, moving time, current and average pace, and
  climb (from the barometer when the phone has one). Hold Select to pause; auto-pause when you stop
  is set per activity. Press Select, or tap Bookmark on the phone, to bookmark a moment; double press
  Select, or tap Lap, to start a new lap. The watch's buttons can be changed on its settings page.
- **Heart rate** from the watch, or from a Bluetooth chest strap (e.g. Polar H10)
  connected directly to the phone.
- **Maps** from OpenStreetMap tiles (downloaded as you go and cached) or an offline
  [OpenAndroMaps](https://www.openandromaps.org/) file, optionally with the Elevate style.
- **Routes**: load a GPX route; the watch shows distance to go and can warn when
  you're off route. A route that ends where it starts can be followed for laps.
- **History**: every activity is saved as GPX and can be shared. Its standard fields hold the raw
  GPS and heart rate readings; `gai:` fields hold the elevation and speed derived from them and the
  readings GPX has no field for (accuracy, barometer), so a recording can be replayed. Readings the
  activity didn't use (a fix too inaccurate, or taken while paused) are kept too, in a `gai:unused`
  block apart from the track, so other apps leave them out. Import your past
  activities from OpenTracks (KMZ/KML/GPX) or any GPX file. Attach photos and files to an activity,
  or take a photo when you finish, and show a photo in place of its map.
- **Backup** to a folder you pick: activities with their attachments, routes as GPX, and the settings, kept up to date
  and restored from after a reinstall or on a new phone.

## Requirements

- An Android phone (8.0 or later).
- Optional: a Bluetooth heart rate chest strap (e.g. Polar H10).
- Optional: a Pebble Time 2 with the Core Devices Pebble app and
  [Get After It for Pebble](https://github.com/seandheath/getafterit-pebble).

## Installing

1. From the [latest release](../../releases/latest), download the `.apk` on your phone.
2. Open it from your browser's downloads or a file manager. Android asks once to allow installing
   apps from that source; allow it, go back and tap **Install**. Later releases install over earlier
   ones and keep your activities and routes.

When a newer release is out, Start shows it, with a link to its `.apk`; turn off **Check GitHub for
updates** under Settings, General, to stop the check.

For the watch app, see [Get After It for Pebble](https://github.com/seandheath/getafterit-pebble).

### First run

Open Get After It on the phone. Until everything is in place it shows a setup list; tap each item:

- **Allow Bluetooth**: to talk to the watch through the Pebble app.
- **Allow location**, then **Allow location all the time**: the phone records your route, and it is
  usually locked during an activity. In the Android screen that opens, choose "Allow all the time".
- **Allow network** (only on phones that can switch network off per app, such as GrapheneOS): for
  downloading map tiles.
- **Pair the watch for background access**: lets the watch start and stop activities while the
  phone app is closed.

The list goes away once everything is done. The app then has three tabs, **Start**, **Stats** and **History**,
with **Settings** at the top right; **Start** shows **Watch connected** when the watch is reachable.

## Configuring

Everything is set on the phone in **Settings**; changes reach the watch straight away. Settings opens on a list of
topics, each saying how it is set, with the watch, strap, map and backup showing a green or red dot for
whether they're working; tap one to change it.

### General

- **Units**: kilometres or miles; **Clock**: 12- or 24-hour.
- **Weeks start on** and **Ski seasons start**: how History and Stats group days.
- **Bookmark note**: whether a bookmark waits for a note or saves without one after a few seconds.
- **Hold to stop**: how long the phone's stop button is held; the watch has its own, on its settings page.

**Heart rate zones**, a topic of their own, are the five zones used by the HR zone field, the Workout
screen, each activity's time in zones and Stats. One switch picks how they're set: **Birthday** (percents
of 220 − age), **% of max** (percents of a max heart rate you set; 50, 60, 70, 80 and 90% to begin with),
**Fixed** (the heart rate each zone starts at) or **MAF** (Maffetone's 180 − age, with an adjustment for
your training, and zone 2, the aerobic zone, from 10 below it up to it).

The watch's own settings (its screens, backlight, map orientation, off-route warning and which
activities it lists) are on its settings page in the Pebble app.

<table><tr><td align="center" valign="top"><img src="docs/screenshots/phone-settings-general.png" width="200" alt="General"><br><sub>General</sub></td><td align="center" valign="top"><img src="docs/screenshots/phone-settings-zones.png" width="200" alt="Heart rate zones"><br><sub>Heart rate zones</sub></td></tr></table>

### Heart rate strap

Heart rate comes from the watch's wrist sensor unless a strap is set up:

1. In **Heart rate strap**, turn on **Use a chest strap**.
2. Put the strap on so it wakes up, then tap **No strap paired** and pick it from the list.

The phone connects to the strap and passes its readings to the watch. If the strap goes quiet for
30 seconds the watch falls back to its wrist sensor. Next to the heart on the watch, a watch icon
means the reading is from the wrist and a Bluetooth symbol means it is from the strap.

<table><tr><td align="center" valign="top"><img src="docs/screenshots/phone-settings-strap.png" width="200" alt="The heart rate strap"><br><sub>The heart rate strap</sub></td></tr></table>

### Activities

**Activities** lists your activities; drag to reorder them. **Add activity** makes a new one. Tap an
activity to change its name, base (GPS, Workout or Ski), color, auto-pause, top speed, phone screens
and summary. Recordings are saved under the activity's name, and renaming an activity renames its
recordings when you leave Settings, so its history stays together.

**Auto-pause** stops moving time and distance below a speed: a preset for running and cycling or
for hiking and walking, a speed you type in, or never, the default (ski days stop below a walk, for lift
lines). **Top speed** drops GPS fixes any faster as
glitches. Live pace is the GPS speed, corrected by the distance covered over the last minute; it shows
`--:--` once you've been **Stopped below** a speed (0.3 m/s) **within** a distance (5 m) **for** a time
(5 s), all three set per activity. A workout's **Enter distance after the workout**, for a treadmill or an indoor bike, asks for
the distance when it stops; the activity then shows its average pace and speed, and the distance can be
changed there.

**Phone screens** are the stat screens swiped through on the phone while recording: add, move or
delete them, and tap a stat to change it. **Summary** is the list of stats an activity of this type
shows when it's done, in order; an activity whose summary lists speed before pace charts speed.

<table><tr><td align="center" valign="top"><img src="docs/screenshots/phone-settings-activities.png" width="200" alt="Activities"><br><sub>Activities</sub></td><td align="center" valign="top"><img src="docs/screenshots/phone-activity-settings.png" width="200" alt="An activity's phone screens and summary"><br><sub>An activity's phone screens and summary</sub></td></tr></table>

### Map

- **Map tiles**:
  - **OpenStreetMap (online)**: tiles download as you go over mobile data and stay cached for
    areas you've seen.
  - **Offline map file**: drawn on the phone from a map file, so it works with no signal. See
    [Offline maps](#offline-maps).
  - **Custom URL (online)**: any `{z}/{x}/{y}` tile URL.

<table><tr><td align="center" valign="top"><img src="docs/screenshots/phone-settings-map.png" width="200" alt="Map, with the ski trail maps"><br><sub>Map, with the ski trail maps</sub></td></tr></table>

### Offline maps

Offline maps come from [OpenAndroMaps](https://www.openandromaps.org/), free maps of OpenStreetMap
data with trails and contour lines. OpenAndroMaps doesn't allow apps to download its files, so you
fetch them in your browser and then pick them in Get After It. Maps are large; use Wi-Fi. Where the
offline map doesn't reach, as for an activity somewhere else, the online OpenStreetMap tiles stand in.

1. In **Settings → Map**, set **Map tiles** to **Offline map file**. Settings shows "Pick an offline
   map file first." until a map is imported.
2. Tap **Download maps**. In the browser, find your region and download its map: a `.zip` holding
   a `.map` file. It lands in Downloads.
3. Back in Settings, tap **Map file** and choose the `.zip` (or the `.map` inside it). Settings shows
   "Importing map…", then "Imported." and the map's name.
4. Optional: for OpenAndroMaps' own look, with clearer trails and contours, tap **Download the
   Elevate style**, download the Elevate `.zip`, then tap **Style** and choose it. **Use built-in**
   goes back to the plain style.

Only one map is kept: picking another replaces it.

<table><tr><td align="center" valign="top"><img src="docs/screenshots/phone-settings-offline.png" width="200" alt="Map set to an offline file"><br><sub>Map set to an offline file</sub></td></tr></table>

### Routes

On the **Start** tab, pick a GPS activity and tap the Route card: choose a route to follow it,
**No route** to record just your trail, or **Import GPX** to add one. Opening or sharing a GPX file with
Get After It from another app also adds it, and History can save a recorded activity as a route.
Each route's menu in that list renames or deletes it. See
[Making a route with OsmAnd](#making-a-route-with-osmand) to plan one.

A loop or an out-and-back (a route that ends within 100 m of its start) gets a **Laps** card: **Once**,
a number of laps, or **Repeat until you stop**. Distance to go and ETA then cover every lap (with
Repeat they show `--`). With **Count laps at the start** on, a new lap starts each time you pass the
route's start; the ⓘ beside it explains how. A Lap press within 30 s of the line counts instead of the
line, so one crossing makes one lap. Turned off, only Lap starts a lap. The watch buzzes twice at
each new lap.

<table><tr><td align="center" valign="top"><img src="docs/screenshots/phone-start.png" width="200" alt="Start tab, ready to run a route"><br><sub>Start tab, ready to run a route</sub></td></tr></table>

A workout gets a **Timer** card instead:

- **Round counter**: Lap (**Round done**) ends each round, for as many as you can; set a time cap to count it down.
- **Round countdown**: a number of rounds, counted down as Lap (**Round done**) ends each; the last one
  stops the workout.
- **Fixed intervals**: a number of rounds of work then rest, switched for you.
- **Round window**: a number of rounds of a set time. Press **Work done** when the round's work is
  done and rest the remainder; if the time runs out first the whole round counts as work. The score is
  the total work time.

The phone and watch show the round, the phase and the time left in it, and buzz at each new phase.
The activity then shows the timer's score and each round's time in place of the laps.

### Backup

Everything is kept in the app's own storage, which uninstalling or clearing the app deletes.
**Backup** keeps a copy in a folder you pick, such as one a cloud storage app syncs: each activity
in `activities/` and each route in `routes/` as GPX, and the settings, your activities included, in
`settings.json`. Turn on **Back up offline maps** to also keep the offline map, its style and the
ski trail maps in `maps/`; they can be hundreds of MB, so it's off by default. Changes are copied as they happen: a renamed, changed or deleted activity is
renamed, changed or deleted there too. With **Protect the backup folder** (on by default), nothing
there is lost: a deleted activity or route, and any file whose content isn't what the app wrote last, such as an
older backup in a newly picked folder or a copy that failed part way, is moved to
`archive/<date time>/` before it's replaced or deleted. If the app can't write to the folder, say because it was
deleted, Backup says so in red; pick the folder again.

To restore, after reinstalling or on a new phone, tap **Restore from a backup** and pick the folder:
after you confirm, its activities and routes are added and its settings replace the phone's.
Restoring doesn't start backing up; pick the folder for that too. Backing up to a folder that
already holds a backup asks first, since it replaces that backup's settings.

<table><tr><td align="center" valign="top"><img src="docs/screenshots/phone-settings-backup.png" width="200" alt="Backup"><br><sub>Backup</sub></td></tr></table>

## Using it

The **Start** tab starts an activity; the phone then shows it live, with its map and stats. Tap
**Bookmark** to mark a moment, with a note if you like, and **Lap** to start a new lap; a lap
started by mistake can be merged back into the one before. Hold the stop button to stop. The lap
stats (time, distance, pace or speed, the last lap's, and on a route lap to go and lap ETA) restart
at each lap; the split stats do the same at each mile or km, laps or not. Add either to an activity's
phone or watch screens. Other stats to add: the time in the heart rate zone you're in, and in zone 2, 3,
4 or 5 and above; max speed; the climb left on a route whose file has elevations; daylight left until
sunset; and on a ski day the last run (vertical, time, top and average speed, distance), the longest
and tallest run, peak altitude, average vertical per run, time on runs and on lifts, and the height
above the day's lowest point. With a Pebble, the watch can start, pause, bookmark, lap and stop too: see
[Get After It for Pebble](https://github.com/seandheath/getafterit-pebble).

<table><tr><td align="center" valign="top"><img src="docs/screenshots/phone-recording.png" width="200" alt="Recording a run along a route"><br><sub>Recording a run along a route</sub></td></tr></table>

On the phone, **History** lists your activities; **Search** finds them by name, notes or type across
all time. Open one for its map and stats, or use its menu
to share the GPX, save it as a route, attach photos or files, rename or delete it. On the activity,
**Take photo** opens the camera and shows the photo in place of the map, with a button back to the map;
an attachment's menu sets it there or removes it. Its **Laps** table lists the laps; tap the charts to
put the cursor somewhere, then start a lap there, or use a lap's menu to merge it into the one before or
start it at the cursor. **Records** lists the records it set, beating every earlier activity of its type, and
a hike's **Climbing** its best climb rate over 10 minutes and its heart rate while climbing. A workout's
**Effort** row rates how hard it felt,
1 to 10, for its training load. **Import folder** and **Import files**
read OpenTracks exports or GPX, KML and KMZ files.

**Stats** adds up one activity type, one kind (GPS, workouts or skiing), a group of types you make
(**Group**), or everything, by week, month, year (season for skiing, starting July 1 unless set in
Settings → General), all time or a custom range. Each period is set against the same stretch before it,
with a bar chart of any of the totals; tap a bar to list its activities. Totals that don't fit the kind
are left out, as distance for workouts. Below them:

- **Year over year**: the running total of each year (or season), this one in bold.
- **Records**, all time beside the period's, and **best efforts** over standard distances and climbs;
  for runs and rides, the **farthest in a time** (1 minute to 2 hours) as a curve. Tap one to open its activity.
- **Heart rate zones**: the period's time in each zone, using the current zones.
- **Consistency**: streaks of days and weeks, the longest break, and which weekdays and hours you're out.

<table><tr><td align="center" valign="top"><img src="docs/screenshots/phone-stats.png" width="200" alt="Stats: a month of runs against the month before"><br><sub>Stats: a month of runs against the one before</sub></td><td align="center" valign="top"><img src="docs/screenshots/phone-history.png" width="200" alt="History: totals, weekly distance and records"><br><sub>History: totals, weekly distance and records</sub></td><td align="center" valign="top"><img src="docs/screenshots/phone-activity.png" width="200" alt="A finished run: map, elevation, pace and heart rate"><br><sub>A finished run: map, elevation, pace and heart rate</sub></td></tr></table>

### Skiing

Ski activities tell runs from lifts by the elevation, so record the whole day and the counts take
care of themselves; stopping for lunch and starting again is fine, as History shows a day's ski
recordings as one. The watch shows speed, top speed, runs, vertical and downhill distance; the phone
lists every run in its own color on the map, with its average and top speed and heart rate, the
day's fastest run and average drop, and each lift ride's climb and time. Stats lists a period's ski
days by area, with each area's vertical and best day: the OpenSkiMap ski area the day was in, once
OpenSkiMap is downloaded, or else days near each other as an unnamed area. Rename any area from its
menu. Pistes come from OpenSnowMap online, or, for no signal,
from trail maps under Settings → Map → **Ski trail maps**. **Download from OpenSkiMap** fetches
[OpenSkiMap](https://openskimap.org)'s runs and lifts for every ski area in the world, about 1 GB, so
use Wi-Fi; tapping it again fetches them only once OpenSkiMap has rebuilt them, which it does daily,
and goes on with a download that was cut off from where it stopped.
**Add a trail map** takes any GeoJSON of runs and lifts instead, such as an Overpass export, as many
as you like and of any size. Rename or delete them from each one's menu. Zoomed in, the phone's maps
print the names of the runs and lifts a trail map has.

New installs have Ski and Snowboard; any activity with the **Ski** base works the same way.

<table><tr><td align="center" valign="top"><img src="docs/screenshots/phone-ski-activity.png" width="200" alt="A ski day: runs, vertical, speeds and each run on the piste map"><br><sub>A ski day: totals and each run on the piste map</sub></td><td align="center" valign="top"><img src="docs/screenshots/phone-ski-recording.png" width="200" alt="Recording a ski day: on a run, with speed, runs, vertical and the pistes on the map"><br><sub>Recording, on a run</sub></td><td align="center" valign="top"><img src="docs/screenshots/phone-ski-runs.png" width="200" alt="Every run with its drop, distance, time and top speed"><br><sub>Every run with its drop, distance and top speed</sub></td><td align="center" valign="top"><img src="docs/screenshots/phone-ski-history.png" width="200" alt="History shows a ski day's recordings as one"><br><sub>A day's recordings as one ski day</sub></td></tr></table>

## Making a route with OsmAnd

[OsmAnd](https://osmand.net/) plans routes along trails offline. Any GPX file works; these steps
start from nothing.

1. **Install OsmAnd.** From Google Play install "OsmAnd — Maps & GPS Offline", or from F-Droid
   "OsmAnd~". Open it once and allow location.
2. **Download the map for your area** (needs internet; Wi-Fi is best, maps are large). Menu →
   **Maps & Resources** → **Downloads** → **Regions** → your continent → your country, then tap the
   download icon next to your region. Wait for it to finish; the Download bar shows progress.
   The Google Play version allows 7 free map downloads (updates count too).
3. **Plan the route.** Menu → **Plan a route**. Tap the profile icon at the bottom left and pick
   **Walking** (or another foot profile) so the route follows trails; **Straight line** doesn't.
   Pan the map so the centre pointer sits on your start and tap **Add**; repeat for each turn or
   waypoint, and the route between points snaps to the trails. **Undo** removes the last point.
   The panel shows the total distance; **Graph** shows elevation.
4. **Save it.** Options → **Save as new track**, enter a name, and tick **Simplified** so other apps
   read it cleanly. Tap **Done**.
5. **Share it to Get After It.** Menu → **My Places** → **Tracks**, tap the three dots next to your
   route → **Share**, and pick **Get After It**. The route is added to your routes. (Or pick
   **Files** to save the `.gpx` on the phone, then on **Start** tap the Route card → **Import GPX**.)
   Don't use **Export**: that makes an OsmAnd backup, not a GPX.
6. **Follow it.** On the **Start** tab pick **Run Route** or **Hike Route**, tap the Route card and choose the route.

On the watch, pick the same Route activity and hold Select to start.

## Development

### Setting up

Everything builds inside a Nix dev shell (`flake.nix`) that provides the Android SDK and a JDK. You
need x86_64 Linux with [Nix](https://nixos.org/download/) and flakes enabled
(`experimental-features = nix-command flakes` in `~/.config/nix/nix.conf`).

Then:

```sh
git clone https://github.com/seandheath/getafterit.git
cd getafterit
nix develop      # optional: a shell with every tool; the make targets enter it themselves
```

Entering the dev shell turns on `.githooks/pre-commit`, which runs Betterleaks on staged changes and
blocks a commit that contains a secret.

### Building and testing

```sh
make build       # debug build: app/build/outputs/apk/debug/*.apk
make test        # unit tests, and the shared code compiled for iOS
make test-device # screen tests, on the attached emulator or phone
```

The debug app installs alongside a release one (its package name ends in `.debug`).

### Running on your devices

1. On the phone, turn on **Developer options** (tap **Build number** in About phone seven times),
   then **USB debugging** or **Wireless debugging**.
2. Connect it: plug in USB and accept the "Allow USB debugging?" prompt, or for wireless debugging
   run `nix develop --command adb pair <ip:port>` then `adb connect <ip:port>` with the addresses
   the phone shows. `nix develop --command adb devices` should list it as `device`.
3. Install: `make install`; set `ANDROID_SERIAL` if adb lists the phone twice.

### Signed release builds

`make release-apk` builds a signed APK from your own key. To make one:

```sh
nix develop --command keytool -genkeypair -keystore release.jks -alias getafterit \
  -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Get After It"
```

Keep the key and its password safe: a phone only installs an update signed by the same key. Then:

```sh
RELEASE_KEYSTORE=$PWD/release.jks RELEASE_KEYSTORE_PASSWORD=<password> make release-apk
```

The APK is `app/build/outputs/apk/release/app-release.apk`.

## License

[GPL-3.0](LICENSE).

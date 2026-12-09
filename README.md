<p align="center"><img src="resources/images/menu_icon.svg" width="120" alt="Get After It logo: a goat"></p>

<h1 align="center">Get After It</h1>

> [!WARNING]
> Get After It is in alpha. Expect bugs and changes from one release to the next, and
> share or back up the GPX files of activities you want to keep.

An open source run, hike, ski and workout tracker for the Pebble Time 2, with an Android companion
app that records your activities, draws a live map on the watch and keeps your
history on the phone. No account and no cloud: everything stays on your phone.

<p align="center">
  <img src="docs/screenshots/watch-map.png" width="240" alt="The watch following a route around the Central Park Reservoir">
  &nbsp;&nbsp;
  <img src="docs/screenshots/phone-activity.png" width="240" alt="The finished run on the phone, with its map, elevation and pace">
</p>

## What it does

- **Activities**, picked on the watch or the phone: Run, Hike, Bike, Walk, Workout, Ski and
  Snowboard to start with, and any you add, each with its own name, color and screens. Each is built
  on one of three bases:
  - **GPS**: records a track, with a live map (or stats screens only), following a GPX route or
    just your breadcrumb trail. Shows pace or speed.
  - **Workout**: heart rate and time; the phone records heart rate at the place you started.
  - **Ski**: a GPS track split into runs and lifts, with runs, vertical, downhill distance and top
    speed, over a map of the pistes. See [Skiing](#skiing).
- **Recording** on the phone: distance, moving time, current and average pace, and
  climb (from the barometer when the phone has one). Hold Select to pause.
- **Heart rate** from the watch, or from a Bluetooth chest strap (e.g. Polar H10)
  connected directly to the phone.
- **Maps** from OpenStreetMap tiles (downloaded as you go and cached) or an offline
  [OpenAndroMaps](https://www.openandromaps.org/) file, optionally with the Elevate style.
- **Routes**: load a GPX route; the watch shows distance to go and can warn when
  you're off route. A route that ends where it starts can be followed for laps.
- **History**: every activity is saved as GPX and can be shared. Import your past
  activities from OpenTracks (KMZ/KML/GPX) or any GPX file.

## Requirements

- Pebble Time 2.
- An Android phone (8.0 or later) with the Core Devices Pebble app, paired with the watch.
- Optional: a Bluetooth heart rate chest strap (e.g. Polar H10).

## Installing

### Phone app

1. From the [latest release](../../releases/latest), download the `.apk` on your phone.
2. Open it from your browser's downloads or a file manager. Android asks once to allow installing
   apps from that source; allow it, go back and tap **Install**. Later releases install over earlier
   ones and keep your activities and routes.

### Watch app

1. From the same release, download the `.pbw` on your phone.
2. Open it and choose the Pebble app. The Pebble app installs it on the watch, where it appears in
   the app list as **Get After It**.

The watch app needs the phone app: without it the watch shows "Phone app needed".

### First run

Open Get After It on the phone. Until everything is in place it shows a setup list; tap each item:

- **Allow Bluetooth**: to talk to the watch through the Pebble app.
- **Allow location**, then **Allow location all the time**: the phone records your route, and it is
  usually locked during an activity. In the Android screen that opens, choose "Allow all the time".
- **Allow network** (only on phones that can switch network off per app, such as GrapheneOS): for
  downloading map tiles.
- **Pair the watch for background access**: lets the watch start and stop activities while the
  phone app is closed.

The list goes away once everything is done. The app then has three tabs, **Start**, **Routes** and
**History**, with **Settings** at the top right; **Start** shows **Watch connected** when the watch is reachable.

## Configuring

Everything is set on the phone in **Settings**; changes reach the watch straight away.

<table><tr><td align="center" valign="top"><img src="docs/screenshots/phone-settings.png" width="200" alt="Settings"><br><sub>Settings</sub></td></tr></table>

### General

- **Units**: kilometres or miles.
- **Heart rate zones**: the five zones used by the HR zone field, the Workout screen and each
  activity's time in zones. One switch picks how they're set: **Birthday** (percents of 220 − age),
  **% of max** (percents of a max heart rate you set; 50, 60, 70, 80 and 90% to begin with) or
  **Fixed bpm** (the heart rate each zone starts at).
- **Keep watch backlight on** during an activity.

### Heart rate strap

Heart rate comes from the watch's wrist sensor unless a strap is set up:

1. Turn on **Use a chest strap**.
2. Put the strap on so it wakes up, then tap **No strap paired** and pick it from the list.

The phone connects to the strap and passes its readings to the watch. If the strap goes quiet for
30 seconds the watch falls back to its wrist sensor. Next to the heart on the watch, a watch icon
means the reading is from the wrist and a Bluetooth symbol means it is from the strap.

### Activities

**Activities** lists your activities; the switch on each puts it on the watch's start list and the
Start tab (up to 8). **Add activity** makes a new one. Tap an activity to change its name, base
(GPS or Workout), color, map, pace or speed, how slow counts as stopped, and its watch screens.
History groups recordings by activity, so renaming one keeps its history together.

On an activity's page, tap a field to change it; a screen with no fields is skipped.

<table><tr><td align="center" valign="top"><img src="docs/screenshots/phone-watch-screens.png" width="200" alt="Choosing the fields on an activity's map screens"><br><sub>Choosing the fields on an activity's map screens</sub></td></tr></table>

- A GPS activity with the map on has three map screens and a stats page. How many fields a map
  screen shows is set by **Map → Fields on the map**: none, a bottom bar of two, or four corners and
  a top centre.
- With the map off it has three stats screens of six fields.

Fields include distance, elapsed and moving time, current and average pace (or speed), heart rate (current,
average, max and zone), elevation, gain and loss, distance to go, ETA, lap time and pace, cadence,
clock and battery.

### Map

- **Orientation**: north up or forwards up (also switchable on the watch while paused).
- **Off-route warning**: the watch vibrates when you are 50 m from the route.
- **Map tiles**:
  - **OpenStreetMap (online)**: tiles download as you go over mobile data and stay cached for
    areas you've seen.
  - **Offline map file**: drawn on the phone from a map file, so it works with no signal. See
    [Offline maps](#offline-maps).
  - **Custom URL (online)**: any `{z}/{x}/{y}` tile URL.

### Offline maps

Offline maps come from [OpenAndroMaps](https://www.openandromaps.org/), free maps of OpenStreetMap
data with trails and contour lines. OpenAndroMaps doesn't allow apps to download its files, so you
fetch them in your browser and then pick them in Get After It. Maps are large; use Wi-Fi.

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

### Routes

On the **Routes** tab, tap **+** and choose a GPX file; opening or sharing a GPX file with
Get After It from another app also adds it, and History can save a recorded activity as a route.
Each route's menu renames or deletes it. To follow one, pick a GPS activity on the **Start** tab,
tap the Route card and choose the route; **No route** records just your trail. See
[Making a route with OsmAnd](#making-a-route-with-osmand) to plan one.

A loop or an out-and-back (a route that ends within 100 m of its start) gets a **Laps** card: **Once**,
a number of laps, or **Repeat until you stop**. Distance to go and ETA then cover every lap (with
Repeat they show `--`). The watch buzzes twice at each new lap, and its lap time and pace restart
there instead of every mile or km. Add the **Route lap**, **Lap to go** and **Lap ETA** fields to an
activity's watch screens to see them. The finished activity lists its laps.

<table><tr><td align="center" valign="top"><img src="docs/screenshots/phone-start.png" width="200" alt="Start tab, ready to run a route"><br><sub>Start tab, ready to run a route</sub></td></tr></table>

## Using it

On the watch:

- The app opens on the list of activities. **Up / Down** choose, **Select** picks.
- **Hold Select** to start. Before starting, **Back** returns to the list. You can also start from
  the phone's **Start** tab.

<table><tr><td align="center" valign="top"><img src="docs/screenshots/watch-picker.png" width="200" alt="The watch's activity list"><br><sub>The watch's activity list</sub></td></tr></table>

During an activity:

- **Up / Down** switch screens. On map activities, **Select** switches between the map and the stats page.
- **Hold Up / Down** zooms the map; **drag** the map to look around and **Back** returns to your position.
  The map starts locked against touch; **double press Back** to unlock it, and again to relock.
- **Hold Select** pauses. While paused, **hold Up for 2 seconds** to stop and save, or press **Down** to resume.
  On map activities, **Select** while paused switches the map between north up and forwards up.

<table><tr><td align="center" valign="top"><img src="docs/screenshots/watch-map.png" width="200" alt="Map screen: the route in magenta, your trail in blue"><br><sub>Map screen: the route in magenta, your trail in blue</sub></td><td align="center" valign="top"><img src="docs/screenshots/watch-stats.png" width="200" alt="Stats page of a map activity"><br><sub>Stats page of a map activity</sub></td><td align="center" valign="top"><img src="docs/screenshots/watch-workout.png" width="200" alt="Workout: heart rate on its zone arc"><br><sub>Workout: heart rate on its zone arc</sub></td></tr></table>

The phone shows the same activity live, with its map and stats; hold the button to stop.

<table><tr><td align="center" valign="top"><img src="docs/screenshots/phone-recording.png" width="200" alt="Recording a run along a route"><br><sub>Recording a run along a route</sub></td></tr></table>

On the phone, **History** lists your activities. Open one for its map and stats, or use its menu
to share the GPX, save it as a route, rename or delete it. **Import folder** and **Import files**
read OpenTracks exports or GPX, KML and KMZ files.

<table><tr><td align="center" valign="top"><img src="docs/screenshots/phone-history.png" width="200" alt="History: totals, weekly distance and records"><br><sub>History: totals, weekly distance and records</sub></td><td align="center" valign="top"><img src="docs/screenshots/phone-activity.png" width="200" alt="A finished run: map, elevation, pace and heart rate"><br><sub>A finished run: map, elevation, pace and heart rate</sub></td></tr></table>

### Skiing

Ski activities tell runs from lifts by the elevation, so record the whole day and the counts take
care of themselves; stopping for lunch and starting again is fine, as History shows a day's ski
recordings as one. The watch shows speed, top speed, runs, vertical and downhill distance; the phone
lists every run in its own color on the map. Pistes come from OpenSnowMap online, or, for no signal,
from your resort's runs and lifts exported as GeoJSON (from openskimap.org or an Overpass query) and
picked under Settings → Map → **Ski trail map**.

New installs start with Ski and Snowboard off the watch; turn **On the watch** on in the activity's
settings. Otherwise add an activity with the **Ski** base.

<table><tr><td align="center" valign="top"><img src="docs/screenshots/phone-ski-activity.png" width="200" alt="A ski day: runs, vertical, speeds and each run on the piste map"><br><sub>A ski day: totals and each run on the piste map</sub></td><td align="center" valign="top"><img src="docs/screenshots/phone-ski-recording.png" width="200" alt="Recording a ski day: on a run, with speed, runs, vertical and the pistes on the map"><br><sub>Recording, on a run</sub></td><td align="center" valign="top"><img src="docs/screenshots/phone-ski-runs.png" width="200" alt="Every run with its drop, distance, time and top speed"><br><sub>Every run with its drop, distance and top speed</sub></td><td align="center" valign="top"><img src="docs/screenshots/phone-ski-history.png" width="200" alt="History shows a ski day's recordings as one"><br><sub>A day's recordings as one ski day</sub></td><td align="center" valign="top"><img src="docs/screenshots/watch-ski.png" width="200" alt="The watch on a ski day: speed, top speed, runs, vertical and downhill distance"><br><sub>The watch on the slopes</sub></td></tr></table>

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
   route → **Share**, and pick **Get After It**. The route is added to the **Routes** tab. (Or pick
   **Files** to save the `.gpx` on the phone, then on the **Routes** tab tap **+** and choose it.)
   Don't use **Export**: that makes an OsmAnd backup, not a GPX.
6. **Follow it.** On the **Start** tab pick **Run Route** or **Hike Route**, tap the Route card and choose the route.

On the watch, pick the same Route activity and hold Select to start.

## Development

### Setting up

Everything builds inside a Nix dev shell (`flake.nix`) that provides the Pebble tool, the
Android SDK and a JDK. You need:

- x86_64 Linux with [Nix](https://nixos.org/download/) and flakes enabled
  (`experimental-features = nix-command flakes` in `~/.config/nix/nix.conf`).
- On Ubuntu 23.10 or later, unprivileged user namespaces allowed, which the Pebble tool's sandbox
  needs: `sudo sysctl -w kernel.apparmor_restrict_unprivileged_userns=0`.

Then:

```sh
git clone https://github.com/seandheath/getafterit.git
cd getafterit
nix develop      # optional: a shell with every tool; the make targets enter it themselves
```

The first `make build` installs the pinned Pebble SDK into your home directory and the Pebble tool
into `.venv`.

Entering the dev shell turns on `.githooks/pre-commit`, which runs Betterleaks on staged changes and
blocks a commit that contains a secret.

### Building and testing

```sh
make build       # watch app: build/*.pbw
make companion   # phone app, debug build: companion/app/build/outputs/apk/debug/*.apk
make test        # phone app unit tests
make emu         # watch app in the Pebble emulator (emery)
```

The debug phone app installs alongside a release one (its package name ends in `.debug`).

### Running on your devices

1. On the phone, turn on **Developer options** (tap **Build number** in About phone seven times),
   then **USB debugging** or **Wireless debugging**.
2. Connect it: plug in USB and accept the "Allow USB debugging?" prompt, or for wireless debugging
   run `nix develop --command adb pair <ip:port>` then `adb connect <ip:port>` with the addresses
   the phone shows. `nix develop --command adb devices` should list it as `device`.
3. In the Pebble app, turn on the developer connection.
4. Install:

   ```sh
   make companion-install   # phone app; set ANDROID_SERIAL if adb lists the phone twice
   make install             # watch app, through the Pebble app's developer connection
   ```

### Signed release builds

`make companion-release` builds a signed APK from your own key. To make one:

```sh
nix develop --command keytool -genkeypair -keystore release.jks -alias getafterit \
  -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Get After It"
```

Keep the key and its password safe: a phone only installs an update signed by the same key. Then:

```sh
RELEASE_KEYSTORE=$PWD/release.jks RELEASE_KEYSTORE_PASSWORD=<password> make companion-release
```

The APK is `companion/app/build/outputs/apk/release/app-release.apk`. Pushing a tag to GitHub
runs `.github/workflows/release.yml`, which builds both apps and attaches them to a release; it
needs the repository secrets `RELEASE_KEYSTORE_B64` (the key file, base64) and
`RELEASE_KEYSTORE_PASSWORD`.

### Pebble appstore

`make publish` uploads the watch app to the Pebble appstore, after a one-time
`nix develop --command pebble-env pebble login`. Bump `version` in `package.json` first; add release notes with
`NOTES="..."`. The listing's description, icons and screenshots come from `store/`. They apply only when
the listing is first created. After that, change them in the Pebble developer dashboard.

## License

[GPL-3.0](LICENSE).

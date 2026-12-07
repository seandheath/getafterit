# Get After It

A run, ride and workout tracker for the Pebble Time 2, with an Android companion
app that records your activities, draws a live map on the watch and keeps your
history on the phone. No account and no cloud: everything stays on your phone.

## What it does

- **Activities**, picked on the watch or the phone, each with its own screens:
  - **Run**: stats screens only.
  - **Run Route / Hike Route**: live map following a GPX route, with distance to go.
  - **Record Run / Record Hike**: live map with your breadcrumb trail, no route.
  - **Workout**: heart rate and time; the phone records heart rate at the place you started.
- **Recording** on the phone: distance, moving time, current and average pace, and
  climb (from the barometer when the phone has one). Hold Select to pause.
- **Heart rate** from the watch, or from a Bluetooth chest strap (e.g. Polar H10)
  connected directly to the phone.
- **Maps** from OpenStreetMap tiles (downloaded as you go and cached) or an offline
  [OpenAndroMaps](https://www.openandromaps.org/) file, optionally with the Elevate style.
- **Routes**: load a GPX route; the watch shows distance to go and can warn when
  you're off route.
- **History**: every activity is saved as GPX and can be shared. Import your past
  activities from OpenTracks (KMZ/KML/GPX) or any GPX file.

## Requirements

- Pebble Time 2.
- An Android phone (8.0 or later) with the Core Devices Pebble app, paired with the watch.

## Install

1. From the [latest release](../../releases/latest), download the `.apk` and the `.pbw`.
2. Install the `.apk` on your phone. You may need to allow installing apps from your browser
   or file manager. Later releases install over earlier ones and keep your activities.
3. Open the `.pbw` on your phone with the Pebble app to install the watchapp.
4. Open Get After It on the phone and work through the setup list: Bluetooth, location
   ("Allow all the time", since the phone is usually locked during an activity) and
   pairing the watch, which lets the watch start activities while the phone app is closed.

## Using it

On the watch:

- The app opens on a list of activities: Run (stats only), Run Route and Hike Route (map, following
  the route loaded on the phone), Record Run and Record Hike (map, no route) and Workout (heart rate
  and time, heart rate recorded at the start location). **Up / Down** choose, **Select** picks. Settings on the phone chooses which appear.
- **Hold Select** to start. Before starting, **Back** returns to the list.

During an activity:

- **Up / Down** switch screens. In Trail mode, **Select** switches between the map and the stats page.
- **Hold Up / Down** zooms the map; **drag** the map to look around and **Back** returns to your position.
  The map starts locked against touch; **double press Back** to unlock it, and again to relock.
- **Hold Select** pauses. While paused, **hold Up for 2 seconds** to stop and save, or press **Down** to resume.
  On map activities, **Select** while paused switches the map between north up and forwards up.

On the phone, Settings chooses units, the fields on each screen, map tiles and the chest
strap. The Ready screen's Saved routes lists every route loaded, to pick, rename or delete.
History lists your activities, each of which can be shared or saved as a route; Import folder
and Import files read OpenTracks exports or GPX, KML and KMZ files.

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
5. **Export the GPX.** Menu → **My Places** → **Tracks**, tap the three dots next to your route →
   **Share**, and pick **Files** (or Drive) to save the `.gpx` file to the phone, e.g. in Downloads.
   Don't use **Export**: that makes an OsmAnd backup, not a GPX.
6. **Load it in Get After It.** On the Ready screen pick **Run Route** or **Hike Route**, then in the
   Route card tap **Load GPX** and choose the file. It's kept under **Saved routes** from then on.

On the watch, pick the same Route activity and hold Select to start.

## Building

Everything builds inside the Nix dev shell (`flake.nix`), which provides the Pebble tool,
the Android SDK and a JDK.

```sh
make build       # watchapp: build/*.pbw (installs the pinned Pebble SDK on first run)
make companion   # phone app: companion/app/build/outputs/apk/debug/*.apk
make test        # companion unit tests
```

To install onto a phone connected with adb (USB or wireless debugging):

```sh
ANDROID_SERIAL=<device> make companion-install
make install     # watchapp, through the Pebble app's developer connection
```

`make emu` runs the watchapp in the Pebble emulator. `make companion-release` builds a signed
release APK when `RELEASE_KEYSTORE` and `RELEASE_KEYSTORE_PASSWORD` point at your own key.

## License

[GPL-3.0](LICENSE).

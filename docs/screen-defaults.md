# Screen defaults

What each screen shows out of the box, so someone coming from Strava, Garmin or Apple Workout finds the numbers they
expect where they expect them. Calories, estimated power, VO2max and race predictions are left out on purpose.

Principles:
- Everything here is a default, not a rule. Every screen, its fields, its order, every summary and its sections,
  the Stats screen's sections and every best-effort distance can be changed by the user. Defaults err on the side
  of too much information rather than too little.
- Both apps ship their own defaults for each base activity. An activity the user adds starts as a copy of any
  existing one they pick, including their own customised activities, and is edited from there. The phone tells the
  watch which activity a new one was copied from, and the watch settings page copies that one's watch screens and
  summary for it.
- Each screen, on phone and watch, is set to show always, only while following a route, or only without one. That is
  how a route puts the map first: the defaults have a map screen first that shows only with a route, and the map
  screen at its usual place shows only without one. A GPS activity without a route opens on its stats.
- The protocol carries data, never layout. The phone sends the watch every number it has. What the watch shows, and
  where, is the watch's own configuration, set on its settings page, including its summary after Stop.

Conventions this follows:
- **Time** leaves pauses out (Garmin's Timer); **Elapsed** includes them; **Moving time** also leaves out stops.
- GPS activities lead with distance, time and pace (speed for Bike). Workouts lead with time and heart rate. Ski leads
  with runs, vertical and top speed.
- The first screen holds the 4–6 numbers every app agrees on. Laps, heart rate zones and the map follow, in that order.
  The exception: while following a route, the map comes first on GPS activities, on both phone and watch.
- Pace on a recording screen is current pace. Average pace is next to it, as Apple and Strava show both.

Base activities: Run, Walk, Hike, Bike (GPS); Ski, Snowboard (Ski); Workout. A workout comes in three forms:
no timer; a timer that ends rounds itself (fixed intervals, round window); or Lap ends rounds (round counter, round
countdown).

## Start screens

**Phone start.** Top to bottom:
1. A status tile for each sensor: the watch or strap, and GPS (GPS and Ski only).
2. The activity picker, with the last one used picked.
3. The activity's options: a route and its laps (GPS); the workout timer (Workout).
4. The map around you, with the route when following one (GPS and Ski).
5. Start.

A backup error or a newer release shows as a banner. Nothing else is shown before starting.

**Watch start.**
1. The activity list, with the last one used selected.
2. Once one is picked, its first screen with every number at zero, ready: the name and GPS status in the header, the
   heart rate's source by the heart, and "HOLD ▶" by the button that starts it.

## Phone recording screens

Each screen has one big number and six below it, in three rows of two. Screens are swiped between, in this order.
On GPS and Ski activities the map sits above the stats, except on a screen set to stats only, where the numbers fill the
screen as they always do on a workout. The laps screen (Ski: last run) is stats only by default, so people find it.

**Run, Walk**
1. Time (big); Distance, Pace; Average pace, Heart rate; Average HR, Climb. The map is above it.
2. Laps, stats only: Lap time (big); Lap, Lap distance; Lap pace, Last lap time; Last lap pace, Split time.
3. Route, only while following one: To go (big); Lap to go, Lap ETA; Climb to go, Daylight left; Time, Distance.

**Hike**
1. Time (big); Distance, Climb; Pace, Heart rate; Descent, Daylight left.
2. Route, only while following one: To go (big); Climb to go, Daylight left; Descent, Average pace; Time, Distance.
3. Laps: as Run.

**Bike**
1. Speed (big); Distance, Time; Climb, Heart rate; Average speed, Max speed.
2. Average speed (big); Max speed, Moving time; Elapsed time, Descent; Average HR, Clock.
3. Laps, stats only: Lap time (big); Lap, Lap distance; Lap speed, Last lap time; Last lap speed, Split time.
4. Route, only while following one: as Run.

**Ski, Snowboard**
1. Vertical (big); Runs, Top speed; Speed, Time; Downhill, Average HR.
2. Last run, stats only: Last run vertical (big); Last run time, Last run top speed; Last run avg speed, Last run distance;
   Avg vertical per run, Longest run.

**Workout.** One screen.
- No timer: Time (big); Heart rate, Average HR; Lap, Lap time; Last lap time, Time in zone.
- With a timer: the same seven stats, under the timer panel (round, phase and time left), which the screen adds by
  itself. Lap and Lap time then count rounds.

## Watch recording screens

The watch's screens are: a stats page (six numbers); a map with four corner fields and a centre one; or the heart
rate screen (a big HR number on the zone arc, two fields above it and two below).

**Run, Walk**
1. Stats: Time, Distance, Pace, Average pace, Heart rate, Average HR.
2. Laps: Lap, Lap time, Lap distance, Lap pace, Last lap time, Last lap pace.
3. Heart rate: Time and Distance above; Time in zone and Average HR below.
4. Map: Distance, Time, Pace and Heart rate in the corners; Clock in the centre.

While following a route, the map is first; the rest keep their order.

**Hike**
1. Stats: Time, Distance, Climb, Elevation, Pace, Heart rate.
2. Heart rate: as Run.
3. Map: Distance, Time, Climb and Elevation in the corners; Clock in the centre.

While following a route, a map with Climb to go and Daylight left in place of Climb and Elevation is first.

**Bike**
1. Stats: Speed, Distance, Time, Climb, Heart rate, Average speed.
2. Map: Speed, Distance, Time and Heart rate in the corners; Clock in the centre.
3. Laps: Lap, Lap time, Lap distance, Lap speed, Last lap time, Max speed.

While following a route, the map is first.

**Ski, Snowboard**
1. Stats: Runs, Vertical, Speed, Top speed, Lift or run, Time.
2. Last run: Last run vertical, Last run time, Last run top speed, Last run avg speed, Last run distance, Runs.
3. Map: Speed, Runs, Vertical and Top speed in the corners; Clock in the centre.

**Workout**
1. Heart rate:
   - Above the number: Round and Round time. These show only with a timer; without one the row goes and the arc grows.
   - In the middle: with a timer, the phase and the time left in it; without one, the lap number and lap time.
   - Below the number: Time and Average HR.
2. Stats: Time, Heart rate, Average HR, Max HR, Time in zone, Clock.

## Summaries after an activity

### Phone activity screen
The map, then a headline grid of numbers, then sections.

**Headline**, set per activity; its first three are also History's row:
- Run, Walk: Distance, Moving time, Average pace, Climb, Average HR, Max HR, Elapsed.
- Hike: Distance, Moving time, Climb, Descent, Max elevation, Average pace, Average HR, Max HR, Elapsed.
- Bike: Distance, Moving time, Average speed, Climb, Max speed, Average HR, Max HR, Elapsed.
- Ski, Snowboard: Runs, Vertical, Top speed, Downhill, On runs, On lifts, Average HR.
- Workout: Time, Average HR, Max HR, Elapsed.

**Sections**, set per activity, each shown only when the activity has its data: Records set, Notes, Effort rating,
Splits, Laps and rounds, Ski runs and lifts, Charts (heart rate, pace or speed, elevation), Heart rate zones,
Climbing, Climbs, Bookmarks, Pauses, Photos and files. A workout has no map, splits, pace or elevation.

### Watch summary, after Stop
Set per activity on the watch's settings page, like its screens.
- **Run, Walk:** Distance, Time, Moving time, Average pace, Climb, Average HR, Max HR, Elapsed.
- **Hike:** Distance, Time, Moving time, Climb, Descent, Average pace, Average HR, Max HR, Elapsed.
- **Bike:** Distance, Time, Moving time, Average speed, Climb, Max speed, Average HR, Max HR, Elapsed.
- **Ski, Snowboard:** Runs, Vertical, Top speed, Downhill, Time, Average HR, Max HR.
- **Workout:** Time, Average HR, Max HR, Lap, Round, Work time, Elapsed; Round and Work time only after a timer.

## Stats screen

The filter chips pick All, a single activity, or a group. What follows depends on what's picked.

**Totals chart.** Bars by week, with a choice of month or year.

| Picked | Default metric | Other metrics |
| --- | --- | --- |
| GPS | Distance | Time, Climb, Count |
| Workout, or All | Time | Count |
| Ski | Vertical | Runs, Downhill, Time, Count |

**This period's totals**: each of the chart's metrics, with the change on the period before.

**Records**, all time and this period: for GPS activities the longest distance and time, the most climb and the
fastest pace over 5 km or more; for workouts the longest and the highest average HR; for skiing the top speed, most
vertical, most runs, longest and tallest run and peak altitude.

**Best efforts**, with the three best all-time and the best this year. Each activity's settings hold its list: the
standard distances as checkboxes, and "Add distance" for any other, in km or mi, such as 3 km or a local race's
length. A copied activity copies the list, and adding a distance finds it in past activities too.
- Run: 400 m, 800 m, 1 km, 1 mi, 2 mi, 5 km, 8 km, 10 km, 15 km, 10 mi, 20 km, half marathon, 25 km, 30 km, marathon,
  50 km, 50 mi, 100 km, 100 mi.
- Walk: 1 mi, 5 km, 10 km, half marathon, marathon.
- Bike: 10, 20, 40 and 100 km, and 100 mi.
- Hike: fastest 300, 500 and 1000 m of climbing.

**Sections**, set in Settings, each shown only when it has something: Records, Best efforts, Ski areas, Year over
year, Consistency, Farthest in a time, Heart rate zones.

## History screen
Top to bottom:
1. Search.
2. The activity filter chips.
3. The period: Week, Month, Year, All or Custom.
4. The period's totals, as on the Stats screen for what's filtered. With mixed activities: count, time, distance and
   climb.
5. The calendar, coloured by activity.
6. The list.

Each list row shows:
- a small map of the route in the activity's colour, or its colour dot without one;
- the date and activity type, small, above the title;
- the first three numbers of the activity's summary headline, so the summary's order sets both:
  - Run, Walk: distance · moving time · pace
  - Hike: distance · moving time · climb
  - Bike: distance · moving time · speed
  - Ski: runs · vertical · top speed
  - Workout: time · average HR · max HR

The period totals follow what's filtered, as the Stats screen's do.

## Not covered
Settings and first-run setup show no activity data, so they have no defaults here.

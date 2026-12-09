#include <pebble.h>

#define STAT_SLOTS 6
#define MAP_SLOTS 5  // top left, top right, bottom left, bottom right, top centre
#define MAP_SCREENS 3
#define MAP_W 200
#define MAP_H 228
#define ZOOM_MIN 14
#define ZOOM_MAX 17
#define CORNER_MARGIN 4  // corner text hugs the screen's outer edges, growing inward
#define BOX_H 56
#define CENTRE_W 64  // the map's top centre field
#define CADENCE_WINDOW_S 15
#define GPS_STALE_S 10
#define HEADER_H 24
#define ACTION_BAR_W 30
// Companion (Android) command keys; fixed numbers outside the generated message keys.
#define CMD_START_KEY 1
#define CMD_STOP_KEY 2
#define ZOOM_KEY 3
#define SCROLL_X_KEY 4  // map dragged away from the runner, screen pixels
#define SCROLL_Y_KEY 5
#define MODE_KEY 6      // index of the activity picked on the watch
#define HELLO_KEY 7     // watchapp ready to receive; the companion replies with settings and run state
#define PAUSED_KEY 8    // 1 while the run is paused; sent with every message during a run
#define WATCH_HR_KEY 10 // the wrist sensor's heart rate, every WATCH_HR_S while recording without a strap
#define FORWARDS_UP_KEY 11  // map orientation flipped on the paused screen; the phone saves it
#define WATCH_HR_S 5
#define DRAG_MIN_PX 6   // smaller finger movements are taps, not drags
// Companion → watch keys. Lengths in meters, pace in seconds per km.
#define CO_RUN_STARTED 110
#define CO_RUN_STOPPED 111
// Ski totals, sent with the run totals: downhill distance, run/lift state (SkiState on the phone),
// runs, vertical descent in meters and top speed in cm/s.
#define CO_SKI_DOWN 112
#define CO_SKI_STATE 113
#define CO_SKI_RUNS 137
#define CO_SKI_VERT 138
#define CO_SKI_TOP 139
#define CO_PACE 120
#define CO_MOVING 122
#define CO_DIST 123
#define CO_GAIN 124
#define CO_LOSS 125
// Companion map: GPS fix, course progress and the map image.
#define CO_FIX 126
#define CO_ELEV 127
#define CO_REMAIN 128      // meters to the end of the course, -1 without one
// Laps of the course, sent with CO_REMAIN: the one the runner is on (from 1), how many (0 to repeat
// until stopping) and meters to the end of this one.
#define CO_ROUTE_LAP 114
#define CO_ROUTE_LAPS 115
#define CO_LAP_REMAIN 116
#define CO_OFF_COURSE 129
#define CO_IMG_OFFSET 130
#define CO_IMG_DATA 131
#define CO_MARKER_X 132
#define CO_MARKER_Y 133
#define CO_MARKER_DIR 134
#define CO_ERROR 135
#define CO_HR 136          // chest-strap heart rate from the companion, bpm
#define STRAP_HR_FRESH_S 30  // keep strap HR through brief dropouts before falling back to the wrist
// The companion sends settings as soon as the watchapp opens; silence after
// this long means it isn't installed (or can't be reached).
#define COMPANION_WAIT_MS 8000
// Settings from the companion: int32 scalars, slot lists as bytes.
#define SET_MILES_KEY 140
#define SET_BACKLIGHT_KEY 141
#define SET_MAX_HR_KEY 142
#define SET_OVERLAY_KEY 143
#define SET_ZONES_KEY 148  // the bpm each of the 5 heart rate zones starts at, rising
#define SET_ACTIVITIES_KEY 145  // the watch's activities, as Activity records one after another
#define SET_MODE_KEY 146        // index of the picked activity
#define SET_FORWARDS_UP_KEY 151
#define RUN_KEY 1
#define SETTINGS_KEY 8  // 2-7 held earlier layouts
#define ACTIVITY_KEY 20  // 20 to 20 + MAX_ACTIVITIES - 1: one Activity each
#define SUMMARY_ROW_H 36

typedef enum {
  STAT_NONE,
  STAT_DIST,
  STAT_ELAPSED,
  STAT_MOVING,
  STAT_PACE,
  STAT_AVG_PACE,
  STAT_HR,
  STAT_AVG_HR,
  STAT_MAX_HR,
  STAT_HR_ZONE,
  STAT_ELEV,
  STAT_GAIN,
  STAT_LOSS,
  STAT_REMAIN,
  STAT_ETA,
  STAT_LAP_TIME,
  STAT_LAP_PACE,
  STAT_CADENCE,
  STAT_CLOCK,
  STAT_BATTERY,
  STAT_RUNS,
  STAT_VERT,
  STAT_TOP_SPEED,
  STAT_DOWN_DIST,
  STAT_SKI_STATE,
  STAT_ROUTE_LAP,
  STAT_LAP_REMAIN,
  STAT_LAP_ETA,
  STAT_COUNT,
} Stat;

typedef enum {
  KIND_GPS,      // the companion records a track
  KIND_WORKOUT,  // heart rate and time; the phone records heart rate at the start location
  KIND_SKI,      // a GPS track split into runs and lifts
} Kind;

#define FLAG_MAP 1    // map screens and a stats page; without it, stats screens only
#define FLAG_SPEED 2  // the pace fields show speed
// Stats screens cycle with the same code as the map screens.
#define STATS_SCREENS MAP_SCREENS
#define MAX_ACTIVITIES 8

typedef enum {
  OVERLAY_NONE,
  OVERLAY_BAR,      // slots 0-1 in a bar along the bottom
  OVERLAY_CORNERS,  // slots 0-3 in the corners
} Overlay;

// An activity defined on the phone. Only bytes, so the settings message carries
// these records exactly. With a map, stat_slots[0] is the map's stats page.
typedef struct {
  char name[16];  // NUL-terminated, upper case
  uint8_t kind;
  uint8_t flags;
  uint8_t map_slots[MAP_SCREENS][MAP_SLOTS];
  uint8_t stat_slots[STATS_SCREENS][STAT_SLOTS];
} Activity;

typedef struct {
  bool miles;
  bool backlight;  // keep the backlight on while the app is open
  uint8_t max_hr;
  uint8_t zones[5];  // bpm each zone starts at
  uint8_t overlay;
  uint8_t mode;  // index into s_acts
  uint8_t act_count;
  bool forwards_up;
} Settings;

static Settings s_settings = {
  .miles = true,
  .backlight = false,
  .max_hr = 190,
  .zones = {95, 114, 133, 152, 171},  // 50, 60, 70, 80 and 90% of 190
  .overlay = OVERLAY_CORNERS,
  .mode = 0,
  .act_count = 1,
};

// Until the phone sends its activities, a plain run.
static Activity s_acts[MAX_ACTIVITIES] = {
  {
    .name = "RUN",
    .kind = KIND_GPS,
    .flags = FLAG_MAP,
    .map_slots = {
      {STAT_DIST, STAT_ELAPSED, STAT_PACE, STAT_HR, STAT_CLOCK},
      {STAT_ELEV, STAT_GAIN, STAT_MOVING, STAT_AVG_PACE, STAT_CLOCK},
      {STAT_NONE, STAT_NONE, STAT_NONE, STAT_NONE, STAT_NONE},
    },
    .stat_slots = {
      {STAT_DIST, STAT_ELAPSED, STAT_PACE, STAT_AVG_PACE, STAT_HR, STAT_AVG_HR},
      {STAT_LAP_TIME, STAT_LAP_PACE, STAT_CADENCE, STAT_MOVING, STAT_GAIN, STAT_CLOCK},
      {STAT_NONE, STAT_NONE, STAT_NONE, STAT_NONE, STAT_NONE, STAT_NONE},
    },
  },
};

static const Activity *act(void) {
  return &s_acts[s_settings.mode];
}

static bool workout(void) {
  return act()->kind == KIND_WORKOUT;
}

static bool map_mode(void) {
  return act()->kind != KIND_WORKOUT && (act()->flags & FLAG_MAP);
}

// GPS or ski without a map: stats screens that cycle.
static bool stats_mode(void) {
  return act()->kind != KIND_WORKOUT && !(act()->flags & FLAG_MAP);
}

static struct {
  bool started;
  bool running;
  int elapsed_s;
  int32_t dist_m;
  int32_t moving_s;
  int32_t pace_s_km;  // 0 when stopped
  int32_t pace_shown; // current pace as displayed, seconds per mile or km; 0 for "--"
  bool has_elev;
  int32_t elev_m;
  int32_t gain_m;
  int32_t loss_m;
  int32_t ski_runs;
  int32_t ski_down_m;
  int32_t ski_vert_m;
  int32_t ski_top_cms;
  uint8_t ski_state;  // 0 neither, 1 on a run, 2 on a lift
  bool has_course;
  int32_t remain_m;  // -1 when repeating laps without end
  int32_t route_lap;
  int32_t route_laps;
  int32_t lap_remain_m;
  bool off_course;
  time_t last_fix;
  int hr;
  int strap_hr;
  time_t strap_hr_at;  // when strap_hr arrived; 0 for never
  int hr_max;
  uint32_t hr_sum;
  uint32_t hr_count;
  int lap_start_s;
  int32_t lap_start_m;
  int32_t steps[CADENCE_WINDOW_S];
  int steps_i;
  char error[64];
  int32_t scroll_x;  // how far the view is dragged from the runner; 0,0 follows them
  int32_t scroll_y;
  bool dragging;
  bool touch_locked;  // from launch, so a brushing hand can't scroll the map; double Back toggles it
  GPoint drag;       // current finger movement, applied to the shown image
  GPoint shift;      // drags the phone hasn't redrawn yet; cleared when a new image lands
  bool summary;      // run stopped, showing its stats until Back quits
  bool picking;      // the activity list shown when the app opens
  uint8_t pick;      // highlighted Mode in that list
  int summary_top;   // first row shown
  bool map_page;
  int screen;  // index into the current mode's map or stats screens
  int zoom;
  bool has_marker;
  GPoint marker;
  int marker_dir;  // degrees clockwise from image up, -1 when unknown
} s;

// What survives the app closing mid-run; reopening the app resumes it.
typedef struct {
  bool running;
  int32_t elapsed_s;
  int32_t dist_m;
  int32_t moving_s;
  int32_t gain_m;
  int32_t loss_m;
  int32_t hr_max;
  uint32_t hr_sum;
  uint32_t hr_count;
  int32_t lap_start_s;
  int32_t lap_start_m;
  int32_t saved_at;
} RunSave;

static bool s_companion_seen;
static bool s_strap_hr;  // strap readings are fresh, so the wrist sensor runs at its normal rate
// Screen dots and the header show briefly at run start and on screen change.
#define INDICATOR_MS 3000
static bool s_indicator;
static AppTimer *s_indicator_timer;
#define LOCK_SHOWN_MS 1500
static AppTimer *s_lock_timer;  // the padlock shows while this runs, after a lock or unlock
static bool s_companion_missing;
static time_t s_companion_at;  // last message from the companion
// After this long without hearing from the companion, nudge it: a companion
// restarted while the watchapp stays open doesn't know the app is open.
#define COMPANION_PING_S 15
// Long-press time for zoom and start/stop; the hold ring fills over it.
#define HOLD_MS 500
#define STOP_HOLD_MS 2000  // holding Up this long on the paused screen stops and saves
#define HOLD_SHOW_MS 120  // a quick tap ends sooner, so taps don't flash the ring
static ButtonId s_hold_button = NUM_BUTTONS;  // NUM_BUTTONS when nothing is held
static uint64_t s_hold_start_ms;
static uint32_t s_hold_ms = HOLD_MS;  // how long the current hold takes
static AppTimer *s_hold_timer;

static Window *s_window;
static Layer *s_layer;
// The phone streams a new map into the back buffer while the front one is shown.
static GBitmap *s_front;
static GBitmap *s_back;
static bool s_has_image;
static GPath *s_arrow;
static GPath *s_play;
static const GPathInfo ARROW_INFO = {3, (GPoint[]){{0, -15}, {6, -5}, {-6, -5}}};
static const GPathInfo PLAY_INFO = {3, (GPoint[]){{-6, -8}, {8, 0}, {-6, 8}}};

static int32_t unit_m(void) {
  return s_settings.miles ? 1609 : 1000;
}

static void format_duration(char *buf, size_t n, int secs) {
  if (secs >= 3600) {
    snprintf(buf, n, "%d:%02d:%02d", secs / 3600, secs / 60 % 60, secs % 60);
  } else {
    snprintf(buf, n, "%d:%02d", secs / 60, secs % 60);
  }
}

static void format_pace(char *buf, size_t n, int32_t s_per_km) {
  if (s_per_km <= 0 || s_per_km >= 3600) {
    snprintf(buf, n, "--");
    return;
  }
  format_duration(buf, n, s_per_km * unit_m() / 1000);
}

// Speed in miles or km an hour from seconds per km, to a tenth.
static void format_speed(char *buf, size_t n, int32_t s_per_km) {
  if (s_per_km <= 0) {
    snprintf(buf, n, "--");
    return;
  }
  int32_t tenths = 36000000 / (s_per_km * unit_m());
  snprintf(buf, n, "%ld.%ld", (long)(tenths / 10), (long)(tenths % 10));
}

// Pace, or speed for an activity that shows speed.
static void format_rate(char *buf, size_t n, int32_t s_per_km) {
  if (act()->flags & FLAG_SPEED) {
    format_speed(buf, n, s_per_km);
  } else {
    format_pace(buf, n, s_per_km);
  }
}

static void format_distance(char *buf, size_t n, int32_t meters) {
  int32_t hundredths = meters * 100 / unit_m();
  snprintf(buf, n, "%ld.%02ld", (long)(hundredths / 100), (long)(hundredths % 100));
}

static void format_int(char *buf, size_t n, int value, bool known) {
  if (known) {
    snprintf(buf, n, "%d", value);
  } else {
    snprintf(buf, n, "--");
  }
}

// 1-5 by the zone starts from the phone; below zone 1 counts as zone 1.
static int hr_zone(void) {
  int zone = 1;
  while (zone < 5 && s.hr >= s_settings.zones[zone]) zone++;
  return zone;
}

static int cadence_spm(void) {
  int newest = s.steps[(s.steps_i + CADENCE_WINDOW_S - 1) % CADENCE_WINDOW_S];
  int oldest = s.steps[s.steps_i];
  int spm = (newest - oldest) * 60 / (CADENCE_WINDOW_S - 1);
  return spm > 0 ? spm : 0;  // the step count resets at midnight
}

// Following a route for more than one lap.
static bool lapped(void) {
  return s.has_course && s.route_laps != 1;
}

// Clock time [meters] from now at the run's average pace; "--" for negative meters (none).
static void format_eta(char *value, size_t n, int32_t meters) {
  if (meters < 0 || s.dist_m <= 0) {
    snprintf(value, n, "--");
    return;
  }
  time_t eta = time(NULL) + (time_t)((int64_t)meters * s.elapsed_s / s.dist_m);
  strftime(value, n, clock_is_24h_style() ? "%H:%M" : "%l:%M", localtime(&eta));
}

static void format_stat(Stat stat, const char **label, char *value, size_t n) {
  bool speed = act()->flags & FLAG_SPEED;
  switch (stat) {
    case STAT_NONE:
      *label = "";
      value[0] = '\0';
      return;
    case STAT_DIST:
      *label = s_settings.miles ? "DIST MI" : "DIST KM";
      format_distance(value, n, s.dist_m);
      return;
    case STAT_ELAPSED:
      *label = "TIME";
      format_duration(value, n, s.elapsed_s);
      return;
    case STAT_MOVING:
      *label = "MOVING";
      format_duration(value, n, s.moving_s);
      return;
    case STAT_PACE:
      if (speed) {
        *label = s_settings.miles ? "MPH" : "KM/H";
        format_speed(value, n, s.pace_s_km);
      } else if (s.pace_shown) {
        *label = s_settings.miles ? "PACE /MI" : "PACE /KM";
        format_duration(value, n, s.pace_shown);
      } else {
        *label = s_settings.miles ? "PACE /MI" : "PACE /KM";
        snprintf(value, n, "--");
      }
      return;
    case STAT_AVG_PACE:
      *label = speed ? (s_settings.miles ? "AVG MPH" : "AVG KM/H") : s_settings.miles ? "AVG /MI" : "AVG /KM";
      format_rate(value, n, s.dist_m > 0 ? s.elapsed_s * 1000 / s.dist_m : 0);
      return;
    case STAT_HR:
      *label = "HR";
      format_int(value, n, s.hr, s.hr > 0);
      return;
    case STAT_AVG_HR:
      *label = "AVG HR";
      format_int(value, n, s.hr_count ? (int)(s.hr_sum / s.hr_count) : 0, s.hr_count > 0);
      return;
    case STAT_MAX_HR:
      *label = "MAX HR";
      format_int(value, n, s.hr_max, s.hr_max > 0);
      return;
    case STAT_HR_ZONE: {
      *label = "ZONE";
      if (s.hr > 0) {
        snprintf(value, n, "Z%d", hr_zone());
      } else {
        snprintf(value, n, "--");
      }
      return;
    }
    case STAT_ELEV:
      *label = s_settings.miles ? "ELEV FT" : "ELEV M";
      format_int(value, n, s_settings.miles ? s.elev_m * 3281 / 1000 : s.elev_m, s.has_elev);
      return;
    case STAT_GAIN:
      *label = s_settings.miles ? "GAIN FT" : "GAIN M";
      format_int(value, n, s_settings.miles ? s.gain_m * 3281 / 1000 : s.gain_m, true);
      return;
    case STAT_LOSS:
      *label = s_settings.miles ? "LOSS FT" : "LOSS M";
      format_int(value, n, s_settings.miles ? s.loss_m * 3281 / 1000 : s.loss_m, true);
      return;
    case STAT_REMAIN:
      *label = s_settings.miles ? "TO GO MI" : "TO GO KM";
      if (s.has_course && s.remain_m >= 0) {
        format_distance(value, n, s.remain_m);
      } else {
        snprintf(value, n, "--");
      }
      return;
    case STAT_ETA:
      *label = "ETA";
      format_eta(value, n, s.has_course ? s.remain_m : -1);
      return;
    case STAT_LAP_TIME:
      *label = "LAP";
      format_duration(value, n, s.elapsed_s - s.lap_start_s);
      return;
    case STAT_LAP_PACE: {
      *label = speed ? (s_settings.miles ? "LAP MPH" : "LAP KM/H") : s_settings.miles ? "LAP /MI" : "LAP /KM";
      int32_t lap_m = s.dist_m - s.lap_start_m;
      format_rate(value, n, lap_m > 0 ? (s.elapsed_s - s.lap_start_s) * 1000 / lap_m : 0);
      return;
    }
    case STAT_CADENCE:
      *label = "CADENCE";
      format_int(value, n, cadence_spm(), true);
      return;
    case STAT_CLOCK: {
      *label = "CLOCK";
      time_t now = time(NULL);
      strftime(value, n, clock_is_24h_style() ? "%H:%M" : "%l:%M", localtime(&now));
      return;
    }
    case STAT_BATTERY:
      *label = "BATTERY";
      snprintf(value, n, "%d%%", battery_state_service_peek().charge_percent);
      return;
    case STAT_RUNS:
      *label = "RUNS";
      format_int(value, n, s.ski_runs, true);
      return;
    case STAT_VERT:
      *label = s_settings.miles ? "VERT FT" : "VERT M";
      format_int(value, n, s_settings.miles ? s.ski_vert_m * 3281 / 1000 : s.ski_vert_m, true);
      return;
    case STAT_TOP_SPEED: {
      *label = s_settings.miles ? "TOP MPH" : "TOP KM/H";
      int32_t tenths = s.ski_top_cms * 360 / unit_m();
      snprintf(value, n, "%ld.%ld", (long)(tenths / 10), (long)(tenths % 10));
      return;
    }
    case STAT_DOWN_DIST:
      *label = s_settings.miles ? "DOWNHILL MI" : "DOWNHILL KM";
      format_distance(value, n, s.ski_down_m);
      return;
    case STAT_SKI_STATE:
      *label = "NOW";
      snprintf(value, n, "%s", s.ski_state == 1 ? "RUN" : s.ski_state == 2 ? "LIFT" : "--");
      return;
    case STAT_ROUTE_LAP:
      *label = "LAP #";
      if (!lapped()) {
        snprintf(value, n, "--");
      } else if (s.route_laps == 0) {
        snprintf(value, n, "%ld", (long)s.route_lap);
      } else {
        snprintf(value, n, "%ld/%ld", (long)s.route_lap, (long)s.route_laps);
      }
      return;
    case STAT_LAP_REMAIN:
      *label = s_settings.miles ? "LAP TO GO MI" : "LAP TO GO KM";
      if (lapped()) {
        format_distance(value, n, s.lap_remain_m);
      } else {
        snprintf(value, n, "--");
      }
      return;
    case STAT_LAP_ETA:
      *label = "LAP ETA";
      format_eta(value, n, lapped() ? s.lap_remain_m : -1);
      return;
    case STAT_COUNT:
      return;
  }
}

// [label_w] narrows the label alone (from the aligned edge), leaving room for the map's top centre field.
// Pebble can't draw translucent shapes, so the pixels behind text are lightened in the
// frame buffer instead, each channel halfway to white: dark map spots stay readable.
static void lighten(GContext *ctx, GRect r) {
  GBitmap *fb = graphics_capture_frame_buffer(ctx);
  GRect fb_bounds = gbitmap_get_bounds(fb);
  grect_clip(&r, &fb_bounds);
  for (int y = r.origin.y; y < r.origin.y + r.size.h; y++) {
    uint8_t *row = gbitmap_get_data_row_info(fb, y).data;
    for (int x = r.origin.x; x < r.origin.x + r.size.w; x++) {
      GColor c = (GColor){.argb = row[x]};
      c.r = (c.r + 4) / 2;
      c.g = (c.g + 4) / 2;
      c.b = (c.b + 4) / 2;
      row[x] = c.argb;
    }
  }
  graphics_release_frame_buffer(ctx, fb);
}

// Black text on a lightened patch the size of the text.
static void draw_text_lightened(GContext *ctx, const char *text, GFont font, GRect rect, GTextAlignment align) {
  if (!text[0]) return;
  GSize size = graphics_text_layout_get_content_size(text, font, rect, GTextOverflowModeTrailingEllipsis, align);
  int x = align == GTextAlignmentLeft ? rect.origin.x
        : align == GTextAlignmentRight ? rect.origin.x + rect.size.w - size.w
        : rect.origin.x + (rect.size.w - size.w) / 2;
  lighten(ctx, GRect(x - 2, rect.origin.y, size.w + 4, size.h + 2));
  graphics_context_set_text_color(ctx, GColorBlack);
  graphics_draw_text(ctx, text, font, rect, GTextOverflowModeTrailingEllipsis, align, NULL);
}

// A red heart with lobes of radius r, and to its right where the reading comes from: a
// Bluetooth rune for the strap, a watch for the wrist sensor.
static void draw_heart(GContext *ctx, GPoint c, int r) {
  graphics_context_set_fill_color(ctx, GColorRed);
  graphics_fill_circle(ctx, GPoint(c.x - r + 1, c.y - r / 2), r);
  graphics_fill_circle(ctx, GPoint(c.x + r - 1, c.y - r / 2), r);
  GPoint point[] = {{-2 * r + 1, -1}, {2 * r - 1, -1}, {0, 2 * r - 1}};
  GPath path = {.num_points = 3, .points = point, .offset = c};
  gpath_draw_filled(ctx, &path);

  int x = c.x + 3 * r + 2;
  graphics_context_set_fill_color(ctx, GColorBlack);
  graphics_context_set_stroke_color(ctx, GColorBlack);
  if (s_strap_hr) {
    int h = r + 3;
    int a = r / 2 + 2;
    graphics_context_set_stroke_width(ctx, r / 3);
    graphics_draw_line(ctx, GPoint(x, c.y - h), GPoint(x, c.y + h));
    graphics_draw_line(ctx, GPoint(x, c.y - h), GPoint(x + a, c.y - h / 2));
    graphics_draw_line(ctx, GPoint(x + a, c.y - h / 2), GPoint(x - a, c.y + h / 2));
    graphics_draw_line(ctx, GPoint(x, c.y + h), GPoint(x + a, c.y + h / 2));
    graphics_draw_line(ctx, GPoint(x + a, c.y + h / 2), GPoint(x - a, c.y - h / 2));
    graphics_context_set_stroke_width(ctx, 1);
    return;
  }
  // The case with a light face, and a strap stub above and below.
  GRect body = GRect(x - r, c.y - r - 1, 2 * r, 2 * r + 2);
  graphics_fill_rect(ctx, GRect(x - r / 2, body.origin.y - r / 2 - 1, r, body.size.h + r + 2), 0, GCornerNone);
  graphics_fill_rect(ctx, body, r / 3, GCornersAll);
  graphics_context_set_fill_color(ctx, GColorWhite);
  graphics_fill_rect(ctx, grect_inset(body, GEdgeInsets(r / 3)), 0, GCornerNone);
}

static void draw_stat(GContext *ctx, Stat stat, GRect box, GTextAlignment align, int label_w) {
  const char *label = "";
  char value[16];
  format_stat(stat, &label, value, sizeof(value));
  int label_x = align == GTextAlignmentRight ? box.origin.x + box.size.w - label_w : box.origin.x;
  if (stat == STAT_HR) {
    // The heart stands in for the HR label and shows where the reading comes from.
    int x = align == GTextAlignmentLeft ? label_x + 5
          : align == GTextAlignmentRight ? label_x + label_w - 15
          : label_x + label_w / 2 - 5;
    GPoint c = GPoint(x, box.origin.y + 12);
    lighten(ctx, GRect(c.x - 7, c.y - 7, 24, 15));
    draw_heart(ctx, c, 3);
  } else {
    draw_text_lightened(ctx, label, fonts_get_system_font(FONT_KEY_GOTHIC_14_BOLD),
                        GRect(label_x, box.origin.y + 4, label_w, 16), align);
  }
  draw_text_lightened(ctx, value, fonts_get_system_font(FONT_KEY_GOTHIC_28_BOLD),
                      GRect(box.origin.x, box.origin.y + 20, box.size.w, 34), align);
}

// During a run the header only shows with the screen dots, or for an alert.
static bool paused(void) {
  return s.started && !s.running;
}

static bool header_shown(void) {
  return !s.started || s_indicator || s.scroll_x || s.scroll_y || s.error[0] || s.off_course;
}

static void draw_header(GContext *ctx, GRect bounds) {
  if (!header_shown()) return;
  bool scrolled = s.scroll_x || s.scroll_y;
  GRect bar = GRect(0, 0, bounds.size.w, HEADER_H);
  bool gps_ok = s.last_fix && time(NULL) - s.last_fix <= GPS_STALE_S;
  const char *state = s.started && !s.running ? "PAUSED" : act()->name;
  if (s.error[0]) {
    graphics_context_set_fill_color(ctx, GColorRed);
    state = s.error;
  } else if (scrolled) {
    graphics_context_set_fill_color(ctx, GColorCobaltBlue);
    state = "MAP SCROLLED";
  } else if (s.off_course) {
    graphics_context_set_fill_color(ctx, GColorOrange);
    state = "OFF ROUTE";
  } else {
    graphics_context_set_fill_color(ctx, s.running ? GColorIslamicGreen : GColorBlack);
  }
  graphics_fill_rect(ctx, bar, 0, GCornerNone);
  graphics_context_set_text_color(ctx, GColorWhite);
  GFont font = fonts_get_system_font(FONT_KEY_GOTHIC_18_BOLD);
  graphics_draw_text(ctx, state, font, GRect(4, 0, bounds.size.w - 60, HEADER_H),
                     GTextOverflowModeTrailingEllipsis, GTextAlignmentLeft, NULL);
  if (workout()) return;  // no GPS in a workout
  graphics_draw_text(ctx, gps_ok ? "GPS" : "NO GPS", font,
                     GRect(bounds.size.w - 64, 0, 60, HEADER_H),
                     GTextOverflowModeTrailingEllipsis, GTextAlignmentRight, NULL);
}

static void draw_box(GContext *ctx, Stat stat, GRect box, GTextAlignment align, int label_w) {
  if (stat == STAT_NONE) return;
  draw_stat(ctx, stat, box, align, label_w);
}

// A screen counts when at least one of its fields is set.
static bool screen_used(int screen) {
  bool stats = stats_mode();
  const uint8_t *slots = stats ? act()->stat_slots[screen] : act()->map_slots[screen];
  for (int i = 0; i < (stats ? STAT_SLOTS : MAP_SLOTS); i++) {
    if (slots[i] != STAT_NONE) return true;
  }
  return false;
}

static bool showing_map(void) {
  return map_mode() && s.map_page;
}

// One dot per used screen down the right edge; the current one is filled.
static void draw_screen_dots(GContext *ctx, GRect bounds) {
  int used = 0;
  for (int i = 0; i < MAP_SCREENS; i++) used += screen_used(i);
  if (used < 2) return;
  int x = bounds.size.w - 8;
  int y = bounds.size.h / 2 - (used - 1) * 8;
  for (int i = 0; i < MAP_SCREENS; i++) {
    if (!screen_used(i)) continue;
    GPoint c = GPoint(x, y);
    graphics_context_set_fill_color(ctx, GColorWhite);
    graphics_fill_circle(ctx, c, 6);
    graphics_context_set_fill_color(ctx, i == s.screen ? GColorBlack : GColorWhite);
    graphics_fill_circle(ctx, c, 4);
    graphics_context_set_stroke_color(ctx, GColorBlack);
    graphics_draw_circle(ctx, c, 4);
    y += 16;
  }
}

static void draw_map(GContext *ctx, GRect bounds) {
  GPoint off = GPoint(s.shift.x + s.drag.x, s.shift.y + s.drag.y);
  if (s_has_image) {
    if (off.x || off.y) {
      graphics_context_set_fill_color(ctx, GColorLightGray);
      graphics_fill_rect(ctx, bounds, 0, GCornerNone);
    }
    graphics_draw_bitmap_in_rect(ctx, s_front, GRect(off.x, off.y, MAP_W, MAP_H));
  } else {
    graphics_context_set_fill_color(ctx, GColorLightGray);
    graphics_fill_rect(ctx, bounds, 0, GCornerNone);
    graphics_context_set_text_color(ctx, GColorBlack);
    graphics_draw_text(ctx, "Waiting for map", fonts_get_system_font(FONT_KEY_GOTHIC_18_BOLD),
                       GRect(0, bounds.size.h / 2 - 12, bounds.size.w, 24),
                       GTextOverflowModeTrailingEllipsis, GTextAlignmentCenter, NULL);
  }
  if (s.has_marker) {
    // The phone places the marker on the image it's sending, which already includes [shift].
    GPoint m = GPoint(s.marker.x + s.drag.x, s.marker.y + s.drag.y);
    graphics_context_set_fill_color(ctx, GColorRed);
    if (s.marker_dir >= 0) {
      gpath_rotate_to(s_arrow, DEG_TO_TRIGANGLE(s.marker_dir));
      gpath_move_to(s_arrow, m);
      gpath_draw_filled(ctx, s_arrow);
    }
    graphics_fill_circle(ctx, m, 6);
    graphics_context_set_stroke_color(ctx, GColorWhite);
    graphics_context_set_stroke_width(ctx, 2);
    graphics_draw_circle(ctx, m, 6);
    graphics_context_set_stroke_width(ctx, 1);
  }
  int w = bounds.size.w;
  int h = bounds.size.h;
  const uint8_t *slots = act()->map_slots[s.screen];
  if (s_settings.overlay == OVERLAY_BAR) {
    draw_box(ctx, slots[0], GRect(0, h - BOX_H, w / 2, BOX_H), GTextAlignmentCenter, w / 2);
    draw_box(ctx, slots[1], GRect(w / 2, h - BOX_H, w - w / 2, BOX_H), GTextAlignmentCenter, w - w / 2);
  } else if (s_settings.overlay == OVERLAY_CORNERS) {
    int top = header_shown() ? HEADER_H : 0;  // move up into the hidden header's space
    int half = w / 2 - CORNER_MARGIN;
    // The top centre field sits between the top corners' labels, above their values,
    // as a bare value like a status bar clock; the labels give it that room.
    Stat centre = slots[4];
    int label_w = centre == STAT_NONE ? half : w / 2 - CENTRE_W / 2 - CORNER_MARGIN;
    draw_box(ctx, slots[0], GRect(CORNER_MARGIN, top, half, BOX_H), GTextAlignmentLeft, label_w);
    draw_box(ctx, slots[1], GRect(w / 2, top, half, BOX_H), GTextAlignmentRight, label_w);
    draw_box(ctx, slots[2], GRect(CORNER_MARGIN, h - BOX_H, half, BOX_H), GTextAlignmentLeft, half);
    draw_box(ctx, slots[3], GRect(w / 2, h - BOX_H, half, BOX_H), GTextAlignmentRight, half);
    if (centre != STAT_NONE) {
      const char *label = "";
      char value[16];
      format_stat(centre, &label, value, sizeof(value));
      draw_text_lightened(ctx, value, fonts_get_system_font(FONT_KEY_GOTHIC_18_BOLD),
                          GRect(w / 2 - CENTRE_W / 2, top, CENTRE_W, 22), GTextAlignmentCenter);
    }
  }
  if (s_lock_timer) {
    // A padlock at the bottom centre, between the bottom fields; open, its shackle is
    // raised and swung right so one leg hangs free of the body.
    int x = w / 2 - 6;
    int y = h - 20;
    lighten(ctx, GRect(x - 3, y - 8, 24, 27));
    graphics_context_set_stroke_color(ctx, GColorBlack);
    graphics_context_set_stroke_width(ctx, 2);
    // The shackle is an arch: a half circle on two legs, the right one short and free when open.
    int sx = s.touch_locked ? x + 2 : x + 8;
    int top = s.touch_locked ? y : y - 5;
    graphics_draw_arc(ctx, GRect(sx, top, 9, 9), GOvalScaleModeFitCircle, DEG_TO_TRIGANGLE(-90), DEG_TO_TRIGANGLE(90));
    graphics_draw_line(ctx, GPoint(sx, top + 4), GPoint(sx, y + 7));
    graphics_draw_line(ctx, GPoint(sx + 8, top + 4), GPoint(sx + 8, s.touch_locked ? y + 7 : y + 1));
    graphics_context_set_fill_color(ctx, GColorBlack);
    graphics_fill_rect(ctx, GRect(x, y + 6, 12, 10), 1, GCornersAll);
    graphics_context_set_stroke_width(ctx, 1);
  }
  draw_header(ctx, bounds);
  if (s_indicator) draw_screen_dots(ctx, bounds);
}

static void draw_stats_page(GContext *ctx, GRect bounds, const uint8_t *slots) {
  graphics_context_set_fill_color(ctx, GColorWhite);
  graphics_fill_rect(ctx, bounds, 0, GCornerNone);
  draw_header(ctx, bounds);
  int rows = STAT_SLOTS / 2;
  int w = bounds.size.w / 2;
  int h = (bounds.size.h - HEADER_H) / rows;
  graphics_context_set_stroke_color(ctx, GColorLightGray);
  for (int i = 0; i < STAT_SLOTS; i++) {
    GRect box = GRect(i % 2 * w, HEADER_H + i / 2 * h, w, h);
    draw_stat(ctx, slots[i], box, GTextAlignmentCenter, box.size.w);
  }
  for (int r = 1; r < rows; r++) {
    graphics_draw_line(ctx, GPoint(0, HEADER_H + r * h), GPoint(bounds.size.w, HEADER_H + r * h));
  }
  graphics_draw_line(ctx, GPoint(w, HEADER_H), GPoint(w, bounds.size.h));
}

// Workout: heart rate on a zone arc, total time inside it, average and max below.
static void draw_workout(GContext *ctx, GRect bounds) {
  static const GColor8 ZONE_COLORS[] = {
    {GColorVividCeruleanARGB8}, {GColorIslamicGreenARGB8}, {GColorChromeYellowARGB8},
    {GColorOrangeARGB8}, {GColorRedARGB8},
  };
  int w = bounds.size.w;
  graphics_context_set_fill_color(ctx, GColorWhite);
  graphics_fill_rect(ctx, bounds, 0, GCornerNone);
  if (header_shown()) {
    draw_header(ctx, bounds);
  } else {
    char clock[8];
    time_t now = time(NULL);
    strftime(clock, sizeof(clock), clock_is_24h_style() ? "%H:%M" : "%l:%M", localtime(&now));
    graphics_context_set_text_color(ctx, GColorBlack);
    graphics_draw_text(ctx, clock, fonts_get_system_font(FONT_KEY_GOTHIC_18_BOLD), GRect(0, 0, w, HEADER_H),
                       GTextOverflowModeTrailingEllipsis, GTextAlignmentCenter, NULL);
    if (s.running) {
      graphics_context_set_fill_color(ctx, GColorRed);
      graphics_fill_circle(ctx, GPoint(w / 2 - 34, HEADER_H / 2 + 1), 4);
    }
  }

  // The arc spans zone 1's start to max HR over 270 degrees, open at the bottom; an equal part per zone.
  GPoint c = GPoint(w / 2, 112);
  int radius = 80;
  GRect ring = GRect(c.x - radius, c.y - radius, radius * 2, radius * 2);
  int32_t start = DEG_TO_TRIGANGLE(-135);
  int32_t span = DEG_TO_TRIGANGLE(270) / 5;
  graphics_context_set_stroke_width(ctx, 8);
  for (int z = 0; z < 5; z++) {
    graphics_context_set_stroke_color(ctx, ZONE_COLORS[z]);
    graphics_draw_arc(ctx, ring, GOvalScaleModeFitCircle, start + z * span + DEG_TO_TRIGANGLE(2),
                      start + (z + 1) * span - DEG_TO_TRIGANGLE(2));
  }
  graphics_context_set_stroke_width(ctx, 1);
  bool has_hr = s.hr > 0;
  int zone = hr_zone();
  if (has_hr) {
    // Placed within its zone's part of the arc by how far through the zone the heart rate is.
    int lo = s_settings.zones[zone - 1];
    int hi = zone < 5 ? s_settings.zones[zone] : s_settings.max_hr;
    int hr = s.hr < lo ? lo : s.hr > hi ? hi : s.hr;
    int32_t angle = start + (zone - 1) * span + (hi > lo ? span * (hr - lo) / (hi - lo) : 0);
    GPoint dot = GPoint(c.x + sin_lookup(angle) * radius / TRIG_MAX_RATIO,
                        c.y - cos_lookup(angle) * radius / TRIG_MAX_RATIO);
    graphics_context_set_fill_color(ctx, GColorWhite);
    graphics_fill_circle(ctx, dot, 8);
    graphics_context_set_stroke_color(ctx, GColorBlack);
    graphics_context_set_stroke_width(ctx, 2);
    graphics_draw_circle(ctx, dot, 8);
    graphics_context_set_stroke_width(ctx, 1);
  }

  char text[16];
  if (has_hr) {
    snprintf(text, sizeof(text), "ZONE %d", zone);
    graphics_context_set_text_color(ctx, ZONE_COLORS[zone - 1]);
    graphics_draw_text(ctx, text, fonts_get_system_font(FONT_KEY_GOTHIC_18_BOLD), GRect(0, 56, w, 22),
                       GTextOverflowModeTrailingEllipsis, GTextAlignmentCenter, NULL);
  }
  draw_heart(ctx, GPoint(c.x - 58, 100), 6);
  graphics_context_set_text_color(ctx, GColorBlack);
  format_int(text, sizeof(text), s.hr, has_hr);
  graphics_draw_text(ctx, text, fonts_get_system_font(has_hr ? FONT_KEY_LECO_42_NUMBERS : FONT_KEY_GOTHIC_28_BOLD),
                     GRect(c.x - 32, has_hr ? 76 : 84, 76, 48),
                     GTextOverflowModeTrailingEllipsis, GTextAlignmentCenter, NULL);
  graphics_draw_text(ctx, "HEART RATE", fonts_get_system_font(FONT_KEY_GOTHIC_14_BOLD), GRect(0, 124, w, 16),
                     GTextOverflowModeTrailingEllipsis, GTextAlignmentCenter, NULL);
  format_duration(text, sizeof(text), s.elapsed_s);
  graphics_draw_text(ctx, text, fonts_get_system_font(FONT_KEY_GOTHIC_28_BOLD), GRect(0, 138, w, 34),
                     GTextOverflowModeTrailingEllipsis, GTextAlignmentCenter, NULL);

  int y = bounds.size.h - 46;
  graphics_context_set_stroke_color(ctx, GColorLightGray);
  graphics_draw_line(ctx, GPoint(w / 2, y + 4), GPoint(w / 2, bounds.size.h - 4));
  graphics_context_set_text_color(ctx, GColorRed);
  GFont small = fonts_get_system_font(FONT_KEY_GOTHIC_14_BOLD);
  graphics_draw_text(ctx, "AVG BPM", small, GRect(0, y, w / 2, 16), GTextOverflowModeTrailingEllipsis,
                     GTextAlignmentCenter, NULL);
  graphics_draw_text(ctx, "MAX BPM", small, GRect(w / 2, y, w / 2, 16), GTextOverflowModeTrailingEllipsis,
                     GTextAlignmentCenter, NULL);
  graphics_context_set_text_color(ctx, GColorBlack);
  GFont big = fonts_get_system_font(FONT_KEY_GOTHIC_28_BOLD);
  format_int(text, sizeof(text), s.hr_count ? (int)(s.hr_sum / s.hr_count) : 0, s.hr_count > 0);
  graphics_draw_text(ctx, text, big, GRect(0, y + 12, w / 2, 34), GTextOverflowModeTrailingEllipsis,
                     GTextAlignmentCenter, NULL);
  format_int(text, sizeof(text), s.hr_max, s.hr_max > 0);
  graphics_draw_text(ctx, text, big, GRect(w / 2, y + 12, w / 2, 34), GTextOverflowModeTrailingEllipsis,
                     GTextAlignmentCenter, NULL);
}

// Room is left below the text for a QR code to the repo.
static void draw_install_notice(GContext *ctx, GRect bounds) {
  GRect box = GRect(10, HEADER_H + 10, bounds.size.w - 20, bounds.size.h - HEADER_H - 20);
  graphics_context_set_fill_color(ctx, GColorWhite);
  graphics_fill_rect(ctx, box, 6, GCornersAll);
  graphics_context_set_stroke_color(ctx, GColorBlack);
  graphics_draw_round_rect(ctx, box, 6);
  graphics_context_set_text_color(ctx, GColorBlack);
  graphics_draw_text(ctx, "Phone app needed", fonts_get_system_font(FONT_KEY_GOTHIC_24_BOLD),
                     GRect(box.origin.x + 6, box.origin.y + 8, box.size.w - 12, 30),
                     GTextOverflowModeWordWrap, GTextAlignmentCenter, NULL);
  graphics_draw_text(ctx, "Install Get After It on your phone.", fonts_get_system_font(FONT_KEY_GOTHIC_18),
                     GRect(box.origin.x + 6, box.origin.y + 40, box.size.w - 12, 44),
                     GTextOverflowModeWordWrap, GTextAlignmentCenter, NULL);
}

// Shown beside the Select button until the run starts: hold starts.
static void draw_start_hint(GContext *ctx, GRect bounds) {
  GRect tab = GRect(bounds.size.w - 70, bounds.size.h / 2 - 16, 70, 32);
  graphics_context_set_fill_color(ctx, GColorBlack);
  graphics_fill_rect(ctx, tab, 6, GCornersLeft);
  graphics_context_set_text_color(ctx, GColorWhite);
  graphics_draw_text(ctx, "HOLD", fonts_get_system_font(FONT_KEY_GOTHIC_18_BOLD),
                     GRect(tab.origin.x + 6, tab.origin.y + 4, 44, 22),
                     GTextOverflowModeTrailingEllipsis, GTextAlignmentLeft, NULL);
  graphics_context_set_fill_color(ctx, GColorWhite);
  gpath_move_to(s_play, GPoint(bounds.size.w - 14, bounds.size.h / 2));
  gpath_draw_filled(ctx, s_play);
}

// Full-screen while paused; each option sits beside its button: Up (stop), Select (map
// orientation, on map activities) and Down (resume), with the title above and time below.
static void draw_paused(GContext *ctx, GRect bounds) {
  int w = bounds.size.w - ACTION_BAR_W;
  int up_y = bounds.size.h / 4;
  int mid_y = bounds.size.h / 2;
  int down_y = bounds.size.h * 3 / 4;
  graphics_context_set_fill_color(ctx, GColorWhite);
  graphics_fill_rect(ctx, bounds, 0, GCornerNone);
  graphics_context_set_fill_color(ctx, GColorBlack);
  graphics_fill_rect(ctx, GRect(w, 0, ACTION_BAR_W, bounds.size.h), 0, GCornerNone);
  graphics_context_set_fill_color(ctx, GColorWhite);
  graphics_fill_rect(ctx, GRect(w + 8, up_y - 7, 14, 14), 0, GCornerNone);
  gpath_move_to(s_play, GPoint(w + ACTION_BAR_W / 2, down_y));
  gpath_draw_filled(ctx, s_play);
  graphics_context_set_text_color(ctx, GColorBlack);
  GFont label = fonts_get_system_font(FONT_KEY_GOTHIC_18_BOLD);
  graphics_draw_text(ctx, "Paused", fonts_get_system_font(FONT_KEY_GOTHIC_28_BOLD), GRect(0, 0, w, 34),
                     GTextOverflowModeTrailingEllipsis, GTextAlignmentCenter, NULL);
  graphics_draw_text(ctx, "Hold: stop & save", label, GRect(0, up_y - 12, w - 6, 22),
                     GTextOverflowModeTrailingEllipsis, GTextAlignmentRight, NULL);
  if (map_mode()) {
    graphics_fill_circle(ctx, GPoint(w + ACTION_BAR_W / 2, mid_y), 5);
    graphics_draw_text(ctx, s_settings.forwards_up ? "Map: forwards up" : "Map: north up", label,
                       GRect(0, mid_y - 12, w - 6, 22), GTextOverflowModeTrailingEllipsis, GTextAlignmentRight, NULL);
  }
  graphics_draw_text(ctx, "Resume", label, GRect(0, down_y - 12, w - 6, 22),
                     GTextOverflowModeTrailingEllipsis, GTextAlignmentRight, NULL);
  char elapsed[12];
  format_duration(elapsed, sizeof(elapsed), s.elapsed_s);
  graphics_draw_text(ctx, elapsed, fonts_get_system_font(FONT_KEY_GOTHIC_24), GRect(0, bounds.size.h - 34, w, 28),
                     GTextOverflowModeTrailingEllipsis, GTextAlignmentCenter, NULL);
}

static const Stat RUN_SUMMARY[] = {
  STAT_DIST, STAT_ELAPSED, STAT_MOVING, STAT_AVG_PACE, STAT_AVG_HR, STAT_MAX_HR, STAT_GAIN, STAT_LOSS,
};
static const Stat WORKOUT_SUMMARY[] = {STAT_ELAPSED, STAT_AVG_HR, STAT_MAX_HR};
static const Stat SKI_SUMMARY[] = {
  STAT_RUNS, STAT_VERT, STAT_DOWN_DIST, STAT_TOP_SPEED, STAT_ELAPSED, STAT_AVG_HR, STAT_MAX_HR,
};

static const Stat *summary_stats(int *count) {
  if (workout()) {
    *count = ARRAY_LENGTH(WORKOUT_SUMMARY);
    return WORKOUT_SUMMARY;
  }
  if (act()->kind == KIND_SKI) {
    *count = ARRAY_LENGTH(SKI_SUMMARY);
    return SKI_SUMMARY;
  }
  *count = ARRAY_LENGTH(RUN_SUMMARY);
  return RUN_SUMMARY;
}

static int summary_visible_rows(void) {
  return (layer_get_bounds(s_layer).size.h - HEADER_H) / SUMMARY_ROW_H;
}

static void draw_summary(GContext *ctx, GRect bounds) {
  graphics_context_set_fill_color(ctx, GColorWhite);
  graphics_fill_rect(ctx, bounds, 0, GCornerNone);
  graphics_context_set_fill_color(ctx, GColorBlack);
  graphics_fill_rect(ctx, GRect(0, 0, bounds.size.w, HEADER_H), 0, GCornerNone);
  graphics_context_set_text_color(ctx, GColorWhite);
  int count;
  const Stat *stats = summary_stats(&count);
  char title[32];
  snprintf(title, sizeof(title), "%s SUMMARY", act()->name);
  graphics_draw_text(ctx, title, fonts_get_system_font(FONT_KEY_GOTHIC_18_BOLD),
                     GRect(4, 0, bounds.size.w - 8, HEADER_H),
                     GTextOverflowModeTrailingEllipsis, GTextAlignmentLeft, NULL);
  graphics_context_set_text_color(ctx, GColorBlack);
  graphics_context_set_stroke_color(ctx, GColorLightGray);
  int rows = summary_visible_rows();
  for (int r = 0; r < rows && s.summary_top + r < count; r++) {
    const char *label = "";
    char value[16];
    format_stat(stats[s.summary_top + r], &label, value, sizeof(value));
    int y = HEADER_H + r * SUMMARY_ROW_H;
    graphics_draw_text(ctx, label, fonts_get_system_font(FONT_KEY_GOTHIC_18_BOLD),
                       GRect(6, y + 8, bounds.size.w / 2, 22),
                       GTextOverflowModeTrailingEllipsis, GTextAlignmentLeft, NULL);
    graphics_draw_text(ctx, value, fonts_get_system_font(FONT_KEY_GOTHIC_28_BOLD),
                       GRect(bounds.size.w / 2, y, bounds.size.w / 2 - 6, 34),
                       GTextOverflowModeTrailingEllipsis, GTextAlignmentRight, NULL);
    graphics_draw_line(ctx, GPoint(0, y + SUMMARY_ROW_H - 1), GPoint(bounds.size.w, y + SUMMARY_ROW_H - 1));
  }
}

static uint64_t now_ms(void) {
  time_t secs;
  uint16_t ms;
  time_ms(&secs, &ms);
  return (uint64_t)secs * 1000 + ms;
}

// Fills beside the held button; full means the hold has done its thing.
static void draw_hold_ring(GContext *ctx, GRect bounds) {
  int y = s_hold_button == BUTTON_ID_UP ? bounds.size.h / 4
        : s_hold_button == BUTTON_ID_DOWN ? bounds.size.h * 3 / 4
        : bounds.size.h / 2;
  GPoint c = GPoint(bounds.size.w - 18, y);
  uint64_t held = now_ms() - s_hold_start_ms;
  int32_t angle = held >= s_hold_ms ? TRIG_MAX_ANGLE : (int32_t)(TRIG_MAX_ANGLE * held / s_hold_ms);
  graphics_context_set_fill_color(ctx, GColorWhite);
  graphics_fill_circle(ctx, c, 14);
  GRect ring = GRect(c.x - 10, c.y - 10, 21, 21);
  graphics_context_set_stroke_width(ctx, 4);
  graphics_context_set_stroke_color(ctx, GColorLightGray);
  graphics_draw_arc(ctx, ring, GOvalScaleModeFitCircle, 0, TRIG_MAX_ANGLE);
  graphics_context_set_stroke_color(ctx, GColorBlack);
  graphics_draw_arc(ctx, ring, GOvalScaleModeFitCircle, 0, angle);
  graphics_context_set_stroke_width(ctx, 1);
}

// The first screen: the activities the phone puts on the watch, one per row.
static void draw_picker(GContext *ctx, GRect bounds) {
  graphics_context_set_fill_color(ctx, GColorWhite);
  graphics_fill_rect(ctx, bounds, 0, GCornerNone);
  graphics_context_set_fill_color(ctx, GColorBlack);
  graphics_fill_rect(ctx, GRect(0, 0, bounds.size.w, HEADER_H), 0, GCornerNone);
  graphics_context_set_text_color(ctx, GColorWhite);
  graphics_draw_text(ctx, "CHOOSE ACTIVITY", fonts_get_system_font(FONT_KEY_GOTHIC_18_BOLD),
                     GRect(4, 0, bounds.size.w - 8, HEADER_H),
                     GTextOverflowModeTrailingEllipsis, GTextAlignmentLeft, NULL);
  // Rows no taller than a sixth of the screen, so a short list doesn't sprawl.
  int row_h = (bounds.size.h - HEADER_H) / (s_settings.act_count > 6 ? s_settings.act_count : 6);
  int y = HEADER_H;
  for (int m = 0; m < s_settings.act_count; m++) {
    bool picked = m == s.pick;
    if (picked) {
      graphics_context_set_fill_color(ctx, GColorIslamicGreen);
      graphics_fill_rect(ctx, GRect(0, y, bounds.size.w, row_h), 0, GCornerNone);
    }
    graphics_context_set_text_color(ctx, picked ? GColorWhite : GColorBlack);
    graphics_draw_text(ctx, s_acts[m].name, fonts_get_system_font(FONT_KEY_GOTHIC_24_BOLD),
                       GRect(10, y + (row_h - 30) / 2, bounds.size.w - 20, 30),
                       GTextOverflowModeTrailingEllipsis, GTextAlignmentLeft, NULL);
    y += row_h;
  }
}

static void layer_update(Layer *layer, GContext *ctx) {
  GRect bounds = layer_get_bounds(layer);
  if (s.picking) {
    draw_picker(ctx, bounds);
    if (s_companion_missing) draw_install_notice(ctx, bounds);
    return;
  }
  if (s.summary) {
    draw_summary(ctx, bounds);
    return;
  }
  if (paused()) {
    draw_paused(ctx, bounds);
    if (s_hold_button != NUM_BUTTONS && now_ms() - s_hold_start_ms >= HOLD_SHOW_MS) draw_hold_ring(ctx, bounds);
    return;
  }
  if (showing_map()) {
    draw_map(ctx, bounds);
  } else if (stats_mode()) {
    draw_stats_page(ctx, bounds, act()->stat_slots[s.screen]);
    if (s_indicator) draw_screen_dots(ctx, bounds);
  } else if (workout()) {
    draw_workout(ctx, bounds);
  } else {
    draw_stats_page(ctx, bounds, act()->stat_slots[0]);
  }
  if (!s.started) draw_start_hint(ctx, bounds);
  if (s_companion_missing) draw_install_notice(ctx, bounds);
  if (s_hold_button != NUM_BUTTONS && now_ms() - s_hold_start_ms >= HOLD_SHOW_MS) draw_hold_ring(ctx, bounds);
}

static void send_state(uint32_t cmd);

static void send_watch_hr(void) {
  DictionaryIterator *out;
  if (app_message_outbox_begin(&out) != APP_MSG_OK) return;  // busy with another message; the next one carries on
  dict_write_uint16(out, WATCH_HR_KEY, s.hr);
  app_message_outbox_send();
}

static void tick_handler(struct tm *tick_time, TimeUnits units_changed) {
  time_t quiet = time(NULL) - s_companion_at;
  if (quiet >= COMPANION_PING_S && quiet % COMPANION_PING_S == 0) send_state(0);
  s.steps[s.steps_i] = (int)health_service_sum_today(HealthMetricStepCount);
  s.steps_i = (s.steps_i + 1) % CADENCE_WINDOW_S;
  // A recent chest-strap reading wins over the wrist sensor, which then drops
  // back to its normal background rate to save battery.
  bool strap = time(NULL) - s.strap_hr_at <= STRAP_HR_FRESH_S;
  if (strap != s_strap_hr) {
    s_strap_hr = strap;
    health_service_set_heart_rate_sample_period(strap ? 0 : 1);
  }
  s.hr = strap ? s.strap_hr : (int)health_service_peek_current_value(HealthMetricHeartRateBPM);
  // The phone records heart rate; without a strap it only has the wrist's.
  if (s.running && !strap && s.hr > 0 && time(NULL) % WATCH_HR_S == 0) send_watch_hr();
  if (s.running) {
    s.elapsed_s++;
    if (s.hr > s.hr_max) s.hr_max = s.hr;
    if (s.hr > 0) {
      s.hr_sum += s.hr;
      s.hr_count++;
    }
    // A mile or km means nothing on a ski day, half of it on lifts, or on a route followed for laps.
    if (act()->kind != KIND_SKI && !lapped() && s.dist_m - s.lap_start_m >= unit_m()) {
      s.lap_start_s = s.elapsed_s;
      s.lap_start_m += unit_m();
      vibes_short_pulse();
    }
  }
  layer_mark_dirty(s_layer);
}

// cmd is CMD_START_KEY, CMD_STOP_KEY, HELLO_KEY or 0 for none.
static void send_state(uint32_t cmd) {
  DictionaryIterator *out;
  AppMessageResult result = app_message_outbox_begin(&out);
  if (result != APP_MSG_OK) {
    APP_LOG(APP_LOG_LEVEL_ERROR, "outbox_begin failed: %d", (int)result);
    return;
  }
  dict_write_int32(out, ZOOM_KEY, s.zoom);
  dict_write_int32(out, SCROLL_X_KEY, s.scroll_x);
  dict_write_int32(out, SCROLL_Y_KEY, s.scroll_y);
  // Every message after the pick carries the activity: the one sent on picking can be
  // dropped while the launch hello is still in flight, and the start must not lose it.
  if (!s.picking) dict_write_uint8(out, MODE_KEY, s_settings.mode);
  if (cmd) dict_write_uint8(out, cmd, 1);
  if (s.started) dict_write_uint8(out, PAUSED_KEY, !s.running);
  app_message_outbox_send();
}

static void hide_indicator(void *context) {
  s_indicator = false;
  s_indicator_timer = NULL;
  layer_mark_dirty(s_layer);
}

static void show_indicator(void) {
  s_indicator = true;
  if (s_indicator_timer) {
    app_timer_reschedule(s_indicator_timer, INDICATOR_MS);
  } else {
    s_indicator_timer = app_timer_register(INDICATOR_MS, hide_indicator, NULL);
  }
  layer_mark_dirty(s_layer);
}

// The companion records every activity.
static void start_run(void) {
  s.started = true;
  s.running = true;
  show_indicator();
  vibes_short_pulse();
  send_state(CMD_START_KEY);
  layer_mark_dirty(s_layer);
}

// Ends the run on the watch; the caller decides whether the companion needs telling.
static void end_run(void) {
  s.started = false;
  s.running = false;
  s.summary = true;
  vibes_double_pulse();
  layer_mark_dirty(s_layer);
}

static void stop_run(void) {
  end_run();
  send_state(CMD_STOP_KEY);
}

// Picks the highlighted activity on the first screen; the companion keeps the choice.
static void choose_activity(void) {
  s.picking = false;
  s_settings.mode = s.pick;
  persist_write_data(SETTINGS_KEY, &s_settings, sizeof(s_settings));
  s.screen = 0;
  s.map_page = true;
  send_state(0);
}

// Moves the first screen's highlight to the next activity, wrapping round.
static void move_pick(int step) {
  s.pick = (s.pick + step + s_settings.act_count) % s_settings.act_count;
}

// Pauses or resumes; the companion stops recording while paused.
static void set_running(bool running) {
  s.running = running;
  if (running) {
    show_indicator();
    vibes_short_pulse();
  } else {
    vibes_double_pulse();
  }
  send_state(0);
  layer_mark_dirty(s_layer);
}

static void select_long_handler(ClickRecognizerRef recognizer, void *context) {
  if (s.picking || paused() || s.summary) return;
  if (!s.started) {
    start_run();
    return;
  }
  set_running(false);
}

// Flips the map between north up and forwards up; the phone redraws with it on the next fix.
static void flip_orientation(void) {
  s_settings.forwards_up = !s_settings.forwards_up;
  persist_write_data(SETTINGS_KEY, &s_settings, sizeof(s_settings));
  layer_mark_dirty(s_layer);
  DictionaryIterator *out;
  AppMessageResult result = app_message_outbox_begin(&out);
  if (result != APP_MSG_OK) {
    APP_LOG(APP_LOG_LEVEL_ERROR, "outbox_begin failed: %d", (int)result);
    return;
  }
  dict_write_uint8(out, FORWARDS_UP_KEY, s_settings.forwards_up);
  app_message_outbox_send();
}

static void select_handler(ClickRecognizerRef recognizer, void *context) {
  if (paused() && map_mode()) {
    flip_orientation();
    return;
  }
  if (paused() || s.summary) return;
  if (s.picking) {
    choose_activity();
  } else if (map_mode()) {
    s.map_page = !s.map_page;
  }
  layer_mark_dirty(s_layer);
}

// Back goes from the ready screen to the activity list and from there exits; during a
// run it recentres a scrolled map, never ending or resuming one.
static void back_handler(ClickRecognizerRef recognizer, void *context) {
  // The summary's totals aren't reset for another activity, so it quits too.
  if (s.picking || s.summary) {
    window_stack_pop(true);
    return;
  }
  if (paused()) return;
  if (s.scroll_x || s.scroll_y) {
    // Back to the runner's position.
    s.scroll_x = 0;
    s.scroll_y = 0;
    send_state(0);
    layer_mark_dirty(s_layer);
  } else if (!s.started) {
    s.picking = true;
    s.pick = s_settings.mode;
    layer_mark_dirty(s_layer);
  }
}

static void hide_lock(void *context) {
  s_lock_timer = NULL;
  layer_mark_dirty(s_layer);
}

static void back_double_handler(ClickRecognizerRef recognizer, void *context) {
  if (!s.started || paused() || !showing_map()) return;
  s.touch_locked = !s.touch_locked;
  vibes_short_pulse();
  if (s_lock_timer) app_timer_cancel(s_lock_timer);
  s_lock_timer = app_timer_register(LOCK_SHOWN_MS, hide_lock, NULL);
  layer_mark_dirty(s_layer);
}

static void zoom_handler(ClickRecognizerRef recognizer, void *context) {
  if (s.picking || s.summary || paused() || !showing_map()) return;
  int zoom = s.zoom + (click_recognizer_get_button_id(recognizer) == BUTTON_ID_UP ? 1 : -1);
  if (zoom < ZOOM_MIN || zoom > ZOOM_MAX) return;
  // Keep the scrolled-to spot: each zoom level doubles pixel distances.
  if (zoom > s.zoom) {
    s.scroll_x *= 2;
    s.scroll_y *= 2;
  } else {
    s.scroll_x /= 2;
    s.scroll_y /= 2;
  }
  s.zoom = zoom;
  send_state(0);
}

// Steps to the next screen that has at least one field, so unused screens are skipped.
static void screen_handler(ClickRecognizerRef recognizer, void *context) {
  bool up = click_recognizer_get_button_id(recognizer) == BUTTON_ID_UP;
  if (s.picking) {
    move_pick(up ? -1 : 1);
    layer_mark_dirty(s_layer);
    return;
  }
  if (s.summary) {
    int count;
    summary_stats(&count);
    int top = s.summary_top + (up ? -1 : 1);
    if (top < 0 || top > count - summary_visible_rows()) return;
    s.summary_top = top;
    layer_mark_dirty(s_layer);
    return;
  }
  if (paused()) {
    // Up stops only when held (see hold_down), so a bump can't end the run.
    if (!up) set_running(true);
    return;
  }
  if (!showing_map() && !stats_mode()) return;
  int step = up ? MAP_SCREENS - 1 : 1;
  int screen = s.screen;
  for (int tries = 0; tries < MAP_SCREENS; tries++) {
    screen = (screen + step) % MAP_SCREENS;
    if (screen_used(screen)) {
      s.screen = screen;
      show_indicator();
      return;
    }
  }
}

static void hold_tick(void *context) {
  bool done = now_ms() - s_hold_start_ms >= s_hold_ms;
  s_hold_timer = done ? NULL : app_timer_register(40, hold_tick, NULL);
  if (done && paused() && s_hold_button == BUTTON_ID_UP) {
    s_hold_button = NUM_BUTTONS;
    stop_run();
  }
  layer_mark_dirty(s_layer);
}

// Raw press/release run alongside the click handlers and drive the ring; the
// paused screen's long Up hold (stop and save) is timed here too.
static void hold_down(ClickRecognizerRef recognizer, void *context) {
  // Up/Down holds only zoom the map, and the only hold while paused is stop and save.
  ButtonId button = click_recognizer_get_button_id(recognizer);
  bool stop_hold = paused() && button == BUTTON_ID_UP;
  if (!stop_hold && (s.picking || s.summary || paused() || (button != BUTTON_ID_SELECT && !showing_map()))) return;
  s_hold_ms = stop_hold ? STOP_HOLD_MS : HOLD_MS;
  s_hold_button = button;
  s_hold_start_ms = now_ms();
  if (!s_hold_timer) s_hold_timer = app_timer_register(40, hold_tick, NULL);
}

static void hold_up(ClickRecognizerRef recognizer, void *context) {
  s_hold_button = NUM_BUTTONS;
  if (s_hold_timer) {
    app_timer_cancel(s_hold_timer);
    s_hold_timer = NULL;
  }
  layer_mark_dirty(s_layer);
}

static void click_config(void *context) {
  window_single_click_subscribe(BUTTON_ID_SELECT, select_handler);
  window_long_click_subscribe(BUTTON_ID_SELECT, HOLD_MS, select_long_handler, NULL);
  window_single_click_subscribe(BUTTON_ID_BACK, back_handler);
  window_multi_click_subscribe(BUTTON_ID_BACK, 2, 2, 0, true, back_double_handler);
  window_single_click_subscribe(BUTTON_ID_UP, screen_handler);
  window_single_click_subscribe(BUTTON_ID_DOWN, screen_handler);
  window_long_click_subscribe(BUTTON_ID_UP, HOLD_MS, zoom_handler, NULL);
  window_long_click_subscribe(BUTTON_ID_DOWN, HOLD_MS, zoom_handler, NULL);
  window_raw_click_subscribe(BUTTON_ID_SELECT, hold_down, hold_up, NULL);
  window_raw_click_subscribe(BUTTON_ID_UP, hold_down, hold_up, NULL);
  window_raw_click_subscribe(BUTTON_ID_DOWN, hold_down, hold_up, NULL);
}

static void receive_chunk(int32_t offset, const uint8_t *data, uint16_t len) {
  if (offset < 0 || offset + len > MAP_W * MAP_H) {
    APP_LOG(APP_LOG_LEVEL_ERROR, "image chunk out of range: %ld+%u", (long)offset, len);
    return;
  }
  uint8_t *pixels = gbitmap_get_data(s_back);
  uint16_t stride = gbitmap_get_bytes_per_row(s_back);
  for (uint16_t i = 0; i < len; i++) {
    int32_t p = offset + i;
    pixels[p / MAP_W * stride + p % MAP_W] = data[i];
  }
  if (offset + len == MAP_W * MAP_H) {
    GBitmap *shown = s_front;
    s_front = s_back;
    s_back = shown;
    s_has_image = true;
    s.shift = GPoint(0, 0);  // the new image is drawn around the scrolled centre
  }
}

// Copies the activity records into [into]; their count, or 0 if the array isn't 1 to MAX_ACTIVITIES valid ones.
static int read_activities(DictionaryIterator *iter, Activity *into) {
  Tuple *t = dict_find(iter, SET_ACTIVITIES_KEY);
  int count = t->length / sizeof(Activity);
  if (t->length % sizeof(Activity) || count < 1 || count > MAX_ACTIVITIES) return 0;
  memcpy(into, t->value->data, t->length);
  for (int i = 0; i < count; i++) {
    const uint8_t *slots = &into[i].map_slots[0][0];
    if (into[i].name[sizeof(into[i].name) - 1] || into[i].kind > KIND_SKI) return 0;
    for (size_t j = 0; j < sizeof(into[i].map_slots) + sizeof(into[i].stat_slots); j++) {
      if (slots[j] >= STAT_COUNT) return 0;
    }
  }
  return count;
}

// Copies the 5 zone starts; false unless they rise and stay below [max_hr].
static bool read_zones(DictionaryIterator *iter, int32_t max_hr, uint8_t *into) {
  Tuple *t = dict_find(iter, SET_ZONES_KEY);
  if (t->length != 5) return false;
  const uint8_t *data = t->value->data;
  for (int i = 0; i < 5; i++) {
    into[i] = data[i];
    if ((i > 0 && into[i] <= into[i - 1]) || into[i] >= max_hr) return false;
  }
  return true;
}

static void apply_settings(DictionaryIterator *iter) {
  int32_t mode = dict_find(iter, SET_MODE_KEY)->value->int32;
  int32_t max_hr = dict_find(iter, SET_MAX_HR_KEY)->value->int32;
  int32_t overlay = dict_find(iter, SET_OVERLAY_KEY)->value->int32;
  static Activity acts[MAX_ACTIVITIES];  // static: too big for the app's small stack
  int count = read_activities(iter, acts);
  Settings next = {
    .miles = dict_find(iter, SET_MILES_KEY)->value->int32,
    .backlight = dict_find(iter, SET_BACKLIGHT_KEY)->value->int32,
    .max_hr = max_hr,
    .overlay = overlay,
    .mode = mode,
    .act_count = count,
    .forwards_up = dict_find(iter, SET_FORWARDS_UP_KEY)->value->int32,
  };
  bool ok = count > 0 && mode >= 0 && mode < count &&
            overlay >= 0 && overlay <= OVERLAY_CORNERS && max_hr >= 100 && max_hr <= 250 &&
            read_zones(iter, max_hr, next.zones);
  if (!ok) {
    APP_LOG(APP_LOG_LEVEL_ERROR, "invalid settings message");
    strncpy(s.error, "Invalid settings", sizeof(s.error) - 1);
    return;
  }
  if (s.started) {
    // The activity can't change under one in progress.
    next.mode = s_settings.mode;
    next.act_count = s_settings.act_count;
  } else {
    memcpy(s_acts, acts, count * sizeof(Activity));
    for (int i = 0; i < count; i++) persist_write_data(ACTIVITY_KEY + i, &s_acts[i], sizeof(Activity));
  }
  s_settings = next;
  // Kept so the layout and units are right before the phone sends them again.
  persist_write_data(SETTINGS_KEY, &s_settings, sizeof(s_settings));
  light_enable(s_settings.backlight);
  s.screen = 0;
  if (!s.started) s.map_page = true;
  if (s.picking) s.pick = s_settings.mode;
}

static void companion_check(void *context) {
  s_companion_missing = !s_companion_seen;
  layer_mark_dirty(s_layer);
}

static void inbox_received(DictionaryIterator *iter, void *context) {
  // Only the companion sends to the watch.
  s_companion_seen = true;
  s_companion_missing = false;
  s_companion_at = time(NULL);
  // The phone has reset its track, so later stats would overwrite the stopped run's.
  if (s.summary) return;
  Tuple *t;
  if (dict_find(iter, SET_MILES_KEY)) apply_settings(iter);
  // Run started or stopped from the phone app.
  if (dict_find(iter, CO_RUN_STARTED) && !s.started) {
    s.picking = false;
    s.started = true;
    s.running = true;
    show_indicator();
    vibes_short_pulse();
  }
  if (dict_find(iter, CO_RUN_STOPPED) && s.started) {
    end_run();
    return;
  }
  // Run totals from the companion. Pace is absent while stopped.
  if ((t = dict_find(iter, CO_DIST))) {
    s.dist_m = t->value->uint32;
    Tuple *pace = dict_find(iter, CO_PACE);
    s.pace_s_km = pace ? pace->value->uint16 : 0;
    // Shown rounded to 5 s, and only moved once the pace is 5 s away from what's
    // shown, so a pace sitting on a rounding boundary doesn't flicker.
    int32_t per_unit = s.pace_s_km * unit_m() / 1000;
    if (s.pace_s_km <= 0 || per_unit >= 3600) {
      s.pace_shown = 0;
    } else if (!s.pace_shown || (per_unit > s.pace_shown ? per_unit - s.pace_shown : s.pace_shown - per_unit) >= 5) {
      s.pace_shown = (per_unit + 2) / 5 * 5;
    }
    s.gain_m = dict_find(iter, CO_GAIN)->value->uint32;
    s.loss_m = dict_find(iter, CO_LOSS)->value->uint32;
    s.ski_runs = dict_find(iter, CO_SKI_RUNS)->value->uint32;
    s.ski_down_m = dict_find(iter, CO_SKI_DOWN)->value->uint32;
    s.ski_vert_m = dict_find(iter, CO_SKI_VERT)->value->uint32;
    s.ski_top_cms = dict_find(iter, CO_SKI_TOP)->value->uint16;
    s.ski_state = dict_find(iter, CO_SKI_STATE)->value->uint8;
  }
  if ((t = dict_find(iter, CO_MOVING))) s.moving_s = t->value->uint32;
  if ((t = dict_find(iter, CO_HR))) {
    s.strap_hr = t->value->uint16;
    s.strap_hr_at = time(NULL);
  }
  if (dict_find(iter, CO_FIX)) {
    Tuple *elev = dict_find(iter, CO_ELEV);
    s.has_elev = elev != NULL;
    if (elev) s.elev_m = elev->value->int32;
    s.last_fix = time(NULL);
    s.error[0] = '\0';
  }
  if ((t = dict_find(iter, CO_REMAIN))) {
    Tuple *lap = dict_find(iter, CO_ROUTE_LAP);
    s.has_course = lap != NULL;
    s.remain_m = t->value->int32;
    if (lap) {
      int32_t next = lap->value->uint16;
      s.route_laps = dict_find(iter, CO_ROUTE_LAPS)->value->uint16;
      s.lap_remain_m = dict_find(iter, CO_LAP_REMAIN)->value->int32;
      // A new lap of the route is the watch's lap too.
      if (s.running && lapped() && s.route_lap > 0 && next > s.route_lap) {
        s.lap_start_s = s.elapsed_s;
        s.lap_start_m = s.dist_m;
        vibes_double_pulse();
      }
      s.route_lap = next;
    }
    bool off = dict_find(iter, CO_OFF_COURSE)->value->uint8;
    if (off && !s.off_course && s.running) vibes_long_pulse();
    s.off_course = off;
  }
  if ((t = dict_find(iter, CO_IMG_DATA))) {
    receive_chunk(dict_find(iter, CO_IMG_OFFSET)->value->int32, t->value->data, t->length);
  }
  if ((t = dict_find(iter, CO_MARKER_X))) {
    s.has_marker = true;
    s.marker = GPoint(t->value->int32, dict_find(iter, CO_MARKER_Y)->value->int32);
    s.marker_dir = dict_find(iter, CO_MARKER_DIR)->value->int32;
  }
  if ((t = dict_find(iter, CO_ERROR))) {
    strncpy(s.error, t->value->cstring, sizeof(s.error) - 1);
  }
  layer_mark_dirty(s_layer);
}

static void inbox_dropped(AppMessageResult reason, void *context) {
  APP_LOG(APP_LOG_LEVEL_ERROR, "inbox dropped: %d", (int)reason);
}

// Dragging the map moves the shown image under the finger; on lift the phone
// redraws around the new centre.
static void touch_handler(const TouchEvent *event, void *context) {
  if (s.picking || !showing_map() || s.summary || paused() || s.touch_locked) return;
  static GPoint start;
  switch (event->type) {
    case TouchEvent_Touchdown:
      start = GPoint(event->x, event->y);
      s.dragging = false;
      return;
    case TouchEvent_PositionUpdate: {
      int dx = event->x - start.x;
      int dy = event->y - start.y;
      if (!s.dragging && (dx < 0 ? -dx : dx) + (dy < 0 ? -dy : dy) < DRAG_MIN_PX) return;
      s.dragging = true;
      s.drag = GPoint(dx, dy);
      layer_mark_dirty(s_layer);
      return;
    }
    case TouchEvent_Liftoff:
      if (!s.dragging) return;
      // Dragging the map right moves the view's centre left.
      s.scroll_x -= s.drag.x;
      s.scroll_y -= s.drag.y;
      s.shift = GPoint(s.shift.x + s.drag.x, s.shift.y + s.drag.y);
      s.drag = GPoint(0, 0);
      s.dragging = false;
      send_state(0);
      layer_mark_dirty(s_layer);
      return;
  }
}

static void window_load(Window *window) {
  Layer *root = window_get_root_layer(window);
  s_layer = layer_create(layer_get_bounds(root));
  layer_set_update_proc(s_layer, layer_update);
  layer_add_child(root, s_layer);
  if (touch_service_is_enabled()) touch_service_subscribe(touch_handler, NULL);
}

static void window_unload(Window *window) {
  if (touch_service_is_enabled()) touch_service_unsubscribe();
  layer_destroy(s_layer);
}

static void load_run(void) {
  if (!persist_exists(RUN_KEY)) return;
  RunSave r;
  persist_read_data(RUN_KEY, &r, sizeof(r));
  s.started = true;
  s.running = r.running;
  s.elapsed_s = r.elapsed_s + (r.running ? time(NULL) - r.saved_at : 0);
  s.dist_m = r.dist_m;
  s.moving_s = r.moving_s;
  s.gain_m = r.gain_m;
  s.loss_m = r.loss_m;
  s.hr_max = r.hr_max;
  s.hr_sum = r.hr_sum;
  s.hr_count = r.hr_count;
  s.lap_start_s = r.lap_start_s;
  s.lap_start_m = r.lap_start_m;
}

static void save_run(void) {
  if (!s.started) {
    persist_delete(RUN_KEY);
    return;
  }
  RunSave r = {
    .running = s.running,
    .elapsed_s = s.elapsed_s,
    .dist_m = s.dist_m,
    .moving_s = s.moving_s,
    .gain_m = s.gain_m,
    .loss_m = s.loss_m,
    .hr_max = s.hr_max,
    .hr_sum = s.hr_sum,
    .hr_count = s.hr_count,
    .lap_start_s = s.lap_start_s,
    .lap_start_m = s.lap_start_m,
    .saved_at = time(NULL),
  };
  persist_write_data(RUN_KEY, &r, sizeof(r));
}

int main(void) {
  load_run();
  if (persist_exists(SETTINGS_KEY)) {
    persist_read_data(SETTINGS_KEY, &s_settings, sizeof(s_settings));
    for (int i = 0; i < s_settings.act_count; i++) persist_read_data(ACTIVITY_KEY + i, &s_acts[i], sizeof(Activity));
    light_enable(s_settings.backlight);
  }
  s.map_page = true;
  s.zoom = 16;
  s.touch_locked = true;
  // Open on the activity list unless an activity is already under way.
  s.picking = !s.started;
  s.pick = s_settings.mode;
  s_front = gbitmap_create_blank(GSize(MAP_W, MAP_H), GBitmapFormat8Bit);
  s_back = gbitmap_create_blank(GSize(MAP_W, MAP_H), GBitmapFormat8Bit);
  s_arrow = gpath_create(&ARROW_INFO);
  s_play = gpath_create(&PLAY_INFO);
  int steps = (int)health_service_sum_today(HealthMetricStepCount);
  for (int i = 0; i < CADENCE_WINDOW_S; i++) s.steps[i] = steps;

  s_window = window_create();
  window_set_click_config_provider(s_window, click_config);
  window_set_window_handlers(s_window, (WindowHandlers){
    .load = window_load,
    .unload = window_unload,
  });
  window_stack_push(s_window, true);

  app_message_register_inbox_received(inbox_received);
  app_message_register_inbox_dropped(inbox_dropped);
  app_message_open(app_message_inbox_size_maximum(), 64);
  // The companion's sync on app open arrives before the inbox is open and is
  // rejected, so ask for it again now.
  send_state(HELLO_KEY);
  app_timer_register(COMPANION_WAIT_MS, companion_check, NULL);
  tick_timer_service_subscribe(SECOND_UNIT, tick_handler);
  health_service_set_heart_rate_sample_period(1);

  app_event_loop();
  light_enable(false);
  save_run();

  health_service_set_heart_rate_sample_period(0);
  window_destroy(s_window);
  gpath_destroy(s_arrow);
  gpath_destroy(s_play);
  gbitmap_destroy(s_back);
  gbitmap_destroy(s_front);
}

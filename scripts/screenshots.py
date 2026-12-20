"""README screenshots, retaken from scratch: `make screenshots`, or only some with
`make screenshots SHOTS="phone-start phone-history"` (the names in PHONE, without .png).

Seeds the app with made-up but plausible data (runs around the Central Park Reservoir from
mid-September to the day it runs, a ski day at Arapahoe Basin, the reservoir route) and drives the dev shell's test phone
(run-test-emulator). Map and elevation downloads are cached in ~/.cache/getafterit-screenshots.
"""
import heapq, io, json, math, os, random, re, subprocess, sys, tarfile, time, urllib.error, urllib.parse, urllib.request
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta, timezone
from zoneinfo import ZoneInfo

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "docs", "screenshots")
CACHE = os.path.expanduser("~/.cache/getafterit-screenshots")
PHONE = ["phone-start", "phone-settings-general", "phone-settings-zones", "phone-settings-strap", "phone-settings-activities",
         "phone-activity-settings", "phone-settings-map", "phone-settings-offline", "phone-settings-backup", "phone-history", "phone-activity", "phone-stats", "phone-ski-history",
         "phone-ski-activity", "phone-ski-runs", "phone-ski-recording", "phone-recording"]
CHOSEN = set(PHONE)  # main narrows it to the names asked for


def wanted(*names):
    return any(n.removesuffix(".png") in CHOSEN for n in names)
APK = os.path.join(ROOT, "app/build/outputs/apk/debug/app-debug.apk")
PKG = "org.luckyobserver.getafterit.debug"
SERIAL = "emulator-5554"
ADB = [os.path.join(os.environ["ANDROID_HOME"], "platform-tools", "adb"), "-s", SERIAL]
USER_AGENT = "GetAfterIt/0.1 (Pebble watch activity tracker)"
NY, DEN = ZoneInfo("America/New_York"), ZoneInfo("America/Denver")
YEAR = 2026

random.seed(7)
os.makedirs(CACHE, exist_ok=True)


# ---- Data ----

def dist(a, b):
    return math.hypot((a[0] - b[0]) * 111195, (a[1] - b[1]) * 111195 * math.cos(math.radians(a[0])))


def fetch(url, data=None):
    req = urllib.request.Request(url, data=data, headers={"User-Agent": USER_AGENT})
    while True:
        try:
            return urllib.request.urlopen(req).read()
        except urllib.error.HTTPError as e:
            if e.code not in (429, 502, 503, 504):
                raise RuntimeError(f"{url}: {e}") from e
            time.sleep(20)  # Open-Meteo's per-minute limit, Overpass under load


def cached(name, get):
    path = os.path.join(CACHE, name)
    if not os.path.exists(path):
        data = get()
        os.makedirs(os.path.dirname(path), exist_ok=True)
        open(path, "wb").write(data)
    return open(path, "rb").read()


def overpass(name, query):
    q = urllib.parse.urlencode({"data": "[out:json][timeout:60];" + query}).encode()
    return json.loads(cached(name, lambda: fetch("https://overpass-api.de/api/interpreter", q)))["elements"]


ELE_FILE = os.path.join(CACHE, "ele.json")
ele = {tuple(map(float, k.split(","))): v for k, v in json.load(open(ELE_FILE)).items()} if os.path.exists(ELE_FILE) else {}


def elevations(points):
    todo = [p for p in points if p not in ele]
    for i in range(0, len(todo), 100):
        chunk = todo[i:i + 100]
        q = urllib.parse.urlencode({"latitude": ",".join(f"{p[0]:.6f}" for p in chunk),
                                    "longitude": ",".join(f"{p[1]:.6f}" for p in chunk)})
        ele.update(zip(chunk, json.loads(fetch("https://api.open-meteo.com/v1/elevation?" + q))["elevation"]))
        json.dump({f"{p[0]},{p[1]}": v for p, v in ele.items()}, open(ELE_FILE, "w"))
        time.sleep(2)


def jitter(lat, lon, m=1.5):
    return lat + random.gauss(0, m) / 111195, lon + random.gauss(0, m) / (111195 * math.cos(math.radians(lat)))


def gpx(name, activity, points):
    """points: (epoch s, lat, lon, ele, speed or None, hr) a second, as RunRecorder.toGpx writes them."""
    rows = []
    for t, lat, lon, e, v, hr in points:
        stamp = datetime.fromtimestamp(t, timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
        rows.append(f'<trkpt lat="{lat:.7f}" lon="{lon:.7f}"><ele>{e:.1f}</ele><time>{stamp}</time><extensions>'
                    f"<gpxtpx:TrackPointExtension><gpxtpx:hr>{hr}</gpxtpx:hr><gpxtpx:speed>{v or 0:.2f}</gpxtpx:speed>"
                    "</gpxtpx:TrackPointExtension></extensions></trkpt>")
    return ('<?xml version="1.0" encoding="UTF-8"?>\n<gpx version="1.1" creator="Get After It" '
            'xmlns="http://www.topografix.com/GPX/1/1" xmlns:gpxtpx="http://www.garmin.com/xmlschemas/TrackPointExtension/v2">\n'
            f"<trk><name>{name}</name><type>{activity}</type>\n<trkseg>\n" + "\n".join(rows) + "\n</trkseg>\n</trk></gpx>\n")


def at(month, day, hhmm, zone):
    return int(datetime(YEAR, month, day, hhmm // 100, hhmm % 100, tzinfo=zone).timestamp())


def file_name(t, zone):
    return datetime.fromtimestamp(t, zone).strftime("%Y-%m-%d %H%M")


class Reservoir:
    """The reservoir running track, counterclockwise from its south end."""

    def __init__(self):
        way = next(w for w in overpass("reservoir.json", 'way["name"~"Reservoir Running Track"](40.778,-73.968,40.792,-73.954);out geom;'))
        loop = [(g["lat"], g["lon"]) for g in way["geometry"]][:-1]
        south = min(range(len(loop)), key=lambda i: loop[i][0])
        loop = loop[south:] + loop[:south]
        if sum((b[1] - a[1]) * (b[0] + a[0]) for a, b in zip(loop, loop[1:] + loop[:1])) > 0:
            loop = [loop[0]] + loop[:0:-1]  # shoelace sum > 0: clockwise
        elevations(loop)
        self.route = loop + [loop[0]]
        self.legs = [dist(a, b) for a, b in zip(self.route, self.route[1:])]
        self.length = sum(self.legs)

    def where(self, s):
        s %= self.length
        for (a, b), leg in zip(zip(self.route, self.route[1:]), self.legs):
            if s <= leg:
                f = s / leg
                return a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, ele[a] + (ele[b] - ele[a]) * f
            s -= leg
        raise AssertionError("past the end of the loop")

    def run(self, t0, loops, pace_s_mi, hr_rest):
        pts, s, t = [], 0.0, t0
        while s < loops * self.length:
            v = 1609.344 / pace_s_mi * (1 + 0.06 * math.sin(s / 380) + random.gauss(0, 0.02))
            lat, lon, e = self.where(s)
            hr = int(hr_rest + 18 * (1 - math.exp(-(t - t0) / 240)) + 5 * math.sin(s / 500) + random.gauss(0, 1.5))
            pts.append((t, *jitter(lat, lon), e, v, hr))
            s += v
            t += 1
        return pts


class Basin:
    """Arapahoe Basin's lifts and pistes from OpenStreetMap; laps ride a lift and ski the pistes down to the next."""

    def __init__(self):
        el = overpass("abasin.json", '(way["aerialway"~"chair_lift|gondola|t-bar|drag_lift|mixed_lift"](39.620,-105.895,39.650,-105.855);'
                      'way["piste:type"="downhill"](39.620,-105.895,39.650,-105.855););out geom tags;')
        self.lifts = {x["tags"]["name"]: [(g["lat"], g["lon"]) for g in x["geometry"]] for x in el if "aerialway" in x["tags"]}
        pistes = [[(g["lat"], g["lon"]) for g in x["geometry"]] for x in el if x["tags"].get("piste:type") == "downhill"]
        elevations(sorted({p for w in pistes for p in w} | {p for l in self.lifts.values() for p in l}))
        self.graph = {}
        nodes = [p for w in pistes for p in w]
        pairs = [(a, b) for w in pistes for a, b in zip(w, w[1:])]
        pairs += [(a, b) for i, a in enumerate(nodes) for b in nodes[i + 1:] if dist(a, b) < 35]  # pistes that meet
        for a, b in pairs:
            for x, y in [(a, b), (b, a)]:
                if x != y:
                    self.graph.setdefault(x, []).append((y, dist(x, y) + max(0.0, ele[y] - ele[x]) * 200))

    def nearest(self, p):
        return min(self.graph, key=lambda q: dist(p, q))

    def down(self, start, goal):
        s, g = self.nearest(start), self.nearest(goal)
        best, prev, todo = {s: 0}, {}, [(0, s)]
        while todo:
            c, u = heapq.heappop(todo)
            if u == g:
                break
            if c > best[u]:
                continue
            for v, w in self.graph[u]:
                if c + w < best.get(v, 1e18):
                    best[v], prev[v] = c + w, u
                    heapq.heappush(todo, (c + w, v))
        path = [g]
        while path[-1] != s:
            path.append(prev[path[-1]])
        return [start] + path[::-1] + [goal]

    def densify(self, path, step):
        pts = []
        for a, b in zip(path, path[1:]):
            n = max(1, int(dist(a, b) / step))
            ea, eb = ele.get(a) or ele[self.nearest(a)], ele.get(b) or ele[self.nearest(b)]
            pts += [(a[0] + (b[0] - a[0]) * k / n, a[1] + (b[1] - a[1]) * k / n, ea + (eb - ea) * k / n) for k in range(n)]
        return pts

    def ride(self, lift):
        """Lift line, the ride, clicking in at the top: (lat, lon, ele, speed or None, hr) a second."""
        line = self.lifts[lift]
        wait = [(*jitter(*line[0]), ele[line[0]], None, random.randint(85, 100)) for _ in range(random.randint(120, 300))]
        speed = 4.8 if "Express" in lift else 2.3
        up = [(*jitter(p[0], p[1]), p[2], speed, random.randint(80, 95)) for p in self.densify(line, speed)]
        top = [(*jitter(*line[-1]), ele[line[-1]], None, random.randint(85, 100)) for _ in range(random.randint(40, 120))]
        return wait + up + top

    def ski(self, lift, to_lift):
        pts, v = [], 8.0
        for p in self.densify(self.down(self.lifts[lift][-1], self.lifts[to_lift][0]), 1):
            v = min(17, max(3, v + random.gauss(0, 0.5) + (7.5 - v) * 0.02))
            if random.random() < 1 / v:  # a point a second at about v m/s
                pts.append((*jitter(p[0], p[1]), p[2], v, random.randint(120, 160)))
        return pts

    def laps(self, plan):
        return [p for lift, nxt in plan for p in self.ride(lift) + self.ski(lift, nxt)]


BMX, LEN, PAL = "Black Mountain Express", "Lenawee Express", "Pallavicini Lift"


def seed():
    """The app's files: runs/*.gpx, courses/ and course.txt, as a tar; plus the live streams."""
    files = {}
    res = Reservoir()
    course = "\n".join(["Central Park Reservoir"] + [f"{a},{b}" for a, b in res.route])
    files["course.txt"] = files["courses/Central Park Reservoir.txt"] = course
    day = datetime(YEAR, 9, 15)
    # Up to the day of the shots, which the phone's clock decides, so History's week has runs in it.
    while day <= max(datetime(YEAR, 12, 8), datetime.now()):
        if day.weekday() in (1, 3, 6) and (day.month, day.day) != (12, 6):  # Tue, Thu, Sun; not the ski weekend
            loops = {1: 2, 3: 1, 6: 3}[day.weekday()] if random.random() > 0.25 else random.choice([1, 2])
            t0 = at(day.month, day.day, random.choice([650, 705, 715, 722, 730]), NY)
            show = (day.month, day.day) == (11, 29)  # the run phone-activity.png shows
            pts = res.run(t0, 2 if show else loops, random.uniform(500, 560), random.randint(128, 138))
            files[f"runs/{file_name(t0, NY)}.gpx"] = gpx("Reservoir run" if show else file_name(t0, NY), "Run", pts)
        day += timedelta(days=1)
    basin = Basin()
    for i, (hhmm, plan) in enumerate([
        (1020, [(BMX, BMX), (BMX, LEN), (LEN, LEN), (LEN, LEN), (LEN, PAL), (PAL, LEN), (LEN, BMX)]),
        (1310, [(BMX, LEN), (LEN, LEN), (LEN, PAL), (PAL, PAL), (PAL, LEN), (LEN, LEN), (LEN, BMX)]),
    ]):
        t0 = at(12, 5, hhmm, DEN)
        pts = [(t0 + k, *p) for k, p in enumerate(basin.laps(plan))]
        files[f"runs/{file_name(t0, DEN)}.gpx"] = gpx("A-Basin day" if i == 0 else file_name(t0, DEN), "Ski", pts)
    buf = io.BytesIO()
    with tarfile.open(fileobj=buf, mode="w") as tar:
        for name, text in files.items():
            data = text.encode()
            info = tarfile.TarInfo(name)
            info.size = len(data)
            tar.addfile(info, io.BytesIO(data))
    run = res.run(0, 1, 520, 132)
    streams = {
        "run": ([p[1:] for p in run[:230]], [p[1:] for p in run[230:260]]),
        "ski": (basin.laps([(BMX, BMX), (BMX, LEN), (LEN, LEN), (LEN, PAL), (PAL, LEN)]) + basin.ride(LEN), basin.ski(LEN, BMX)),
    }
    return buf.getvalue(), res, streams


# ---- Phone ----

def adb(*args, check=True):
    return subprocess.run(ADB + list(args), check=check, capture_output=True).stdout


def run_as(cmd):
    return adb("shell", f"run-as {PKG} sh -c '{cmd}'")


def nodes():
    adb("shell", "uiautomator", "dump", "/data/local/tmp/ui.xml")
    xml = adb("shell", "cat", "/data/local/tmp/ui.xml").decode()
    for m in re.finditer(r'<node [^>]*?text="([^"]*)"[^>]*?content-desc="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml):
        text, desc, x1, y1, x2, y2 = m.groups()
        if text or desc:
            yield text or desc, (int(x1) + int(x2)) // 2, (int(y1) + int(y2)) // 2


def find(text, n=0):
    """The [n]th element whose text or description is [text], a regex (plain text matches itself)."""
    hits = [(x, y) for t, x, y in nodes() if re.fullmatch(text, t)]
    return hits[n] if -len(hits) <= n < len(hits) else None


def tap(text, n=0, wait=1.5):
    hit = find(text, n)
    for _ in range(5):  # a screen or sheet still opening, on a slow emulator
        if hit:
            break
        time.sleep(1)
        hit = find(text, n)
    if not hit:
        raise RuntimeError(f"nothing reads {text!r} on screen: {[t for t, _, _ in nodes()]}")
    adb("shell", "input", "tap", *map(str, hit))
    time.sleep(wait)


def drag(y1, y2):
    adb("shell", "input", "swipe", "540", str(y1), "540", str(y2), "1500")  # slow, so it doesn't fling
    time.sleep(1)


def scroll_to(text, y=300, n=0):
    """Scrolls down from the top until [text] shows, then drags it to [y]."""
    if not find(text, n):
        for _ in range(5):  # Compose keeps a screen's scroll position, so start from its top
            adb("shell", "input", "swipe", "540", "500", "540", "2200", "100")
        time.sleep(1)
    for _ in range(15):
        hit = find(text, n)
        if hit and hit[1] < 2150:
            drag(hit[1], y)
            return
        drag(2000, 700)
    raise RuntimeError(f"{text!r} never scrolled into view")


def shot(name, crop=None):
    if not wanted(name):
        return
    # The demo status bar, set again for each shot: a freshly booted phone turns demos off again after a while,
    # and System UI ignores its commands until it has seen them allowed.
    adb("shell", "settings", "put", "global", "sysui_demo_allowed", "1")
    time.sleep(1)
    for c in [["enter"], ["clock", "-e", "hhmm", "0930"], ["notifications", "-e", "visible", "false"],
              ["battery", "-e", "level", "100", "-e", "plugged", "false"],
              ["network", "-e", "wifi", "show", "-e", "level", "4", "-e", "mobile", "show", "-e", "datatype", "3g", "-e", "level", "4"]]:
        adb("shell", "am", "broadcast", "-a", "com.android.systemui.demo", "-e", "command", *c)
    time.sleep(1)
    img = Image.open(io.BytesIO(adb("exec-out", "screencap", "-p")))
    if crop:
        img = img.crop((0, crop[0], img.width, crop[1]))
    img.save(os.path.join(OUT, name))
    print("wrote", name, flush=True)


def page(name, title):
    """Shoots the Settings page of the topic [title]."""
    if not wanted(name):
        return
    tap(title)
    shot(name)
    back()


def back():
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(1.5)


def fix(lat, lon, e, speed):
    # geo fix takes knots; the emulator ignores NMEA speed. The barometer follows the elevation.
    adb("emu", "geo", "fix", f"{lon:.7f}", f"{lat:.7f}", f"{e:.1f}", "10", f"{(speed or 0) * 1.943844:.2f}")
    adb("emu", "sensor", "set", "pressure", f"{1013.25 * (1 - e / 44330) ** 5.255:.3f}")


def launch():
    adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    time.sleep(4)


def zone(name):
    adb("shell", "cmd", "alarm", "set-timezone", name)
    adb("shell", "am", "force-stop", PKG)
    launch()


def start_phone():
    """Boots the test phone unless it's up; returns the process to stop, if it was started here."""
    proc = None
    if SERIAL.encode() not in subprocess.run(ADB[:1] + ["devices"], capture_output=True).stdout:
        tmp = os.path.join(CACHE, "emulator")  # it needs gigabytes; /tmp may be a small tmpfs
        os.makedirs(tmp, exist_ok=True)
        proc = subprocess.Popen(["run-test-emulator"], env={**os.environ, "TMPDIR": tmp},
                                stdout=open(os.path.join(CACHE, "emulator.log"), "w"), stderr=subprocess.STDOUT)
    adb("wait-for-device")
    # adbd restarts while it boots, failing a command or two.
    while adb("shell", "getprop", "sys.boot_completed", check=False).strip() != b"1":
        time.sleep(2)
    return proc


def prepare_phone(data):
    adb("install", "-r", APK)
    adb("shell", "pm", "clear", PKG)
    for p in ["BLUETOOTH_CONNECT", "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "ACCESS_BACKGROUND_LOCATION", "POST_NOTIFICATIONS"]:
        adb("shell", "pm", "grant", PKG, "android.permission." + p)
    # Stands in for pairing a watch, which the app asks for first.
    adb("shell", "cmd", "companiondevice", "associate", "0", PKG, "AA:BB:CC:DD:EE:01", check=False)
    adb("shell", "cmd", "uimode", "night", "yes")
    open(os.path.join(CACHE, "data.tar"), "wb").write(data)
    adb("push", os.path.join(CACHE, "data.tar"), "/data/local/tmp/data.tar")
    run_as("mkdir -p files && tar -xf /data/local/tmp/data.tar -C files")


def live(activity, earlier, stream, shot_name):
    """Resumes a recording of [activity] with [earlier] already in it, then plays [stream] a fix a second."""
    adb("shell", "am", "force-stop", PKG)
    start = int(adb("shell", "date", "+%s")) * 1000 - (len(earlier) + 5) * 1000
    rows = "".join(f"{start + i * 1000},{p[0]},{p[1]},{'' if p[3] is None else p[3]},{p[2]},{p[4]}\n" for i, p in enumerate(earlier))
    open(os.path.join(CACHE, "run.csv"), "w").write(rows)
    adb("push", os.path.join(CACHE, "run.csv"), "/data/local/tmp/run.csv")
    settings = json.loads(run_as("cat files/settings.json"))
    settings["activity"] = activity
    open(os.path.join(CACHE, "settings.json"), "w").write(json.dumps(settings))
    open(os.path.join(CACHE, "run.txt"), "w").write(f"{start}\nfalse\n0\n0")
    for f in ["run.csv", "settings.json", "run.txt"]:
        adb("push", os.path.join(CACHE, f), f"/data/local/tmp/{f}")
        run_as(f"cp /data/local/tmp/{f} files/{f}")
    for _ in range(3):
        fix(*earlier[-1][:3], None)
        time.sleep(1)
    launch()
    for p in stream:
        t = time.time()
        fix(*p[:4])
        time.sleep(max(0.0, 1 - (time.time() - t)))
    shot(shot_name)
    adb("shell", "am", "force-stop", PKG)
    run_as("rm files/run.csv files/run.txt")


def phone(data, res, streams):
    """The phone's screenshots."""
    prepare_phone(data)
    fix(*res.route[0], ele[res.route[0]], None)
    zone("America/New_York")

    tap("No route · records your trail")
    tap("Central Park Reservoir", wait=5)
    # From the activity card's top, about 40 dp above its Change, to the Get ready button's foot.
    top = find("Change")[1] - 150
    bottom = find("Get ready")[1] + 120
    shot("phone-start.png", crop=(top, bottom))  # below the status pills
    if not wanted(*PHONE[1:]):
        return

    tap("Settings")
    page("phone-settings-general.png", "General")
    page("phone-settings-zones.png", "Heart rate zones")
    page("phone-settings-strap.png", "Heart rate strap")
    page("phone-settings-activities.png", "Activities")
    page("phone-settings-map.png", "Map")
    if wanted("phone-settings-offline"):
        tap("Map")
        tap(r"OpenStreetMap \(online\)")
        tap("Offline map file")
        shot("phone-settings-offline.png")
        tap("Offline map file")
        tap(r"OpenStreetMap \(online\)")
        back()
    page("phone-settings-backup.png", "Backup")
    tap("Activities")
    tap("Run")
    scroll_to("Phone screens", y=250)
    shot("phone-activity-settings.png")
    back()
    back()
    back()

    tap("History")
    tap("Week")
    shot("phone-history.png")
    tap("All")
    scroll_to("Reservoir run", y=1200)
    tap("Reservoir run", wait=6)
    shot("phone-activity.png")
    back()
    tap("Stats")
    tap("Run")
    shot("phone-stats.png")

    zone("America/Denver")
    tap("History")
    tap("Month")
    scroll_to("A-Basin day", y=1950)
    shot("phone-ski-history.png")
    tap("A-Basin day", wait=8)
    shot("phone-ski-activity.png")
    scroll_to("Run 1 · .*", y=450)  # the list's first run, clear of the top bar; "Runs" is also a figure at the top
    shot("phone-ski-runs.png")
    back()
    earlier, stream = streams["ski"]
    if wanted("phone-ski-recording"):
        live("Ski", earlier, stream[:70], "phone-ski-recording.png")

    zone("America/New_York")
    if wanted("phone-recording"):
        live("Run", *streams["run"], "phone-recording.png")


def main():
    global CHOSEN
    asked = {a.removesuffix(".png") for a in sys.argv[1:]}
    if asked - CHOSEN:
        sys.exit(f"no such screenshot: {' '.join(sorted(asked - CHOSEN))}; they are {' '.join(PHONE)}")
    CHOSEN = asked or CHOSEN
    if not os.path.exists(APK):
        sys.exit(f"{APK} is missing; make build")
    # The phone boots while the data is seeded.
    with ThreadPoolExecutor() as pool:
        booted = pool.submit(start_phone)
        data, res, streams = seed()
        proc = booted.result()
    try:
        phone(data, res, streams)
    finally:
        if proc:
            adb("emu", "kill")
            proc.wait()


if __name__ == "__main__":
    main()

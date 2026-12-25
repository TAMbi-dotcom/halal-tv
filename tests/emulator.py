#!/usr/bin/env python3
"""Halal TV on real Android, in emulators: the first run on a TV, and a phone that installs it on a TV.
.github/workflows/tv-test.yml runs it where there is KVM. Pictures of every step land in the output folder.

    python3 tests/emulator.py tv    28 android-tv halal-tv.apk out/   the welcome, the Home button, a prayer note over
                                                                     another app, a restart
    python3 tests/emulator.py phone 28 android-tv halal-tv.apk out/   a phone finds that TV and installs on it

Needs ANDROID_HOME with the command line tools; downloads the system images it uses.
"""
import json, os, pathlib, re, subprocess, sys, time, urllib.error, urllib.request, xml.etree.ElementTree as ET

SDK = pathlib.Path(os.environ["ANDROID_HOME"])
# one place for the virtual devices: with XDG_CONFIG_HOME set (GitHub's runners) avdmanager writes them elsewhere than the emulator looks
AVDS = pathlib.Path(os.environ.setdefault("ANDROID_AVD_HOME", str(pathlib.Path.home() / ".android/avd"))); AVDS.mkdir(parents=True, exist_ok=True)
PKG, CLS = "org.halaltv.tv", "dev.couchtv.ontv"
OUT = pathlib.Path(".")
T0 = time.time()


ADB = str(SDK / "platform-tools/adb")
def focused(n, parents):
    while n is not None:
        if n.get("focused") == "true": return True
        n = parents.get(n)
    return False
def say(*a): print(f"[{time.time() - T0:5.0f}s]", *a, flush=True)
def tool(name): return str(next(SDK.glob(f"cmdline-tools/*/bin/{name}")))


class Device:
    """One emulator. port 5554, 5556...: adb's name for it, and the next one is its own adbd."""

    def __init__(self, port, api, kind, abi="x86", profile="tv_1080p"):
        self.port, self.api, self.name, self.env = port, int(api), f"emulator-{port}", None
        self.parents = {}
        image = f"system-images;android-{api};{kind};{abi}"
        avd = f"halal-{port}"
        say("image", image)
        subprocess.run([tool("sdkmanager"), image, "emulator", "platform-tools"], input="y\n" * 20, text=True, stdout=subprocess.DEVNULL, check=True)
        subprocess.run([tool("avdmanager"), "create", "avd", "--force", "-n", avd, "-k", image, "-d", profile], input="no\n", text=True, stdout=subprocess.DEVNULL, check=True)
        # the emulator takes adb's key into the TV as it starts: make the key first, or the TV never lets adb in
        key = pathlib.Path.home() / ".android" / "adbkey"
        if not key.exists(): key.parent.mkdir(exist_ok=True); subprocess.run([ADB, "keygen", str(key)], capture_output=True, timeout=30)
        subprocess.run([ADB, "start-server"], env=self.env, capture_output=True, timeout=60)
        self.log = open(OUT / f"emulator-{port}.log", "w")
        self.proc = subprocess.Popen([str(SDK / "emulator/emulator"), "-avd", avd, "-port", str(port), "-no-window", "-gpu", "swiftshader_indirect",
                                      "-no-audio", "-no-boot-anim", "-no-snapshot", "-memory", "2048", "-cores", "2", "-timezone", "Europe/Moscow"], stdout=self.log, stderr=self.log)
        self.boot()

    def adb(self, *a, timeout=60, ok=True, binary=False):
        try: r = subprocess.run([ADB, "-s", self.name, *a], capture_output=True, timeout=timeout, env=self.env)
        except subprocess.TimeoutExpired: say("adb", a, "took too long"); return b"" if binary else ""
        out = r.stdout if binary else (r.stdout + r.stderr).decode("utf-8", "replace").strip()
        if ok and r.returncode: say("adb", a, "->", out if not binary else r.stderr[:300])
        return out

    def sh(self, cmd, **k): return self.adb("shell", cmd, **k)

    def boot(self):
        for _ in range(150):
            if self.proc.poll() is not None: raise SystemExit("the emulator stopped: " + (OUT / f"emulator-{self.port}.log").read_text()[-2000:])
            if self.adb("shell", "getprop sys.boot_completed", ok=False, timeout=30).strip() == "1": break
            time.sleep(3)
        else: raise SystemExit("no boot")
        time.sleep(12)
        for s in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"): self.sh(f"settings put global {s} 0")
        self.sh("settings put global stay_on_while_plugged_in 7"); self.sh("input keyevent KEYCODE_WAKEUP")
        say(self.name, "Android", self.sh("getprop ro.build.version.release"), self.sh("getprop persist.sys.timezone"), self.sh("cmd webviewupdate query-current-webview-package", ok=False)[-120:])

    def pick(self, pattern, presses=30):
        """Moves the remote down one of Android's lists to a row and presses OK, as a person would."""
        for _ in range(presses):
            for t, _, n in self.nodes():
                if re.search(pattern, t) and focused(n, self.parents): self.key("DPAD_CENTER", wait=2); return True
            self.key("DPAD_DOWN", wait=0.4)
        return False

    def wait_front(self, what, seconds):
        """Seconds until a screen of this package is in front, or None."""
        t = time.time()
        while time.time() - t < seconds:
            if self.front().startswith(what): return round(time.time() - t, 1)
            time.sleep(0.3)

    def shot(self, name):
        png = self.adb("exec-out", "screencap", "-p", binary=True, timeout=60)
        (OUT / f"{name}.png").write_bytes(png)
        say("picture", name, "|", self.front())

    def key(self, *codes, wait=1.0):
        for c in codes: self.sh(f"input keyevent KEYCODE_{c}"); time.sleep(wait)

    def front(self):
        d = self.sh("dumpsys activity activities", ok=False)
        m = re.search(r"(?:mResumedActivity|topResumedActivity|ResumedActivity)[:=]? *ActivityRecord\{\S+ \S+ (\S+)", d)
        return m.group(1) if m else "?"

    def nodes(self):
        """What Android's own screens show: [(text, bounds middle, node)]."""
        self.sh("uiautomator dump /sdcard/ui.xml", ok=False, timeout=90)
        x = self.sh("cat /sdcard/ui.xml", ok=False)
        i = x.find("<?xml")
        try: root = ET.fromstring(x[i:])
        except ET.ParseError: return []
        out, self.parents = [], {c: p for p in root.iter() for c in p}
        for n in root.iter("node"):
            t = n.get("text") or n.get("content-desc") or ""
            b = [int(v) for v in re.findall(r"\d+", n.get("bounds", "0 0 0 0"))]
            if t and len(b) == 4: out.append((t, ((b[0] + b[2]) // 2, (b[1] + b[3]) // 2), n))
        return out

    def texts(self): return [t for t, _, _ in self.nodes()]

    def tap(self, pattern):
        for t, (x, y), _ in self.nodes():
            if re.search(pattern, t, re.I): self.sh(f"input tap {x} {y}"); say("tap", t); time.sleep(1.5); return True
        return False

    def alive(self):
        pid = self.sh(f"pidof {PKG}", ok=False)
        crash = [l for l in self.adb("logcat", "-d", "-b", "crash", ok=False).splitlines() if PKG in l or CLS in l]
        if crash: say("CRASH", "\n".join(crash[:30]))
        return bool(pid) and not crash

    def web(self):
        """The page's own errors, as Chromium logs them."""
        return [l[-260:] for l in self.adb("logcat", "-d", "-s", "chromium:*", ok=False).splitlines() if re.search(r"Uncaught|SyntaxError|TypeError", l)]

    def close(self):
        (OUT / f"logcat-{self.port}.txt").write_text(self.adb("logcat", "-d", "-t", "4000", ok=False))
        self.adb("emu", "kill", ok=False)


checks = []
def check(what, ok, note=""):
    checks.append((what, bool(ok), note)); say("OK  " if ok else "FAIL", what, note)


def home_press(d, from_app=None, name=""):
    """Presses Home (over another app, if one is named) and says how long Halal TV takes to be there."""
    if from_app: d.sh(f"am start -a {from_app}", ok=False); time.sleep(4); say("over", d.front())
    d.sh("input keyevent KEYCODE_HOME")
    first, took = d.front(), d.wait_front(PKG, 8); time.sleep(3)
    if name: d.shot(name)
    ok = took is not None and d.front().startswith(PKG)
    check("the Home button opens Halal TV" + (" from another app" if from_app else ""), ok, f"{took} s, right after the press: {first}, in the end: {d.front()}")
    return ok


def call(path, data=None, token="", **headers):
    """One request as the phone's page sends it: the token in a header."""
    h = {"content-type": "application/json", **({"authorization": "Bearer " + token} if token else {}), **headers}
    r = urllib.request.Request("http://127.0.0.1:15400" + path, None if data is None else json.dumps(data).encode(), h)
    return json.loads(urllib.request.urlopen(r, timeout=10).read())

def refused(path, data=None, token="", **headers):
    """The status and the reason the TV refuses with; (200, None) when it does not."""
    try: call(path, data, token, **headers); return 200, None
    except urllib.error.HTTPError as e: return e.code, json.loads(e.read() or b"{}").get("error_key")

def flat(png):
    """A picture with nothing on it, one colour all over: what a TV must not show between an app and its home."""
    import io; from PIL import Image, ImageStat
    try: return max(ImageStat.Stat(Image.open(io.BytesIO(png)).convert("RGB").resize((192, 108))).stddev) < 3
    except Exception: return None


def pair(d, name):
    """Pairs like a phone: asks for the code, reads it off the TV and sends it back."""
    d.adb("forward", "tcp:15400", "tcp:5400")
    call("/api/pair/start", {}); time.sleep(4); d.shot(name); code, seen = "", []
    for _ in range(6):   # a slow emulator has the screen up later
        seen = d.texts(); code = next(("".join(m.groups()) for m in (re.search(r"(?:^|\s)(\d{3})\s?(\d{3})$", t.strip()) for t in seen) if m), "")
        if code: break
        time.sleep(2)
    check("the code for a phone is on the TV", len(code) == 6, seen[:8])
    return call("/api/pair", {"pin": code, "name": "Test"})["token"]


def update(d, old, apk):
    """Version 0.1.0 with a city chosen in it, then the new version over it: the settings stay and nobody is asked again."""
    start = lambda s: (d.sh(f"monkey -p {PKG} -c android.intent.category.LEANBACK_LAUNCHER 1", ok=False), time.sleep(s))   # by its icon: 0.1.0 had other names inside
    say("0.1.0:", d.adb("install", "-r", old, timeout=240).strip()[-80:]); start(25); d.shot("00-old")
    try:
        token = pair(d, "00-old-code")
        call("/api/settings", {"settings": {"lang": "ru", "place": {"lat": 36.8969, "lon": 30.7133, "name": "Анталья", "timezone": "Europe/Istanbul", "country": "TR"}}}, token)
        call("/api/home", {"on": True}, token); d.sh(f"am start -n {PKG}/{CLS}.HomeAlias"); time.sleep(20); d.shot("00-old-city")
        said = d.adb("install", "-r", apk, timeout=240); check("the new version installs over 0.1.0", "Success" in said, said[-200:])
        start(25); d.shot("00-updated"); seen = d.texts(); say("on the screen:", seen[:20])
        check("after the update Halal TV opens and runs", d.front().startswith(PKG) and d.alive(), d.front())
        kept = call("/api/settings", None, token).get("settings") or {}; check("the city and the paired phone stay", (kept.get("place") or {}).get("name") == "Анталья", str(kept)[:200])
        home_press(d, name="00-updated-home")
    except Exception as e: check("the update from 0.1.0", False, repr(e))
    say("clean again:", d.adb("uninstall", PKG, ok=False).strip())


def tv(api, kind, apk):
    d = Device(5554, api, kind)
    if os.environ.get("OLD"): update(d, os.environ["OLD"], apk)
    say("homes:", re.sub(r"\s+", " ", d.sh("cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME", ok=False)))
    say(d.adb("install", "-r", apk, timeout=240))
    d.adb("logcat", "-c", ok=False)
    d.sh(f"monkey -p {PKG} -c android.intent.category.LEANBACK_LAUNCHER 1")
    time.sleep(25)
    d.shot("01-language"); check("the home opens from the app's icon", d.front().startswith(PKG), d.front())
    d.key("DPAD_CENTER", wait=2); d.shot("02-city")
    d.key("DPAD_UP", "DPAD_CENTER", wait=2.5); d.shot("02b-find")          # "Find another city": the keyboard should come up
    check("the keyboard opens for the city", "mInputShown=true" in d.sh("dumpsys input_method"))
    d.sh("input text Kaz"); time.sleep(4)
    d.key("BACK", wait=2)
    if "mInputShown=true" in d.sh("dumpsys input_method"): d.key("BACK", wait=1.5)
    d.shot("02c-found")
    d.key("DPAD_DOWN", "DPAD_CENTER", wait=2.5); d.shot("03-times")
    d.key("DPAD_CENTER", wait=2.5); d.shot("04-home")
    d.key("DPAD_CENTER", wait=4); d.shot("05-asked")
    if d.front().split("/")[0] != PKG:                                       # Android 10+: its own question
        say("Android asks:", d.texts()[:8])
        d.tap(r"^Halal TV$"); d.tap(r"^(set as default|default|ok|yes)$"); time.sleep(2); d.shot("05b-role")
    elif api >= 29:                                                         # the TV keeps the button: one switch
        d.key("DPAD_CENTER", wait=5); d.shot("05c-list"); check("the list with the switch opens", "settings" in d.front(), d.front())
        check("Halal TV is on that list", d.pick(r"^Halal TV$")); d.shot("05d-switched")
        check("the switch works", "allow" in d.sh(f"appops get {PKG} SYSTEM_ALERT_WINDOW"), d.sh(f"appops get {PKG} SYSTEM_ALERT_WINDOW"))
        for _ in range(4):
            if d.front().startswith(PKG): break
            d.key("BACK", wait=2)
        time.sleep(2); d.shot("05e-back")
    ok = home_press(d, name="06-home-pressed")
    if not ok:                                                               # as a person would: back to Halal TV by its icon, and what it says then
        d.sh(f"am start -n {PKG}/{CLS}.StartActivity"); time.sleep(4); d.shot("06b-help"); d.key("DPAD_CENTER", wait=5); d.shot("06c-help"); say(d.front(), d.texts()[:12])
    for i in range(6):
        d.key("DPAD_CENTER", wait=3); d.shot(f"07-on-{i}")
        if not d.front().startswith(PKG): break
    d.sh(f"am start -n {PKG}/{CLS}.StartActivity"); time.sleep(4); d.shot("08-home")
    home_press(d); home_press(d, "android.settings.SETTINGS", "09-from-settings")
    d.sh("am start -a android.settings.SETTINGS", ok=False); time.sleep(3)
    for _ in range(3): d.sh("input keyevent KEYCODE_HOME")
    time.sleep(6); check("three quick presses end on Halal TV too", d.front().startswith(PKG), d.front())
    way_back(d); standby(d); key_pump(d)
    note_over_app(d)
    check("no error in the page", not d.web(), "; ".join(d.web()[:3])); check("still running", d.alive())
    say("memory", re.sub(r"\s+", " ", " ".join(re.findall(r"TOTAL(?: PSS)?:?\s+\d+", d.sh(f"dumpsys meminfo {PKG}", ok=False))[:2])))
    rights = lambda: re.sub(r"\s+", " ", d.sh(f"appops get {PKG}", ok=False))[:300]
    (OUT / "logcat-before-restart.txt").write_text(d.adb("logcat", "-d", "-t", "6000", ok=False))
    say("restart, as from the TV's own menu; rights now:", rights()); d.sh("svc power reboot", ok=False); time.sleep(20); d.boot(); time.sleep(25); d.shot("20-after-restart")
    say("rights after the restart:", rights())
    check("after a restart the TV shows Halal TV", d.front().startswith(PKG), d.front()); home_press(d, name="21-home-after-restart")
    d.close()


def way_back(d):
    """From an app back to the home: something to look at from the first moment, also when Android has taken the page's memory."""
    for how in ("", "RUNNING_CRITICAL"):
        d.sh("am start -a android.settings.SETTINGS", ok=False); time.sleep(5)
        if how: say("the page's memory is taken:", d.sh(f"am send-trim-memory {PKG} {how}", ok=False)[-160:] or "yes"); time.sleep(2)
        d.sh("input keyevent KEYCODE_HOME"); shots, t, ours = [], time.time(), False
        while time.time() - t < 6:
            ours = ours or d.front().startswith(PKG)   # before that, what is empty is the TV's own home coming and going
            png = d.adb("exec-out", "screencap", "-p", binary=True); shots.append((round(time.time() - t, 1), ours and flat(png), png, ours))
        for i, x in enumerate(shots[:5]): (OUT / f"13-back{'-released' if how else ''}-{i}.png").write_bytes(x[2])
        empty = [x[0] for x in shots if x[1]]
        check("no empty screen on the way back" + (" after the page was let go" if how else ""), ours and not empty, f"pictures at {[x[0] for x in shots]}, ours from {next((x[0] for x in shots if x[3]), None)}, empty at {empty}")
        time.sleep(4)
    say("log:", [l[-120:] for l in d.adb("logcat", "-d", "-s", "couchtv.home:*", ok=False).splitlines() if "couchtv.home" in l][-6:])


def standby(d):
    """Off with the remote's power key and on again: Halal TV is there without a press of Home."""
    d.sh(f"am start -n {PKG}/{CLS}.StartActivity"); time.sleep(4)
    d.sh("settings put global stay_on_while_plugged_in 0"); d.sh("input keyevent KEYCODE_SLEEP"); time.sleep(6)
    say("asleep:", re.sub(r"\s+", " ", d.sh("dumpsys power | grep -E 'mWakefulness='", ok=False)))
    d.sh("input keyevent KEYCODE_WAKEUP"); took = d.wait_front(PKG, 10); time.sleep(4); d.shot("14-after-standby")
    check("switched on again, the TV shows Halal TV", d.front().startswith(PKG), f"{took} s, in the end {d.front()}")
    d.sh("settings put global stay_on_while_plugged_in 7")


def key_pump(d):
    """The phone's key presses in another app: one process that stays (KeyPump), started the way the app starts it."""
    d.sh("am start -a android.settings.SETTINGS", ok=False); time.sleep(4); a = d.adb("exec-out", "screencap", "-p", binary=True)
    path = d.sh(f"pm path {PKG}").replace("package:", "").splitlines()[0].strip()
    said = d.sh(f"(echo 'input keyevent KEYCODE_DPAD_DOWN'; echo 'input keyevent KEYCODE_DPAD_DOWN'; echo 'keypump stop') | CLASSPATH='{path}' app_process /system/bin {CLS}.KeyPump", ok=False)
    time.sleep(1.5); b = d.adb("exec-out", "screencap", "-p", binary=True)
    check("key presses go through one process that stays", "ready" in said and a != b, said[-200:])


def strangers(d, token):
    """What a page from the internet, or somebody guessing codes, gets from the TV."""
    check("a page of another site is refused", refused("/api/now", token=token, origin="http://evil.example")[0] == 403 and refused("/api/health", host="evil.example")[0] == 403)
    check("words with no field open are answered", refused("/api/text", {"text": "Казань"}, token) == (409, "type_note"), refused("/api/text", {"text": "Казань"}, token))
    call("/api/pair/start", {}); tries = [refused("/api/pair", {"pin": f"00000{i}", "name": "?"}) for i in range(7)]
    check("guessing the code is stopped", (429, "code_wait") in tries, tries); check("a paired phone goes on working meanwhile", call("/api/now", token=token).get("ok") is not False)


def note_over_app(d):
    """Pairs like a phone, then hands the app a prayer note for a few seconds from now while Settings is open."""
    try:
        token = pair(d, "10-code")
        check("the phone remote answers", call("/api/now", token=token).get("ok") is not False)
        d.sh(f"am start -n {PKG}/{CLS}.StartActivity"); time.sleep(4); a = d.adb("exec-out", "screencap", "-p", binary=True)
        call("/api/key", {"key": "down"}, token); call("/api/key", {"key": "right"}, token); time.sleep(1.5); b = d.adb("exec-out", "screencap", "-p", binary=True)
        (OUT / "12-phone-arrows.png").write_bytes(b); check("the phone's arrows move the home with no debugging", a != b and len(b) > 1000)
        d.sh("am start -a android.settings.SETTINGS", ok=False); time.sleep(3)
        try: call("/api/key", {"key": "down"}, token); said = "ok"
        except urllib.error.HTTPError as e: said = json.loads(e.read()).get("error_key")
        check("over another app the phone is told what the arrows need", said == "err_need_debug", said)
        got = call("/api/apps", None, token)["apps"]; seen = [x["name"] for x in got if x.get("icon")]
        check("the phone lists the TV's own apps", len(seen) > 0, seen)
        if seen:
            r = urllib.request.Request(f"http://127.0.0.1:15400/api/app-icon?package={got[0]['package']}&token={token}")
            check("with their icons", urllib.request.urlopen(r, timeout=20).read()[:4] == b"\x89PNG")
        remote_pictures(token)
        now = int(d.sh("date +%s")) * 1000
        call("/api/prayer", {"items": [{"at": now + 6000, "text": "Asr, 15:33"}]}, token)
        # not over Settings where there is another app: from Android 12 on it hides what others draw over it
        if "events injected: 1" not in d.sh("monkey -p com.google.android.youtube.tv 1", ok=False).lower(): d.sh("am start -a android.settings.SETTINGS", ok=False)
        time.sleep(1); say("over", d.front()); import io; from PIL import Image
        seen, first, last = 0, 0, 0                                              # the app looks every 15 seconds, and the line stays for ten
        i, end = 0, time.time() + 50
        while time.time() < end and i < 90:
            i += 1; png = d.adb("exec-out", "screencap", "-p", binary=True)
            try: corner = Image.open(io.BytesIO(png)).convert("RGB").crop((1200, 0, 1920, 260))
            except Exception: continue
            if i % 8 == 4: (OUT / f"11-over-{i}.png").write_bytes(png)
            # the line's gold (236, 201, 128), also seen through: Android 12 draws such a window at 80%
            gold = sum(1 for r, g, b in corner.getdata() if r > 165 and 22 <= r - g <= 44 and 46 <= g - b <= 84)
            if gold > 60:
                seen += 1; last = time.time(); first = first or last
                if seen <= 6: (OUT / f"11-note-{seen}.png").write_bytes(png)
            elif seen and time.time() - last > 3: break                           # it has gone
            time.sleep(0.3)
        check("a prayer line shows over another app", seen and last - first > 6, f"for {last - first:.0f} s")
        d.sh(f"am start -n {PKG}/{CLS}.StartActivity"); time.sleep(3); strangers(d, token)
    except Exception as e: check("pairing and the prayer note", False, repr(e))
    d.sh("input keyevent KEYCODE_HOME"); time.sleep(3)


def remote_pictures(token):
    """The phone remote and the setup page as a phone shows them, served by the TV itself. Only where Playwright is installed."""
    try: from playwright.sync_api import sync_playwright
    except ImportError: say("no Playwright: no pictures of the phone remote"); return
    errors = []
    with sync_playwright() as p:
        b = p.chromium.launch(channel="chrome")
        for lang in ("ru-RU", "ar-SA", "en-GB"):
            cx = b.new_context(viewport={"width": 393, "height": 852}, device_scale_factor=2, locale=lang, has_touch=True, is_mobile=True, color_scheme="dark")
            cx.add_init_script("try { localStorage.setItem('couchtv.token', %r) } catch (e) {}" % token)
            pg = cx.new_page(); pg.on("pageerror", lambda e: errors.append(str(e)[:200])); n = lang[:2]
            pg.goto("http://127.0.0.1:15400/"); pg.wait_for_timeout(5000); pg.screenshot(path=str(OUT / f"30-remote-{n}.png"))
            tabs = pg.locator("nav.tabs button")
            if tabs.count() > 1: tabs.nth(1).click(); pg.wait_for_timeout(3000); pg.screenshot(path=str(OUT / f"31-watch-{n}.png"))
            pg.goto("http://127.0.0.1:15400/setup"); pg.wait_for_timeout(3000); pg.screenshot(path=str(OUT / f"32-setup-{n}.png"), full_page=True)
            cx.close()
        b.close()
    check("no error in the phone's pages", not errors, "; ".join(errors[:3]))


# Runs on the TV by itself, with no computer attached: presses the buttons of Android's question about debugging, and keeps pictures.
WATCHER = r"""
i=0
while [ $i -lt 90 ]; do
  f=$(dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' | head -1)
  n=$(printf %02d $i); echo "$n $f" >> /data/local/tmp/steps.txt
  case "$f" in *UsbDebugging*) screencap -p /data/local/tmp/step-$n.png
    uiautomator dump /data/local/tmp/ask.xml >/dev/null 2>&1; cat /data/local/tmp/ask.xml >> /data/local/tmp/steps.txt
    input keyevent DPAD_UP; input keyevent DPAD_UP; input keyevent DPAD_CENTER; sleep 1; screencap -p /data/local/tmp/step-$n-ticked.png
    input keyevent DPAD_DOWN; input keyevent DPAD_RIGHT; input keyevent DPAD_CENTER; sleep 1; screencap -p /data/local/tmp/step-$n-after.png;;
  esac
  i=$((i+1)); sleep 2
done
"""


def phone(api, kind, apk):
    box = Device(5554, api, kind)                                            # its adbd is the phone's 10.0.2.2:5555
    ph = Device(5556, 30, "google_apis", profile="pixel_4")
    say(ph.adb("install", "-r", apk, timeout=240))
    # An emulator talks to one computer at a time, and this one's adb holds the TV. So the TV is let go: a watcher stays on it,
    # and the phone is driven by a second adb that looks at no other emulator.
    (OUT / "watch.sh").write_text(WATCHER); box.adb("push", str(OUT / "watch.sh"), "/data/local/tmp/watch.sh"); box.sh("rm -f /data/local/tmp/step*")
    box.sh("setsid nohup sh /data/local/tmp/watch.sh >/dev/null 2>&1 &", ok=False); time.sleep(1)
    subprocess.run([ADB, "kill-server"]); ph.env = {**os.environ, "ANDROID_ADB_SERVER_PORT": "5038", "ADB_LOCAL_TRANSPORT_MAX_PORT": "5553"}; ph.name = "127.0.0.1:5557"
    say(subprocess.run([ADB, "connect", ph.name], env=ph.env, capture_output=True, text=True).stdout.strip())
    ph.sh("monkey -p " + PKG + " -c android.intent.category.LAUNCHER 1"); time.sleep(25)
    ph.shot("01-looking"); check("on a phone the app opens its phone screen", "PhoneActivity" in ph.front(), ph.front())
    ph.texts(); time.sleep(8); ph.shot("02-found"); say("texts", ph.texts()[:20])
    check("it finds the TV", ph.tap(r"^(install|установить)$")); time.sleep(4); ph.shot("03-installing"); say("texts", ph.texts()[:14])
    again = 0
    for i in range(48):
        time.sleep(5); t = " | ".join(ph.texts())
        if re.search(r"done!", t, re.I): break
        if re.search(r"did not work", t, re.I):                              # the emulator lets go of its own computer slowly: once more, as the page says
            if again == 3: break
            again += 1; ph.shot(f"04-again-{again}"); say("again:", t[:300]); time.sleep(8); ph.tap(r"^try again$")
    time.sleep(2); ph.shot("05-done"); say("texts", ph.texts()[:20])
    subprocess.run([ADB, "kill-server"], env=ph.env); time.sleep(2); subprocess.run([ADB, "start-server"]); time.sleep(6); ph.env, ph.name = None, "emulator-5556"
    say("on the TV meanwhile:", box.sh("cat /data/local/tmp/steps.txt", ok=False)[-3500:])
    box.adb("pull", "/data/local/tmp", str(OUT / "tv"), ok=False)
    check("Halal TV is on the TV", PKG in box.sh(f"pm list packages {PKG}")); box.shot("06-tv-welcome"); check("and it opened there", box.front().startswith(PKG), box.front())
    ops = box.sh(f"appops get {PKG}"); check("with the rights the welcome would ask for", re.search(r"GET_USAGE_STATS: allow", ops) and re.search(r"SYSTEM_ALERT_WINDOW: allow", ops), ops[:200].replace("\n", " "))
    check("both still run", ph.alive() and box.alive()); say("page errors", ph.web()[:6], box.web()[:6])
    # the other way: the phone hands its file to the TV's browser or Downloader
    ph.tap(r"^(next|done|ok)$"); ph.close(); box.close()


def main():
    global OUT
    mode, api, kind, apk, out = sys.argv[1:6]
    OUT = pathlib.Path(out); OUT.mkdir(parents=True, exist_ok=True)
    try: (tv if mode == "tv" else phone)(int(api), kind, apk)
    finally:
        print("\n".join(("ok    " if ok else "FAIL  ") + w + (f"  ({n})" if n and not ok else "") for w, ok, n in checks), flush=True)
    sys.exit(0 if checks and all(ok for _, ok, _ in checks) else 1)


main()

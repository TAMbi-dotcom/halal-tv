#!/usr/bin/env python3
"""Halal TV on real Android, in emulators: the first run on a TV, and a phone that installs it on a TV.
.github/workflows/tv-test.yml runs it where there is KVM. Pictures of every step land in the output folder.

    python3 tests/emulator.py tv    28 android-tv halal-tv.apk out/   the welcome, the Home button, the switches
    python3 tests/emulator.py phone 28 android-tv halal-tv.apk out/   a phone finds that TV and installs on it

Needs ANDROID_HOME with the command line tools; downloads the system images it uses.
"""
import json, os, pathlib, re, subprocess, sys, time, xml.etree.ElementTree as ET

SDK = pathlib.Path(os.environ["ANDROID_HOME"])
# one place for the virtual devices: with XDG_CONFIG_HOME set (GitHub's runners) avdmanager writes them elsewhere than the emulator looks
AVDS = pathlib.Path(os.environ.setdefault("ANDROID_AVD_HOME", str(pathlib.Path.home() / ".android/avd"))); AVDS.mkdir(parents=True, exist_ok=True)
PKG, CLS = "org.halaltv.tv", "dev.couchtv.ontv"
OUT = pathlib.Path(".")
T0 = time.time()


def say(*a): print(f"[{time.time() - T0:5.0f}s]", *a, flush=True)
def tool(name): return str(next(SDK.glob(f"cmdline-tools/*/bin/{name}")))


class Device:
    """One emulator. port 5554, 5556...: adb's name for it, and the next one is its own adbd."""

    def __init__(self, port, api, kind, abi="x86", profile="tv_1080p"):
        self.port, self.api, self.name = port, int(api), f"emulator-{port}"
        image = f"system-images;android-{api};{kind};{abi}"
        avd = f"halal-{port}"
        say("image", image)
        subprocess.run([tool("sdkmanager"), image, "emulator", "platform-tools"], input="y\n" * 20, text=True, stdout=subprocess.DEVNULL, check=True)
        subprocess.run([tool("avdmanager"), "create", "avd", "--force", "-n", avd, "-k", image, "-d", profile], input="no\n", text=True, stdout=subprocess.DEVNULL, check=True)
        self.log = open(OUT / f"emulator-{port}.log", "w")
        self.proc = subprocess.Popen([str(SDK / "emulator/emulator"), "-avd", avd, "-port", str(port), "-no-window", "-gpu", "swiftshader_indirect",
                                      "-no-audio", "-no-boot-anim", "-no-snapshot", "-memory", "2048", "-cores", "2", "-timezone", "Europe/Moscow"], stdout=self.log, stderr=self.log)
        self.boot()

    def adb(self, *a, timeout=60, ok=True, binary=False):
        r = subprocess.run([str(SDK / "platform-tools/adb"), "-s", self.name, *a], capture_output=True, timeout=timeout)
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
        out = []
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
        return [l[-260:] for l in self.adb("logcat", "-d", "-s", "chromium:*", "halaltv:*", "AndroidRuntime:E", ok=False).splitlines() if re.search(r"Uncaught|SyntaxError|TypeError|FATAL", l)]

    def close(self):
        (OUT / f"logcat-{self.port}.txt").write_text(self.adb("logcat", "-d", "-t", "4000", ok=False))
        self.adb("emu", "kill", ok=False)


checks = []
def check(what, ok, note=""):
    checks.append((what, bool(ok), note)); say("OK  " if ok else "FAIL", what, note)


def tv(api, kind, apk):
    d = Device(5554, api, kind)
    say(d.adb("install", "-r", apk, timeout=240))
    d.adb("logcat", "-c", ok=False)
    d.sh(f"monkey -p {PKG} -c android.intent.category.LEANBACK_LAUNCHER 1")
    time.sleep(25)
    d.shot("01-language"); check("the home opens from the app's icon", d.front().startswith(PKG), d.front())
    d.key("DPAD_CENTER", wait=2); d.shot("02-city")
    d.key("DPAD_UP", "DPAD_CENTER", wait=2.5); d.shot("02b-find")          # "Find another city": the keyboard should come up
    check("the keyboard opens for the city", "mInputShown=true" in d.sh("dumpsys input_method"))
    d.sh("input text Kaz"); time.sleep(4); d.shot("02c-typed")
    d.key("BACK", wait=2); d.shot("02d-back")
    if "mInputShown=true" in d.sh("dumpsys input_method"): d.key("BACK", wait=1.5)
    d.key("DPAD_DOWN", "DPAD_CENTER", wait=2.5); d.shot("03-times")
    d.key("DPAD_CENTER", wait=2.5); d.shot("04-home")
    d.key("DPAD_CENTER", wait=4); d.shot("05-asked"); say("texts", d.texts()[:14])
    if not d.front().startswith(PKG + "/"):                                 # Android 10+: its own question
        for t in ("Halal TV",): d.tap(t)
        d.shot("05b-role"); d.tap(r"^(set as default|default|ok|yes)$") or d.key("DPAD_DOWN", "DPAD_CENTER")
        time.sleep(2); d.shot("05c-role")
    d.key("HOME", wait=4); d.shot("06-home-pressed"); say("texts", d.texts()[:14])
    if not d.front().startswith(PKG):                                        # Android 9 and older: "Complete action using"
        if d.tap("Halal TV"): d.tap("^always$"); time.sleep(3)
        d.shot("06b-chooser")
    say("front", d.front()); time.sleep(3); d.shot("07-after-home")
    check("the app still runs", d.alive()); say("page errors", d.web()[:8])
    # the two switches the Home button watch needs: does this TV have screens for them?
    for which, act in (("usage", "android.settings.USAGE_ACCESS_SETTINGS"), ("overlay", "android.settings.action.MANAGE_OVERLAY_PERMISSION")):
        say(which, d.sh(f"cmd package resolve-activity --brief -a {act} -d package:{PKG}", ok=False).splitlines()[-1:], d.sh(f"cmd package resolve-activity --brief -a {act}", ok=False).splitlines()[-1:])
        d.sh(f"am start -a {act}", ok=False); time.sleep(4); d.shot(f"08-{which}"); say("texts", d.texts()[:16])
        d.key("BACK", wait=1.5)
    # given by a person or an installer: the home comes back when the TV's own one opens
    d.sh(f"appops set {PKG} GET_USAGE_STATS allow"); d.sh(f"appops set {PKG} SYSTEM_ALERT_WINDOW allow")
    d.sh(f"am start -n {PKG}/{CLS}.StartActivity"); time.sleep(5); d.shot("09-rights-given")
    d.key("DPAD_CENTER", wait=5); d.shot("10-next")
    d.key("HOME", wait=6); d.shot("11-home-again"); check("the Home button opens Halal TV", d.front().startswith(PKG), d.front())
    for i in range(3): d.key("DPAD_CENTER", wait=5); d.shot(f"12-on-{i}")
    d.adb("forward", "tcp:15400", "tcp:5400")
    try:
        import urllib.request
        h = json.loads(urllib.request.urlopen("http://127.0.0.1:15400/api/health", timeout=8).read()); say("health", h); check("the phone remote answers", h.get("mode") == "on-tv")
    except Exception as e: check("the phone remote answers", False, str(e))
    check("no error in the page", not d.web(), "; ".join(d.web()[:3])); check("still running at the end", d.alive())
    say("memory", re.sub(r"\s+", " ", " ".join(re.findall(r"TOTAL(?: PSS)?:?\s+\d+", d.sh(f"dumpsys meminfo {PKG}", ok=False))[:2])))
    d.close()


def phone(api, kind, apk):
    box = Device(5554, api, kind)                                            # its adbd is the phone's 10.0.2.2:5555
    ph = Device(5556, 30, "google_apis", profile="pixel_4")
    say(ph.adb("install", "-r", apk, timeout=240))
    ph.sh("monkey -p " + PKG + " -c android.intent.category.LAUNCHER 1"); time.sleep(22)
    ph.shot("01-looking"); check("on a phone the app opens its phone screen", "PhoneActivity" in ph.front(), ph.front())
    say("texts", ph.texts()[:20]); time.sleep(8); ph.shot("02-found"); say("texts", ph.texts()[:20])
    check("it finds the TV", ph.tap(r"^(install|установить)$")); time.sleep(3); ph.shot("03-installing"); box.shot("04-tv-asks"); say("tv texts", box.texts()[:12])
    box.tap(r"always allow"); box.tap(r"^(allow|ok)$")
    for i in range(30):
        time.sleep(5)
        if any(re.search(r"done!|готово|did not work|не получилось", t, re.I) for t in ph.texts()): break
    ph.shot("05-done"); say("texts", ph.texts()[:20])
    check("Halal TV is on the TV", PKG in box.sh(f"pm list packages {PKG}")); time.sleep(12)
    box.shot("06-tv-welcome"); check("and it opened there", box.front().startswith(PKG), box.front())
    ops = box.sh(f"appops get {PKG}"); check("with the rights the welcome would ask for", re.search(r"GET_USAGE_STATS: allow", ops) and re.search(r"SYSTEM_ALERT_WINDOW: allow", ops), ops[:200].replace("\n", " "))
    check("both still run", ph.alive() and box.alive()); say("page errors", ph.web()[:6], box.web()[:6])
    # the other way: the phone hands its file to the TV's browser
    ph.close(); box.close()


def main():
    global OUT
    mode, api, kind, apk, out = sys.argv[1:6]
    OUT = pathlib.Path(out); OUT.mkdir(parents=True, exist_ok=True)
    try: (tv if mode == "tv" else phone)(api, kind, apk)
    finally:
        print("\n".join(("ok    " if ok else "FAIL  ") + w + (f"  ({n})" if n and not ok else "") for w, ok, n in checks), flush=True)
    sys.exit(0 if checks and all(ok for _, ok, _ in checks) else 1)


main()

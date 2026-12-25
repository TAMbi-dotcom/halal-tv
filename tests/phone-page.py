#!/usr/bin/env python3
"""The phone screen (on-tv/web/phone) with a pretend app behind it: walks through an installation and, with a
folder as argument, saves a picture of every screen. Needs Playwright and Chrome (or its own Chromium).

    python3 tests/phone-page.py [pictures/]
"""
import json, os, pathlib, shutil, sys
from playwright.sync_api import sync_playwright

PAGE = (pathlib.Path(__file__).resolve().parent.parent / "on-tv/web/phone/index.html").as_uri()
OUT = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else None
NAMES = {"ru": ("Mi Box в гостиной", "TCL в спальне", "Кухня"), "en": ("Living room Mi Box", "Bedroom TCL", "Kitchen"),
         "ar": ("Mi Box غرفة الجلوس", "TCL غرفة النوم", "المطبخ"), "tr": ("Salondaki Mi Box", "Yatak odası TCL", "Mutfak")}
TVS = [
    {"ip": "192.168.1.50", "name": "Mi Box в гостиной", "model": "MIBOX4", "adb": True, "tls": 0, "pair": 0, "halal": "", "cast": True},
    {"ip": "192.168.1.60", "name": "TCL в спальне", "model": "Smart TV Pro", "adb": False, "tls": 0, "pair": 0, "halal": "", "cast": True},
    {"ip": "192.168.1.73", "name": "Google TV Streamer", "model": "", "adb": False, "tls": 38211, "pair": 41877, "halal": "", "cast": True},
    {"ip": "192.168.1.85", "name": "Кухня", "model": "", "adb": True, "tls": 0, "pair": 0, "halal": "0.1.0", "cast": False},
]
FAKE = """
window.calls = [];
window.PHONE = {
  info: () => JSON.stringify(window.INFO), scan: () => calls.push('scan'),
  install: (h, p) => calls.push('install ' + h + ':' + p), pair: (h, p, c) => calls.push('pair ' + h + ':' + p + ' ' + c),
  share: () => { calls.push('share'); return '192.168.1.5:8080'; }, remote: (h) => calls.push('remote ' + h), site: () => calls.push('site'),
  tellFriend: (t) => calls.push('friend'), thisIsTheTv: () => calls.push('tv')
};
window.INFO = {version: '0.2.0', ip: '192.168.1.5', ask: false, port: 5400, site: ''};
"""


def main():
    exe = next((p for p in ("/usr/bin/google-chrome", shutil.which("chromium") or "") if p and os.path.exists(p)), None)
    with sync_playwright() as pw:
        b = pw.chromium.launch(executable_path=exe, args=["--no-sandbox", "--allow-file-access-from-files"])
        for lang in ("ru", "ar", "en", "tr"):
            for tv, name in zip((TVS[0], TVS[1], TVS[3]), NAMES[lang]): tv["name"] = name
            cx = b.new_context(viewport={"width": 393, "height": 851}, device_scale_factor=2, locale=lang)
            pg = cx.new_page()
            errors = []
            pg.on("pageerror", lambda e: errors.append(str(e)))
            pg.add_init_script(FAKE)
            pg.goto(PAGE)
            shot = lambda n, full=False: OUT and pg.screenshot(path=str(OUT / f"phone-{lang}-{n}.png"), full_page=full)
            if OUT: OUT.mkdir(parents=True, exist_ok=True)
            calls = lambda: pg.evaluate("calls.splice(0)")
            tell = lambda name, data: pg.evaluate(f"phone.{name}({json.dumps(data)})")
            wide = lambda: pg.evaluate("document.documentElement.scrollWidth <= innerWidth")
            assert calls() == ["scan"]
            shot("1-looking")
            tell("found", TVS[:1]); tell("scanned", TVS)
            assert pg.locator(".tv").count() == 4 and wide(); shot("2-found", True)
            pg.locator('[data-do="remote"]').click(); assert calls() == ["remote 192.168.1.85"]
            # the Mi Box: USB debugging is on
            pg.locator('[data-do="install"]').first.click(); assert calls() == ["install 192.168.1.50:5555"]
            tell("step", {"step": "allow", "percent": 0}); shot("3-allow")
            assert pg.evaluate("phone.back()") is True and pg.locator(".steps").count() == 1   # Back does not break it off
            tell("step", {"step": "copying", "percent": 1}); tell("step", {"step": "copying", "percent": 62})
            assert "62%" in pg.locator(".steps .now").inner_text(); shot("4-copying")
            tell("step", {"step": "installing", "percent": 0}); tell("step", {"step": "done", "percent": 100}); shot("5-done")
            pg.locator('[data-do="friend"]').click(); assert calls() == ["friend"]
            pg.locator('[data-do="again"]').click(); assert calls() == ["scan"]
            tell("scanned", TVS)
            # every reason it can stop for has a sentence
            pg.locator('[data-do="install"]').first.click(); calls()
            for why in "unreachable refused old slow space copy other_key newer blocked failed".split():
                tell("stopped", {"why": why}); assert "w_" not in pg.locator(".note.bad").inner_text(), why
            shot("6-stopped")
            pg.locator('[data-do="retry"]').click(); assert calls() == ["install 192.168.1.50:5555"]
            tell("stopped", {"why": "refused"}); assert pg.evaluate("phone.back()") is True
            # wireless debugging: the code, then the installation over the other port
            pg.locator('[data-do="code"]').click(); pg.locator("#code").fill("12345"); pg.locator('[data-do="pair"]').click(); assert calls() == []
            pg.locator("#code").fill("123456"); shot("7-code"); pg.locator('[data-do="pair"]').click()
            assert calls() == ["pair 192.168.1.73:41877 123456"]
            tell("paired", {"ok": True}); assert calls() == ["install 192.168.1.73:38211"]
            tell("stopped", {"why": "failed"}); pg.evaluate("phone.back()")
            # a TV that needs a step of its own: Downloader and the phone's address
            pg.locator('[data-do="how"]').click(); assert calls() == ["share"]
            assert "192.168.1.5:8080" in pg.locator(".addr").inner_text() and wide(); shot("8-downloader", True)
            tell("sent", {"percent": 40}); assert "40" in pg.locator("#sent").inner_text()
            assert pg.evaluate("phone.back()") is True; shot("9-kinds")
            for r in ("yaos", "salute", "fire", "other"):
                pg.locator(f'[data-r="{r}"]').click(); assert wide(), r; shot("r-" + r, True); pg.evaluate("phone.back()")
            pg.evaluate("phone.back()"); assert pg.evaluate("phone.back()") is False   # the first screen: Back closes the app
            # no Wi-Fi, and a box this app took for a phone
            pg.evaluate("INFO.ip = ''; INFO.ask = true"); calls(); pg.locator('[data-do="again"]').click(); assert calls() == []; shot("a-nowifi")
            pg.locator('[data-do="thisTv"]').click(); assert calls() == ["tv"]
            assert not errors, errors
            print("ok:", lang)
            cx.close()
        b.close()


main()

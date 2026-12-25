#!/usr/bin/env python3
"""The pictures of the install page (site/img): the real home, drawn from tv-home/web with sample data, in
each of the page's languages. Needs Playwright, Pillow and Chrome (or its own Chromium).

    python3 scripts/site-shots.py            all of them
    python3 scripts/site-shots.py ru home    only the Russian ones whose name starts with home
"""
import functools, http.server, io, json, os, pathlib, shutil, sys, threading
from PIL import Image
from playwright.sync_api import sync_playwright

ROOT = pathlib.Path(__file__).resolve().parent.parent
OUT = ROOT / "site/img"
AT = "2026-12-25T11:10:00Z"   # a Friday afternoon
PLACES = {
    "ru": {"name": "Казань", "lat": 55.79, "lon": 49.12, "timezone": "Europe/Moscow", "country": "RU", "region": "TA"},
    "en": {"name": "London", "lat": 51.51, "lon": -0.13, "timezone": "Europe/London", "country": "GB"},
    "ar": {"name": "الرياض", "lat": 24.69, "lon": 46.72, "timezone": "Asia/Riyadh", "country": "SA"},
    "tr": {"name": "İstanbul", "lat": 41.01, "lon": 28.95, "timezone": "Europe/Istanbul", "country": "TR"},
}
# name, query, what to press, milliseconds to wait after the page is up
SHOTS = [
    ("home", "scenes=desert", [], 0),
    ("mosque", "scenes=courtyard", [], 0),
    ("ayat", "scenes=desert&smartidle_sec=1", [], 14000),
    ("setup", "scenes=desert&welcome=1", ["Enter", 500, "Enter", 700], 0),
]


def main():
    only = sys.argv[1:]
    handler = functools.partial(http.server.SimpleHTTPRequestHandler, directory=str(ROOT))
    handler.log_message = lambda *a: None
    srv = http.server.ThreadingHTTPServer(("127.0.0.1", 0), type("Quiet", (http.server.SimpleHTTPRequestHandler,), {
        "__init__": lambda self, *a, **k: http.server.SimpleHTTPRequestHandler.__init__(self, *a, directory=str(ROOT), **k), "log_message": lambda *a: None}))
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    base = f"http://127.0.0.1:{srv.server_address[1]}/tv-home/web/index.html?mock&empty&people=0&apps=site&"
    OUT.mkdir(parents=True, exist_ok=True)
    exe = next((p for p in ("/usr/bin/google-chrome", shutil.which("chromium") or "") if p and os.path.exists(p)), None)
    with sync_playwright() as pw:
        b = pw.chromium.launch(executable_path=exe, args=["--no-sandbox"])
        for lang, place in PLACES.items():
            for name, q, keys, more in SHOTS:
                if only and (lang != only[0] or (len(only) > 1 and not name.startswith(only[1]))): continue
                cx = b.new_context(viewport={"width": 1920, "height": 1080}, timezone_id=place["timezone"], locale=lang)
                pg = cx.new_page()
                pg.clock.install(time=AT)
                pg.route("**/api.open-meteo.com/**", lambda r: r.fulfill(json={"current": {"temperature_2m": {"ru": -6, "en": 7, "ar": 19, "tr": 11}[lang], "weather_code": 1, "is_day": 1}}))
                rec = {"s": {"place": place, "lang": lang}, "updated": 1, "pending": False}
                pg.add_init_script(f"try {{ localStorage.setItem('mock:tvhome.settings', {json.dumps(json.dumps(rec))}); }} catch (e) {{}}")
                pg.goto(base + f"lang={lang}&{q}&tz={place['timezone']}&country={place['country']}")
                pg.wait_for_timeout(3000 + more)
                for k in keys:
                    if isinstance(k, int): pg.wait_for_timeout(k)
                    else: pg.keyboard.press(k)
                im = Image.open(io.BytesIO(pg.screenshot())).convert("RGB").resize((1280, 720), Image.LANCZOS)
                im.save(OUT / f"{name}-{lang}.webp", quality=80, method=6)
                print(name, lang, (OUT / f"{name}-{lang}.webp").stat().st_size // 1024, "KB")
                cx.close()
        b.close()


main()

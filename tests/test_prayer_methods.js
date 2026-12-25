// The boards Halal TV follows by itself (prayer.js, OWN), against the timetables they publish, and the
// method and Asr each country starts with. Run: node tests/test_prayer_methods.js
"use strict";
const fs = require("fs"), path = require("path"), vm = require("vm"), assert = require("assert");
const web = path.join(__dirname, "..", "tv-home", "web");
const window = {};
const ctx = vm.createContext({ window, self: window, console, Date, Intl, Math, JSON, isFinite, isNaN });
vm.runInContext(fs.readFileSync(path.join(web, "vendor/adhan.min.js"), "utf8") + "\n;if (typeof adhan !== 'undefined') window.adhan = adhan;", ctx);
vm.runInContext(fs.readFileSync(path.join(web, "prayer.js"), "utf8"), ctx);
const P = window.HalalPrayer;
const KEYS = ["fajr", "sunrise", "dhuhr", "asr", "maghrib", "isha"];
const mins = (s) => { const [h, m] = s.split(":").map(Number); return h * 60 + m; };

// place, published rows: "date fajr sunrise dhuhr asr maghrib isha"
const BOARDS = [
  { name: "Kazan (dumrt.ru, 2026)", tol: 2, place: { lat: 55.79, lon: 49.12, timezone: "Europe/Moscow", country: "RU", region: "TA" }, rows: `
    2026-01-01 05:53 08:14 11:48 13:34 15:22 17:19
    2026-03-01 04:32 06:35 11:56 15:21 17:18 19:00
    2026-04-15 02:07 04:39 11:44 16:32 18:50 20:50
    2026-05-01 00:43 04:01 11:41 16:53 19:22 21:47
    2026-06-21 00:58 02:59 11:46 17:35 20:33 22:03
    2026-08-01 01:48 03:49 11:50 17:14 19:51 21:21
    2026-09-01 02:21 04:48 11:44 16:24 18:39 20:33
    2026-12-25 05:51 08:13 11:44 13:28 15:15 17:13` },
  { name: "Moscow (umma.ru, December 2026)", tol: 2, place: { lat: 55.75, lon: 37.62, timezone: "Europe/Moscow", country: "RU" }, rows: `
    2026-12-01 06:18 08:30 12:24 13:46 16:07 17:57
    2026-12-10 06:28 08:43 12:27 13:43 16:02 17:54
    2026-12-20 06:36 08:52 12:32 13:45 16:02 17:56
    2026-12-31 06:39 08:54 12:38 13:52 16:11 18:04` }
];
for (const f of ["muftyat-almaty.json", "muftyat-astana.json"]) {
  const j = JSON.parse(fs.readFileSync(path.join(__dirname, "timetables", f), "utf8"));
  BOARDS.push({ name: j.name, tol: 2, place: Object.assign({ timezone: "Asia/Almaty", country: "KZ" }, j.place), rows: j.rows.join("\n") });
}

let checked = 0, worst = 0;
for (const b of BOARDS) {
  const c = P.settings({ place: b.place });
  for (const line of b.rows.trim().split("\n")) {
    const [day, ...want] = line.trim().split(/\s+/), [y, m, d] = day.split("-").map(Number);
    const got = P.timesFor(c, b.place, new Date(Date.UTC(y, m - 1, d, 9)));
    KEYS.forEach((k, i) => {
      const p = new Intl.DateTimeFormat("en-GB", { timeZone: b.place.timezone, hour: "2-digit", minute: "2-digit", hour12: false }).format(got[k]);
      let diff = mins(p.replace(/^24/, "00")) - mins(want[i]);
      if (diff > 720) diff -= 1440; if (diff < -720) diff += 1440;
      worst = Math.max(worst, Math.abs(diff));
      assert(Math.abs(diff) <= b.tol, `${b.name} ${day} ${k}: ours ${p}, theirs ${want[i]}`);
      checked++;
    });
  }
}

// a place with no country keeps Diyanet, as before 0.2; a choice is never overruled by the country
const s = (place, prayer) => { const c = P.settings({ place, prayer }); return c.method + "/" + c.madhab + (c.auto ? "/auto" : ""); };
assert.strictEqual(s(undefined), "Turkey/shafi/auto");
assert.strictEqual(s({ lat: 36.9, lon: 30.7 }), "Turkey/shafi/auto");
assert.strictEqual(s({ country: "TR" }), "Turkey/shafi/auto");
assert.strictEqual(s({ country: "RU" }), "Russia/shafi/auto");
assert.strictEqual(s({ country: "RU", region: "TA" }), "Tatarstan/hanafi/auto");
assert.strictEqual(s({ country: "KZ" }), "Kazakhstan/hanafi/auto");
assert.strictEqual(s({ country: "SA" }), "UmmAlQura/shafi/auto");
assert.strictEqual(s({ country: "DE" }), "MuslimWorldLeague/shafi/auto");
assert.strictEqual(s({ country: "KZ" }, { method: "Turkey", madhab: "shafi" }), "Turkey/shafi");
assert.strictEqual(s({ country: "KZ" }, { method: "Gone" }), "Kazakhstan/hanafi/auto");
// every method gives six times in order, at a low and at a high latitude, in winter and in summer
const ids = ["Turkey", "Russia", "Russia16", "Tatarstan", "Kazakhstan", "Uzbekistan", "MuslimWorldLeague", "UmmAlQura", "Egyptian", "Karachi",
  "NorthAmerica", "MoonsightingCommittee", "Dubai", "Kuwait", "Qatar", "Singapore", "Tehran"];
for (const id of ids) for (const [lat, lon, tz] of [[21.42, 39.83, "Asia/Riyadh"], [59.94, 30.31, "Europe/Moscow"]]) for (const mo of [0, 5]) {
  const place = { lat, lon, timezone: tz }, t = P.timesFor(P.settings({ place, prayer: { method: id } }), place, new Date(Date.UTC(2026, mo, 21, 9)));
  for (let i = 1; i < KEYS.length; i++) assert(t[KEYS[i]] > t[KEYS[i - 1]], `${id} at ${lat}: ${KEYS[i]} is not after ${KEYS[i - 1]}`);
}
console.log(`ok: ${checked} published times matched (furthest ${worst} min), ${ids.length} methods in order`);

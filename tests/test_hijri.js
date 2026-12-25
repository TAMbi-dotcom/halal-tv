// The Hijri date (tv-home/web/prayer.js). Two things must hold on every TV:
//   - the words are Halal TV's own. An older WebView adds its own era to a Hijri year: a Mi Box S
//     (Android 9) wrote "16 раджаб 1448 г. до н. э.", "before Christ". Nothing of that may show, in
//     any language;
//   - the calendar is Umm al-Qura, the same day for day as ICU's islamic-umalqura.
// Run: node tests/test_hijri.js
const fs = require("fs"), path = require("path"), vm = require("vm"), assert = require("assert");
const web = path.join(__dirname, "..", "tv-home", "web");
const src = fs.readFileSync(path.join(web, "prayer.js"), "utf8");
const i18n = fs.readFileSync(path.join(web, "i18n.js"), "utf8");
const LANGS = [...i18n.matchAll(/\{ id: "([^"]+)", name: "[^"]+", locale: "([^"]+)"/g)].map((m) => [m[1], m[2]]);
assert(LANGS.length >= 13, "the languages were read from i18n.js");

// prayer.js on a TV: `Intl` as given, the language and its locale from I18N.
function tv(lang, locale, intl) {
  const window = { I18N: { lang: () => lang, locale: () => locale } };
  const ctx = vm.createContext({ window, Intl: intl, console, Date, Math, JSON, String, isFinite, parseInt });
  vm.runInContext(src, ctx);
  return window.HalalPrayer;
}

// An old WebView: any Islamic calendar comes with a wrong era, the way the Mi Box S wrote it.
const oldIntl = {
  DateTimeFormat: function (loc, o) {
    const real = new Intl.DateTimeFormat(loc.replace(/-u-ca-islamic[^-]*/, ""), o);
    if (!/islamic/.test(loc)) return real;
    return { format: () => "16 раджаб 1448 г. до н. э.", formatToParts: () => [{ type: "year", value: "-622" }] };
  }
};

const place = { lat: 36.8969, lon: 30.7133, timezone: "Europe/Istanbul" };
const c0 = { hijri_adj: 0 };
const noon = new Date(Date.UTC(2026, 11, 25, 9));   // 25 December 2026, 12:00 in Antalya: 16 Rajab 1448
const WANT = {
  en: "16 Rajab 1448 AH", ru: "16 раджаба 1448 г. по хиджре", tr: "16 Recep 1448", es: "16 de rayab de 1448 de la hégira",
  "es-MX": "16 de rayab de 1448 de la hégira", it: "16 rajab 1448 dell’Egira", de: "16. Radschab 1448 n. H.",
  fr: "16 rajab 1448 de l’hégire", nl: "16 radjab 1448 AH", pl: "16 radżab 1448 AH", cs: "16. radžab 1448 AH",
  pt: "16 de rajab de 1448 da Hégira", "sr-Latn-RS": "16. redžeb 1448. h. g."
};
const BAD = /до\s*н\.?\s*э|\bн\.\s*э|до\s+Р\.?\s*Х|\bBCE?\b|\bv\.\s*Chr|av\.\s*J|a\.\s*C\.|MÖ|p\.n\.e|př\.\s*n|ق\.?\s*م/i;

for (const [lang, locale] of LANGS) {
  for (const [which, intl] of [["old", oldIntl], ["new", Intl]]) {
    const P = tv(lang, locale, intl);
    const s = P.hijriText(noon, c0, place);
    if (lang === "ar") assert(/^(16|١٦) رجب (1448|١٤٤٨) هـ$/.test(s), which + " WebView, ar: " + s);
    else assert.strictEqual(s, WANT[lang], which + " WebView, " + lang);
    for (let i = 0; i < 360; i += 3) {
      const t = P.hijriText(new Date(noon.getTime() + i * 864e5), c0, place);
      assert(t && !BAD.test(t) && !/undefined|\{|NaN/.test(t), lang + ": " + t);
    }
  }
}

// The months by name, once through a year, in the genitive a Russian date needs.
{
  const P = tv("ru", "ru-RU", oldIntl), seen = [];
  for (let i = 0; i < 354; i++) {
    const m = P.hijriText(new Date(Date.UTC(2026, 5, 16 + i, 9)), c0, place).replace(/^\d+ | \d+ г\. по хиджре$/g, "");
    if (seen[seen.length - 1] !== m) seen.push(m);
  }
  assert.strictEqual(seen.join(","), "мухаррама,сафара,раби-уль-авваля,раби-уль-ахира,джумада-ль-уля,джумада-ль-ахира,раджаба,шаабана,рамадана,шавваля,зуль-каада,зуль-хиджжа");
}

// Day for day the same as ICU's Umm al-Qura, over the whole table (2018 to 2077).
{
  const P = tv("en", "en-AU", Intl), M = "Muharram,Safar,Rabi al-Awwal,Rabi al-Akhir,Jumada al-Ula,Jumada al-Akhirah,Rajab,Sha'ban,Ramadan,Shawwal,Dhul-Qa'dah,Dhul-Hijjah".split(",");
  const icu = new Intl.DateTimeFormat("en-u-ca-islamic-umalqura-nu-latn", { year: "numeric", month: "numeric", day: "numeric", timeZone: "UTC" });
  const utc = { timezone: "UTC" };
  let n = 0;
  for (let d = Date.UTC(2018, 8, 11, 12); d < Date.UTC(2077, 10, 17); d += 864e5) {
    const r = {};
    for (const p of icu.formatToParts(new Date(d))) r[p.type] = parseInt(p.value, 10);
    assert.strictEqual(P.hijriText(new Date(d), c0, utc), `${r.day} ${M[r.month - 1]} ${r.year} AH`, new Date(d).toISOString());
    n++;
  }
  assert(n > 21600, "checked " + n + " days");
  // outside the table (a TV whose clock is not set yet): no date rather than a wrong one
  assert.strictEqual(P.hijriText(new Date(0), c0, utc), "");
  assert.strictEqual(P.hijriText(new Date(Date.UTC(2090, 0, 1)), c0, utc), "");
}

// The correction in Home settings moves the date, over a month's end too; and the day is the place's.
{
  const P = tv("en", "en-AU", Intl), utc = { timezone: "UTC" };
  const d = new Date(Date.UTC(2027, 1, 8, 12));   // 1 Ramadan 1448
  assert.strictEqual(P.hijriText(d, { hijri_adj: 0 }, utc), "1 Ramadan 1448 AH");
  assert.strictEqual(P.hijriText(d, { hijri_adj: -1 }, utc), "30 Sha'ban 1448 AH".replace("30", String(29 + (P.hijriText(new Date(Date.UTC(2027, 1, 7, 12)), { hijri_adj: 0 }, utc).startsWith("30") ? 1 : 0))));
  assert.strictEqual(P.hijriText(d, { hijri_adj: 1 }, utc), "2 Ramadan 1448 AH");
  const late = new Date(Date.UTC(2026, 11, 25, 22));   // still 25 December in London, already the 26th in Antalya
  assert.strictEqual(P.hijriText(late, c0, { timezone: "Europe/London" }), "16 Rajab 1448 AH");
  assert.strictEqual(P.hijriText(late, c0, place), "17 Rajab 1448 AH");
}
console.log("ok: Hijri date, " + LANGS.length + " languages, 1440 to 1500 AH");

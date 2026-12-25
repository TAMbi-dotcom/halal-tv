# Keeping up with couch-tv

Halal TV started from a snapshot of couch-tv, not a GitHub fork, so newer couch-tv changes are read one by one
and the ones that matter here are brought over.

- Upstream: https://github.com/Seagey/couch-tv
- Imported at: `f67d3717d9647f53d4d85b5df9736323c65ebc80` (14 November 2026)
- **Read through up to: `fda5a2e5` (0.13.45, 25 December 2026)**

## Next time

```sh
git remote add upstream https://github.com/Seagey/couch-tv.git   # once
git fetch upstream main
git log --oneline fda5a2e5..upstream/main -- on-tv/android/app/src on-tv/web tv-home/web remote/src
git show <commit> -- on-tv tv-home/web remote/src | git apply --3way    # one change at a time, then test
```

Then move "Read through up to" on, and add what came over to the list below. A full merge is not worth it: more
than half of couch-tv's changes are for things this fork does not have (see "Left out").

## Brought over

By their couch-tv commits, so that nobody looks for them twice.

- **Faster drawing on weak TVs.** Glass drawn once per scene (`frost.js`: ea488410, 6ac04154, 51e56d31), the glint by a
  transform, tiles kept instead of built again (849ffc26, cdaddb26), focus moved in place in the settings (63f2e039),
  Lighter home without the filters it had left on (733c53ba), and the TV measuring itself and turning the lighter look
  on (4e5d96da, aad99629, 599ca2f5, 41495c7f, b7e32c1d).
- **Coming back to the home.** A picture of it stands in until the live page has drawn (41c3385c, 22007381), black
  while it starts and one fade in (a7ebea1f), no rescan of the apps in the way of the first presses (d6dd5c60), the
  page's files not fetched again (7b68c0a4), rest while an app covers it (d322c5e3, a717193c), the page built again
  when Android ended its renderer or the TV slept long (53b8d3dc).
- **The remote.** Arrows go round at the ends (1399155a, b903736f, df03e367), Up folds More apps (fcbfa0a1), the mic
  and search buttons open the TV's assistant (b13b50b0), no line round the screen (bec96944), no work on the first
  key press (8cd73d0e).
- **Home.** Inputs tile (a66e1ecc, 3847a4ce for CVTE TVs), gear menu with network, Bluetooth and Screen off
  (4d50dca1, 2ac6d48c), many apps in Classic and OLED (45ff7ce7), the TV's own 12 or 24 hours (5a4d74a7), settings
  lines with no button in reach (20642a55, c62f5e18, ea097f5a), icons keep their shape (0136beef), Keep watching
  pictures tried again (00153930).
- **The phone.** Key presses without a new process each (717ed7a7), a keyboard button (6c50e8c2), the song card never
  holds the others up (85617d26), wrong codes lock pairing for a while (4d7b3e05, 04e294bb).
- **The app.** A background check never raises "Allow USB debugging?" in a loop (cad0b573), `startForeground` on every
  start (4f715de8), late events of old Fire OS (3d2b4ab5), an exact title for a history card (6ea94ae9), Jellyfin and
  RTP Play (b811e13e), a clear answer to a failed pairing (549b3694).

Changed on the way:

- The picture of the home older than three minutes is shown out of focus, so that nobody reads old prayer times.
- "Playing, but standing still" (6ea94ae9) counts only fresh reports of the same place (`StandStill.kt`). Apps that tell
  Android their place once and leave the rest to the clock were taken for paused, which kept them out of Keep watching
  and would have let the smart idle timer switch the TV off during a film.
- On again after standby is a small version of our own (`FireHome.onWake`): over the TV's own home only.
- Requests from other sites' pages are refused by plain rules of our own (`RequestRules.kt`, after couch-tv #386).
- Hidden apps leave Keep watching too (`Store.hiddenApps`, after couch-tv #504).

## Left out, and why

- For other TVs or with a computer: the bridge, Samsung, LG, Roku, VIDAA, VIZIO, Panasonic, Philips, TiVo, Apple TV,
  Vega OS, Docker, two TVs in sync.
- Accounts, payments and services: Studio designs, widgets, bookings, Spotify, Ask AI, smart home, Matter.
- Content that does not fit here: the Christmas theme, Shabbat times, soundscapes and music.
- Not needed: the setup app's new design (Halal TV has its own welcome), the long "Fix it" cards after standby,
  holding Home on Fire TV (`HomeKey.kt` does it), rows of Watch Next per person, Inter clock fonts.
- Worth asking people about: Romanian, Simplified Chinese, Korean and Bulgarian; the digits ٠١٢٣ (574c09e3); larger
  text; another name or picture for a tile (0c151cc9); backgrounds by the time of day.

## Of our own, and worth offering to couch-tv

`HomeKey.kt` (the Home button with no permission up to Android 9), `FireHome.startBySystem` (Home at once on Android
10 and 11), the phone that installs the TV app (`PhoneActivity`, `TvInstall`), `AppList.kt`, `StandStill.kt`, kids mode
right to left, and `tests/emulator.py`.

## Where Halal TV touches couch-tv's own files

- `tv-home/web/app.js`: the prayer section and card (`prayerRows`, `renderPrayer`), the Halal scenes (`halalScene`),
  the ayat idle action, the streaming question (`streamAsk`, `hideStreaming`), the welcome, the city and its clock, the
  phone row in the gear menu, and the repository link.
- `tv-home/web/i18n.js`: `S.ru`, `S.ar`, the Halal strings block, `brand()`, the NEWER block; Hebrew removed.
- `tv-home/web/index.html`, `app.css` (sections at the end), `kids.js` (`prayerLine`, right to left).
- `remote/src/i18n.js`: `S.ru`, `S.ar`, brand replacement. `on-tv/web/shim.js`: the pairing box in every language.
- `bridge/config.py`, `bridge/claude.py`: language lists.
- On-TV app: the application id is `org.halaltv.tv`; the code keeps couch-tv's package, `dev.couchtv.ontv`.
- Tests that count languages.

New files: `tv-home/web/prayer.js`, `ayat.js`, `ayat-data.js`, `names-data.js`, `cities.js`, `welcome.js`,
`welcome-words.js`, `vendor/`, `fonts/amiri-quran*`, `backgrounds/halal/`, `site/`, `scripts/build-site.py`,
`tests/emulator.py`, and in the app `HomeKey.kt`, `HomeAsk.kt`, `HomeRole.kt`, `PrayerNotify.kt`, `PhoneActivity.kt`,
`TvInstall.kt`, `AppList.kt`, `RequestRules.kt`, `StandStill.kt`.

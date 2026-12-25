// Halal TV: the welcome, the first time the TV app opens. Language, city, today's prayer times to compare
// with the mosque, the Home button, reminders over films, the streaming services, and a code for the phone.
// Everything here is also in Home settings; the welcome only puts it in one line, so nobody has to find it.
//
// app.js loads this file (with welcome-words.js, cities.js and welcome.css) only when it is needed, and hands
// over what it can do: open(ctx) with ctx = { tv: window.TVOS, upd: window.TVUP, ST, save, keep, kept, setLang,
// choosePlace, geocode, regionOf, place, clock24, streaming, hideStreaming, t, closed, only }.
// `only`: one step by itself ("home", "notes", "phone"), from Home settings. Written for the oldest WebView
// couch-tv supports, so no arrow functions, no ?. and no flex gap.
(function () {
  "use strict";

  var C = null, el = null, on = false, ORDER = ["lang", "city", "times", "home", "notes", "stream", "done"];
  var step = "", foc = 0, opts = [], input = null, pollT = null, waitT = null, nextT = null, geoT = null, ticket = 0;
  var find = { on: false, q: "", list: [], busy: false, net: true }, lastCity = null, homeAt = "", homeFacts = {}, notesOk = false, link = null, linkKey = "", updOn = true;

  function esc(s) {
    return String(s == null ? "" : s).replace(/[&<>"']/g, function (c) { return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]; });
  }
  function lang() { var l = window.I18N.lang(); return l === "es-MX" ? "es" : l; }
  function w(k, vars) {
    var all = window.HALAL_WELCOME_WORDS || {}, s = (all[lang()] || {})[k];
    if (s == null) s = (all.en || {})[k];
    if (s == null) s = k;
    s = s.replace(/Wi-Fi/g, "Wi\u2011Fi");   // never broken at the end of a line
    return vars ? s.replace(/\{(\w+)\}/g, function (m, x) { return vars[x] != null ? vars[x] : m; }) : s;
  }
  function call(name) {   // window.TVOS from a page: a missing method (an older app, a browser) is simply no answer
    try { return C.tv && typeof C.tv[name] === "function" ? C.tv[name].apply(C.tv, Array.prototype.slice.call(arguments, 1)) : null; } catch (e) { return null; }
  }
  function json(name) { try { return JSON.parse(call(name) || "{}") || {}; } catch (e) { return {}; } }
  var facts = {};

  // ---------------------------------------------------------------- which steps this TV needs

  function needed(s) {
    if (s === "home") return !!(C.tv && C.tv.requestHome) && call("homeState") === "ask" || homeAt === "done" && step === "home";
    if (s === "notes") return !!(C.tv && C.tv.openAccess) && (!!json("home").notes_ask || step === "notes");
    if (s === "stream") return C.streaming().length > 0;
    return true;
  }
  function steps() { return C.only ? [C.only] : ORDER.filter(needed); }
  function go(s) {
    clearTimeout(waitT); clearTimeout(nextT); clearInterval(pollT);
    step = s; foc = 0; find = { on: false, q: "", list: [], busy: false, net: true }; notesOk = false;
    if (s === "home") { homeFacts = json("home"); homeAt = ""; }
    if (s === "done" || s === "phone") { readLink(); pollT = setInterval(readLink, 3000); }
    if (!C.only) C.keep("tvhome.welcome", { step: s });
    render(true);
    if (s === "home" && C.only) startHome();
  }
  function next() {
    if (C.only) { close(); return; }
    var list = steps(), i = list.indexOf(step);
    if (i < 0) { i = -1; ORDER.forEach(function (s, n) { if (n <= ORDER.indexOf(step) && list.indexOf(s) >= 0) i = list.indexOf(s); }); }
    if (i + 1 < list.length) go(list[i + 1]); else close();
  }
  function prev() {
    var list = steps(), at = ORDER.indexOf(step);
    for (var i = list.length - 1; i >= 0; i--) if (ORDER.indexOf(list[i]) < at) { go(list[i]); return true; }
    return false;
  }

  // ---------------------------------------------------------------- the cities

  function plain(s) {
    s = String(s || "").toLowerCase().replace(/ё/g, "е").replace(/ı/g, "i").replace(/[أإآ]/g, "ا").replace(/ة/g, "ه").replace(/ى/g, "ي");
    try { s = s.normalize("NFD").replace(/[\u0300-\u036f]/g, ""); } catch (e) {}
    return s.replace(/[’'`ʼ\-\s]+/g, " ").trim();
  }
  function country(cc) {
    try { return new Intl.DisplayNames([window.I18N.locale()], { type: "region" }).of(cc) || ""; } catch (e) { return ""; }
  }
  function cityOf(r) {
    var l = lang(), own = (window.HALAL_CITY_LOCAL || {})[r[0]] === l.slice(0, 2) ? r[8] : "";
    return { name: (l === "ru" ? r[5] : l === "ar" ? r[6] : l === "tr" ? r[7] : own) || r[4], country: r[0], lat: r[2], lon: r[3],
      timezone: (window.HALAL_ZONES || [])[r[1]] || "auto", region: C.regionOf(r[0], /^(Kazan|Naberezhnye Chelny|Nizhnekamsk|Almetyevsk)$/.test(r[4]) ? "Tatarstan" : ""), area: "" };
  }
  // The TV's own time zone and country say where it stands, near enough: those cities come first, no typing.
  function near() {
    var rows = window.HALAL_CITIES || [], zones = window.HALAL_ZONES || [], cur = C.ST.place;
    var list = rows.map(function (r, i) {
      return { r: r, i: i, s: (zones[r[1]] === facts.timezone ? 4 : 0) + (r[0] === facts.country ? 2 : 0) + (cur && cur.lat === r[2] && cur.lon === r[3] ? 8 : 0) };
    }).sort(function (a, b) { return b.s - a.s || a.i - b.i; });
    var many = list.length && list[0].s ? list.filter(function (x) { return x.s; }) : list;
    return many.slice(0, 16).map(function (x) { return cityOf(x.r); });
  }
  function local(q) {
    var p = plain(q), a = [], b = [];
    (window.HALAL_CITIES || []).forEach(function (r) {
      var names = [r[4], r[5], r[6], r[7], r[8]].map(plain);
      if (names.some(function (n) { return n && n.indexOf(p) === 0; })) a.push(r);
      else if (names.some(function (n) { return (" " + n).indexOf(" " + p) > 0; })) b.push(r);   // "Petersburg", "Novgorod"
    });
    return a.concat(b).slice(0, 8).map(function (r) { var c = cityOf(r); c.area = country(c.country); return c; });
  }
  function typed(now) {
    var q = input ? input.value.trim() : find.q;
    find.q = q; clearTimeout(geoT);
    var mine = ++ticket;
    if (q.length < 2) { find.list = []; find.busy = false; refreshList(); return; }
    var here = local(q);
    find.list = here; find.busy = true; refreshList();
    geoT = setTimeout(function () {
      C.geocode(q).then(function (list) {
        if (mine !== ticket) return;
        find.net = true; find.busy = false;
        find.list = here.concat(list.filter(function (p) {
          return !here.some(function (x) { return Math.abs(x.lat - p.lat) < 0.15 && Math.abs(x.lon - p.lon) < 0.15; });
        })).slice(0, 12);
        refreshList();
      }, function () { if (mine === ticket) { find.net = false; find.busy = false; refreshList(); } });
    }, now ? 0 : 500);
  }

  // ---------------------------------------------------------------- the right side

  // Today's six times for a place, as the household's method has them now.
  function timesCard(place, big) {
    var P = window.HalalPrayer, now = new Date(), c = P.settings({ prayer: C.ST.prayer, place: place }), rows = P.table(c, place, now, C.clock24());
    if (!rows) return "";
    return '<div class="wc' + (big ? " big" : "") + '"><div class="wc-h"><b>' + esc(place.name || place.place) + "</b><span>" + esc(P.hijriText(now, c, place) || w("today")) + "</span></div><ul>" +
      rows.map(function (r) { return '<li class="' + (r.key === "sunrise" ? "sun" : "") + '"><span>' + esc(r.name) + "</span><b>" + esc(r.time) + "</b></li>"; }).join("") +
      "</ul>" + (big ? "" : '<div class="wc-f">' + esc(P.methodName(c)) + "</div>") + "</div>";
  }
  var HELLO = '<div class="wh" lang="ar" dir="rtl">السَّلَامُ عَلَيْكُمْ<br>وَرَحْمَةُ اللهِ وَبَرَكَاتُهُ</div>';
  function remote(state) {
    return '<svg class="wr ' + state + '" viewBox="0 0 220 420" aria-hidden="true"><rect x="40" y="6" width="140" height="408" rx="64" fill="#1a1f1d" stroke="#3d4a45" stroke-width="3"/>' +
      '<circle cx="110" cy="120" r="50" fill="none" stroke="#3d4a45" stroke-width="16"/><circle cx="110" cy="120" r="22" fill="#2b3431"/>' +
      '<circle cx="76" cy="212" r="17" fill="#2b3431"/><circle cx="144" cy="212" r="17" fill="#2b3431"/>' +
      '<circle class="wr-p" cx="110" cy="262" r="30" fill="none" stroke="#ecc980" stroke-width="4"/><circle class="wr-b" cx="110" cy="262" r="26" fill="#ecc980"/>' +
      '<path d="M96 263 L110 250 L124 263 M100 260 V274 H120 V260" fill="none" stroke="#10201a" stroke-width="4" stroke-linecap="round" stroke-linejoin="round"/>' +
      '<rect x="66" y="312" width="24" height="60" rx="12" fill="#2b3431"/><rect x="130" y="312" width="24" height="60" rx="12" fill="#2b3431"/></svg>';
  }
  function film() {
    return '<div class="wf"><img src="backgrounds/halal/scene-valley.jpg" alt=""><div class="wf-n"><i></i>' + esc(w("notes_demo")) + "</div></div>";
  }
  function chips() {
    return '<div class="wx">' + C.streaming().slice(0, 8).map(function (a) { return "<span>" + esc(a.name) + "</span>"; }).join("") + "</div>";
  }
  function readLink() {
    var l = json("phoneLink"), key = [l.url, l.pin, l.phones].join("|");
    if (key === linkKey && link) return;
    link = l; linkKey = key;
    if (on && (step === "done" || step === "phone")) side();
  }
  // The rows of 1 and 0 the app sends, as one path: a square for every run of 1s.
  function qr(rows) {
    var d = "", n = rows.length;
    rows.forEach(function (r, y) {
      for (var x = 0; x < r.length; x++) {
        if (r.charAt(x) !== "1") continue;
        var from = x;
        while (x < r.length && r.charAt(x) === "1") x++;
        d += "M" + from + " " + y + "h" + (x - from) + "v1h-" + (x - from) + "z";
      }
    });
    return '<svg class="wq" viewBox="-3 -3 ' + (n + 6) + " " + (n + 6) + '" shape-rendering="crispEdges" aria-hidden="true"><rect x="-3" y="-3" width="' + (n + 6) + '" height="' + (n + 6) + '" fill="#fff"/><path d="' + d + '" fill="#000"/></svg>';
  }
  function phoneCard() {
    if (!link || !link.url) return '<div class="wp"><p>' + esc(w("phone_none")) + "</p></div>";
    return '<div class="wp">' + qr(link.qr || []) + "<h2>" + esc(w("phone")) + "</h2>" +
      (link.phones ? '<p class="ok">✓ ' + esc(w("phone_ok")) + "</p>" : "<p>" + esc(w("phone_sub")) + "</p>") +
      "<p class='or'>" + esc(w("phone_or")).replace("{url}", '<bdi dir="ltr">' + esc(String(link.url).replace(/^http:\/\/|\/$/g, "")) + "</bdi>").replace("{pin}", '<bdi dir="ltr">' + esc(link.pin) + "</bdi>") + "</p></div>";
  }
  function sideHTML() {
    if (step === "lang") return HELLO;
    if (step === "city") { var o = opts[foc]; if (o && o.city) lastCity = o.city; return timesCard(lastCity || C.place()); }
    if (step === "times") return timesCard(C.place(), true);
    if (step === "home") return remote(homeAt);
    if (step === "notes") return film();
    if (step === "stream") return chips();
    return phoneCard();
  }
  function side() { var s = el.querySelector(".wel-side"); if (s) s.innerHTML = sideHTML(); }

  // ---------------------------------------------------------------- the left side: words and choices

  function over(v) { var p = C.ST.prayer && typeof C.ST.prayer === "object" ? C.ST.prayer : {}; p.over = v; C.ST.prayer = p; C.save(); }

  // Android's question, or the person's own Home press, comes back through homeStep().
  function startHome() {
    homeFacts = json("home");
    // This TV keeps the button for its own home, and the switch that lets ours come back is still off: that first
    if (homeFacts.keeps && !ready()) { homeAt = "help"; foc = 0; render(true); return; }
    call("requestHome");
    clearTimeout(waitT);
    waitT = setTimeout(function () { if (on && step === "home" && homeAt === "") { homeAt = "press"; foc = -1; render(true); } }, 6000);
  }
  function ready() { return !!homeFacts.ready; }
  // The second way, usage access: only where the first one was allowed and the button still went elsewhere without this app hearing it.
  function second() { return ready() && !homeFacts.heard; }
  function homeStep(s) {
    if (!on || step !== "home") return false;
    clearTimeout(waitT);
    homeFacts = json("home");
    if (s === "declined") { homeAt = ""; foc = 1; }
    else { homeAt = s; foc = s === "press" ? -1 : 0; }
    render(true);
    if (s === "done") nextT = setTimeout(function () { if (on && step === "home" && homeAt === "done") next(); }, 2500);
    return true;
  }

  function head() {
    if (step === "lang") return [w("hello"), w("hello_sub")];
    if (step === "home" && homeAt === "press") return [w("press"), w(homeFacts.keeps ? "press_keeps" : "press_sub")];
    if (step === "home" && homeAt === "help") return [w("help"), w("help_sub")];
    if (step === "home" && homeAt === "done") return [w("home_ok"), ""];
    if (step === "notes" && notesOk) return [w("notes_ok"), ""];
    if (step === "phone") return [w("phone"), ""];
    return [w(step), w(step + "_sub")];
  }
  function build() {
    if (step === "lang") {
      var first = [window.I18N.lang(), "ru", "ar", "tr", "en"], langs = window.I18N.langs.slice();
      langs.sort(function (a, b) { var x = first.indexOf(a.id), y = first.indexOf(b.id); return (x < 0 ? 9 : x) - (y < 0 ? 9 : y); });
      return langs.map(function (l) { return { label: l.name, lang: l.locale, act: function () { C.setLang(l.id); next(); } }; });
    }
    if (step === "city") {
      var cities = find.on ? find.list : near();
      return [{ label: w("city_find"), icon: "find", act: startFind }].concat(cities.map(function (p) {
        return { label: p.name, sub: p.area, city: p, act: function () { C.choosePlace(p); next(); } };
      }));
    }
    if (step === "times") {
      var rows = window.HalalPrayer.rows({ ST: C.ST, save: C.save, info: function () { return {}; }, head: function () { return {}; }, place: C.place(), refresh: function () { render(false); } });
      var pick = function (k) { var r = rows.filter(function (x) { return x.key === k; })[0]; return { label: r.label, value: r.value, act: r.act, adjust: r.adjust || r.act }; };
      var c = window.HalalPrayer.settings(C.ST), method = pick("pr-method");
      method.value = window.HalalPrayer.methodName(c);
      method.sub = c.auto ? window.HalalPrayer.byCountry() : "";
      return [{ label: w("times_ok"), main: true, act: next }, pick("pr-madhab"), method];
    }
    if (step === "home") {
      if (homeAt === "done") return [{ label: w("next"), main: true, act: next }];
      if (homeAt === "press") return [{ label: w("leave"), act: next }];
      if (homeAt === "help") {
        var list = [];
        if (homeFacts.overlay_needed) list.push({ label: w("overlay"), value: homeFacts.overlay ? "✓" : w("open"), main: !homeFacts.overlay, act: function () { call("openAccess", "overlay"); } });
        if (second()) list.push({ label: w("usage"), value: homeFacts.usage ? "✓" : w("open"), act: function () { call("openAccess", "usage"); } });
        return list.concat([{ label: w("test"), main: ready(), act: function () { homeAt = ""; call("requestHome"); } }, { label: w("leave"), act: next }]);
      }
      return [{ label: w("home_yes"), main: true, act: startHome }, { label: w("later"), act: function () { C.keep("tvhome.home.asked", 1); next(); } }];
    }
    if (step === "notes") {
      if (notesOk) return [{ label: w("next"), main: true, act: next }];
      return [{ label: w("notes_yes"), main: true, act: function () { over(true); call("openAccess", "overlay"); } }, { label: w("notes_no"), act: function () { over(false); next(); } }];
    }
    if (step === "stream") {
      return [{ label: w("stream_yes"), main: true, act: function () { C.hideStreaming(true); next(); } }, { label: w("stream_no"), act: function () { C.hideStreaming(false); next(); } }];
    }
    var end = [{ label: C.only ? w("next") : w("done_go"), main: true, act: close }];
    if (C.upd && !C.only) end.push({ label: w("upd"), value: updOn ? C.t("on") : C.t("off"), adjust: function () { updOn = !updOn; render(false); }, act: function () { updOn = !updOn; render(false); } });
    return end;
  }
  function hint() {
    if (step === "city" && find.on) return find.q.length < 2 ? w("city_kb") : find.busy || find.list.length ? (find.net ? "" : w("city_net")) : find.net ? w("city_none") : w("city_net");
    return step === "times" ? w("times_hint") : "";
  }
  function optHTML(o, i) {
    return '<div class="wo' + (o.main ? " main" : "") + (i === foc && !typing() ? " focus" : "") + '" data-i="' + i + '" role="button"' + (o.lang ? ' lang="' + esc(o.lang) + '"' : "") + ">" +
      (o.icon === "find" ? '<svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="10.5" cy="10.5" r="6.5"/><path d="M15.5 15.5 L21 21"/></svg>' : "") +
      '<span class="wo-l">' + esc(o.label) + (o.sub ? "<small>" + esc(o.sub) + "</small>" : "") + "</span>" +
      (o.value != null ? '<span class="wo-v">' + (o.adjust ? "<i>‹</i>" : "") + "<b>" + esc(o.value) + "</b>" + (o.adjust ? "<i>›</i>" : "") + "</span>" : "") + "</div>";
  }

  // -1: nothing is chosen. "Press Home on the remote" starts so, or its only choice would look like the answer.
  function fit() { foc = foc < 0 ? -1 : Math.max(0, Math.min(foc, opts.length - 1)); }
  // whole: a new step (its words slide in). Otherwise only the choices, the hint and the right side change.
  function render(whole) {
    if (!on) return;
    opts = build();
    if (whole && step === "city" && !find.on) foc = opts.length > 1 ? 1 : 0;
    fit();
    if (whole) {
      var h = head(), list = steps(), i = list.indexOf(step);
      el.innerHTML = '<div class="wel-main"><div class="wel-top"><span class="wel-brand"><svg viewBox="0 0 48 48" aria-hidden="true"><path d="M10.32 42.81V21.15C10.32 11.43 17.98 7.9 24 3.48C30.02 7.9 37.68 11.43 37.68 21.15V42.81Z" fill="#123b30" stroke="#d9b45a" stroke-width="2" stroke-linejoin="round"/><path d="M22.39 16.6A9.12 9.12 0 1 0 31.53 28.55A7.52 7.52 0 0 1 22.39 16.6Z" fill="#d9b45a"/><path d="M29.24 18.76l.65 1.73 1.85.08-1.45 1.15.5 1.78-1.55-1.02-1.54 1.02.5-1.78-1.45-1.15 1.85-.08Z" fill="#d9b45a"/></svg>Halal TV</span>' +
        (C.only || i < 0 ? "" : '<span class="wel-step">' + esc(w("step", { i: i + 1, n: list.length })) + '<span class="wel-dots">' + list.map(function (s, n) { return '<i class="' + (n < i ? "past" : n === i ? "now" : "") + '"></i>'; }).join("") + "</span></span>") +
        "</div><h1>" + esc(h[0]) + "</h1>" + (h[1] ? '<p class="wel-sub">' + esc(h[1]) + "</p>" : "") +
        '<label class="wel-type"><span>' + esc(w("city_type")) + '</span><input type="text" autocomplete="off" autocorrect="off" spellcheck="false" enterkeyhint="search" autocapitalize="words"></label>' +
        '<div class="wel-opts"></div><p class="wel-hint"></p></div><div class="wel-side"></div>';
      input = el.querySelector("input");
      input.addEventListener("input", function () { typed(false); });
      el.setAttribute("data-step", step);
    }
    el.classList.toggle("typing", find.on);
    refreshList();
  }
  function refreshList() {
    if (!on) return;
    opts = build();
    if (find.on) opts = opts.slice(1);   // the box above takes the place of "Find another city"
    fit();
    var box = el.querySelector(".wel-opts");
    box.innerHTML = opts.map(optHTML).join("");
    el.querySelector(".wel-hint").textContent = hint();
    show();
    side();
  }
  // Moving the focus changes two classes and, for a city, the times beside it: no list is drawn again.
  function paint() {
    var kids = el.querySelectorAll(".wo");
    for (var i = 0; i < kids.length; i++) kids[i].classList.toggle("focus", i === foc && !typing());
    show();
    if (step === "city") side();
  }
  function show() {
    var box = el.querySelector(".wel-opts"), f = box.querySelector(".focus");
    el.querySelector(".wel-type").classList.toggle("focus", typing());
    if (!f) box.scrollTop = 0;
    else {
      var pad = f.offsetHeight * 0.9;
      if (f.offsetTop - pad < box.scrollTop) box.scrollTop = Math.max(0, f.offsetTop - pad);
      else if (f.offsetTop + f.offsetHeight + pad > box.scrollTop + box.clientHeight) box.scrollTop = f.offsetTop + f.offsetHeight + pad - box.clientHeight;
    }
    box.classList.toggle("more", box.scrollTop + box.clientHeight < box.scrollHeight - 8);   // there is more below: the list fades out
  }

  // ---------------------------------------------------------------- typing a city

  function typing() { return find.on && !!input && document.activeElement === input; }
  function startFind() {
    find = { on: true, q: "", list: [], busy: false, net: true }; foc = 0;
    render(true);
    toBox();
  }
  function toBox() {
    try { input.focus(); input.setSelectionRange(input.value.length, input.value.length); } catch (e) {}
    paint();
    call("showKeyboard");
  }
  function leaveBox() { try { input.blur(); } catch (e) {} paint(); }
  function key(e) {
    if (!on || !typing()) return false;
    var k = e.key, c = e.keyCode;
    if (k === "Enter" || c === 13) {
      if (input.value.trim().length < 2) return true;   // nothing typed yet: this OK opens the TV's keyboard
      e.preventDefault(); typed(true); foc = 0; leaveBox();
      return true;
    }
    if (k === "ArrowDown" || c === 40) { e.preventDefault(); if (opts.length) { foc = 0; leaveBox(); } return true; }
    if (k === "ArrowUp" || c === 38) { e.preventDefault(); return true; }
    if (k === "Escape" || k === "Esc" || c === 27) { e.preventDefault(); back(); return true; }
    return true;   // letters, the arrows inside the word, Backspace
  }

  // ---------------------------------------------------------------- the remote

  function move(dx, dy) {
    if (typing()) return;
    var o = opts[foc];
    if (dy) {
      if (dy < 0 && foc === 0 && find.on) { toBox(); return; }
      foc = Math.max(0, Math.min(opts.length - 1, foc + dy));
      paint();
    } else if (dx && o && o.adjust) o.adjust(document.documentElement.dir === "rtl" ? -dx : dx);   // app.js turned it round for Arabic; a value has no sides
  }
  function ok() { var o = opts[foc]; if (o && o.act) o.act(); }
  function back() {
    if (find.on) { find.on = false; clearTimeout(geoT); ticket++; if (input) try { input.blur(); } catch (e) {} render(true); return; }
    if (step === "home" && homeAt && homeAt !== "done") { homeAt = ""; render(true); return; }
    if (C.only) { close(); return; }
    prev();
  }
  // The home is in front again: maybe from the TV's own settings, with a switch turned on there.
  function resume() {
    if (!on) return;
    var was = homeFacts;
    homeFacts = json("home");
    if (step === "home" && homeAt === "help") {
      if (ready() && !was.ready || homeFacts.usage && !was.usage) { homeAt = ""; call("requestHome"); }   // it is on now: straight to the test
      else refreshList();
    }
    if (step === "notes" && homeFacts.overlay && !notesOk) {
      notesOk = true; foc = 0; render(true);
      nextT = setTimeout(function () { if (on && step === "notes") next(); }, 1800);
    }
    if (step === "done" || step === "phone") readLink();
  }

  function open(ctx) {
    C = ctx; el = document.getElementById("welcome"); on = true;
    facts = json("facts");
    el.classList.add("on");
    document.documentElement.classList.add("welcoming");
    var saved = !C.only && C.kept("tvhome.welcome"), list = steps();
    go(C.only || (saved && list.indexOf(saved.step) >= 0 ? saved.step : list[0]));
  }
  function close() {
    if (!on) return;
    clearTimeout(waitT); clearTimeout(nextT); clearTimeout(geoT); clearInterval(pollT);
    if (!C.only) {
      C.keep("tvhome.welcome", { done: 1, at: Date.now() });
      C.keep("tvhome.home.asked", 1); C.keep("tvhome.stream.asked", 1);
      try { if (C.upd) C.upd.auto(updOn); } catch (e) {}
    }
    on = false; el.classList.remove("on"); el.innerHTML = ""; input = null;
    document.documentElement.classList.remove("welcoming");
    C.closed();
  }

  document.addEventListener("click", function (e) {   // a mouse, an air remote, a touch screen
    if (!on) return;
    for (var n = e.target; n && n !== el; n = n.parentNode) {
      if (n.getAttribute && n.getAttribute("data-i") != null) { foc = +n.getAttribute("data-i"); paint(); ok(); return; }
    }
  });

  window.HalalWelcome = { open: open, move: move, ok: ok, back: back, key: key, typing: typing, homeStep: homeStep, resume: resume, on: function () { return on; } };
})();

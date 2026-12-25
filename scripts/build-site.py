#!/usr/bin/env python3
"""Builds the install page (site/) into a folder of plain files: one page for each language in site/words.json,
a front door that picks the language, and /t, the short address people type into Downloader on the TV.

    python3 scripts/build-site.py [out]          default: build/site
    DOWNLOADER_CODE=1234567 python3 scripts/build-site.py   the page shows AFTVnews's short code instead of /t

.github/workflows/pages.yml runs it and puts the result on GitHub Pages. No library, no tracker, no cookie.
"""
import html, json, os, pathlib, shutil, sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
SITE = ROOT / "site"
REPO = os.environ.get("SITE_REPO", "TAMbi-dotcom/halal-tv")
OWNER, NAME = REPO.split("/")
HOST = f"{OWNER.lower()}.github.io/{NAME}"
URL = f"https://{HOST}/"
FILE = f"https://github.com/{REPO}/releases/latest/download/"
APK, PS1 = FILE + "halal-tv.apk", FILE + "install-windows.ps1"
CODE = "".join(c for c in os.environ.get("DOWNLOADER_CODE", "") if c.isdigit())[:9]
COMMAND = "powershell -ExecutionPolicy Bypass -File install-windows.ps1"
ARCH = ('<svg viewBox="0 0 48 48" aria-hidden="true"><path d="M10.32 42.81V21.15C10.32 11.43 17.98 7.9 24 3.48C30.02 7.9 37.68 11.43 37.68 21.15V42.81Z" fill="#123b30" stroke="#d9b45a" stroke-width="2" stroke-linejoin="round"/>'
        '<path d="M22.39 16.6A9.12 9.12 0 1 0 31.53 28.55A7.52 7.52 0 0 1 22.39 16.6Z" fill="#d9b45a"/><path d="M29.24 18.76l.65 1.73 1.85.08-1.45 1.15.5 1.78-1.55-1.02-1.54 1.02.5-1.78-1.45-1.15 1.85-.08Z" fill="#d9b45a"/></svg>')

CSS = """
@font-face{font-family:Inter;font-weight:100 900;font-display:swap;src:url(FONTS/inter-latin-wght-normal.woff2) format("woff2");unicode-range:U+0000-00FF,U+0131,U+0152-0153,U+2000-206F,U+20AC,U+2122,U+2190-2193,U+2212}
@font-face{font-family:Inter;font-weight:100 900;font-display:swap;src:url(FONTS/inter-cyrillic-wght-normal.woff2) format("woff2");unicode-range:U+0301,U+0400-045F,U+0490-0491,U+04B0-04B1,U+2116}
@font-face{font-family:Inter;font-weight:100 900;font-display:swap;src:url(FONTS/inter-latin-ext-wght-normal.woff2) format("woff2");unicode-range:U+0100-02BA,U+1E00-1E9F}
:root{--paper:#f7f3e8;--card:#fffdf7;--ink:#10201a;--dim:#4d5b54;--green:#0f3329;--line:#dfd7c2;--gold:#ecc980;--deep:#7a5814}
*{box-sizing:border-box;margin:0}
html{-webkit-text-size-adjust:100%;scroll-behavior:smooth}
body{background:var(--paper);color:var(--ink);font:450 17px/1.55 Inter,system-ui,sans-serif}
a{color:var(--deep)}
.in{max-width:1080px;margin:0 auto;padding:0 20px}
.hero{background:#07120f;color:#f4f1e8;padding-bottom:56px;overflow:hidden}
.bar{display:flex;align-items:center;justify-content:space-between;gap:12px;min-height:72px}
.brand{display:flex;align-items:center;gap:10px;color:inherit;text-decoration:none;font-weight:680;font-size:19px}
.brand svg{width:36px;height:36px}
.langs{display:flex;gap:2px;margin-inline-end:-10px}
.langs a{display:flex;align-items:center;min-height:44px;padding:0 10px;border-radius:10px;color:rgba(244,241,232,.72);text-decoration:none;font-size:15px}
.langs a[aria-current]{color:var(--gold);font-weight:650}
h1{margin-top:22px;font-size:clamp(33px,8.4vw,56px);line-height:1.08;font-weight:740;letter-spacing:-.028em;text-wrap:balance}
[dir=rtl] h1,[dir=rtl] h2{letter-spacing:0;line-height:1.3}
.lead{margin-top:16px;color:rgba(244,241,232,.8);font-size:18px;max-width:34em}
.btn{display:inline-flex;align-items:center;justify-content:center;gap:10px;min-height:56px;padding:12px 28px;border-radius:17px;background:var(--gold);color:#14120a;font-weight:700;font-size:18px;text-decoration:none;border:0;font-family:inherit;cursor:pointer;text-align:center}
.btn:hover{background:#f4d796}
.btn svg{flex:none;width:22px;height:22px;fill:none;stroke:currentColor;stroke-width:2.2;stroke-linecap:round;stroke-linejoin:round}
.hero .btn{margin-top:26px}
.free{margin-top:14px;color:rgba(244,241,232,.62);font-size:15px}
.tv{position:relative;margin:40px auto 0;border-radius:14px;background:#000;box-shadow:0 0 0 6px #1b2622,0 0 0 7px #33423c,0 28px 70px rgba(0,0,0,.55)}
.tv img{display:block;width:100%;height:auto;border-radius:9px}
.tv::after{content:"";position:absolute;left:50%;top:100%;width:36%;height:16px;transform:translate(-50%,7px);background:#1b2622;clip-path:polygon(16% 0,84% 0,100% 100%,0 100%)}
h2{font-size:clamp(27px,5.6vw,38px);line-height:1.16;font-weight:730;letter-spacing:-.022em;text-wrap:balance}
section{padding:60px 0 8px}
.kinds{margin-top:24px;display:grid;gap:12px}
details{border-radius:20px;background:var(--card);box-shadow:inset 0 0 0 1px var(--line)}
summary{display:flex;align-items:center;gap:16px;min-height:76px;padding:15px 20px;cursor:pointer;list-style:none}
summary::-webkit-details-marker{display:none}
summary b{display:block;color:var(--ink);font-size:19px;line-height:1.3;font-weight:680}
summary span{flex:1;color:var(--dim);font-size:15.5px;line-height:1.4}
summary i{flex:none;width:12px;height:12px;border:solid var(--deep);border-width:0 2.5px 2.5px 0;transform:rotate(45deg) translate(-3px,-3px);transition:transform 180ms}
details[open]>summary i{transform:rotate(225deg) translate(-3px,-3px)}
.body{padding:2px 20px 24px}
.way{padding-top:22px;margin-top:22px;border-top:1px solid var(--line)}
.way:first-child{margin-top:0;border-top:0;padding-top:6px}
h3{display:flex;flex-wrap:wrap;align-items:center;gap:10px;font-size:20px;line-height:1.3;font-weight:690}
.best{padding:3px 11px;border-radius:20px;background:#dcebdd;color:#134a2a;font-size:14px;font-weight:650}
ol{list-style:none;padding:0;margin:18px 0 0;counter-reset:n}
ol>li{position:relative;padding-inline-start:46px;margin-bottom:20px;counter-increment:n}
ol>li:last-child{margin-bottom:0}
ol>li::before{content:counter(n);position:absolute;inset-inline-start:0;top:-2px;width:31px;height:31px;border-radius:50%;background:var(--green);color:var(--gold);font-weight:700;font-size:15.5px;line-height:31px;text-align:center}
ol small{display:block;margin-top:5px;color:var(--dim);font-size:15.5px;line-height:1.5}
ol .btn{margin-top:12px;padding:12px 20px}
.type{display:inline-block;margin-top:10px;padding:11px 18px;border-radius:14px;background:var(--green);color:var(--gold);font-weight:700;font-size:clamp(17px,4.9vw,24px);line-height:1.35}
.cmd{display:flex;flex-direction:column;align-items:stretch;margin-top:10px;border-radius:14px;background:var(--green);color:#f4f1e8;overflow:hidden}
.cmd code{flex:1;min-width:0;padding:13px 16px;font:500 14.5px/1.5 ui-monospace,Consolas,monospace;overflow-wrap:anywhere}
.cmd button{flex:none;min-height:46px;padding:0 18px;border:0;background:rgba(236,201,128,.16);color:var(--gold);font:650 15px Inter,system-ui,sans-serif;cursor:pointer}
.phones{display:flex;gap:14px;margin:18px 0 2px;padding-inline-start:46px}
.phones img{display:block;width:calc(50% - 7px);max-width:210px;height:auto;border-radius:18px;box-shadow:0 0 0 4px #14211c,0 12px 28px rgba(16,32,26,.22)}
.feats{display:grid;gap:44px;margin-top:28px}
.feat img{display:block;width:100%;height:auto;border-radius:16px;box-shadow:0 14px 34px rgba(16,32,26,.18)}
.feat h3{margin-top:20px;font-size:23px;letter-spacing:-.012em}
[dir=rtl] .feat h3{letter-spacing:0}
.feat p{margin-top:8px;color:var(--dim)}
.faq{margin-top:22px;display:grid;gap:12px}
.faq .body{color:var(--dim)}
.faq summary b{font-size:18px}
footer{margin-top:64px;padding:30px 0 48px;border-top:1px solid var(--line);color:var(--dim);font-size:15.5px}
footer .in{display:flex;flex-wrap:wrap;gap:12px 28px;align-items:center;justify-content:space-between}
footer .btn{background:var(--green);color:var(--gold);min-height:48px;font-size:16px;padding:10px 20px}
:focus-visible{outline:3px solid #c08a1e;outline-offset:3px;border-radius:12px}
@media(min-width:640px){.cmd{flex-direction:row}}
@media(min-width:860px){
.hero{padding-bottom:84px}
.top{display:grid;grid-template-columns:minmax(0,1fr) minmax(0,1.24fr);gap:52px;align-items:center;padding-top:26px}
h1{margin-top:0;font-size:clamp(38px,4vw,50px)}
.tv{margin-top:0}
section{padding-top:84px}
.feats{grid-template-columns:1fr 1fr;gap:48px 40px}
.kinds,.faq{max-width:820px}
}
@media(prefers-reduced-motion:reduce){html{scroll-behavior:auto}summary i{transition:none}}
"""
DOWN = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 4v11M7 11l5 5 5-5M5 20h14"/></svg>'


def page(words, l):
    w = words[l]
    t = lambda k: html.escape(w[k]).replace("Wi-Fi", "Wi\u2011Fi")
    li = lambda k, more="": f"<li>{t(k)}" + more + (f"<small>{t(k + '_s')}</small>" if k + "_s" in w else "") + "</li>"
    apk = lambda label: f'<br><a class="btn" href="{APK}">{DOWN}{t(label)}</a>'
    typed = f'<br><span class="type" dir="ltr">{CODE or (HOST + "/t").replace("-", chr(0x2011)).replace(".io/", ".io/<wbr>")}</span>'
    tv_code = "tv2_code" if CODE else "tv2_addr"
    phones = "".join(f'<img src="../img/phone-{n}-{l}.webp" width="393" height="620" alt="" loading="lazy">' for n in ("found", "copying"))
    kinds = {
        "android": f"""<div class="way"><h3>{t('way_phone')} <span class="best">{t('best')}</span></h3><ol>{li('ph1', apk('download') + f"<small>{t('size')}</small>")}{li('ph2')}{li('ph3')}</ol><div class="phones">{phones}</div></div>
<div class="way"><h3>{t('way_tv')}</h3><ol>{li('tv1')}{li(tv_code, typed)}{li('tv3')}</ol></div>
<div class="way"><h3>{t('way_pc')}</h3><ol>{li('pc1')}{li('pc2', f'<br><a class="btn" href="{PS1}">{DOWN}{t("pc2_b")}</a>')}{li('pc3', f'<span class="cmd" dir="ltr"><code>{COMMAND}</code><button type="button" data-copy="{COMMAND}">{t("copy")}</button></span>')}</ol></div>""",
        "yaos": f"<ol>{li('ya1', apk('file'))}{li('ya2')}{li('ya3')}</ol>",
        "salute": f"<ol>{li('sa1', apk('file'))}{li('sa2')}{li('sa3')}</ol>",
        "fire": f"<ol>{li('fi1')}{li(tv_code, typed)}{li('fi3')}</ol>",
        "other": f"<p>{t('ot1')}</p><p style='margin-top:12px'>{t('ot2')}</p>",
    }
    langs = "".join(f'<a href="../{x}/" lang="{x}" hreflang="{x}"' + (' aria-current="page"' if x == l else "") + f">{'RU EN AR TR'.split()[list(words).index(x)]}</a>" for x in words)
    alts = "".join(f'<link rel="alternate" hreflang="{x}" href="{URL}{x}/">' for x in words) + f'<link rel="alternate" hreflang="x-default" href="{URL}">'
    cards = "".join(f'<details name="tv" id="{k}"{" open" if k == "android" else ""}><summary><span><b>{t(k)}</b>{t(k + "_s")}</span><i></i></summary><div class="body">{b}</div></details>' for k, b in kinds.items())
    feats = "".join(f'<div class="feat"><img src="../img/{im}-{l}.webp" width="1280" height="720" alt="" loading="lazy"><h3>{t(f)}</h3><p>{t(f + "_t")}</p></div>'
                    for f, im in (("f1", "mosque"), ("f2", "ayat"), ("f3", "setup"), ("f4", "apps")))
    faq = "".join(f'<details><summary><span><b>{t("q%d" % n)}</b></span><i></i></summary><div class="body">{t("a%d" % n)}</div></details>' for n in (1, 2, 3, 4))
    return f"""<!doctype html>
<html lang="{l}" dir="{w['dir']}">
<head>
<meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>{t('title')}</title><meta name="description" content="{t('desc')}">
<meta property="og:type" content="website"><meta property="og:title" content="{t('title')}"><meta property="og:description" content="{t('desc')}">
<meta property="og:url" content="{URL}{l}/"><meta property="og:image" content="{URL}img/share-{l}.jpg"><meta property="og:image:width" content="1200"><meta property="og:image:height" content="630"><meta name="twitter:card" content="summary_large_image">
<link rel="canonical" href="{URL}{l}/">{alts}
<link rel="icon" href="../img/icon.svg" type="image/svg+xml"><meta name="theme-color" content="#07120f">
<link rel="preload" href="../fonts/inter-{'cyrillic' if l == 'ru' else 'latin'}-wght-normal.woff2" as="font" type="font/woff2" crossorigin>
<style>{CSS.replace('FONTS', '../fonts')}</style>
</head>
<body>
<div class="hero"><div class="in">
<div class="bar"><a class="brand" href="./">{ARCH}Halal TV</a><nav class="langs">{langs}</nav></div>
<div class="top"><div><h1>{t('h1')}</h1><p class="lead">{t('lead')}</p><a class="btn" href="#install">{t('cta')}</a><p class="free">{t('free')}</p></div>
<div class="tv"><img src="../img/home-{l}.webp" width="1280" height="720" alt="" fetchpriority="high"></div></div>
</div></div>
<main class="in">
<section id="install"><h2>{t('install')}</h2><div class="kinds">{cards}</div></section>
<section><h2>{t('what')}</h2><div class="feats">{feats}</div></section>
<section><h2>{t('faq')}</h2><div class="faq">{faq}</div></section>
</main>
<footer><div class="in"><span>{t('based')} <a href="https://github.com/{REPO}">{t('src')}</a></span><button type="button" class="btn" data-share>{t('share')}</button></div></footer>
<script>
(function () {{
  function copy(s, el, done) {{ var was = el.textContent; (navigator.clipboard ? navigator.clipboard.writeText(s) : Promise.reject()).then(function () {{ el.textContent = done; setTimeout(function () {{ el.textContent = was; }}, 1800); }}, function () {{ prompt("", s); }}); }}
  document.addEventListener("click", function (e) {{
    var c = e.target.closest("[data-copy]"), s = e.target.closest("[data-share]");
    if (c) copy(c.getAttribute("data-copy"), c, "✓");
    if (s) {{ if (navigator.share) navigator.share({{ title: document.title, url: location.href.split("#")[0] }}).catch(function () {{}}); else copy(location.href.split("#")[0], s, {json.dumps(w['copied'], ensure_ascii=False)}); }}
  }});
  var d = document.getElementById(location.hash.slice(1)); if (d && d.tagName === "DETAILS") d.open = true;
}})();
</script>
</body>
</html>
"""


def door(words):   # /: the visitor's own language. /ru/ and the others are what search engines and links get.
    links = " ".join(f'<a href="{l}/">{html.escape(w["name"])}</a>' for l, w in words.items())
    return f"""<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Halal TV</title>
<meta name="description" content="{html.escape(words['en']['desc'])}"><meta property="og:title" content="{html.escape(words['en']['title'])}"><meta property="og:description" content="{html.escape(words['en']['desc'])}"><meta property="og:image" content="{URL}img/share-en.jpg">
<script>var l=(navigator.language||"en").slice(0,2).toLowerCase(),m={{ru:"ru",be:"ru",kk:"ru",ky:"ru",tg:"ru",tt:"ru",ba:"ru",ce:"ru",uz:"ru",ar:"ar",tr:"tr",az:"tr",tk:"tr"}};location.replace((m[l]||"en")+"/"+location.hash)</script>
<style>body{{margin:0;min-height:100vh;display:flex;gap:24px;flex-wrap:wrap;align-items:center;justify-content:center;background:#07120f;font:600 20px system-ui}}a{{color:#ecc980}}</style></head><body>{links}</body></html>
"""


def short():   # /t: typed into Downloader on the TV; its browser takes the file straight away
    return f"""<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="robots" content="noindex"><title>Halal TV</title><meta http-equiv="refresh" content="0;url={APK}">
<style>body{{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#07120f}}a{{padding:24px 40px;border-radius:20px;background:#ecc980;color:#14120a;font:700 28px system-ui;text-decoration:none}}</style></head><body><a href="{APK}">halal-tv.apk</a></body></html>
"""


def main():
    out = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "build/site"
    words = json.loads((SITE / "words.json").read_text(encoding="utf-8"))
    if out.exists(): shutil.rmtree(out)
    shutil.copytree(SITE / "img", out / "img")
    (out / "img/icon.svg").write_text(ARCH.replace('<svg viewBox', '<svg xmlns="http://www.w3.org/2000/svg" viewBox'), encoding="utf-8")
    (out / "fonts").mkdir()
    for f in ("inter-latin", "inter-cyrillic", "inter-latin-ext"):
        shutil.copy(ROOT / f"tv-home/web/fonts/{f}-wght-normal.woff2", out / "fonts")
    for l in words:
        (out / l).mkdir(); (out / l / "index.html").write_text(page(words, l), encoding="utf-8")
    (out / "index.html").write_text(door(words), encoding="utf-8")
    (out / "t").mkdir(); (out / "t/index.html").write_text(short(), encoding="utf-8")
    (out / ".nojekyll").write_text("")
    print(f"built {out}: {', '.join(words)}" + (f", Downloader code {CODE}" if CODE else f", Downloader address {HOST}/t"))


main()

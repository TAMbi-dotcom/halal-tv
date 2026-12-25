#!/usr/bin/env python3
"""Refresh the translations in tv-home/web/ayat-data.js from where they are published.

    python3 scripts/gen-ayat.py            # fetch, rewrite ayat-data.js, say what changed
    python3 scripts/gen-ayat.py --check    # fetch and compare only

Which ayat are shown, and their Arabic text, are left alone. The translations come word for word from:
  tanzil.net   ru Kuliev, en Saheeh International, tr Diyanet, fr Hamidullah, es Isa Garcia,
               it Piccardo
(de, nl, pt and sr were taken from quranenc.com before and stay as they are.)

Why it exists: the package the first version was made from had the marks at the end of each ayah cut
off, so "Разве не поминанием Аллаха утешаются сердца?" lost its question mark. Only the marks at the
two ends are touched here: a comma or dash where the sentence goes on into the next ayah is dropped,
and a quotation opened in these ayat is closed (or a closing mark whose opening is not shown is left
out). The words are never changed.
"""
import json
import re
import sys
import urllib.request
from pathlib import Path

FILE = Path(__file__).resolve().parent.parent / "tv-home/web/ayat-data.js"
TANZIL = {"ru": "ru.kuliev", "en": "en.sahih", "tr": "tr.diyanet", "fr": "fr.hamidullah", "es": "es.garcia",
          "it": "it.piccardo"}
PAIRS = [("«", "»"), ("“", "”"), ("„", "“")]


def get(url):
    with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "halal-tv"}), timeout=60) as r:
        return r.read().decode("utf-8")


def verses(ref):
    a, _, b = str(ref).partition("-")
    return range(int(a), int(b or a) + 1)


def tidy(text):
    text = re.sub(r"\s+", " ", text).strip()
    text = re.sub(r"[\s,;:–—-]+$", "", text)
    for a, b in PAIRS:
        if a == "„" or (a == "“" and "„" in text):
            continue
        extra = text.count(a) - text.count(b)
        if extra > 0:
            text += b * extra
        elif extra < 0 and text.endswith(b):
            text = text[:extra]
    if text.count('"') % 2:
        text = text[:-1] if text.endswith('"') else text + '"'
    return text[:1].upper() + text[1:]   # an ayah that starts in the middle of a sentence


def words(text):
    return re.sub(r"[\W_]+", "", text or "").casefold()


def main():
    src = FILE.read_text(encoding="utf-8")
    head, _, rest = src.partition("window.HALAL_AYAT = ")
    body, _, by = rest.partition(";\nwindow.HALAL_AYAT_BY")
    ayat = json.loads(body)
    texts = {}
    for lang, name in TANZIL.items():
        texts[lang] = {}
        for line in get(f"https://tanzil.net/trans/{name}").splitlines():
            m = re.match(r"(\d+)\|(\d+)\|(.*)", line)
            if m:
                texts[lang][(int(m[1]), int(m[2]))] = m[3]
    changed = 0
    for a in ayat:
        for lang in TANZIL:
            new = tidy(" ".join(texts[lang][(a["s"], v)] for v in verses(a["v"])))
            old = a.get(lang)
            if old and words(old) != words(new):
                print(f"{a['s']}:{a['v']} {lang}: the words differ\n   {old}\n   {new}")
            if old != new:
                changed += 1
                a[lang] = new
        for lang in ("de", "nl", "pt", "sr"):   # already whole: only the comma at the very end goes
            a[lang] = re.sub(r"[\s,;:–—-]+$", "", a[lang])
    order = ["s", "v", "name", "ar", "ru", "en", "tr", "fr", "es", "it", "de", "nl", "pt", "sr"]
    rows = [json.dumps({k: a[k] for k in order if k in a}, ensure_ascii=False, separators=(",", ":")) for a in ayat]
    print(f"{changed} translations changed, {len(ayat)} passages")
    if "--check" not in sys.argv:
        FILE.write_text(head + "window.HALAL_AYAT = [" + ",\n".join(rows) + "]" + ";\nwindow.HALAL_AYAT_BY" + by, encoding="utf-8")


main()

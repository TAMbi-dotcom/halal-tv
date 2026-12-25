#!/usr/bin/env python3
"""Make tv-home/web/cities.js: the cities the welcome offers without typing, and finds with no internet.

    python3 scripts/gen-cities.py

Places and names come from GeoNames (CC BY 4.0) through Open-Meteo's place search, the same one Home
settings uses. Each row is [country, time zone, lat, lon, English, Russian, Arabic, Turkish, own language];
the own language is the one in LOCAL, and a name equal to the English one is left empty. Two decimals is
about a kilometre. The order inside a country is the order below: biggest or best known first.
"""
import concurrent.futures as cf
import json
import time
import urllib.parse
import urllib.request
from pathlib import Path

OUT = Path(__file__).resolve().parent.parent / "tv-home/web/cities.js"
API = "https://geocoding-api.open-meteo.com/v1/"
LOCAL = {"DE": "de", "AT": "de", "CH": "de", "FR": "fr", "BE": "nl", "NL": "nl", "ES": "es", "MX": "es", "AR": "es", "CL": "es",
         "CO": "es", "PE": "es", "VE": "es", "IT": "it", "PL": "pl", "CZ": "cs", "PT": "pt", "BR": "pt", "RS": "sr"}
CITIES = {
    "RU": "Moscow,Saint Petersburg,Kazan,Ufa,Makhachkala,Grozny,Nalchik,Cherkessk,Maykop,Nazran,Vladikavkaz,Derbent,Khasavyurt,Kaspiysk,"
          "Karachayevsk,Naberezhnyye Chelny,Nizhnekamsk,Yekaterinburg,Chelyabinsk,Novosibirsk,Omsk,Tyumen,Samara,Saratov,"
          "Nizhniy Novgorod,Perm,Rostov-on-Don,Krasnodar,Stavropol,Pyatigorsk,Astrakhan,Volgograd,Orenburg,Surgut,Sochi,Ulyanovsk,"
          "Krasnoyarsk,Irkutsk,Khabarovsk,Vladivostok,Kaliningrad",
    "TR": "Istanbul,Ankara,Antalya,İzmir,Bursa,Konya,Adana,Gaziantep,Mersin,Kayseri,Alanya,Trabzon,Samsun,Diyarbakır,Şanlıurfa,Eskişehir,Erzurum,Adapazarı,İzmit,Yalova",
    "KZ": "Almaty,Astana,Shymkent,Aktobe,Karaganda,Atyrau,Aktau,Taraz,Oral,Turkistan,Kyzylorda,Pavlodar",
    "UZ": "Tashkent,Samarkand,Bukhara,Namangan,Andijan,Fergana,Nukus,Qarshi,Termez,Urgench",
    "KG": "Bishkek,Osh,Karakol", "TJ": "Dushanbe,Khujand", "TM": "Ashgabat,Mary,Türkmenabat",
    "AZ": "Baku,Ganja,Sumqayit,Lankaran", "GE": "Tbilisi,Batumi", "UA": "Kyiv,Odesa,Kharkiv,Dnipro,Lviv", "BY": "Minsk", "MD": "Chisinau",
    "SA": "Mecca,Medina,Riyadh,Jeddah,Dammam,Taif,Tabuk,Buraydah,Abha", "AE": "Dubai,Abu Dhabi,Sharjah,Al Ain", "QA": "Doha", "KW": "Kuwait City",
    "BH": "Manama", "OM": "Muscat,Salalah", "YE": "Sanaa,Aden", "EG": "Cairo,Alexandria,Giza,Hurghada,Sharm el-Sheikh,Luxor",
    "JO": "Amman", "LB": "Beirut", "SY": "Damascus,Aleppo", "IQ": "Baghdad,Basra,Erbil,Mosul", "PS": "Gaza,Hebron,Ramallah", "IL": "Jerusalem",
    "MA": "Casablanca,Rabat,Marrakesh,Fes,Tangier", "DZ": "Algiers,Oran,Constantine", "TN": "Tunis,Sfax", "LY": "Tripoli,Benghazi",
    "SD": "Khartoum", "SO": "Mogadishu", "MR": "Nouakchott", "IR": "Tehran,Mashhad", "AF": "Kabul,Herat",
    "PK": "Karachi,Lahore,Islamabad,Peshawar,Faisalabad", "IN": "Delhi,Mumbai,Hyderabad,Lucknow,Kolkata", "BD": "Dhaka,Chittagong",
    "LK": "Colombo", "MV": "Male", "ID": "Jakarta,Surabaya,Bandung,Medan,Makassar", "MY": "Kuala Lumpur,Johor Bahru,Kota Kinabalu",
    "SG": "Singapore", "BN": "Bandar Seri Begawan", "TH": "Bangkok", "PH": "Manila", "CN": "Ürümqi,Beijing", "JP": "Tokyo", "KR": "Seoul",
    "NG": "Lagos,Kano,Abuja", "SN": "Dakar", "KE": "Nairobi", "ET": "Addis Ababa", "TZ": "Dar es Salaam", "ZA": "Johannesburg,Cape Town",
    "GH": "Accra", "ML": "Bamako", "GB": "London,Birmingham,Manchester,Bradford,Glasgow", "IE": "Dublin",
    "DE": "Berlin,Hamburg,Munich,Cologne,Frankfurt am Main,Stuttgart,Düsseldorf,Dortmund,Duisburg", "AT": "Vienna,Graz", "CH": "Zurich,Geneva",
    "FR": "Paris,Marseille,Lyon,Toulouse,Nice,Strasbourg,Lille", "BE": "Brussels,Antwerpen", "NL": "Amsterdam,Rotterdam,The Hague,Utrecht",
    "ES": "Madrid,Barcelona,Valencia,Málaga,Granada", "PT": "Lisbon,Porto", "IT": "Rome,Milan,Turin,Naples", "GR": "Athens,Thessaloniki",
    "BG": "Sofia,Plovdiv", "RO": "Bucharest", "RS": "Belgrade,Novi Pazar", "BA": "Sarajevo,Zenica,Tuzla,Mostar", "XK": "Pristina", "AL": "Tirana",
    "MK": "Skopje,Tetovo", "ME": "Podgorica", "HR": "Zagreb", "SI": "Ljubljana", "HU": "Budapest", "CZ": "Prague,Brno", "SK": "Bratislava",
    "PL": "Warsaw,Kraków,Gdańsk,Białystok", "SE": "Stockholm,Gothenburg,Malmö", "NO": "Oslo", "DK": "Copenhagen,Aarhus", "FI": "Helsinki",
    "EE": "Tallinn", "LV": "Riga", "LT": "Vilnius",
    "US": "New York,Los Angeles,Chicago,Houston,Dallas,Philadelphia,Washington,Detroit,Minneapolis,Miami,San Francisco,Seattle,Atlanta,Boston,Denver,Phoenix",
    "CA": "Toronto,Montreal,Vancouver,Calgary,Ottawa,Edmonton", "MX": "Mexico City", "BR": "São Paulo,Rio de Janeiro,Brasília,Foz do Iguaçu",
    "AR": "Buenos Aires", "CL": "Santiago", "CO": "Bogotá", "PE": "Lima", "VE": "Caracas",
    "AU": "Sydney,Melbourne,Perth,Brisbane,Adelaide", "NZ": "Auckland",
}

# Names GeoNames leaves out, writes oddly or has in the wrong letters, checked by hand.
FIX = {
    "Kazan": {"en": "Kazan"}, "Nalchik": {"en": "Nalchik"}, "Stavropol": {"ru": "Ставрополь"}, "Oral": {"ru": "Уральск"},
    "Makhachkala": {"tr": "Mahaçkale"}, "Khasavyurt": {"ar": "خسافيورت"}, "Kaspiysk": {"ar": "كاسبيسك"}, "Karachayevsk": {"ar": "كاراتشايفسك"},
    "Pyatigorsk": {"ar": "بياتيغورسك"}, "Sochi": {"ar": "سوتشي"}, "Nizhnekamsk": {"tr": "Nijnekamsk"},
    "Naberezhnyye Chelny": {"en": "Naberezhnye Chelny", "ar": "نابيرجنيه تشلني", "tr": "Naberejniye Çelni"},
    "Antalya": {"ru": "Анталья"}, "Mersin": {"ar": "مرسين"}, "Şanlıurfa": {"en": "Şanlıurfa", "ru": "Шанлыурфа", "tr": ""}, "Adapazarı": {"ru": "Адапазары"},
    "Astana": {"ar": "أستانا"}, "Andijan": {"ar": "أنديجان"}, "Nukus": {"ar": "نوكوس"}, "Dushanbe": {"ar": "دوشنبه"}, "Türkmenabat": {"ru": "Туркменабат"},
    "Medina": {"ar": "المدينة المنورة"}, "Taif": {"en": "Taif", "ru": "Таиф", "tr": ""}, "Buraydah": {"en": "Buraydah", "ar": "بريدة", "tr": "Büreyde"}, "Abha": {"en": "Abha", "tr": ""},
    "Dammam": {"tr": ""}, "Sharjah": {"en": "Sharjah", "ar": "الشارقة"}, "Al Ain": {"tr": "El Ayn"}, "Aleppo": {"ru": "Алеппо"}, "Basra": {"ar": "البصرة"},
    "Hebron": {"ru": "Аль-Халиль (Хеврон)"}, "Jerusalem": {"ru": "Иерусалим (Аль-Кудс)"}, "Rabat": {"ar": "الرباط"}, "Sfax": {"ru": "Сфакс"},
    "Tripoli": {"ar": "طرابلس"}, "Khartoum": {"ar": "الخرطوم"}, "Hyderabad": {"ar": "حيدر آباد"}, "Male": {"en": "Malé", "ar": "ماليه"}, "Makassar": {"ar": "ماكاسار"},
    "Washington": {"en": "Washington", "ar": "واشنطن", "tr": ""}, "Aarhus": {"ar": "آرهوس", "tr": ""}, "Belgrade": {"own": "Beograd"},
}
# Not found by that name, or found somewhere else.
BY_HAND = [
    ["RU", "Europe/Moscow", 54.9, 52.3, "Almetyevsk", "Альметьевск", "ألميتيفسك", "Elmet"],
    ["KG", "Asia/Bishkek", 40.93, 73.0, "Jalal-Abad", "Джалал-Абад", "جلال آباد", "Celalabad"],
    ["TJ", "Asia/Dushanbe", 37.84, 68.78, "Bokhtar", "Бохтар", "بختار", ""],
    ["TJ", "Asia/Dushanbe", 37.91, 69.78, "Kulob", "Куляб", "كولاب", ""],
    ["EG", "Africa/Cairo", 31.04, 31.38, "Mansoura", "Эль-Мансура", "المنصورة", "Mansura"],
]


def get(path, **q):
    url = API + path + "?" + urllib.parse.urlencode(q)
    for i in range(4):
        try:
            with urllib.request.urlopen(url, timeout=30) as r:
                return json.load(r)
        except Exception as e:  # a busy minute: wait and ask again
            err = e
            time.sleep(3 * (i + 1))
    raise SystemExit(f"{url}: {err}")


def city(cc, name):
    # Kosovo, Palestine and a few small places carry other codes in GeoNames: then the name alone decides
    r = get("search", name=name, count=1, language="en", countryCode=cc).get("results") or get("search", name=name, count=1, language="en").get("results")
    if not r:
        print("not found:", cc, name)
        return None
    p = r[0]
    names = {}
    for lang in ("ru", "ar", "tr") + ((LOCAL[cc],) if cc in LOCAL and cc != "RS" else ()):   # Serbian comes in Cyrillic there
        names[lang] = get("get", id=p["id"], language=lang).get("name", "")
    fix = FIX.get(name, {})
    en = fix.get("en", p["name"])
    names.update({k: v for k, v in fix.items() if k not in ("en", "own")})
    own = fix.get("own", names.get(LOCAL.get(cc), ""))
    row = [cc, p["timezone"], round(p["latitude"], 2), round(p["longitude"], 2), en]
    row += ["" if names[x] == en else names[x] for x in ("ru", "ar", "tr")]
    return row + ([own] if own and own != en else [])


jobs = [(cc, n.strip()) for cc, s in CITIES.items() for n in s.split(",")]
with cf.ThreadPoolExecutor(6) as ex:
    rows = [r for r in ex.map(lambda j: city(*j), jobs) if r]
for r in BY_HAND:   # after the last city of the same country
    at = max(i for i, x in enumerate(rows) if x[0] == r[0]) + 1
    rows.insert(at, r)
zones = sorted({r[1] for r in rows})
head = '''// Halal TV: the cities the welcome offers without typing, and finds with no internet. Generated by
// scripts/gen-cities.py from GeoNames (CC BY 4.0) through Open-Meteo's place search; do not edit by hand.
// HALAL_CITIES rows: [country, zone index, lat, lon, English, Russian, Arabic, Turkish, own language];
// an empty name is the same as the English one. HALAL_CITY_LOCAL: which language "own" is.
'''
OUT.write_text(head + "window.HALAL_ZONES = " + json.dumps(zones, separators=(",", ":")) + ";\nwindow.HALAL_CITY_LOCAL = " + json.dumps(LOCAL, separators=(",", ":")) +
               ";\nwindow.HALAL_CITIES = [\n" + ",\n".join(json.dumps([r[0], zones.index(r[1])] + r[2:], ensure_ascii=False, separators=(",", ":")) for r in rows) + "\n];\n", encoding="utf-8")
print(len(rows), "cities,", len(zones), "time zones,", OUT.stat().st_size, "bytes")

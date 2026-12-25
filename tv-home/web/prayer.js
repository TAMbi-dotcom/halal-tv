// Halal TV: prayer times on the home, worked out on the TV itself with the adhan library
// (vendor/adhan.min.js, MIT, Batoul Apps). No network: only the place (lat, lon, time zone) that
// Home settings, Location already keeps. app.js calls HalalPrayer.render() every minute and asks it
// for the Prayer times section of Home settings (HalalPrayer.rows()).
//
// Settings live in ST.prayer (Home settings, kept on the TV and by the bridge when there is one):
//   method     adhan method name or one of OWN below. Not set: the one the place's country follows
//   madhab     "shafi" (Asr when the shadow equals the object) or "hanafi" (twice). Not set: by country too
//   high       "auto" | "middle" | "seventh" | "angle": the rule for high latitudes
//   adj        minutes added to each time, to match the local mosque's timetable
//   hijri_adj  days added to the Hijri date (-2..2), since the month's start is decided by sighting
//   notify     a note on the home at each prayer time; before: minutes ahead for a reminder (0: none)
//   size       the card on the home: normal, or large for reading from a sofa (with the city and a bar for the wait)
//   over       the same note over YouTube and other apps (the Halal TV app only; false: on the home only)
//   show       the card on the home
(function () {
  "use strict";

  var KEYS = ["fajr", "sunrise", "dhuhr", "asr", "maghrib", "isha"];
  var PRAYERS = ["fajr", "dhuhr", "asr", "maghrib", "isha"];

  // The names of the times, in every language the home speaks.
  var NAMES = {
    en: ["Fajr", "Sunrise", "Dhuhr", "Asr", "Maghrib", "Isha"],
    ru: ["Фаджр", "Восход", "Зухр", "Аср", "Магриб", "Иша"],
    ar: ["الفجر", "الشروق", "الظهر", "العصر", "المغرب", "العشاء"],
    tr: ["İmsak", "Güneş", "Öğle", "İkindi", "Akşam", "Yatsı"],
    es: ["Fajr", "Amanecer", "Dhuhr", "Asr", "Magrib", "Isha"],
    it: ["Fajr", "Sorgere del sole", "Dhuhr", "Asr", "Maghrib", "Isha"],
    de: ["Fadschr", "Sonnenaufgang", "Dhuhr", "Asr", "Maghrib", "Ischa"],
    fr: ["Fajr", "Lever du soleil", "Dhuhr", "Asr", "Maghrib", "Isha"],
    nl: ["Fajr", "Zonsopkomst", "Dhuhr", "Asr", "Maghrib", "Isha"],
    pl: ["Fadżr", "Wschód słońca", "Zuhr", "Asr", "Maghrib", "Isza"],
    cs: ["Fadžr", "Východ slunce", "Zuhr", "Asr", "Maghrib", "Iša"],
    pt: ["Fajr", "Nascer do sol", "Dhuhr", "Asr", "Maghrib", "Isha"],
    "sr-Latn-RS": ["Sabah", "Izlazak sunca", "Podne", "Ikindija", "Akšam", "Jacija"]
  };

  // The card's and the settings' own words, in every language the home speaks.
  var TXT = {
    en: {
      sec: "Prayer times", in_h_m: "{name} in {h} h {m} min", in_m: "{name} in {m} min", now: "Time for {name}",
      soon: "{name} in {m} min", note_now: "It is time for {name}", note_soon: "{name} in {m} minutes",
      friday: "Friday: Surah al-Kahf · Jumu'ah {time}", ram_iftar: "Iftar in {left}", ram_suhur: "Suhur ends in {left}",
      left_h_m: "{h} h {m} min", left_m: "{m} min", event_in: "{name}: expected in {d} days", event_today: "{name}: expected today",
      event_note: "Expected dates. Only Allah knows exactly when they come; follow the announcement where you live.",
      show: "Show on the home", method: "Calculation method", madhab: "Asr", shafi: "Standard", madhab_sub: "Standard: Shafi'i, Maliki and Hanbali. Hanafi: later Asr.",
      hanafi: "Hanafi", high: "High latitudes", high_auto: "Automatic", high_middle: "Middle of the night",
      high_seventh: "One seventh of the night", high_angle: "Twilight angle", adj_head: "Adjust to your mosque",
      adj_sub: "Left and right change it by a minute.", min: "{n} min", hijri_adj: "Hijri date correction",
      size: "Card size", size_normal: "Normal", size_large: "Large",
      days: "{n} days", notify: "Note at prayer time", before: "Reminder before", before_none: "None",
      place: "Place", place_note: "Prayer times use the place from Location.", events: "Events of the year",
      on: "On", off: "Off", auto_of: "{name} (by country)", by_cc: "By country", russia: "Muslims of Russia (Moscow)", russia16: "Russia, Fajr 16°", tatarstan: "Muslims of Tatarstan", kazakhstan: "Muslims of Kazakhstan", uzbekistan: "Uzbekistan (15°)",
      azkar: "Adhkar reminder", azkar_sub: "A line on the card after Fajr and after Asr.", azkar_m: "Time for the morning adhkar", azkar_e: "Time for the evening adhkar", asma: "Name of Allah of the day", asma_sub: "A line on the card, and the Names in the ayat screensaver.", asma_day: "Name of the day: {name}"
    },
    ru: {
      sec: "Время намазов", in_h_m: "{name} через {h} ч {m} мин", in_m: "{name} через {m} мин", now: "Время намаза {name}",
      soon: "{name} через {m} мин", note_now: "Наступило время намаза {name}", note_soon: "{name} через {m} мин",
      friday: "Пятница: сура «Аль-Кахф» · джума {time}", ram_iftar: "До ифтара {left}", ram_suhur: "До конца сухура {left}",
      left_h_m: "{h} ч {m} мин", left_m: "{m} мин", event_in: "{name}: ожидается через {d} дн.", event_today: "{name}: ожидается сегодня",
      event_note: "Ожидаемые даты. Точное время их наступления знает только Аллах; ориентируйтесь на объявление в вашей местности.",
      show: "Показывать на главном экране", method: "Способ расчёта", madhab: "Аср", shafi: "Стандартный", madhab_sub: "Стандартный: шафиитский, маликитский, ханбалитский мазхабы. Ханафитский: аср позже.",
      hanafi: "Ханафитский", high: "Высокие широты", high_auto: "Автоматически", high_middle: "Середина ночи",
      high_seventh: "Седьмая часть ночи", high_angle: "Угол сумерек", adj_head: "Поправка под вашу мечеть",
      adj_sub: "Влево и вправо меняют на минуту.", min: "{n} мин", hijri_adj: "Поправка даты по хиджре",
      size: "Размер карточки", size_normal: "Обычный", size_large: "Крупный",
      days: "{n} дн.", notify: "Уведомление о намазе", before: "Напоминание заранее", before_none: "Нет",
      place: "Место", place_note: "Время намазов считается для места из раздела «Место».", events: "События года",
      on: "Вкл.", off: "Выкл.", auto_of: "{name} (по стране)", by_cc: "По стране", russia: "ДУМ РФ (Москва)", russia16: "Россия, фаджр 16°", tatarstan: "ДУМ Татарстана", kazakhstan: "ДУМ Казахстана", uzbekistan: "Узбекистан (15°)",
      azkar: "Напоминание об азкарах", azkar_sub: "Строка на карточке после фаджра и после асра.", azkar_m: "Время утренних азкаров", azkar_e: "Время вечерних азкаров", asma: "Имя Аллаха дня", asma_sub: "Строка на карточке и Имена в заставке с аятами.", asma_day: "Имя дня: {name}"
    },
    ar: {
      sec: "مواقيت الصلاة", in_h_m: "{name} بعد {h} س {m} د", in_m: "{name} بعد {m} د", now: "حان وقت {name}",
      soon: "{name} بعد {m} د", note_now: "حان الآن وقت صلاة {name}", note_soon: "{name} بعد {m} دقيقة",
      friday: "الجمعة: سورة الكهف · صلاة الجمعة {time}", ram_iftar: "الإفطار بعد {left}", ram_suhur: "ينتهي السحور بعد {left}",
      left_h_m: "{h} س {m} د", left_m: "{m} د", event_in: "{name}: متوقع بعد {d} يومًا", event_today: "{name}: متوقع اليوم",
      event_note: "تواريخ متوقعة، والله وحده يعلم وقتها على التحقيق؛ اتبع الإعلان الرسمي في بلدك.",
      show: "إظهار على الشاشة الرئيسية", method: "طريقة الحساب", madhab: "العصر", shafi: "الجمهور", madhab_sub: "الجمهور: الشافعي والمالكي والحنبلي. الحنفي: العصر متأخر.",
      hanafi: "الحنفي", high: "خطوط العرض العليا", high_auto: "تلقائي", high_middle: "منتصف الليل",
      high_seventh: "سُبع الليل", high_angle: "زاوية الشفق", adj_head: "ضبط حسب مسجدك",
      adj_sub: "اليمين واليسار يغيّران دقيقة.", min: "{n} د", hijri_adj: "تصحيح التاريخ الهجري",
      size: "حجم البطاقة", size_normal: "عادي", size_large: "كبير",
      days: "{n} يوم", notify: "تنبيه عند وقت الصلاة", before: "تذكير قبل الصلاة", before_none: "بلا",
      place: "المكان", place_note: "تُحسب المواقيت للمكان المختار في قسم الموقع.", events: "مناسبات العام",
      on: "تشغيل", off: "إيقاف", auto_of: "{name} (حسب البلد)", by_cc: "حسب البلد", russia: "مسلمو روسيا (موسكو)", russia16: "روسيا، الفجر 16°", tatarstan: "مسلمو تتارستان", kazakhstan: "مسلمو كازاخستان", uzbekistan: "أوزبكستان (15°)",
      azkar: "تذكير بالأذكار", azkar_sub: "سطر على البطاقة بعد الفجر وبعد العصر.", azkar_m: "وقت أذكار الصباح", azkar_e: "وقت أذكار المساء", asma: "اسم من أسماء الله الحسنى كل يوم", asma_sub: "سطر على البطاقة، والأسماء في شاشة الآيات.", asma_day: "اسم اليوم: {name}"
    },
    tr: {
      sec: "Namaz vakitleri", in_h_m: "{name} vaktine {h} sa {m} dk", in_m: "{name} vaktine {m} dk", now: "{name} vakti",
      soon: "{name} vaktine {m} dk", note_now: "{name} vakti girdi", note_soon: "{name} vaktine {m} dakika",
      friday: "Cuma: Kehf suresi · Cuma namazı {time}", ram_iftar: "İftara {left}", ram_suhur: "İmsaka {left}",
      left_h_m: "{h} sa {m} dk", left_m: "{m} dk", event_in: "{name}: tahminen {d} gün sonra", event_today: "{name}: tahminen bugün",
      event_note: "Tahmini tarihler. Doğrusunu yalnızca Allah bilir; bulunduğunuz yerdeki resmî duyuruyu esas alın.",
      show: "Ana ekranda göster", method: "Hesaplama yöntemi", madhab: "İkindi", shafi: "Standart", madhab_sub: "Standart: Şafii, Maliki ve Hanbeli. Hanefi: ikindi daha geç.",
      hanafi: "Hanefi", high: "Yüksek enlemler", high_auto: "Otomatik", high_middle: "Gece yarısı",
      high_seventh: "Gecenin yedide biri", high_angle: "Şafak açısı", adj_head: "Camiinize göre ayarlayın",
      adj_sub: "Sağ ve sol bir dakika değiştirir.", min: "{n} dk", hijri_adj: "Hicri tarih düzeltmesi",
      size: "Kart boyutu", size_normal: "Normal", size_large: "Büyük",
      days: "{n} gün", notify: "Vakit bildirimi", before: "Önceden hatırlatma", before_none: "Yok",
      place: "Konum", place_note: "Vakitler Konum bölümündeki yere göre hesaplanır.", events: "Yılın dini günleri",
      on: "Açık", off: "Kapalı", auto_of: "{name} (ülkeye göre)", by_cc: "Ülkeye göre", russia: "Rusya Müslümanları (Moskova)", russia16: "Rusya, imsak 16°", tatarstan: "Tataristan Müslümanları", kazakhstan: "Kazakistan Müslümanları", uzbekistan: "Özbekistan (15°)",
      azkar: "Zikir hatırlatması", azkar_sub: "Sabah namazından ve ikindiden sonra kartta bir satır.", azkar_m: "Sabah zikirlerinin vakti", azkar_e: "Akşam zikirlerinin vakti", asma: "Günün Esmâ-i Hüsnâsı", asma_sub: "Kartta bir satır ve ayet ekranında Allah'ın isimleri.", asma_day: "Günün ismi: {name}"
    },
    de: {
      sec: "Gebetszeiten", in_h_m: "{name} in {h} Std. {m} Min.", in_m: "{name} in {m} Min.", now: "Zeit für {name}",
      soon: "{name} in {m} Min.", note_now: "Es ist Zeit für {name}", note_soon: "{name} in {m} Minuten",
      friday: "Freitag: Sure al-Kahf · Dschumu'a {time}", ram_iftar: "Iftar in {left}", ram_suhur: "Suhur endet in {left}",
      left_h_m: "{h} Std. {m} Min.", left_m: "{m} Min.", event_in: "{name}: voraussichtlich in {d} Tagen", event_today: "{name}: voraussichtlich heute",
      event_note: "Voraussichtliche Daten. Nur Allah weiß genau, wann sie eintreten; richte dich nach der Bekanntgabe an deinem Ort.",
      show: "Auf dem Startbildschirm zeigen", method: "Berechnungsmethode", madhab: "Asr", shafi: "Standard", madhab_sub: "Standard: schafiitisch, malikitisch und hanbalitisch. Hanafitisch: späteres Asr.",
      hanafi: "Hanafitisch", high: "Hohe Breitengrade", high_auto: "Automatisch", high_middle: "Mitte der Nacht",
      high_seventh: "Ein Siebtel der Nacht", high_angle: "Dämmerungswinkel", adj_head: "An deine Moschee anpassen",
      adj_sub: "Links und rechts ändern es um eine Minute.", min: "{n} Min.", hijri_adj: "Korrektur des Hidschri-Datums",
      size: "Kartengröße", size_normal: "Normal", size_large: "Groß",
      days: "{n} Tage", notify: "Hinweis zur Gebetszeit", before: "Erinnerung vorher", before_none: "Keine",
      place: "Ort", place_note: "Die Gebetszeiten gelten für den Ort aus dem Abschnitt „Ort“.", events: "Besondere Tage des Jahres",
      on: "An", off: "Aus", auto_of: "{name} (nach Land)", by_cc: "Nach Land", russia: "Muslime Russlands (Moskau)", russia16: "Russland, Fadschr 16°", tatarstan: "Muslime Tatarstans", kazakhstan: "Muslime Kasachstans", uzbekistan: "Usbekistan (15°)",
      azkar: "Erinnerung an die Adhkar", azkar_sub: "Eine Zeile auf der Karte nach Fadschr und nach Asr.", azkar_m: "Zeit für die Morgen-Adhkar", azkar_e: "Zeit für die Abend-Adhkar", asma: "Name Allahs des Tages", asma_sub: "Eine Zeile auf der Karte und die Namen im Ayat-Bildschirmschoner.", asma_day: "Name des Tages: {name}"
    },
    fr: {
      sec: "Heures de prière", in_h_m: "{name} dans {h} h {m} min", in_m: "{name} dans {m} min", now: "C'est l'heure : {name}",
      soon: "{name} dans {m} min", note_now: "C'est l'heure de la prière : {name}", note_soon: "{name} dans {m} minutes",
      friday: "Vendredi : sourate al-Kahf · Joumou'a {time}", ram_iftar: "Iftar dans {left}", ram_suhur: "Fin du souhour dans {left}",
      left_h_m: "{h} h {m} min", left_m: "{m} min", event_in: "{name} : prévu dans {d} jours", event_today: "{name} : prévu aujourd'hui",
      event_note: "Dates prévues. Seul Allah sait exactement quand elles viennent ; suivez l'annonce de votre lieu de vie.",
      show: "Afficher sur l'accueil", method: "Méthode de calcul", madhab: "Asr", shafi: "Standard", madhab_sub: "Standard : chafiite, malikite et hanbalite. Hanafite : Asr plus tard.",
      hanafi: "Hanafite", high: "Hautes latitudes", high_auto: "Automatique", high_middle: "Milieu de la nuit",
      high_seventh: "Un septième de la nuit", high_angle: "Angle du crépuscule", adj_head: "Ajuster à votre mosquée",
      adj_sub: "Gauche et droite changent d'une minute.", min: "{n} min", hijri_adj: "Correction de la date hégirienne",
      size: "Taille de la carte", size_normal: "Normale", size_large: "Grande",
      days: "{n} jours", notify: "Rappel à l'heure de la prière", before: "Rappel avant", before_none: "Aucun",
      place: "Lieu", place_note: "Les heures sont calculées pour le lieu de la section « Lieu ».", events: "Jours de l'année",
      on: "Oui", off: "Non", auto_of: "{name} (selon le pays)", by_cc: "Selon le pays", russia: "Musulmans de Russie (Moscou)", russia16: "Russie, Fajr 16°", tatarstan: "Musulmans du Tatarstan", kazakhstan: "Musulmans du Kazakhstan", uzbekistan: "Ouzbékistan (15°)",
      azkar: "Rappel des adhkar", azkar_sub: "Une ligne sur la carte après Fajr et après Asr.", azkar_m: "C'est l'heure des adhkar du matin", azkar_e: "C'est l'heure des adhkar du soir", asma: "Nom d'Allah du jour", asma_sub: "Une ligne sur la carte, et les Noms dans l'écran de veille des ayat.", asma_day: "Nom du jour : {name}"
    },
    es: {
      sec: "Horarios de oración", in_h_m: "{name} en {h} h {m} min", in_m: "{name} en {m} min", now: "Hora de {name}",
      soon: "{name} en {m} min", note_now: "Es la hora de {name}", note_soon: "{name} en {m} minutos",
      friday: "Viernes: sura al-Kahf · Yumu'a {time}", ram_iftar: "Iftar en {left}", ram_suhur: "El suhur termina en {left}",
      left_h_m: "{h} h {m} min", left_m: "{m} min", event_in: "{name}: previsto en {d} días", event_today: "{name}: previsto hoy",
      event_note: "Fechas previstas. Solo Allah sabe exactamente cuándo llegan; sigue el anuncio de donde vives.",
      show: "Mostrar en el inicio", method: "Método de cálculo", madhab: "Asr", shafi: "Estándar", madhab_sub: "Estándar: shafií, malikí y hanbalí. Hanafí: Asr más tarde.",
      hanafi: "Hanafí", high: "Latitudes altas", high_auto: "Automático", high_middle: "Mitad de la noche",
      high_seventh: "Un séptimo de la noche", high_angle: "Ángulo del crepúsculo", adj_head: "Ajustar a tu mezquita",
      adj_sub: "Izquierda y derecha cambian un minuto.", min: "{n} min", hijri_adj: "Corrección de la fecha de la hégira",
      size: "Tamaño de la tarjeta", size_normal: "Normal", size_large: "Grande",
      days: "{n} días", notify: "Aviso a la hora de la oración", before: "Aviso previo", before_none: "Ninguno",
      place: "Lugar", place_note: "Los horarios se calculan para el lugar de la sección «Ubicación».", events: "Días del año",
      on: "Sí", off: "No", auto_of: "{name} (según el país)", by_cc: "Según el país", russia: "Musulmanes de Rusia (Moscú)", russia16: "Rusia, Fajr 16°", tatarstan: "Musulmanes de Tartaristán", kazakhstan: "Musulmanes de Kazajistán", uzbekistan: "Uzbekistán (15°)",
      azkar: "Recordatorio de adhkar", azkar_sub: "Una línea en la tarjeta después de Fajr y de Asr.", azkar_m: "Hora de los adhkar de la mañana", azkar_e: "Hora de los adhkar de la tarde", asma: "Nombre de Allah del día", asma_sub: "Una línea en la tarjeta y los Nombres en el salvapantallas de ayat.", asma_day: "Nombre del día: {name}"
    },
    it: {
      sec: "Orari di preghiera", in_h_m: "{name} tra {h} h {m} min", in_m: "{name} tra {m} min", now: "È l'ora di {name}",
      soon: "{name} tra {m} min", note_now: "È l'ora di {name}", note_soon: "{name} tra {m} minuti",
      friday: "Venerdì: sura al-Kahf · Jumu'a {time}", ram_iftar: "Iftar tra {left}", ram_suhur: "Il suhur finisce tra {left}",
      left_h_m: "{h} h {m} min", left_m: "{m} min", event_in: "{name}: previsto tra {d} giorni", event_today: "{name}: previsto oggi",
      event_note: "Date previste. Solo Allah sa con esattezza quando arrivano; segui l'annuncio del luogo in cui vivi.",
      show: "Mostra nella home", method: "Metodo di calcolo", madhab: "Asr", shafi: "Standard", madhab_sub: "Standard: sciafiita, malikita e hanbalita. Hanafita: Asr più tardi.",
      hanafi: "Hanafita", high: "Latitudini alte", high_auto: "Automatico", high_middle: "Metà della notte",
      high_seventh: "Un settimo della notte", high_angle: "Angolo del crepuscolo", adj_head: "Regola sulla tua moschea",
      adj_sub: "Sinistra e destra cambiano di un minuto.", min: "{n} min", hijri_adj: "Correzione della data dell'Egira",
      size: "Dimensione della scheda", size_normal: "Normale", size_large: "Grande",
      days: "{n} giorni", notify: "Avviso all'ora della preghiera", before: "Promemoria prima", before_none: "Nessuno",
      place: "Luogo", place_note: "Gli orari valgono per il luogo della sezione «Località».", events: "Giorni dell'anno",
      on: "Sì", off: "No", auto_of: "{name} (in base al Paese)", by_cc: "In base al Paese", russia: "Musulmani di Russia (Mosca)", russia16: "Russia, Fajr 16°", tatarstan: "Musulmani del Tatarstan", kazakhstan: "Musulmani del Kazakistan", uzbekistan: "Uzbekistan (15°)",
      azkar: "Promemoria degli adhkar", azkar_sub: "Una riga sulla scheda dopo Fajr e dopo Asr.", azkar_m: "È l'ora degli adhkar del mattino", azkar_e: "È l'ora degli adhkar della sera", asma: "Nome di Allah del giorno", asma_sub: "Una riga sulla scheda e i Nomi nel salvaschermo delle ayat.", asma_day: "Nome del giorno: {name}"
    },
    nl: {
      sec: "Gebedstijden", in_h_m: "{name} over {h} u {m} min", in_m: "{name} over {m} min", now: "Tijd voor {name}",
      soon: "{name} over {m} min", note_now: "Het is tijd voor {name}", note_soon: "{name} over {m} minuten",
      friday: "Vrijdag: soera al-Kahf · Djoemoe'a {time}", ram_iftar: "Iftar over {left}", ram_suhur: "Suhoor eindigt over {left}",
      left_h_m: "{h} u {m} min", left_m: "{m} min", event_in: "{name}: verwacht over {d} dagen", event_today: "{name}: verwacht vandaag",
      event_note: "Verwachte data. Alleen Allah weet precies wanneer ze komen; volg de aankondiging waar je woont.",
      show: "Tonen op het startscherm", method: "Rekenmethode", madhab: "Asr", shafi: "Standaard", madhab_sub: "Standaard: sjafi'i, maliki en hanbali. Hanafi: latere Asr.",
      hanafi: "Hanafi", high: "Hoge breedtegraden", high_auto: "Automatisch", high_middle: "Midden van de nacht",
      high_seventh: "Een zevende van de nacht", high_angle: "Schemeringshoek", adj_head: "Afstemmen op je moskee",
      adj_sub: "Links en rechts veranderen een minuut.", min: "{n} min", hijri_adj: "Correctie van de hidjri-datum",
      size: "Kaartgrootte", size_normal: "Normaal", size_large: "Groot",
      days: "{n} dagen", notify: "Melding op gebedstijd", before: "Herinnering vooraf", before_none: "Geen",
      place: "Plaats", place_note: "De tijden gelden voor de plaats uit het onderdeel Locatie.", events: "Dagen van het jaar",
      on: "Aan", off: "Uit", auto_of: "{name} (volgens land)", by_cc: "Volgens land", russia: "Moslims van Rusland (Moskou)", russia16: "Rusland, Fajr 16°", tatarstan: "Moslims van Tatarstan", kazakhstan: "Moslims van Kazachstan", uzbekistan: "Oezbekistan (15°)",
      azkar: "Herinnering aan de adhkar", azkar_sub: "Een regel op de kaart na Fajr en na Asr.", azkar_m: "Tijd voor de ochtend-adhkar", azkar_e: "Tijd voor de avond-adhkar", asma: "Naam van Allah van de dag", asma_sub: "Een regel op de kaart en de Namen in de ayat-schermbeveiliging.", asma_day: "Naam van de dag: {name}"
    },
    pl: {
      sec: "Czasy modlitw", in_h_m: "{name} za {h} godz. {m} min", in_m: "{name} za {m} min", now: "Czas na {name}",
      soon: "{name} za {m} min", note_now: "Nadszedł czas modlitwy {name}", note_soon: "{name} za {m} min",
      friday: "Piątek: sura al-Kahf · Dżumu'a {time}", ram_iftar: "Iftar za {left}", ram_suhur: "Koniec suhuru za {left}",
      left_h_m: "{h} godz. {m} min", left_m: "{m} min", event_in: "{name}: spodziewane za {d} dni", event_today: "{name}: spodziewane dzisiaj",
      event_note: "Daty przewidywane. Tylko Allah wie dokładnie, kiedy nadejdą; kieruj się ogłoszeniem w swoim miejscu zamieszkania.",
      show: "Pokaż na ekranie głównym", method: "Metoda obliczania", madhab: "Asr", shafi: "Standardowy", madhab_sub: "Standardowy: szkoły szafi'icka, malikicka i hanbalicka. Hanaficki: późniejszy Asr.",
      hanafi: "Hanaficki", high: "Wysokie szerokości geograficzne", high_auto: "Automatycznie", high_middle: "Środek nocy",
      high_seventh: "Jedna siódma nocy", high_angle: "Kąt zmierzchu", adj_head: "Dopasuj do swojego meczetu",
      adj_sub: "Lewo i prawo zmieniają o minutę.", min: "{n} min", hijri_adj: "Korekta daty hidżry",
      size: "Rozmiar karty", size_normal: "Normalny", size_large: "Duży",
      days: "{n} dni", notify: "Powiadomienie o czasie modlitwy", before: "Przypomnienie wcześniej", before_none: "Brak",
      place: "Miejsce", place_note: "Czasy liczone są dla miejsca z sekcji Lokalizacja.", events: "Dni w roku",
      on: "Włączone", off: "Wyłączone", auto_of: "{name} (według kraju)", by_cc: "Według kraju", russia: "Muzułmanie Rosji (Moskwa)", russia16: "Rosja, Fadżr 16°", tatarstan: "Muzułmanie Tatarstanu", kazakhstan: "Muzułmanie Kazachstanu", uzbekistan: "Uzbekistan (15°)",
      azkar: "Przypomnienie o adhkarach", azkar_sub: "Linijka na karcie po Fadżrze i po Asrze.", azkar_m: "Czas na poranne adhkary", azkar_e: "Czas na wieczorne adhkary", asma: "Imię Allaha na dziś", asma_sub: "Linijka na karcie i Imiona w wygaszaczu z ajatami.", asma_day: "Imię dnia: {name}"
    },
    cs: {
      sec: "Časy modliteb", in_h_m: "{name} za {h} h {m} min", in_m: "{name} za {m} min", now: "Čas na {name}",
      soon: "{name} za {m} min", note_now: "Nastal čas modlitby {name}", note_soon: "{name} za {m} min",
      friday: "Pátek: súra al-Kahf · Džumu'a {time}", ram_iftar: "Iftár za {left}", ram_suhur: "Suhúr končí za {left}",
      left_h_m: "{h} h {m} min", left_m: "{m} min", event_in: "{name}: očekává se za {d} dní", event_today: "{name}: očekává se dnes",
      event_note: "Předpokládaná data. Jen Alláh přesně ví, kdy nastanou; řiďte se oznámením v místě, kde žijete.",
      show: "Zobrazit na domovské obrazovce", method: "Metoda výpočtu", madhab: "Asr", shafi: "Standardní", madhab_sub: "Standardní: šáfi'ovská, málikovská a hanbalovská škola. Hanafijská: pozdější Asr.",
      hanafi: "Hanafijský", high: "Vysoké zeměpisné šířky", high_auto: "Automaticky", high_middle: "Polovina noci",
      high_seventh: "Sedmina noci", high_angle: "Úhel soumraku", adj_head: "Přizpůsobit vaší mešitě",
      adj_sub: "Vlevo a vpravo mění o minutu.", min: "{n} min", hijri_adj: "Oprava data hidžry",
      size: "Velikost karty", size_normal: "Normální", size_large: "Velká",
      days: "{n} dní", notify: "Upozornění v čas modlitby", before: "Připomenutí předem", before_none: "Žádné",
      place: "Místo", place_note: "Časy se počítají pro místo z části Poloha.", events: "Dny v roce",
      on: "Zapnuto", off: "Vypnuto", auto_of: "{name} (podle země)", by_cc: "Podle země", russia: "Muslimové Ruska (Moskva)", russia16: "Rusko, Fadžr 16°", tatarstan: "Muslimové Tatarstánu", kazakhstan: "Muslimové Kazachstánu", uzbekistan: "Uzbekistán (15°)",
      azkar: "Připomínka adhkárů", azkar_sub: "Řádek na kartě po Fadžru a po Asru.", azkar_m: "Čas na ranní adhkáry", azkar_e: "Čas na večerní adhkáry", asma: "Alláhovo jméno dne", asma_sub: "Řádek na kartě a Jména ve spořiči s ájaty.", asma_day: "Jméno dne: {name}"
    },
    pt: {
      sec: "Horários de oração", in_h_m: "{name} em {h} h {m} min", in_m: "{name} em {m} min", now: "Hora de {name}",
      soon: "{name} em {m} min", note_now: "Chegou a hora de {name}", note_soon: "{name} em {m} minutos",
      friday: "Sexta-feira: surata al-Kahf · Jumu'ah {time}", ram_iftar: "Iftar em {left}", ram_suhur: "O suhur termina em {left}",
      left_h_m: "{h} h {m} min", left_m: "{m} min", event_in: "{name}: previsto em {d} dias", event_today: "{name}: previsto para hoje",
      event_note: "Datas previstas. Só Allah sabe exatamente quando chegam; siga o anúncio de onde você mora.",
      show: "Mostrar na tela inicial", method: "Método de cálculo", madhab: "Asr", shafi: "Padrão", madhab_sub: "Padrão: shafi'i, maliki e hanbali. Hanafi: Asr mais tarde.",
      hanafi: "Hanafi", high: "Latitudes altas", high_auto: "Automático", high_middle: "Meio da noite",
      high_seventh: "Um sétimo da noite", high_angle: "Ângulo do crepúsculo", adj_head: "Ajustar à sua mesquita",
      adj_sub: "Esquerda e direita mudam um minuto.", min: "{n} min", hijri_adj: "Correção da data da Hégira",
      size: "Tamanho do cartão", size_normal: "Normal", size_large: "Grande",
      days: "{n} dias", notify: "Aviso na hora da oração", before: "Lembrete antes", before_none: "Nenhum",
      place: "Lugar", place_note: "Os horários são calculados para o lugar da seção Local.", events: "Dias do ano",
      on: "Ligado", off: "Desligado", auto_of: "{name} (conforme o país)", by_cc: "Conforme o país", russia: "Muçulmanos da Rússia (Moscou)", russia16: "Rússia, Fajr 16°", tatarstan: "Muçulmanos do Tartaristão", kazakhstan: "Muçulmanos do Cazaquistão", uzbekistan: "Uzbequistão (15°)",
      azkar: "Lembrete dos adhkar", azkar_sub: "Uma linha no cartão depois do Fajr e do Asr.", azkar_m: "Hora dos adhkar da manhã", azkar_e: "Hora dos adhkar da tarde", asma: "Nome de Allah do dia", asma_sub: "Uma linha no cartão e os Nomes na proteção de tela das ayat.", asma_day: "Nome do dia: {name}"
    },
    "sr-Latn-RS": {
      sec: "Vaktija", in_h_m: "{name} za {h} h {m} min", in_m: "{name} za {m} min", now: "Vreme je za {name}",
      soon: "{name} za {m} min", note_now: "Nastupilo je vreme: {name}", note_soon: "{name} za {m} min",
      friday: "Petak: sura El-Kehf · Džuma {time}", ram_iftar: "Do iftara {left}", ram_suhur: "Do kraja sehura {left}",
      left_h_m: "{h} h {m} min", left_m: "{m} min", event_in: "{name}: očekuje se za {d} dana", event_today: "{name}: očekuje se danas",
      event_note: "Očekivani datumi. Samo Allah tačno zna kada nastupaju; prati objavu u svom mestu.",
      show: "Prikaži na početnom ekranu", method: "Način računanja", madhab: "Ikindija", shafi: "Standardno", madhab_sub: "Standardno: šafijski, malikijski i hanbelijski mezheb. Hanefijski: kasnija ikindija.",
      hanafi: "Hanefijski", high: "Velike geografske širine", high_auto: "Automatski", high_middle: "Sredina noći",
      high_seventh: "Sedmina noći", high_angle: "Ugao sumraka", adj_head: "Uskladi sa svojom džamijom",
      adj_sub: "Levo i desno menjaju za minut.", min: "{n} min", hijri_adj: "Ispravka hidžretskog datuma",
      size: "Veličina kartice", size_normal: "Normalna", size_large: "Velika",
      days: "{n} dana", notify: "Obaveštenje u vreme namaza", before: "Podsetnik ranije", before_none: "Bez",
      place: "Mesto", place_note: "Vremena se računaju za mesto iz odeljka Lokacija.", events: "Dani u godini",
      on: "Uključeno", off: "Isključeno", auto_of: "{name} (po zemlji)", by_cc: "Po zemlji", russia: "Muslimani Rusije (Moskva)", russia16: "Rusija, sabah 16°", tatarstan: "Muslimani Tatarstana", kazakhstan: "Muslimani Kazahstana", uzbekistan: "Uzbekistan (15°)",
      azkar: "Podsetnik na zikr", azkar_sub: "Red na kartici posle sabaha i posle ikindije.", azkar_m: "Vreme je za jutarnji zikr", azkar_e: "Vreme je za večernji zikr", asma: "Allahovo ime dana", asma_sub: "Red na kartici i Imena na ekranu sa ajetima.", asma_day: "Ime dana: {name}"
    }
  };

  // The year's days, by Hijri month and day. Mawlid and the kandils are left out on purpose: scholars
  // differ about marking them.
  var EVENTS = [
    { m: 1, d: 1, n: { en: "Islamic New Year", ru: "Исламский Новый год", ar: "رأس السنة الهجرية", tr: "Hicri yılbaşı", de: "Islamisches Neujahr", fr: "Nouvel an islamique", es: "Año nuevo islámico", it: "Capodanno islamico", nl: "Islamitisch nieuwjaar", pl: "Islamski Nowy Rok", cs: "Islámský Nový rok", pt: "Ano-novo islâmico", "sr-Latn-RS": "Nova hidžretska godina" } },
    { m: 1, d: 10, n: { en: "Day of Ashura", ru: "День Ашура", ar: "يوم عاشوراء", tr: "Aşure günü", de: "Aschura", fr: "Jour d'Achoura", es: "Día de Ashura", it: "Giorno di Ashura", nl: "Dag van Asjoera", pl: "Dzień Aszury", cs: "Den Ášúrá", pt: "Dia de Ashura", "sr-Latn-RS": "Dan Ašure" } },
    { m: 9, d: 1, n: { en: "Start of Ramadan", ru: "Начало Рамадана", ar: "بداية رمضان", tr: "Ramazan başlangıcı", de: "Beginn des Ramadan", fr: "Début du ramadan", es: "Comienzo del ramadán", it: "Inizio del Ramadan", nl: "Begin van de ramadan", pl: "Początek ramadanu", cs: "Začátek ramadánu", pt: "Início do Ramadã", "sr-Latn-RS": "Početak ramazana" } },
    { m: 10, d: 1, n: { en: "Eid al-Fitr", ru: "Ураза-байрам", ar: "عيد الفطر", tr: "Ramazan Bayramı", de: "Eid al-Fitr", fr: "Aïd al-Fitr", es: "Eid al-Fitr", it: "Eid al-Fitr", nl: "Eid al-Fitr", pl: "Id al-Fitr", cs: "Íd al-fitr", pt: "Eid al-Fitr", "sr-Latn-RS": "Ramazanski bajram" } },
    { m: 12, d: 1, n: { en: "First ten days of Dhul-Hijjah", ru: "Первые десять дней Зуль-хиджжа", ar: "العشر الأوائل من ذي الحجة", tr: "Zilhicce'nin ilk on günü", de: "Die ersten zehn Tage des Dhu l-Hiddscha", fr: "Les dix premiers jours de dhou al-hijja", es: "Los diez primeros días de Du al-Hiyya", it: "I primi dieci giorni di Dhu l-Hijja", nl: "De eerste tien dagen van dhoe al-hiddja", pl: "Pierwsze dziesięć dni zu al-hidżdża", cs: "Prvních deset dní měsíce zú al-hidždža", pt: "Os dez primeiros dias de Dhul-Hijjah", "sr-Latn-RS": "Prvih deset dana zul-hidžeta" } },
    { m: 12, d: 9, n: { en: "Day of Arafah", ru: "День Арафа", ar: "يوم عرفة", tr: "Arefe günü", de: "Tag von Arafa", fr: "Jour d'Arafat", es: "Día de Arafa", it: "Giorno di Arafa", nl: "Dag van Arafa", pl: "Dzień Arafat", cs: "Den Arafát", pt: "Dia de Arafah", "sr-Latn-RS": "Dan Arefata" } },
    { m: 12, d: 10, n: { en: "Eid al-Adha", ru: "Курбан-байрам", ar: "عيد الأضحى", tr: "Kurban Bayramı", de: "Eid al-Adha", fr: "Aïd al-Adha", es: "Eid al-Adha", it: "Eid al-Adha", nl: "Eid al-Adha", pl: "Id al-Adha", cs: "Íd al-adhá", pt: "Eid al-Adha", "sr-Latn-RS": "Kurban-bajram" } }
  ];

  // [id, label or "@" and the key of a label in TXT]. The first is what a place with no country gets.
  var METHODS = [
    ["Turkey", "Diyanet (Türkiye)"], ["Russia", "@russia"], ["Russia16", "@russia16"], ["Tatarstan", "@tatarstan"],
    ["Kazakhstan", "@kazakhstan"], ["Uzbekistan", "@uzbekistan"], ["MuslimWorldLeague", "Muslim World League"],
    ["UmmAlQura", "Umm al-Qura (Makkah)"], ["Egyptian", "Egyptian General Authority"], ["Karachi", "University of Karachi"],
    ["NorthAmerica", "ISNA (North America)"], ["MoonsightingCommittee", "Moonsighting Committee"], ["Dubai", "Dubai"],
    ["Kuwait", "Kuwait"], ["Qatar", "Qatar"], ["Singapore", "Singapore (MUIS)"], ["Tehran", "Tehran"]
  ];
  // Boards adhan does not have, worked out from the timetables they publish (tests/test_prayer_methods.js
  // checks them): f and i are the sun's angles for Fajr and Isha, adj the minutes the timetable adds.
  //   Russia      umma.ru's Moscow timetable, December 2026
  //   Russia16    the angles common prayer time services list for Russia
  //   Tatarstan   dumrt.ru's yearly table for Kazan; its summer rule is in timesFor
  //   Kazakhstan  api.muftyat.kz for 14 cities, all of 2026: 3 minutes south of 48° N, 5 from there north
  //   Uzbekistan  the 15° most services list, with the 5 minutes Tashkent's timetable adds to Maghrib
  var OWN = {
    Russia: { f: 18, i: 15, adj: function () { return { sunrise: -5, dhuhr: 5, maghrib: 5 }; } },
    Russia16: { f: 16, i: 15 },
    Tatarstan: { f: 18, i: 15 },
    Kazakhstan: { f: 15, i: 15, adj: function (lat) { var m = lat >= 48 ? 5 : 3; return { sunrise: -m, dhuhr: m, asr: m, maghrib: m }; } },
    Uzbekistan: { f: 15, i: 15, adj: function () { return { maghrib: 5 }; } }
  };
  // What a place starts with until the household chooses: the method its country follows and, where most
  // people pray Asr by the Hanafi school, that. ST.place.country comes with the place (two letters).
  var BY_COUNTRY = {
    TR: "Turkey", RU: "Russia", KZ: "Kazakhstan", UZ: "Uzbekistan", SA: "UmmAlQura", YE: "UmmAlQura", EG: "Egyptian", AE: "Dubai",
    KW: "Kuwait", QA: "Qatar", SG: "Singapore", ID: "Singapore", BN: "Singapore", MY: "Karachi", PK: "Karachi", IN: "Karachi",
    BD: "Karachi", AF: "Karachi", LK: "Karachi", US: "NorthAmerica", CA: "NorthAmerica", GB: "MoonsightingCommittee",
    IE: "MoonsightingCommittee", IR: "Tehran"
  };
  var HANAFI = "KZ UZ KG TJ TM AF PK IN BD".split(" ");
  function byPlace(place) {
    var cc = place && place.country ? String(place.country).toUpperCase() : "";
    if (!cc) return { method: "Turkey", madhab: "shafi" };
    if (cc === "RU" && place.region === "TA") return { method: "Tatarstan", madhab: "hanafi" };
    return { method: BY_COUNTRY[cc] || "MuslimWorldLeague", madhab: HANAFI.indexOf(cc) >= 0 ? "hanafi" : "shafi" };
  }
  var HIGH = ["auto", "middle", "seventh", "angle"];
  var BEFORE = [0, 5, 10, 15, 20, 30];
  var DEFAULTS = { high: "auto", adj: {}, hijri_adj: 0, notify: true, before: 10, over: true, show: true, size: "normal", azkar: true, asma: true };

  function lang() { var l = window.I18N ? window.I18N.lang() : "en"; return l === "es-MX" ? "es" : l; }
  function tx(key, vars) {
    var s = (TXT[lang()] || {})[key];
    if (s == null) s = TXT.en[key];
    if (s == null) s = key;
    if (vars) s = s.replace(/\{(\w+)\}/g, function (m, k) { return vars[k] != null ? vars[k] : m; });
    return s;
  }
  function name(key) { var n = NAMES[lang()] || NAMES.en; return n[KEYS.indexOf(key)]; }
  function evName(e) { return e.n[lang()] || e.n.en; }
  function locale() { return window.I18N ? window.I18N.locale() : "en-AU"; }
  function esc(s) {
    return String(s).replace(/[&<>"']/g, function (c) { return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]; });
  }

  // Building an Intl formatter is slow on a TV box (a Mi Box S takes milliseconds each), so each
  // one is made once and kept.
  var FMT = {};
  function fmtr(loc, o) {
    var k = loc + "|" + JSON.stringify(o);
    if (!FMT[k]) FMT[k] = new Intl.DateTimeFormat(loc, o);
    return FMT[k];
  }

  function methodLabel(id) { var m = METHODS.filter(function (x) { return x[0] === id; })[0]; return m[1].charAt(0) === "@" ? tx(m[1].slice(1)) : m[1]; }
  function methodText(c) { return c.auto ? tx("auto_of", { name: methodLabel(c.method) }) : methodLabel(c.method); }

  function settings(ST) {
    var p = ST && ST.prayer && typeof ST.prayer === "object" ? ST.prayer : {}, out = {};
    for (var k in DEFAULTS) out[k] = p[k] != null ? p[k] : DEFAULTS[k];
    var own = byPlace(ST && ST.place);
    out.auto = !METHODS.some(function (m) { return m[0] === p.method; });
    out.method = out.auto ? own.method : p.method;
    out.madhab = p.madhab === "hanafi" || p.madhab === "shafi" ? p.madhab : own.madhab;
    if (HIGH.indexOf(out.high) < 0) out.high = "auto";
    out.size = out.size === "large" ? "large" : "normal";
    out.adj = out.adj && typeof out.adj === "object" ? out.adj : {};
    out.hijri_adj = Math.max(-2, Math.min(2, Math.round(+out.hijri_adj || 0)));
    if (BEFORE.indexOf(out.before) < 0) out.before = DEFAULTS.before;
    return out;
  }

  function params(c, lat) {
    var A = window.adhan, p, o = OWN[c.method], more = o && o.adj ? o.adj(lat) : {};
    if (o) { p = A.CalculationMethod.Other(); p.fajrAngle = o.f; p.ishaAngle = o.i; for (var x in more) p.methodAdjustments[x] = more[x]; }
    else p = A.CalculationMethod[c.method]();
    p.madhab = c.madhab === "hanafi" ? A.Madhab.Hanafi : A.Madhab.Shafi;
    p.highLatitudeRule = c.high === "middle" ? A.HighLatitudeRule.MiddleOfTheNight :
      c.high === "seventh" ? A.HighLatitudeRule.SeventhOfTheNight :
      c.high === "angle" || o ? A.HighLatitudeRule.TwilightAngle : A.HighLatitudeRule.recommended(new A.Coordinates(lat, 0));
    var adj = {};
    KEYS.forEach(function (k) { adj[k] = Math.max(-30, Math.min(30, Math.round(+c.adj[k] || 0))); });
    // adhan's own method adjustments (Diyanet's, for one) stay; ours are added on top
    KEYS.forEach(function (k) { p.adjustments[k] = (p.adjustments[k] || 0) + adj[k]; });
    return p;
  }

  // The calendar date at the place, which may not be the TV's own time zone.
  function ymd(date, tz) {
    try {
      var parts = fmtr("en-US", { timeZone: tz, year: "numeric", month: "numeric", day: "numeric" }).formatToParts(date), o = {};
      parts.forEach(function (x) { o[x.type] = +x.value; });
      if (o.year && o.month && o.day) return [o.year, o.month, o.day];
    } catch (e) {}
    return [date.getFullYear(), date.getMonth() + 1, date.getDate()];
  }
  function tzOf(place) { return place && place.timezone && place.timezone !== "auto" ? place.timezone : undefined; }

  function timesFor(c, place, date) {
    var A = window.adhan;
    if (!A || !place || !isFinite(place.lat) || !isFinite(place.lon)) return null;
    var d = ymd(date, tzOf(place)), at = new A.Coordinates(place.lat, place.lon), noon = new Date(d[0], d[1] - 1, d[2], 12);
    var pt = new A.PrayerTimes(at, noon, params(c, place.lat));
    var out = {};
    KEYS.forEach(function (k) { out[k] = pt[k]; });
    if (c.method === "Tatarstan" && c.high === "auto") summerNights(out, c, at, noon, place, d);
    return out;
  }

  // Tatarstan's board, on the short nights when the sun does not go 18° down: Fajr two hours before sunrise,
  // Isha an hour and a half after Maghrib. On every other night the angles themselves, however late.
  function summerNights(out, c, at, noon, place, d) {
    var A = window.adhan, p = params({ method: c.method, madhab: c.madhab, high: "middle", adj: {} }, place.lat);
    var pt = new A.PrayerTimes(at, noon, p), next = new A.PrayerTimes(at, new Date(d[0], d[1] - 1, d[2] + 1, 12), p);
    function deep(x) { return x.fajr - (x.sunrise - (next.sunrise - pt.sunset) / 2) > 90000; }   // not the middle of the night adhan falls back to
    function plus(t, m, k) { return new Date(t.getTime() + (m + Math.max(-30, Math.min(30, Math.round(+c.adj[k] || 0)))) * 60000); }
    out.fajr = deep(pt) && ymd(pt.fajr, tzOf(place))[2] === d[2] ? plus(pt.fajr, 0, "fajr") : plus(pt.sunrise, -120, "fajr");
    out.isha = deep(next) ? plus(pt.isha, 0, "isha") : plus(pt.maghrib, 90, "isha");
  }

  function fmt(date, place, clock24) {
    var o = { hour: clock24 ? "2-digit" : "numeric", minute: "2-digit", hour12: !clock24 };   // 05:52, but 5:52 am
    if (tzOf(place)) o.timeZone = tzOf(place);
    try { var out = fmtr(locale(), o).format(date); return clock24 ? out.replace(/^24(?=\D)/, "00") : out; } catch (e) {   // some engines call midnight 24
      var h = date.getHours(), m = date.getMinutes();
      return (h < 10 ? "0" : "") + h + ":" + (m < 10 ? "0" : "") + m;
    }
  }

  // The Hijri date. Both the calendar and the words are Halal TV's own, never the TV's: older WebViews
  // add their own era to a Hijri year, and a Mi Box S wrote "1448 г. до н. э." (before Christ) in Russian.
  // Umm al-Qura, 1440 to 1500 (September 2018 to November 2077): three hex digits for each year, bit 0
  // for Muharram to bit 11 for Dhul-Hijjah, set when the month has 30 days. Checked day by day against
  // ICU's islamic-umalqura calendar in tests/test_hijri.js.
  var HJ_YEAR = 1440, HJ_START = 17785;   // 1 Muharram 1440 is 11 September 2018, in days since 1970
  var HJ_MONTHS = ("2ba 5b5 5aa d55 a9a 92e 26e 55d ada 6d4 6a5 b27 a4d 4ad 56d b5a 754 f49 e92 d26 a56 356 6b5 " +
    "baa b92 b25 68b a9b 55a ada 5b4 da9 b52 a9a 536 276 575 af2 6d4 6a9 555 2ad 4bd 9ba 574 b69 b52 a95 52d a5d " +
    "4da ad9 6b2 e95 e2a c96 92e aad 56a d65 d4a").split(" ").map(function (x) { return parseInt(x, 16); });

  // How each language writes it: {d} day, {m} month, {y} year, and the Hijra said after it ("г. по хиджре",
  // "AH"). Turkish leaves that out, as Diyanet's own calendar does.
  var HIJRI = {
    en: { f: "{d} {m} {y} AH", m: ["Muharram", "Safar", "Rabi al-Awwal", "Rabi al-Akhir", "Jumada al-Ula", "Jumada al-Akhirah", "Rajab", "Sha'ban", "Ramadan", "Shawwal", "Dhul-Qa'dah", "Dhul-Hijjah"] },
    ru: { f: "{d} {m} {y} г. по хиджре", m: ["мухаррама", "сафара", "раби-уль-авваля", "раби-уль-ахира", "джумада-ль-уля", "джумада-ль-ахира", "раджаба", "шаабана", "рамадана", "шавваля", "зуль-каада", "зуль-хиджжа"] },
    ar: { f: "{d} {m} {y} هـ", m: ["محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة", "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة"] },
    tr: { f: "{d} {m} {y}", m: ["Muharrem", "Safer", "Rebiülevvel", "Rebiülahir", "Cemaziyelevvel", "Cemaziyelahir", "Recep", "Şaban", "Ramazan", "Şevval", "Zilkade", "Zilhicce"] },
    es: { f: "{d} de {m} de {y} de la hégira", m: ["muharram", "safar", "rabi al-awwal", "rabi al-ajir", "yumada al-ula", "yumada al-ajira", "rayab", "shaabán", "ramadán", "shawwal", "du al-qada", "du al-hiyya"] },
    it: { f: "{d} {m} {y} dell’Egira", m: ["muharram", "safar", "rabi al-awwal", "rabi al-akhir", "jumada al-ula", "jumada al-akhira", "rajab", "sha'ban", "ramadan", "shawwal", "dhu l-qa'da", "dhu l-hijja"] },
    de: { f: "{d}. {m} {y} n. H.", m: ["Muharram", "Safar", "Rabi al-awwal", "Rabi al-achir", "Dschumada al-ula", "Dschumada al-achira", "Radschab", "Scha'ban", "Ramadan", "Schawwal", "Dhu l-Qa'da", "Dhu l-Hiddscha"] },
    fr: { f: "{d} {m} {y} de l’hégire", m: ["mouharram", "safar", "rabi al-awwal", "rabi al-akhir", "joumada al-oula", "joumada al-akhira", "rajab", "chaabane", "ramadan", "chawwal", "dhou al-qi'da", "dhou al-hijja"] },
    nl: { f: "{d} {m} {y} AH", m: ["muharram", "safar", "rabi al-awwal", "rabi al-achir", "djoemada al-oela", "djoemada al-achira", "radjab", "sja'ban", "ramadan", "sjawwal", "dhoe al-qa'da", "dhoe al-hiddja"] },
    pl: { f: "{d} {m} {y} AH", m: ["muharram", "safar", "rabi al-awwal", "rabi al-achir", "dżumada al-ula", "dżumada al-achira", "radżab", "szaban", "ramadan", "szawwal", "zu al-kada", "zu al-hidżdża"] },
    cs: { f: "{d}. {m} {y} AH", m: ["muharram", "safar", "rabí al-awwal", "rabí al-áchir", "džumádá al-úlá", "džumádá al-áchira", "radžab", "ša'bán", "ramadán", "šawwál", "zú al-ka'da", "zú al-hidždža"] },
    pt: { f: "{d} de {m} de {y} da Hégira", m: ["muharram", "safar", "rabi al-awwal", "rabi al-akhir", "jumada al-ula", "jumada al-akhira", "rajab", "shaban", "ramadã", "shawwal", "dhul-qadah", "dhul-hijjah"] },
    "sr-Latn-RS": { f: "{d}. {m} {y}. h. g.", m: ["muharrem", "safer", "rebiul-evvel", "rebiul-ahir", "džumadel-ula", "džumadel-uhra", "redžeb", "ša'ban", "ramazan", "ševval", "zul-ka'de", "zul-hidždže"] }
  };

  // The day at the place, moved by the correction in Home settings, counted in days since 1970.
  function hijriDay(date, c, place) {
    var d = ymd(date, tzOf(place));
    return Math.round(Date.UTC(d[0], d[1] - 1, d[2]) / 864e5) + c.hijri_adj;
  }
  // null outside the table: a TV whose clock is not set yet (1970, 2015) shows no Hijri date rather than a wrong one.
  function hijriOf(day) {
    var n = day - HJ_START;
    if (n < 0) return null;
    for (var y = 0; y < HJ_MONTHS.length; y++) {
      for (var m = 0; m < 12; m++) {
        var len = 29 + (HJ_MONTHS[y] >> m & 1);
        if (n < len) return { year: HJ_YEAR + y, month: m + 1, day: n + 1 };
        n -= len;
      }
    }
    return null;
  }
  function hijriParts(date, c, place) { return hijriOf(hijriDay(date, c, place)); }

  // Arabic numbers the way this TV writes the times next to them: ١٢:٣٠ or 12:30, by its WebView.
  function digits(n) {
    if (lang() !== "ar" || !/[\u0660-\u0669]/.test(fmt(new Date(), null, true))) return String(n);
    return String(n).replace(/\d/g, function (x) { return String.fromCharCode(0x0660 + +x); });
  }
  function hijriText(date, c, place) {
    var h = hijriParts(date, c, place), w = HIJRI[lang()] || HIJRI.en;
    if (!h) return "";
    return w.f.replace("{d}", digits(h.day)).replace("{m}", w.m[h.month - 1]).replace("{y}", digits(h.year));
  }

  function left(ms) {
    var m = Math.max(0, Math.ceil(ms / 60000)), h = Math.floor(m / 60);
    return h ? tx("left_h_m", { h: h, m: m % 60 }) : tx("left_m", { m: m });
  }

  // Today's times, the next prayer (tomorrow's Fajr after Isha) and how long until it.
  var memo = { key: "", val: null };
  function state(ST, place, now) {
    var c = settings(ST);
    var key = Math.floor(now.getTime() / 60000) + "|" + JSON.stringify(c) + "|" + (place && [place.lat, place.lon, place.timezone].join(","));
    if (memo.key === key) return memo.val;
    memo.key = key;
    memo.val = stateNow(c, place, now);
    return memo.val;
  }
  function stateNow(c, place, now) {
    var today = timesFor(c, place, now);
    if (!today) return null;
    var next = null;
    for (var i = 0; i < PRAYERS.length; i++) if (today[PRAYERS[i]] > now) { next = { key: PRAYERS[i], at: today[PRAYERS[i]] }; break; }
    if (!next) { var tm = timesFor(c, place, new Date(now.getTime() + 864e5)); next = { key: "fajr", at: tm.fajr }; }
    return { c: c, today: today, next: next };
  }

  // The year's events: one pass over the next 400 days, worked out once a day (not on every key press).
  var evMemo = { key: "", list: null };
  function eventDays(c, place, now) {
    var key = ymd(now, tzOf(place)).join("-") + "|" + c.hijri_adj + "|" + (place && place.timezone);
    if (evMemo.key === key) return evMemo.list;
    var found = {}, list = [], first = hijriDay(now, c, place);
    for (var i = 0; i <= 400 && list.length < EVENTS.length; i++) {
      var at = new Date(now.getTime() + i * 864e5), h = hijriOf(first + i);
      if (!h) break;
      for (var j = 0; j < EVENTS.length; j++) {
        if (!found[j] && EVENTS[j].m === h.month && EVENTS[j].d === h.day) { found[j] = 1; list.push({ i: j, e: EVENTS[j], d: i, at: at }); }
      }
    }
    evMemo.key = key; evMemo.list = list;
    return list;
  }
  function upcomingEvent(c, place, now) {
    var list = eventDays(c, place, now), best = null;
    for (var k = 0; k < list.length; k++) if (list[k].d <= 30 && (!best || list[k].d < best.d)) best = list[k];
    return best;
  }

  function extras(s, place, now) {
    var out = [], h = hijriParts(now, s.c, place);
    var wd = (function () { try { return fmtr("en-US", { weekday: "short", timeZone: tzOf(place) }).format(now); } catch (e) { return ""; } })();
    if (h && h.month === 9) {
      if (now < s.today.fajr) out.push(tx("ram_suhur", { left: left(s.today.fajr - now) }));
      else if (now < s.today.maghrib) out.push(tx("ram_iftar", { left: left(s.today.maghrib - now) }));
    }
    if (s.c.azkar) {
      if (now >= s.today.fajr && now < s.today.sunrise) out.push(tx("azkar_m"));
      else if (now >= s.today.asr && now < s.today.maghrib) out.push(tx("azkar_e"));
    }
    if (wd === "Fri" && now < s.today.asr) out.push(tx("friday", { time: fmt(s.today.dhuhr, place, true) }));
    var ev = upcomingEvent(s.c, place, now);
    if (ev && ev.d <= 14) out.push(ev.d === 0 ? tx("event_today", { name: evName(ev.e) }) : tx("event_in", { name: evName(ev.e), d: ev.d }));
    if (s.c.asma) { var ai = asmaIndex(now, place); if (ai >= 0) out.push(tx("asma_day", { name: asmaText(window.HALAL_NAMES[ai]) })); }
    return out;
  }

  // One of the Beautiful Names each day (names-data.js), the same all day in the place's time zone.
  function asmaIndex(now, place) {
    var all = window.HALAL_NAMES || [];
    if (!all.length) return -1;
    var d = (function () { try { return fmtr("en-CA", { year: "numeric", month: "2-digit", day: "2-digit", timeZone: tzOf(place) }).format(now); } catch (e) { return now.toISOString().slice(0, 10); } })();
    var day = Math.floor(Date.UTC(+d.slice(0, 4), +d.slice(5, 7) - 1, +d.slice(8, 10)) / 864e5);
    return day % all.length;
  }
  function asmaText(n) {
    if (!n) return "";
    return lang() === "ru" ? plainName(n[1]) + " — " + n[3] : n[2];
  }
  // The Encyclopedia spells the Names for scholars, with marks for length and for each Arabic letter. On a TV they stand
  // as people write them in Russian: ат-Тавваб, аль-Фатир, ар-Рахман. The marks also needed a second font.
  function plainName(s) {
    try { return s.normalize("NFD").replace(/([АаУу])\u0306/g, "$1").replace(/[\u0304\u030c\u0323\u032e\u0331]/g, "").normalize("NFC"); } catch (e) { return s; }
  }
  function asmaOfDay(ST, place, now) {
    var c = settings(ST);
    if (!c.asma) return null;
    var i = asmaIndex(now || new Date(), place);
    return i < 0 ? null : { i: i, n: window.HALAL_NAMES[i] };
  }

  // The card: Hijri date and the next prayer on top, the six times, then Friday, Ramadan or an event.
  function cardHTML(ST, place, now, clock24) {
    var s = state(ST, place, now);
    if (!s || !s.c.show) return "";
    var mins = Math.ceil((s.next.at - now) / 60000), h = Math.floor(mins / 60);
    var nx = h ? tx("in_h_m", { name: name(s.next.key), h: h, m: mins % 60 }) : tx("in_m", { name: name(s.next.key), m: mins });
    var rows = KEYS.map(function (k) {
      var cls = "pr-row" + (k === "sunrise" ? " sun" : "") + (k === s.next.key && s.next.at - now < 864e5 && s.today[k] === s.next.at ? " next" : "") +
        (s.today[k] <= now ? " past" : "");
      return '<li class="' + cls + '"><span class="pr-n">' + esc(name(k)) + '</span><span class="pr-t">' + esc(fmt(s.today[k], place, clock24)) + "</span></li>";
    }).join("");
    var ex = extras(s, place, now).map(function (x) { return '<div class="pr-x">' + esc(x) + "</div>"; }).join("");
    // large: for reading from the sofa, with the city it is worked out for and how much of the wait is behind
    var big = s.c.size === "large", from = 0;
    if (big) {
      KEYS.forEach(function (k) { if (s.today[k] <= now) from = Math.max(from, s.today[k].getTime()); });
      if (!from) { var y = timesFor(s.c, place, new Date(now.getTime() - 864e5)); from = y ? y.isha.getTime() : now.getTime(); }
    }
    var part = big ? Math.max(0, Math.min(100, Math.round((now - from) / (s.next.at - from) * 100))) : 0;
    return '<div class="pr-card' + (big ? " big" : "") + '"><div class="pr-head"><span class="pr-hijri">' + esc(hijriText(now, s.c, place)) + '</span><span class="pr-next">' +
      esc(nx) + "</span>" + (big ? '<span class="pr-bar"><i style="width:' + part + '%"></i></span>' : "") + '</div><ul class="pr-list">' + rows + "</ul>" + ex +
      (big && place && place.place ? '<div class="pr-city">' + esc(place.place) + "</div>" : "") + "</div>";
  }

  // The day's six times with their names, for the welcome (welcome.js), and the method's name.
  function table(c, place, now, clock24) {
    var d = timesFor(c, place, now);
    return d && KEYS.map(function (k) { return { key: k, name: name(k), time: fmt(d[k], place, clock24) }; });
  }

  // One line for the idle screen and kids mode: the next prayer and its time.
  function lineText(ST, place, now, clock24) {
    var s = state(ST, place, now);
    if (!s || !s.c.show) return "";
    var hd = hijriText(now, s.c, place);
    return name(s.next.key) + " " + fmt(s.next.at, place, clock24) + (hd ? " · " + hd : "");
  }

  // A note when a prayer time comes, and a reminder the chosen minutes before. Each fires once.
  var fired = {};
  function due(ST, place, now) {
    var s = state(ST, place, now);
    if (!s || !s.c.notify) return null;
    for (var i = 0; i < PRAYERS.length; i++) {
      var k = PRAYERS[i], at = s.today[k], d = now - at, id = k + "@" + at.getTime();
      if (d >= 0 && d < 90000 && !fired[id]) { fired[id] = 1; return tx("note_now", { name: name(k) }); }
      var b = s.c.before * 60000, id2 = "b" + id;
      if (s.c.before && at - now <= b && at - now > b - 90000 && !fired[id2]) { fired[id2] = 1; return tx("note_soon", { name: name(k), m: s.c.before }); }
    }
    return null;
  }

  // The next eight days of notes (each prayer, and the reminder before it), for the TV app to show over other
  // apps (on-tv PrayerNotify.kt): it goes on by itself while nobody opens the home, or its page is out of memory.
  // Empty when notes are off, or wanted on the home only.
  var AHEAD = 8;
  function schedule(ST, place, now) {
    var s = state(ST, place, now);
    if (!s || !s.c.notify || !s.c.over) return [];
    var out = [], end = now.getTime() + AHEAD * 864e5;
    for (var d = 0; d <= AHEAD; d++) (function (d) {
      var tms = d ? timesFor(s.c, place, new Date(now.getTime() + d * 864e5)) : s.today;
      if (!tms) return;
      PRAYERS.forEach(function (k) {
        var at = tms[k].getTime();
        if (s.c.before) {
          var b = at - s.c.before * 60000;
          if (b > now.getTime() && b < end) out.push({ at: b, text: tx("note_soon", { name: name(k), m: s.c.before }) });
        }
        if (at > now.getTime() && at < end) out.push({ at: at, text: tx("note_now", { name: name(k) }) });
      });
    })(d);
    return out.sort(function (a, b) { return a.at - b.at; });
  }

  // Home settings, Prayer times. ctx: { ST, save, info, head, place, refresh }.
  function rows(ctx) {
    var c = settings(ctx.ST);
    function set(k, v) { var p = ctx.ST.prayer && typeof ctx.ST.prayer === "object" ? ctx.ST.prayer : {}; p[k] = v; ctx.ST.prayer = p; ctx.save(); ctx.refresh(); }
    function onoff(v) { return v ? tx("on") : tx("off"); }
    function step(list, v, d) { var i = list.indexOf(v); return list[(i + d + list.length) % list.length]; }
    var mIds = [""].concat(METHODS.map(function (m) { return m[0]; }));   // "": by the place's country
    var out = [
      ctx.info("pr-place", tx("place"), ctx.place && ctx.place.place ? ctx.place.place : "—", tx("place_note")),
      { kind: "toggle", key: "pr-show", label: tx("show"), value: onoff(c.show), act: function () { set("show", !c.show); } },
      { kind: "cycle", key: "pr-size", label: tx("size"), value: tx("size_" + c.size), act: function () { set("size", c.size === "large" ? "normal" : "large"); } },
      { kind: "cycle", key: "pr-method", label: tx("method"), value: methodText(c),
        adjust: function (d) { set("method", step(mIds, c.auto ? "" : c.method, d)); }, act: function () { set("method", step(mIds, c.auto ? "" : c.method, 1)); } },
      { kind: "cycle", key: "pr-madhab", label: tx("madhab"), sub: tx("madhab_sub"), value: tx(c.madhab),
        act: function () { set("madhab", c.madhab === "hanafi" ? "shafi" : "hanafi"); } },
      { kind: "cycle", key: "pr-high", label: tx("high"), value: tx("high_" + c.high),
        adjust: function (d) { set("high", step(HIGH, c.high, d)); }, act: function () { set("high", step(HIGH, c.high, 1)); } },
      { kind: "toggle", key: "pr-notify", label: tx("notify"), value: onoff(c.notify), act: function () { set("notify", !c.notify); } },
      { kind: "cycle", key: "pr-before", label: tx("before"), value: c.before ? tx("min", { n: c.before }) : tx("before_none"),
        adjust: function (d) { set("before", step(BEFORE, c.before, d)); }, act: function () { set("before", step(BEFORE, c.before, 1)); } },
      { kind: "toggle", key: "pr-azkar", label: tx("azkar"), sub: tx("azkar_sub"), value: onoff(c.azkar), act: function () { set("azkar", !c.azkar); } },
      { kind: "toggle", key: "pr-asma", label: tx("asma"), sub: tx("asma_sub"), value: onoff(c.asma), act: function () { set("asma", !c.asma); } },
      { kind: "cycle", key: "pr-hijri", label: tx("hijri_adj"), value: tx("days", { n: (c.hijri_adj > 0 ? "+" : "") + c.hijri_adj }),
        adjust: function (d) { set("hijri_adj", Math.max(-2, Math.min(2, c.hijri_adj + d))); },
        act: function () { set("hijri_adj", c.hijri_adj >= 2 ? -2 : c.hijri_adj + 1); } },
      ctx.head(tx("adj_head"))
    ];
    KEYS.forEach(function (k) {
      var v = Math.round(+c.adj[k] || 0);
      var put = function (n) { var a = {}; for (var x in c.adj) a[x] = c.adj[x]; a[k] = Math.max(-30, Math.min(30, n)); set("adj", a); };
      out.push({ kind: "cycle", key: "pr-adj-" + k, label: name(k), sub: tx("adj_sub"), value: tx("min", { n: (v > 0 ? "+" : "") + v }),
        adjust: function (d) { put(v + d); }, act: function () { put(v >= 30 ? -30 : v + 1); } });
    });
    out.push(ctx.head(tx("events")));
    eventDays(c, ctx.place, new Date()).forEach(function (x) {   // the next one first
      var when = x.at.toDateString();
      try { when = fmtr(locale(), { day: "numeric", month: "long", year: "numeric", timeZone: tzOf(ctx.place) }).format(x.at); } catch (er) { /* an engine without this time zone */ }
      out.push(ctx.info("pr-ev-" + x.i, evName(x.e), when));
    });
    out.push(ctx.info("pr-ev-note", tx("event_note")));
    return out;
  }

  window.HalalPrayer = {
    settings: settings, state: state, timesFor: timesFor, cardHTML: cardHTML, lineText: lineText,
    due: due, rows: rows, schedule: schedule, title: function () { return tx("sec"); }, hijriText: hijriText, names: NAMES, table: table, byCountry: function () { return tx("by_cc"); }, methodName: function (c) { return methodLabel(c.method); },
    asmaOfDay: asmaOfDay, plainName: plainName
  };
})();

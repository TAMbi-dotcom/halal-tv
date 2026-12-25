# Halal TV

**A calm home screen for Android TV and TV boxes, made for Muslim families.**
Prayer times on the home, an ayat screensaver instead of adverts, the Hijri date, Ramadan and Friday
reminders, a Beautiful Name of Allah each day. No ads, no analytics. English, Russian, Arabic and 11
more languages.

**[Русская версия ниже](#русский)**

**[Install it](https://tambi-dotcom.github.io/halal-tv/en/)**: the page asks which TV you have and shows the steps for it.

> **Status: beta.** Tested on a Xiaomi Mi Box S (Android TV 9) and a TV with YaOS.

## What it does

- **Prayer times** on the home: Fajr, sunrise, Dhuhr, Asr, Maghrib, Isha, with the next one
  highlighted and a countdown. Computed on the box itself, no internet needed.
  - The method and Asr follow your country until you choose: Diyanet, Muslims of Russia (Moscow),
    Tatarstan, Kazakhstan, Uzbekistan, Umm al-Qura, Egypt, Karachi, ISNA, Moonsighting Committee,
    Dubai, Kuwait, Qatar, Singapore, Tehran, Muslim World League. Russia, Tatarstan and Kazakhstan are
    checked against the timetables their boards publish (`tests/test_prayer_methods.js`).
  - Asr madhab (standard or Hanafi), a high-latitude rule, and a per-prayer offset in minutes to
    match your mosque's timetable.
  - The city is chosen at the first start, from the TV's own time zone or by name, also offline.
- **A note at prayer time** and **a reminder before** (5 to 30 minutes), with no adhan sound: on the
  home, and as a small card over any app (YouTube, films, live TV).
- **Hijri date**, with a ±2 day correction (the start of the month is decided differently in
  different places).
- **Ramadan:** countdown to suhur and iftar. **Friday:** a reminder of Surah al-Kahf and Jumu'ah.
- **Adhkar reminder** after Fajr and after Asr (can be switched off).
- **The Beautiful Names of Allah:** one Name each day on the prayer card, and the Names in the
  ayat screensaver (can be switched off).
- **Events of the year** (Islamic New Year, Ashura, Ramadan, Eid al-Fitr, the days of Dhul-Hijjah,
  Arafah, Eid al-Adha), with the note that the dates are expected and only Allah knows exactly when
  they come.
- **Ayat screensaver:** after 10 minutes of quiet, short ayat over calm backgrounds, in Arabic with
  the translation of the meanings in the home's language. Any key closes it.
- **Backgrounds** for the home: a desert night, a mosque courtyard, a misty valley, an Andalusian
  garden, a winter village, an autumn lake, a city at dusk, an olive grove, a spring meadow, an oasis,
  a valley of rock chimneys.
- **Kids mode** with a parent PIN and chosen apps; the background and prayer times stay.
- **Streaming services** (Netflix, Prime Video and the like) can be hidden at first run. Nothing is
  uninstalled, and one button brings them back. YouTube stays.
- **A welcome at the first start:** language, city, a check against your mosque's timetable, the Home
  button, reminders over films, and a QR code that turns the phone into the remote. Two minutes.
- **Phone remote** (a web page, no app store) for iPhone and Android, with a keyboard for the search boxes.
- **HDMI and the other inputs** behind one tile, on a TV that has them.
- **Light on weak boxes:** the home measures how fast the box draws and turns on a lighter look by itself.
- **Updates in one press**, offered on the TV when a new version is out. Settings stay.
- **Box clean-up:** switches off the maker's tracking, adverts and pushed services (see below).
- Everything else from couch-tv: your apps in your order, Keep watching, quick buttons, settings on
  the TV itself.

## Trust

- No ads, no analytics, no accounts. Prayer times and the Hijri date are computed on the device.
- The network is used only for the weather and the city search (Open-Meteo), covers for Keep watching
  and the song that is playing (JustWatch, Apple), and a weekly look at GitHub for a new version, which
  you can switch off.
- Open source, MIT licence.

## Install

One file, `halal-tv.apk`, is the app for the TV **and** for the phone. On an Android phone it looks for
the TVs on your Wi-Fi and installs itself on the one you pick; on a TV it is the home screen. Pictures
and steps for each kind of TV: **[the install page](https://tambi-dotcom.github.io/halal-tv/en/)**.

| Your TV | The easy way |
|---|---|
| Android TV, Google TV, boxes (Xiaomi, TCL, Sony, Hisense, Philips, Haier...) | [`halal-tv.apk`](https://github.com/TAMbi-dotcom/halal-tv/releases/latest/download/halal-tv.apk) on an Android phone, open it, press Install. With an iPhone: the Downloader app on the TV, address `tambi-dotcom.github.io/halal-tv/t` |
| YaOS (TVs with Alice) | the file on a USB stick, Apps, File manager |
| Salute TV (Sber) | upload the file at apps.sber.ru/my, then Apps, My apps on the TV |
| Fire TV on Fire OS | the Downloader app |
| Samsung, LG, VIDAA, Vega OS | not Android: any box with Android TV or Google TV on an HDMI port |

From a Windows computer: switch on USB debugging on the TV (Settings, Device Preferences or System,
About, press Build 7 times, then Developer options), download `install-windows.ps1` from the
[Releases page](https://github.com/TAMbi-dotcom/halal-tv/releases/latest) and run
`powershell -ExecutionPolicy Bypass -File install-windows.ps1`. It finds the TV by itself.

Updates install over the top and keep your settings. To go back to the TV's own home: Halal TV's
settings, About, "Give the Home button back to the TV", or uninstall the app; the TV's own home is
never switched off. For developers and other setups: [on-tv/README.md](on-tv/README.md).

## Box clean-up

Home settings → Clean the box switches off the maker's tracking, adverts and pushed services, from
the checked list for your model in [CleanYourTV](https://github.com/Gathin23/cleanyourtv) (the Mi Box S
has one). Nothing is uninstalled, and Restore switches everything back on. Home screens, setup, the
remote, voice and Android's own parts are never switched off.

## Sources

- **Quran:** the screensaver quotes single ayat with the translator named, never the book as a whole.
  Arabic text (Uthmani): The Noble Qur'an Encyclopedia (quranenc.com). Translations of the meanings:
  Russian, Elmir Kuliev; English, Saheeh International; Turkish, Diyanet İşleri Başkanlığı; French,
  Muhammad Hamidullah; Spanish, Muhammad Isa García; Italian, Hamza Roberto Piccardo (word for word from
  tanzil.net); from QuranEnc, where translations are reviewed under
  the Rowwad Translation Center: German, Frank Bubenheim and Nadeem Elyas; Portuguese, Helmi Nasr; Dutch
  and Serbian, Rowwad Translation Center. Polish and Czech show the English translation for now;
  suggestions of translations approved by scholars are welcome.
- **Cities:** GeoNames (CC BY 4.0) through Open-Meteo's place search.
- **The Beautiful Names of Allah:** the list, Russian transliteration (shown without its scholarly marks),
  meanings and Quran references from the Encyclopedia of the Quran, Quran Academy
  ([Имена Аллаха](https://ru.quranacademy.org/encyclopedia/article/Asma-Husna)). The meanings exist
  there in Russian only, so other languages show the Arabic Name and the verses.

## Languages

English, Russian, Arabic (right to left), Turkish, Spanish (and Mexican Spanish), Italian, German,
French, Dutch, Polish, Czech, Portuguese (Brazil), Serbian.

## Based on couch-tv

Halal TV is a fork of [couch-tv](https://github.com/Seagey/couch-tv) (Seagey, MIT licence). Almost all
of the home screen, the remote and the install comes from there: thank you to its author and
contributors. The original README: [docs/COUCH-TV-README.md](docs/COUCH-TV-README.md). Pulling in
couch-tv updates: [UPSTREAM.md](UPSTREAM.md). Who made what, and under which licences:
[NOTICE.md](NOTICE.md). Hebrew is not included in this fork.

---

## Русский

**Спокойный главный экран для Android TV и приставок, сделанный для мусульманской семьи.**
Время намазов на главном экране, заставка с аятами вместо рекламы, хиджри-дата, Рамадан и пятница,
одно из Прекрасных имён Аллаха каждый день. Без рекламы и без аналитики.

**[Установить](https://tambi-dotcom.github.io/halal-tv/ru/)**: страница спросит, какой у вас телевизор, и покажет шаги именно для него.

> **Статус: бета.** Проверено на Xiaomi Mi Box S (Android TV 9) и на телевизоре с YaOS.

### Что умеет

- **Время намазов** на главном экране: фаджр, восход, зухр, аср, магриб, иша, ближайший намаз
  подсвечен, рядом обратный отсчёт. Считается прямо на приставке, без интернета.
  - Способ расчёта и аср подставляются по вашей стране, пока вы не выберете сами: Diyanet, ДУМ РФ
    (Москва), ДУМ Татарстана, ДУМ Казахстана, Узбекистан, Умм аль-Кура, Египет, Карачи, ISNA,
    Moonsighting Committee, Дубай, Кувейт, Катар, Сингапур, Тегеран, Muslim World League. Россия,
    Татарстан и Казахстан сверены с опубликованными таблицами (`tests/test_prayer_methods.js`).
  - Мазхаб для асра (стандартный или ханафитский), правило для высоких широт, поправка каждого
    времени по минутам под расписание вашей мечети.
  - Город выбирается при первом запуске: по часовому поясу телевизора или поиском, в том числе без
    интернета.
- **Уведомление о намазе** и **напоминание заранее** (5–30 минут), без звука азана: на главном экране
  и небольшой карточкой поверх любого приложения (YouTube, фильмы, ТВ).
- **Хиджри-дата** с поправкой ±2 дня (начало месяца определяют по-разному).
- **Рамадан:** обратный отсчёт до сухура и ифтара. **Пятница:** напоминание о суре «Аль-Кахф» и джума.
- **Напоминание об азкарах** после фаджра и после асра (можно выключить).
- **Прекрасные имена Аллаха:** одно Имя в день на карточке намазов и Имена в заставке с аятами
  (можно выключить).
- **События года** (Исламский Новый год, Ашура, Рамадан, Ураза-байрам, дни Зуль-хиджжа, Арафа,
  Курбан-байрам) с оговоркой: даты ожидаемые, точное время их наступления знает только Аллах.
- **Заставка с аятами:** через 10 минут бездействия — короткие аяты на спокойных фонах, арабский
  текст и перевод смыслов на языке экрана. Любая кнопка закрывает.
- **Фоны** главного экрана: пустыня ночью, двор мечети, туманная долина, андалусский сад, зимняя
  деревня, осеннее озеро, город в сумерках, оливковая роща, весенний луг, оазис, долина каменных столбов.
- **Детский режим** с родительским PIN и разрешёнными приложениями; фон и время намазов остаются.
- **Стриминговые сервисы** (Netflix, Prime Video и подобные) при первом запуске предлагается скрыть.
  Они не удаляются и возвращаются одной кнопкой. YouTube остаётся.
- **Приветствие при первом запуске:** язык, город, сверка с расписанием мечети, кнопка «Домой»,
  напоминания поверх фильмов и QR-код, который превращает телефон в пульт. Две минуты.
- **Пульт на телефоне** (веб-страница, без магазина приложений) для iPhone и Android, с клавиатурой для строк поиска.
- **HDMI и другие входы** за одной плиткой, если они есть у телевизора.
- **Лёгкий на слабых приставках:** экран сам измеряет, как быстро рисует приставка, и включает облегчённый вид.
- **Обновление в одно нажатие:** телевизор сам предложит новую версию. Настройки сохраняются.
- Всё остальное из couch-tv: ваши приложения в вашем порядке, «Продолжить просмотр», быстрые кнопки,
  настройки прямо на телевизоре.

### Доверие

- Нет рекламы, нет аналитики, нет учётных записей. Время намазов и хиджри считаются на устройстве.
- Сеть нужна только для погоды и поиска города (Open-Meteo), обложек «Продолжить просмотр» и
  играющей песни (JustWatch, Apple) и для проверки новой версии на GitHub раз в неделю (её можно
  выключить).
- Код открыт, лицензия MIT.

### Установка

Один файл, `halal-tv.apk`, это приложение и для телевизора, **и** для телефона. На телефоне Android оно
ищет телевизоры в вашей сети Wi-Fi и ставит себя на выбранный, на телевизоре становится главным экраном.
Шаги с картинками для каждого телевизора: **[страница установки](https://tambi-dotcom.github.io/halal-tv/ru/)**.

| Ваш телевизор | Простой способ |
|---|---|
| Android TV, Google TV, приставки (Xiaomi, TCL, Sony, Hisense, Philips, Haier...) | [`halal-tv.apk`](https://github.com/TAMbi-dotcom/halal-tv/releases/latest/download/halal-tv.apk) на телефон Android, открыть, нажать «Установить». С iPhone: приложение Downloader на телевизоре, адрес `tambi-dotcom.github.io/halal-tv/t` |
| YaOS (телевизоры с Алисой) | файл на флешке, Приложения, Файловый менеджер |
| Салют ТВ (Сбер) | загрузить файл на apps.sber.ru/my, потом на телевизоре Приложения, Мои приложения |
| Fire TV на Fire OS | приложение Downloader |
| Samsung, LG, VIDAA, Vega OS | это не Android: подойдёт любая приставка с Android TV или Google TV |

С компьютера на Windows: включите на телевизоре отладку по USB (Настройки, Настройки устройства или
Система, Об устройстве, 7 раз «Сборка», потом «Для разработчиков»), скачайте `install-windows.ps1` со
[страницы выпусков](https://github.com/TAMbi-dotcom/halal-tv/releases/latest) и запустите
`powershell -ExecutionPolicy Bypass -File install-windows.ps1`. Телевизор скрипт найдёт сам.

Обновления ставятся поверх, настройки сохраняются. Вернуть родной экран телевизора: настройки Halal TV,
«О программе», «Вернуть кнопку «Домой» телевизору», или удалите приложение. Родной экран никогда не
отключается. Для разработчиков и других вариантов: [on-tv/README.md](on-tv/README.md).

### Очистка приставки

«Настройки главного экрана → Очистка приставки» отключает слежку, рекламу и навязанные службы
производителя по проверенному списку для вашей модели из [CleanYourTV](https://github.com/Gathin23/cleanyourtv)
(для Mi Box S список есть). Ничего не удаляется, кнопка «Вернуть» включает всё обратно. Главные
экраны, настройка, пульт, голос и системные части Android не отключаются никогда.

### Источники

- **Коран:** аяты на заставке — цитаты отдельных аятов с указанием переводчика, не книга целиком.
  Арабский текст (усмановский) — The Noble Qur'an Encyclopedia (quranenc.com). Переводы смыслов:
  русский — Эльмир Кулиев; английский — Saheeh International; турецкий — Diyanet İşleri Başkanlığı;
  французский — Мухаммад Хамидуллах; испанский — Мухаммад Иса Гарсия; итальянский — Хамза Роберто
  Пиккардо (дословно с tanzil.net); из QuranEnc, где переводы
  проверяются под руководством Rowwad Translation Center: немецкий — Франк Бубенхайм и Надим Элиас;
  португальский — Хельми Наср; нидерландский и сербский — Rowwad Translation Center. Для
  польского и чешского пока показывается английский перевод: предложения переводов, одобренных учёными,
  приветствуются.
- **Прекрасные имена Аллаха:** список, транслитерация (на экране без научных значков), значения и ссылки
  на аяты — из «Энциклопедии Корана» Академии Корана ([Имена Аллаха](https://ru.quranacademy.org/encyclopedia/article/Asma-Husna)).
  Значения там есть только на русском, поэтому на других языках показываются арабское Имя и аяты.

### Языки

Русский, арабский (справа налево), английский, турецкий, испанский (и мексиканский), итальянский,
немецкий, французский, нидерландский, польский, чешский, португальский (Бразилия), сербский.

### Основано на couch-tv

Halal TV — форк [couch-tv](https://github.com/Seagey/couch-tv) (Seagey, лицензия MIT). Почти всё
устройство главного экрана, пульта и установки — оттуда, спасибо автору и участникам. Оригинальный
README: [docs/COUCH-TV-README.md](docs/COUCH-TV-README.md). Как подтягивать обновления couch-tv:
[UPSTREAM.md](UPSTREAM.md). Кто что сделал и под какими лицензиями: [NOTICE.md](NOTICE.md).

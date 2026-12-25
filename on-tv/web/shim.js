// On-TV mode only. The TV app adds this script to the phone remote's page before anything else.
// It pairs the phone once (6 digit code shown on the TV), then adds the token to every /api call,
// so the remote itself is unchanged and the same build works with the computer bridge.
(function () {
  'use strict';
  var KEY = 'couchtv.token';
  // The pairing screen in the phone's language: the remote's own choice first, then the TV's, then the phone's. Most of the
  // words are couch-tv's (phone-words.js); Russian, Arabic and Turkish are Halal TV's.
  var KEYS = ['pair', 'type', 'again', 'code', 'go', 'show', 'asking', 'shown', 'silent', 'far', 'six', 'busy', 'done', 'failed', 'gone', 'wrong', 'wait'];
  var WORDS = {
    en: ['Pair this phone', 'Type the 6 digit code shown on the TV.', 'This phone needs to pair with the TV again.', 'Code from the TV', 'Pair', 'Show a code on the TV', 'Asking the TV…', 'The code is on the TV now.', 'The TV did not answer.', 'Can’t reach the TV.', 'The code has 6 digits.', 'Pairing…', 'Paired.', 'That did not work.', 'That code has expired. Ask the TV for a new one.', 'That code is not right. Check the TV.', 'Too many wrong codes. Wait {n} min, then try again.'],
    ru: ['Подключите этот телефон', 'Введите код из 6 цифр с экрана телевизора.', 'Этот телефон нужно снова подключить к телевизору.', 'Код с телевизора', 'Подключить', 'Показать код на телевизоре', 'Спрашиваем телевизор…', 'Код уже на экране телевизора.', 'Телевизор не ответил.', 'Не удаётся связаться с телевизором.', 'В коде 6 цифр.', 'Подключаемся…', 'Подключено.', 'Не получилось.', 'Срок кода истёк. Нажмите «Показать код на телевизоре».', 'Код неверный. Посмотрите на экран телевизора.', 'Слишком много неверных кодов. Подождите {n} мин и попробуйте снова.'],
    ar: ['إقران هذا الهاتف', 'اكتب الرمز المكوّن من 6 أرقام الظاهر على التلفاز.', 'يحتاج هذا الهاتف إلى الإقران بالتلفاز مرة أخرى.', 'الرمز من التلفاز', 'إقران', 'اعرض رمزًا على التلفاز', 'جارٍ سؤال التلفاز…', 'الرمز ظاهر الآن على التلفاز.', 'لم يستجب التلفاز.', 'تعذّر الوصول إلى التلفاز.', 'الرمز مكوّن من 6 أرقام.', 'جارٍ الإقران…', 'تم الإقران.', 'لم ينجح ذلك.', 'انتهت صلاحية هذا الرمز. اطلب رمزًا جديدًا من التلفاز.', 'هذا الرمز غير صحيح. تحقّق من التلفاز.', 'رموز خاطئة كثيرة. انتظر {n} دقيقة ثم حاول مرة أخرى.'],
    tr: ['Bu telefonu bağlayın', 'Televizyondaki 6 haneli kodu yazın.', 'Bu telefonun televizyona yeniden bağlanması gerekiyor.', 'Televizyondaki kod', 'Bağla', 'Televizyonda kod göster', 'Televizyona soruluyor…', 'Kod şimdi televizyonda.', 'Televizyon yanıt vermedi.', 'Televizyona ulaşılamıyor.', 'Kod 6 hanelidir.', 'Bağlanıyor…', 'Bağlandı.', 'Olmadı.', 'Bu kodun süresi doldu. Televizyondan yeni bir kod isteyin.', 'Bu kod doğru değil. Televizyona bakın.', 'Çok fazla yanlış kod. {n} dakika bekleyin, sonra yeniden deneyin.'],
    cs: ['Spárovat tento telefon', 'Napište 6místný kód zobrazený na televizi.', 'Tento telefon se musí s televizí znovu spárovat.', 'Kód z televize', 'Spárovat', 'Ukázat kód na televizi', 'Ptám se televize…', 'Kód je teď na televizi.', 'Televize neodpověděla.', 'Telefon se k televizi zatím nedostává.', 'Kód má 6 číslic.', 'Párování…', 'Spárováno.', 'To nefungovalo.', 'Platnost kódu vypršela. Požádejte televizi o nový.', 'Kód není správný. Zkontrolujte televizi.', 'Příliš mnoho špatných kódů. Počkejte {n} min a pak to zkuste znovu.'],
    es: ['Vincular este móvil', 'Escribe el código de 6 dígitos que aparece en el televisor.', 'Este móvil tiene que volver a vincularse con el televisor.', 'Código del televisor', 'Vincular', 'Mostrar un código en el televisor', 'Preguntando al televisor…', 'El código ya está en el televisor.', 'El televisor no respondió.', 'El móvil no llega al televisor.', 'El código tiene 6 dígitos.', 'Vinculando…', 'Vinculado.', 'No ha funcionado.', 'Ese código ha caducado. Pide uno nuevo al televisor.', 'Ese código no es correcto. Mira el televisor.', 'Demasiados códigos incorrectos. Espera {n} min y vuelve a intentarlo.'],
    'es-MX': ['Vincular este celular', 'Escribe el código de 6 dígitos que aparece en la TV.', 'Este celular tiene que volver a vincularse con la TV.', 'Código de la TV', 'Vincular', 'Mostrar un código en la TV', 'Preguntando a la TV…', 'El código ya está en la TV.', 'La TV no respondió.', 'El celular no llega a la TV.', 'El código tiene 6 dígitos.', 'Vinculando…', 'Vinculado.', 'No funcionó.', 'Ese código ya venció. Pídele uno nuevo a la TV.', 'Ese código no es correcto. Revisa la TV.', 'Demasiados códigos incorrectos. Espera {n} min y vuelve a intentarlo.'],
    it: ['Accoppia questo telefono', 'Scrivi il codice di 6 cifre mostrato sulla TV.', 'Questo telefono deve accoppiarsi di nuovo con la TV.', 'Codice dalla TV', 'Accoppia', 'Mostra un codice sulla TV', 'Richiesta alla TV…', 'Ora il codice è sulla TV.', 'La TV non ha risposto.', 'Il telefono non raggiunge la TV.', 'Il codice ha 6 cifre.', 'Accoppiamento…', 'Accoppiato.', 'Non ha funzionato.', 'Quel codice è scaduto. Chiedine uno nuovo alla TV.', 'Quel codice non è giusto. Controlla la TV.', 'Troppi codici sbagliati. Aspetta {n} min, poi riprova.'],
    de: ['Dieses Handy koppeln', 'Gib den 6-stelligen Code ein, der am Fernseher steht.', 'Dieses Handy muss sich noch mal mit dem Fernseher koppeln.', 'Code vom Fernseher', 'Koppeln', 'Code am Fernseher zeigen', 'Fernseher wird gefragt…', 'Der Code ist jetzt am Fernseher.', 'Der Fernseher hat nicht geantwortet.', 'Das Handy erreicht den Fernseher nicht.', 'Der Code hat 6 Ziffern.', 'Wird gekoppelt…', 'Gekoppelt.', 'Das hat nicht geklappt.', 'Dieser Code ist abgelaufen. Lass dir vom Fernseher einen neuen geben.', 'Dieser Code stimmt nicht. Schau auf den Fernseher.', 'Zu viele falsche Codes. Warte {n} Min. und versuch es dann noch mal.'],
    fr: ['Associer ce téléphone', 'Tapez le code à 6 chiffres affiché sur la TV.', 'Ce téléphone doit de nouveau être associé à la TV.', 'Code de la TV', 'Associer', 'Afficher un code sur la TV', 'Demande à la TV…', 'Le code est maintenant sur la TV.', 'La TV n\'a pas répondu.', 'Le téléphone n\'atteint pas la TV.', 'Le code a 6 chiffres.', 'Association…', 'Associé.', 'Ça n\'a pas marché.', 'Ce code a expiré. Demandez-en un nouveau à la TV.', 'Ce code n\'est pas correct. Vérifiez la TV.', 'Trop de codes erronés. Attendez {n} min, puis réessayez.'],
    nl: ['Deze telefoon koppelen', 'Typ de 6-cijferige code die op de tv staat.', 'Deze telefoon moet opnieuw koppelen met de tv.', 'Code van de tv', 'Koppelen', 'Toon een code op de tv', 'De tv vragen…', 'De code staat nu op de tv.', 'De tv gaf geen antwoord.', 'De telefoon bereikt de tv niet.', 'De code heeft 6 cijfers.', 'Koppelen…', 'Gekoppeld.', 'Dat werkte niet.', 'Die code is verlopen. Vraag de tv om een nieuwe.', 'Die code klopt niet. Kijk op de tv.', 'Te veel foute codes. Wacht {n} min. en probeer het dan opnieuw.'],
    'sr-Latn-RS': ['Upari ovaj telefon', 'Upišite šestocifreni kod prikazan na televizoru.', 'Ovaj telefon mora ponovo da se upari sa televizorom.', 'Kod sa televizora', 'Upari', 'Prikaži kod na televizoru', 'Pitam televizor…', 'Kod je sada na televizoru.', 'Televizor nije odgovorio.', 'Telefon ne dopire do televizora.', 'Kod ima 6 cifara.', 'Uparivanje…', 'Upareno.', 'To nije uspelo.', 'Taj kod je istekao. Zatražite novi od televizora.', 'Taj kod nije tačan. Proverite televizor.', 'Previše pogrešnih kodova. Sačekajte {n} min, pa pokušajte ponovo.'],
    pl: ['Sparuj ten telefon', 'Wpisz 6-cyfrowy kod widoczny na telewizorze.', 'Ten telefon musi ponownie sparować się z telewizorem.', 'Kod z telewizora', 'Sparuj', 'Pokaż kod na telewizorze', 'Pytanie telewizora…', 'Kod jest teraz na telewizorze.', 'Telewizor nie odpowiedział.', 'Telefon nie łączy się z telewizorem.', 'Kod ma 6 cyfr.', 'Parowanie…', 'Sparowano.', 'To nie zadziałało.', 'Ten kod wygasł. Poproś telewizor o nowy.', 'Ten kod jest nieprawidłowy. Sprawdź telewizor.', 'Za dużo błędnych kodów. Odczekaj {n} min, potem spróbuj ponownie.'],
    pt: ['Parear este celular', 'Digite o código de 6 dígitos que aparece na TV.', 'Este celular precisa parear com a TV de novo.', 'Código da TV', 'Parear', 'Mostrar um código na TV', 'Perguntando à TV…', 'O código está na TV agora.', 'A TV não respondeu.', 'O celular não está alcançando a TV.', 'O código tem 6 dígitos.', 'Pareando…', 'Pareado.', 'Não funcionou.', 'Esse código expirou. Peça um novo à TV.', 'Esse código não está certo. Confira a TV.', 'Muitos códigos errados. Espere {n} min e tente de novo.']
  };
  var LANG = (function () {
    var l = null;
    try { l = localStorage.getItem('tv.lang'); if (!l || l === 'auto') l = localStorage.getItem('tv.lang.tv'); } catch (e) { }
    l = l || navigator.language || 'en';
    if (WORDS[l]) return l;
    l = l.slice(0, 2).toLowerCase();
    return WORDS[l] ? l : (l === 'sr' ? 'sr-Latn-RS' : 'en');
  })();
  function tr(key) { var i = KEYS.indexOf(key); return i < 0 ? key : WORDS[LANG][i]; }
  // what the TV answered, in the phone's language where it says which answer it is (Server.kt error_key)
  function said(j, other) {
    var k = { code_gone: 'gone', code_wrong: 'wrong', code_wait: 'wait' }[j && j.error_key];
    return k ? tr(k).replace('{n}', j.minutes || 10) : (j && j.error) || tr(other);
  }
  var token = null;
  try { token = localStorage.getItem(KEY); } catch (e) { /* private mode: the cookie still works */ }
  if (!token) { var m = document.cookie.match(/(?:^|; )couchtv_token=([^;]+)/); if (m) token = decodeURIComponent(m[1]); }

  function isApi(url) {
    try { var u = new URL(url, location.href); return u.origin === location.origin && u.pathname.indexOf('/api/') === 0; } catch (e) { return false; }
  }
  function isPair(url) { return /\/api\/pair/.test(String(url)); }

  var realFetch = window.fetch.bind(window);
  window.fetch = function (input, init) {
    var url = typeof input === 'string' ? input : (input && input.url) || String(input);
    if (isApi(url) && token) {
      init = Object.assign({}, init || {});
      var h = new Headers(init.headers || (typeof input !== 'string' && input.headers) || {});
      h.set('Authorization', 'Bearer ' + token);
      init.headers = h;
    }
    return realFetch(input, init).then(function (r) {
      if (r.status === 401 && isApi(url) && !isPair(url) && !joining) showPairing(tr('again'));
      return r;
    });
  };

  var RealES = window.EventSource;
  if (RealES) {
    var ES = function (url, cfg) {
      if (token && isApi(url)) url += (String(url).indexOf('?') < 0 ? '?' : '&') + 'token=' + encodeURIComponent(token);
      return new RealES(url, cfg);
    };
    ES.prototype = RealES.prototype; ES.CONNECTING = 0; ES.OPEN = 1; ES.CLOSED = 2;
    window.EventSource = ES;
  }

  function save(t) {
    token = t;
    try { localStorage.setItem(KEY, t); } catch (e) { }
    document.cookie = 'couchtv_token=' + encodeURIComponent(t) + '; path=/; max-age=31536000; SameSite=Strict';
  }

  var shown = false;
  function showPairing(why) {
    if (shown) return; shown = true;
    var css = document.createElement('style');
    css.textContent = '#ctv-pair{position:fixed;top:0;right:0;bottom:0;left:0;z-index:99999;background:#0b0b0d;color:#f2ead8;display:flex;align-items:center;justify-content:center;padding:24px 16px;font:16px/1.4 -apple-system,system-ui,sans-serif}' +
      '#ctv-pair .box{width:100%;max-width:360px}#ctv-pair h1{font-size:26px;margin:0 0 8px}#ctv-pair p{color:#bdb6a7;margin:0 0 18px}' +
      '#ctv-pair input{width:100%;box-sizing:border-box;font-size:34px;letter-spacing:.3em;text-align:center;padding:14px;border-radius:14px;border:1px solid #3a3a40;background:#16161a;color:#f2ead8}' +
      '#ctv-pair button{width:100%;margin-top:12px;padding:15px;border-radius:14px;border:0;font-size:17px;font-weight:600}' +
      '#ctv-pair .go{background:#ffb52e;color:#111}#ctv-pair .ask{background:#222228;color:#f2ead8}#ctv-pair .msg{min-height:22px;margin-top:12px;color:#ffb52e}';
    document.head.appendChild(css);
    var d = document.createElement('div');
    d.id = 'ctv-pair';
    if (LANG === 'ar') d.dir = 'rtl';
    d.innerHTML = '<div class="box"><h1>' + tr('pair') + '</h1><p>' + (why || tr('type')) + '</p>' +
      '<input id="ctv-pin" inputmode="numeric" autocomplete="one-time-code" maxlength="7" placeholder="000000" aria-label="' + tr('code') + '">' +
      '<button class="go" id="ctv-go">' + tr('go') + '</button><button class="ask" id="ctv-ask">' + tr('show') + '</button><div class="msg" id="ctv-msg" role="status"></div></div>';
    (document.body ? Promise.resolve() : new Promise(function (r) { document.addEventListener('DOMContentLoaded', r); })).then(function () {
      document.body.appendChild(d);
      var pin = document.getElementById('ctv-pin'), msg = document.getElementById('ctv-msg');
      document.getElementById('ctv-ask').onclick = function () {
        msg.textContent = tr('asking');
        realFetch('/api/pair/start', { method: 'POST' }).then(function (r) { return r.json(); })
          .then(function (j) { msg.textContent = j.ok ? tr('shown') : said(j, 'silent'); })
          .catch(function () { msg.textContent = tr('far'); });
      };
      document.getElementById('ctv-go').onclick = function () {
        var code = (pin.value || '').replace(/\D/g, '');
        if (code.length !== 6) { msg.textContent = tr('six'); return; }
        msg.textContent = tr('busy');
        realFetch('/api/pair', { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ pin: code, name: (navigator.platform || 'Phone') }) })
          .then(function (r) { return r.json(); })
          .then(function (j) { if (j.ok && j.token) { save(j.token); msg.textContent = tr('done'); location.reload(); } else msg.textContent = said(j, 'failed'); })
          .catch(function () { msg.textContent = tr('far'); });
      };
      pin.addEventListener('keydown', function (e) { if (e.key === 'Enter') document.getElementById('ctv-go').click(); });
    });
  }

  // The QR code on the TV carries the address and the code (#pin=123456, never sent to a server): the phone
  // pairs by itself, nothing to type. A code that has run out brings the usual screen.
  var joining = false;
  function join(pin) {
    joining = true;
    realFetch('/api/pair', { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ pin: pin, name: (navigator.platform || 'Phone') }) })
      .then(function (r) { return r.json(); })
      .then(function (j) { if (j.ok && j.token) { save(j.token); location.reload(); } else { joining = false; showPairing(said(j, 'failed')); } })
      .catch(function () { joining = false; showPairing(tr('far')); });
  }
  var scanned = /[#&]pin=(\d{6})\b/.exec(location.hash);
  if (scanned) try { history.replaceState(null, '', location.pathname + location.search); } catch (e) { }

  window.couchTv = { token: function () { return token; }, pair: showPairing };
  if (!token) { if (scanned) join(scanned[1]); else showPairing(); }
})();

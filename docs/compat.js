// Compatibility checker (solo en compatibility.html): everything runs in the page, nothing is sent anywhere
(() => {
  const sec = document.getElementById('comprobar'); if (!sec) return;
  const t = (en, es) => `<span lang="en">${en}</span><span lang="es">${es}</span>`;
  const box = document.createElement('form'); box.className = 'compat'; box.noValidate = true;
  box.innerHTML = `<h2>${t('Check your TV', 'Comprueba tu tele')}</h2>
    <div class="fields">
      <div><label for="cv">${t('webOS version', 'Versión de webOS')}</label><input id="cv" autocomplete="off" maxlength="40" aria-describedby="cvh"><p id="cvh">${t('For example: 26, 23 or 8.3.0', 'Por ejemplo: 26, 23 u 8.3.0')}</p></div>
      <div><label for="cm">${t('TV model (if you don’t know the version)', 'Modelo de la tele (si no sabes la versión)')}</label><input id="cm" autocomplete="off" autocapitalize="characters" maxlength="40" aria-describedby="cmh"><p id="cmh">${t('The full code, as on the label on the back', 'El código completo, como en la etiqueta de detrás')}</p></div>
    </div>
    <button class="btn">${t('Check', 'Comprobar')}</button><div class="res" role="status"></div>`;
  sec.append(box);
  const res = box.querySelector('.res');
  const say = (kind, title, text) => { res.className = 'res ' + kind; res.innerHTML = `<strong>${title}</strong><p>${text}</p><p><a href="#tell">${t('Tried it on your TV? Tell us how it went', '¿Lo has probado en tu tele? Cuéntanos cómo te fue')}</a></p>`; };
  const where = t('Look in the TV’s settings, in the TV information section, for “webOS TV version”.', 'Mira en los ajustes de la tele, en el apartado de información del televisor, la «versión de webOS TV».');

  // Commercial name from what the TV shows: webOS 22 to 26 are 7 to 11 inside
  function version(s) {
    s = s.toLowerCase().replace(/webos|tv|version|versión|\s/g, '').replace(/^v/, '');
    if (/^\d\d\.\d\d\.\d\d/.test(s)) return 'firmware';
    const m = /^(\d{1,2})(?![\d])/.exec(s); if (!m) return null;
    const n = +m[1]; return n >= 7 && n <= 11 ? n + 15 : n >= 1 && n <= 6 || n >= 22 && n <= 40 ? n : null;
  }
  // Model year. The 6 in OLED is both 2016 and 2026
  const LET = { H: 2016, J: 2017, K: 2018, M: 2019, N: 2020, P: 2021, Q: 2022, R: 2023, T: 2024, A: 2025, B: 2026 };
  function year(s) {
    s = s.toUpperCase().replace(/[^A-Z0-9]/g, '').replace(/^LG/, ''); let m;
    if ((m = /^(?:OLED)?(?:\d\d)?(?:OLED)?[ABCEGMRTWZ]([1-9X])(?!\d)/.exec(s))) return { 6: 0, 7: 2017, 8: 2018, 9: 2019, X: 2020 }[m[1]] ?? 2020 + +m[1];
    if ((m = /(?:NANO|QNED)\d\d(.*)/.exec(s))) { const r = m[1], x = /^[ABT](?=[U\d])/.exec(r) || /^.?([MNPQR])/.exec(r); return x ? LET[x[1] || x[0]] : null; }
    if ((m = /^\d\d[US]([HJKMNPQRTAB])\d/.exec(s))) return LET[m[1]];
    return null;
  }
  const born = y => y >= 2022 ? String(y - 2000) : { 2021: '6', 2020: '5', 2019: '4', 2018: '4', 2017: '3', 2016: '3' }[y];

  box.onsubmit = e => {
    e.preventDefault();
    const a = box.querySelector('#cv').value.trim(), b = box.querySelector('#cm').value.trim();
    if (a) {
      const v = version(a);
      if (typeof v === 'number' && v <= 26) document.dispatchEvent(new CustomEvent('tira', { detail: 't-v' + (v === 26 ? 26 : v >= 22 ? 22 : v >= 5 ? 5 : v === 4 ? 4 : 3) })); // abre también su franja del toldo
      if (v === 'firmware') return say('meh', t('That looks like the software version', 'Eso parece la versión del software'), t('It is a different number from the webOS version. ', 'Es un número distinto de la versión de webOS. ') + where);
      if (!v) return say('meh', t('We don’t recognise that version', 'No reconocemos esa versión'), where);
      if (v === 26) return say('yes', t('Compatible: webOS 26', 'Compatible: webOS 26'), t('Bazar TV works on this version. We have tested it on an LG 43NANO81, not on every model.', 'Bazar TV funciona en esta versión. La hemos probado en una LG 43NANO81, no en todos los modelos.'));
      if (v > 26) return say('meh', t(`Not tested: webOS ${v}`, `Sin probar: webOS ${v}`), t('It is newer than the version we have tested.', 'Es más nueva que la versión que hemos probado.'));
      if (v >= 22) return say('meh', t(`Being tested: webOS ${v}`, `En pruebas: webOS ${v}`), t('Bazar TV is built to run on this version, but nobody has confirmed it on a real TV yet. You can try it, and it helps a lot if you tell us how it went. If the app on the TV fails, the <a href="install.html#android">Android app</a> in “Phone only” mode is an alternative: we have only confirmed it on webOS 26.', 'Bazar TV está preparada para esta versión, pero nadie lo ha confirmado aún en una tele real. Puedes probarla, y nos ayuda mucho que nos cuentes cómo te fue. Si la app de la tele falla, la <a href="install.html#android">app de Android</a> en modo «Solo el móvil» es una alternativa: solo la hemos confirmado en webOS 26.'));
      if (v === 4) return say('meh', t('Beta: webOS 4', 'Beta: webOS 4'), t('For webOS 4 there is a beta version of Bazar TV, made by a user, jhonnyfRiKi, and tested only on an LG OLED65E9PLA with webOS 4.10. You install it from a computer with webOS Dev Manager; from its second beta, the Android app 1.1 and the automatic installers put it on by themselves and it updates itself. It can have faults. Find it in <a href="https://github.com/JoseKill09/bazar-tv-webos/releases">Releases</a>.', 'Para webOS 4 hay una versión beta de Bazar TV, hecha por un usuario, jhonnyfRiKi, y probada solo en una LG OLED65E9PLA con webOS 4.10. Se instala desde un ordenador con webOS Dev Manager; desde su segunda beta, la app de Android 1.1 y los instaladores automáticos la ponen solos y se actualiza sola. Puede tener fallos. La encuentras en <a href="https://github.com/JoseKill09/bazar-tv-webos/releases">Releases</a>.'));
      if (v === 5 || v === 6) return say('no', t(`No version yet: webOS ${v}`, `Aún sin versión: webOS ${v}`), t('There is no version of Bazar TV for this TV yet. The <a href="install.html#android">Android app</a> in “Phone only” mode can install apps from your phone.', 'Todavía no hay una versión de Bazar TV para esta tele. La <a href="install.html#android">app de Android</a> en modo «Solo el móvil» puede instalar apps desde el móvil.'));
      return say('no', t(`Not compatible: webOS ${v}`, `No compatible: webOS ${v}`), t('Bazar TV cannot be installed on this version. The <a href="install.html#android">Android app</a> in “Phone only” mode can install apps from your phone.', 'Bazar TV no se puede instalar en esta versión. La <a href="install.html#android">app de Android</a> en modo «Solo el móvil» puede instalar apps desde el móvil.'));
    }
    if (!b) return say('meh', t('Type the version or the model', 'Escribe la versión o el modelo'), where);
    const y = year(b);
    if (y === 0) return say('meh', t('It could be from 2016 or 2026', 'Puede ser de 2016 o de 2026'), t('LG used the same code in both years. The 2026 ones come with webOS 26, which is compatible. ', 'LG usó el mismo código los dos años. Las de 2026 vienen con webOS 26, que es compatible. ') + where);
    if (!y) return say('meh', t('We can’t tell from that model', 'Con ese modelo no podemos saberlo'), t('Check that the code is complete, or use the webOS version. ', 'Comprueba que el código esté completo o usa la versión de webOS. ') + where);
    if (y === 2026) return say('yes', t('Probably compatible', 'Probablemente compatible'), t('It looks like a 2026 model, and those come with webOS 26. To be sure, check the version. ', 'Parece un modelo de 2026, y esos vienen con webOS 26. Para asegurarte, comprueba la versión. ') + where);
    say('meh', t('It depends on the version it has now', 'Depende de la versión que tenga ahora'), t(`It looks like a ${y} model, which came with webOS ${born(y)}. Bazar TV works on webOS 26, and webOS 22 to 25 are being tested. ${born(y) === '4' ? 'For webOS 4 there is a beta made by a user: see Releases on GitHub. ' : ''}`, `Parece un modelo de ${y}, que salió con webOS ${born(y)}. Bazar TV funciona en webOS 26, y webOS 22 a 25 están en pruebas. ${born(y) === '4' ? 'Para webOS 4 hay una beta hecha por un usuario: mira Releases en GitHub. ' : ''}`) + where);
  };

  // Opiniones de la comunidad (el bloque #opina y el hueco #reports están en esta misma página).
  // Los botones abren el formulario de GitHub ya relleno; esta página no envía nada. Los recuentos vienen de opiniones.json (rama index),
  // son dato ajeno: se validan con patrones estrictos y se insertan solo con textContent. Si algo no cuadra, no se muestra nada.
  const op = document.getElementById('opina'); if (!op) return;
  const REPO = 'JoseKill09/bazar-tv-webos', OLD = 'webOS 4 or older / webOS 4 o anterior', MODEL = /^[A-Z0-9][A-Z0-9-]{3,23}$/;
  const mk = (tag, text, lang, cls) => { const n = document.createElement(tag); if (text != null) n.textContent = text; if (lang) n.lang = lang; if (cls) n.className = cls; return n; };
  const bi = (en, es) => [mk('span', en, 'en'), mk('span', es, 'es')];
  const van = document.getElementById('opina-van');
  function prefill() {
    const a = box.querySelector('#cv').value.trim(), b = box.querySelector('#cm').value.replace(/\s+/g, '').toUpperCase();
    const v = a ? version(a) : null, w = typeof v === 'number' ? (v >= 22 && v <= 26 || v === 5 || v === 6 ? 'webOS ' + v : v <= 4 ? OLD : '') : '', m = MODEL.test(b) ? b : '';
    for (const x of op.querySelectorAll('a[data-result]')) {
      const p = new URLSearchParams({ template: 'tv_report.yml', result: x.dataset.result }); if (w) p.set('webos', w); if (m) p.set('model', m);
      x.href = `https://github.com/${REPO}/issues/new?${p}`;
    }
    van.textContent = ''; if (!w && !m) return;
    const en = [w, m && 'model ' + m].filter(Boolean).join(', '), es = [w, m && 'modelo ' + m].filter(Boolean).join(', ');
    van.append(...bi('It will arrive on GitHub with: ' + en, 'Llegará a GitHub con: ' + es));
  }
  for (const id of ['#cv', '#cm']) box.querySelector(id).addEventListener('input', prefill);
  prefill();

  const ORDEN = ['26', '25', '24', '23', '22', '6', '5', '4-', '?'], PROBADO = ['tele', 'movil'], RESULT = ['funciona', 'medias', 'no'];
  const RES_T = { funciona: ['Works', 'Funciona'], medias: ['Partly works', 'Funciona a medias'], no: ['Does not work', 'No funciona'] }, PRO_T = { tele: ['App on the TV', 'App en la tele'], movil: ['Phone only', 'Solo el móvil'] };
  const entero = n => Number.isInteger(n) && n >= 1 && n <= 100000;
  function sano(d) {
    if (!d || typeof d !== 'object' || d.formato !== 1 || !d.versiones || typeof d.versiones !== 'object' || Array.isArray(d.versiones)) return false;
    const ks = Object.keys(d.versiones); if (!ks.length || ks.some(k => !ORDEN.includes(k))) return false;
    return ks.every(k => { const ps = d.versiones[k]; return ps && typeof ps === 'object' && Object.keys(ps).length && Object.keys(ps).every(p => PROBADO.includes(p) && ps[p] && typeof ps[p] === 'object' && Object.keys(ps[p]).length && Object.keys(ps[p]).every(r => {
      const c = ps[p][r]; return RESULT.includes(r) && c && entero(c.n) && Array.isArray(c.modelos) && c.modelos.length >= 1 && c.modelos.length <= 40 && c.modelos.every(m => typeof m === 'string' && MODEL.test(m)); })); });
  }
  function show(d) {
    const s = mk('section', null, null, 'votos container'); s.id = 'opiniones'; s.setAttribute('aria-labelledby', 'opiniones-h');
    const h = mk('h2'); h.id = 'opiniones-h'; h.append(...bi('What users report', 'Lo que cuentan los usuarios')); s.append(h);
    const nota = mk('p'); nota.append(...bi('Reports from people who have tried it, reviewed by hand. They are not tests by us, and the versions above only change when we test.', 'Informes de personas que lo han probado, revisados a mano. No son pruebas nuestras, y lo de arriba solo cambia cuando probamos nosotros.')); s.append(nota);
    for (const k of ORDEN.filter(k => d.versiones[k])) {
      const ps = d.versiones[k], div = mk('div', null, null, 'ver'), t = mk('h4'), ul = mk('ul'); let n = 0;
      t.append(...(k === '4-' ? bi('webOS 4 or older', 'webOS 4 o anterior') : k === '?' ? bi('webOS version not stated', 'Versión de webOS sin indicar') : bi('webOS ' + k, 'webOS ' + k)));
      for (const p of PROBADO.filter(p => ps[p])) for (const r of RESULT.filter(r => ps[p][r])) {
        const c = ps[p][r], li = mk('li', null, null, r), b = mk('strong'); n += c.n;
        b.append(...bi(RES_T[r][0], RES_T[r][1])); li.append(b, ', ', ...bi(PRO_T[p][0], PRO_T[p][1]), `: ${c.n} (${c.modelos.join(', ')})`); ul.append(li);
      }
      const q = mk('p'); q.append(...bi(`Tested by ${n} ${n === 1 ? 'user' : 'users'}`, `Probado por ${n} ${n === 1 ? 'usuario' : 'usuarios'}`));
      div.append(t, q, ul); s.append(div);
    }
    document.getElementById('reports').append(s);
  }
  (async () => {
    try {
      const ctl = new AbortController(), timer = setTimeout(() => ctl.abort(), 8000);
      const r = await fetch(`https://raw.githubusercontent.com/${REPO}/index/opiniones.json`, { cache: 'no-cache', credentials: 'omit', referrerPolicy: 'no-referrer', signal: ctl.signal });
      clearTimeout(timer); if (!r.ok) return;
      const d = await r.json(); if (sano(d)) show(d);
    } catch (e) { /* sin red o datos dañados: la página queda como si no hubiera opiniones */ }
  })();
})();

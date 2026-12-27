// Guía de instalación: el toldo son los pasos. Sin este archivo la página se lee entera, de arriba abajo.
(() => {
  const $ = (s, r = document) => r.querySelector(s), $$ = (s, r = document) => [...r.querySelectorAll(s)];
  const t = (en, es) => (document.documentElement.lang === 'es' ? es : en);
  const G = { paso: 1, hechos: [], marcas: [], tv: '26', con: '', pc: 'dev-manager', donde: 'ambos' };
  try { const g = JSON.parse(localStorage.getItem('guia')); if (g && typeof g === 'object') for (const k in G) if (typeof g[k] === typeof G[k]) G[k] = g[k]; } catch (e) { /* sin memoria */ }
  if (!Array.isArray(G.hechos)) G.hechos = []; if (!Array.isArray(G.marcas)) G.marcas = [];
  if (!$('#p' + G.paso)) G.paso = 1;
  const elige = (n, v) => { const i = $$(`input[name="${n}"]`).find((x) => x.value === v); if (i) i.checked = true; return !!i; };
  if (!elige('con', G.con)) G.con = /iphone|ipad/i.test(navigator.userAgent) ? 'iphone' : 'android';
  if (!elige('tv', G.tv)) G.tv = '26'; if (!elige('pc', G.pc)) G.pc = 'dev-manager'; elige('con', G.con);

  if (!elige('donde', G.donde)) G.donde = 'ambos';
  const sinTienda = () => G.tv === '6' || G.tv === '3'; // para estas teles no hay Bazar TV: solo el móvil

  function pinta() {
    const modo = sinTienda() ? 'movil' : G.donde, con = modo === 'movil' ? 'android' : G.con;
    document.documentElement.dataset.modo = modo; elige('donde', modo);
    for (const i of $$('input[name=donde]')) i.disabled = sinTienda() && i.value !== 'movil';
    for (const x of $$('.tira')) { const n = +x.id.slice(1), si = n === G.paso; x.setAttribute('aria-selected', String(si)); x.tabIndex = si ? 0 : -1; x.classList.toggle('hecha', G.hechos.includes(n)); }
    for (const p of $$('.panel')) p.hidden = p.id !== 'p' + G.paso;
    for (const d of $$('.veredicto > [data-tv]')) d.hidden = d.dataset.tv !== G.tv;
    document.documentElement.dataset.webos = G.tv;
    $('#pc').hidden = con !== 'ordenador';
    for (const a of $$('.formas > article')) a.hidden = a.dataset.con !== con || (a.dataset.pc && a.dataset.pc !== G.pc);
    for (const c of $$('[data-paso]')) c.checked = G.marcas.includes(+c.dataset.paso);
    for (const l of $$('[data-luz]')) l.classList.toggle('on', G.marcas.includes(+l.dataset.luz));
    try { localStorage.setItem('guia', JSON.stringify(G)); } catch (e) { /* sin memoria */ }
  }
  function ve(n, sube) { G.paso = n; pinta(); if (sube) { const g = $('#guia'); if (g.getBoundingClientRect().top < 0) g.scrollIntoView(); $('#t' + n).focus({ preventScroll: true }); } }
  const tiras = $$('.tira');
  for (const x of tiras) {
    x.addEventListener('click', (e) => { e.preventDefault(); ve(+x.id.slice(1)); });
    x.addEventListener('keydown', (e) => {
      const n = +x.id.slice(1), a = { ArrowRight: n % 4 + 1, ArrowLeft: (n + 2) % 4 + 1, Home: 1, End: 4 }[e.key];
      if (a) { e.preventDefault(); ve(a); $('#t' + a).focus(); } else if (e.key === ' ') { e.preventDefault(); ve(n); }
    });
  }
  for (const b of $$('[data-ir]')) b.onclick = () => ve(+b.dataset.ir, true);
  for (const b of $$('[data-hecho]')) b.onclick = () => {
    const n = +b.dataset.hecho; if (!G.hechos.includes(n)) G.hechos.push(n);
    if (n < 4) ve(n + 1, true); else { pinta(); $('#session').scrollIntoView(); }
  };
  for (const i of $$('input[name=tv], input[name=con], input[name=pc], input[name=donde]')) i.onchange = () => {
    G[i.name] = i.value;
    if (i.name === 'tv') { const v = { 4: ['con', 'ordenador'], 6: ['con', 'android'], 3: ['con', 'android'] }[i.value]; if (v) { G.con = v[1]; elige('con', v[1]); if (i.value === '4') { G.pc = 'dev-manager'; elige('pc', G.pc); } } }
    pinta();
  };
  for (const c of $$('[data-paso]')) c.onchange = () => { const n = +c.dataset.paso; G.marcas = c.checked ? [...G.marcas, n] : G.marcas.filter((x) => x !== n); pinta(); };

  // Los enlaces de antes (#android, #command…) siguen llevando a su sitio
  function abre() {
    const id = decodeURIComponent(location.hash.slice(1)), e = id && document.getElementById(id), p = e && e.closest('.panel'); if (!p) return;
    const a = e.closest('.formas > article'); if (a) { if (a.dataset.con !== 'android' && G.donde === 'movil') G.donde = 'tele'; G.con = a.dataset.con; elige('con', G.con); if (a.dataset.pc) { G.pc = a.dataset.pc; elige('pc', G.pc); } }
    G.paso = +p.id.slice(1); pinta(); $('#guia').scrollIntoView();
  }
  addEventListener('hashchange', abre);
  for (const a of $$('a[href="#android"]')) a.addEventListener('click', () => { if (location.hash === '#android') abre(); });

  // Año del modelo (las mismas reglas que compat.js). El 6 de las OLED es 2016 y también 2026
  const LET = { H: 2016, J: 2017, K: 2018, M: 2019, N: 2020, P: 2021, Q: 2022, R: 2023, T: 2024, A: 2025, B: 2026 };
  function year(s) {
    s = s.toUpperCase().replace(/[^A-Z0-9]/g, '').replace(/^LG/, ''); let m;
    if ((m = /^(?:OLED)?(?:\d\d)?(?:OLED)?[ABCEGMRTWZ]([1-9X])(?!\d)/.exec(s))) return { 6: 0, 7: 2017, 8: 2018, 9: 2019, X: 2020 }[m[1]] ?? 2020 + +m[1];
    if ((m = /(?:NANO|QNED)\d\d(.*)/.exec(s))) { const r = m[1], x = /^[ABT](?=[U\d])/.exec(r) || /^.?([MNPQR])/.exec(r); return x ? LET[x[1] || x[0]] : null; }
    if ((m = /^\d\d[US]([HJKMNPQRTAB])\d/.exec(s))) return LET[m[1]];
    return null;
  }
  const born = (y) => (y >= 2022 ? String(y - 2000) : { 2021: '6', 2020: '5', 2019: '4', 2018: '4', 2017: '3', 2016: '3' }[y]);
  const r = $('#cmr'); let ultimo = null;
  function dice() {
    if (ultimo === null) return; const y = ultimo;
    r.textContent = y === '' ? t('Type the model first.', 'Escribe antes el modelo.')
      : y === 0 ? t('It could be from 2016 or 2026: LG used the same code in both years. The 2026 ones come with webOS 26.', 'Puede ser de 2016 o de 2026: LG usó el mismo código los dos años. Las de 2026 vienen con webOS 26.')
      : !y ? t('We can’t tell from that model. Check that the code is complete, or look at the version on the TV.', 'Con ese modelo no podemos saberlo. Comprueba que el código esté completo o mira la versión en la tele.')
      : y === 2026 ? t('It looks like a 2026 model, and those come with webOS 26.', 'Parece un modelo de 2026, y esos vienen con webOS 26.')
      : t(`It looks like a ${y} model, which came with webOS ${born(y)}. It may have been updated since: check it on the TV.`, `Parece un modelo de ${y}, que salió con webOS ${born(y)}. Puede haberse actualizado después: míralo en la tele.`);
  }
  $('#modelo').onsubmit = (e) => { e.preventDefault(); const v = $('#cm').value.trim(); ultimo = v ? year(v) : ''; dice(); if (!v) $('#cm').focus(); };
  for (const b of $$('[data-lang]')) b.addEventListener('click', dice);

  pinta(); abre();
})();

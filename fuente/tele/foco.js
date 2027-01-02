'use strict';
// Foco con el mando: flechas por geometría, dentro de zonas; puntero y rueda.
// data-f = enfocable · data-zona = se busca primero dentro · data-col = columna · data-bloque = se muestra entero
// data-sx / data-sy = contenedor que se desplaza
const Foco = (() => {
  const lento = matchMedia('(prefers-reduced-motion: reduce)');
  const DIR = { 37: 'izq', 38: 'arr', 39: 'der', 40: 'aba' };
  let rueda = false, ratonX = -1, ratonY = -1, rapido = false, ultimoRect = null, alAtras = () => {}, alEnfocar = () => {};

  const capa = () => $('#capas').lastElementChild;
  const activa = () => $('.pantalla.activa');
  const actual = () => { const a = document.activeElement; return a && a !== document.body ? a.closest('[data-f]') : null; };
  const seVe = (e) => { const r = e.getBoundingClientRect(); return r.width > 0 && r.height > 0; };
  function todos() {
    const c = capa(), p = activa();
    return (c ? $$('[data-f]', c) : [...$$('[data-f]', $('#barra')), ...(p ? $$('[data-f]', p) : [])]).filter(seVe);
  }
  // ¿Se puede enfocar ahora? Lo mismo que todos().includes(e), sin medir los cientos de elementos de la pantalla.
  const alcanza = (e) => { const c = capa(), p = activa(); return (c ? c.contains(e) : $('#barra').contains(e) || (!!p && p.contains(e))) && seVe(e); };
  // Si el contenido pasa por debajo de la barra y del pie, esa parte no cuenta como visible.
  const tapa = (c) => (c.classList.contains('pantalla') ? Extra.tapa() : [0, 0]);
  // ¿El centro está a la vista dentro de sus contenedores con desplazamiento?
  function visible(e) {
    const r = e.getBoundingClientRect(), x = r.left + r.width / 2, y = r.top + r.height / 2;
    for (let c = e.parentElement && e.parentElement.closest('[data-sx],[data-sy]'); c; c = c.parentElement && c.parentElement.closest('[data-sx],[data-sy]')) {
      const k = c.getBoundingClientRect(), [a, b] = tapa(c);
      if (x < k.left || x > k.right || y < k.top + a || y > k.bottom - b) return false;
    }
    return x >= 0 && x <= innerWidth && y >= 0 && y <= innerHeight;
  }

  // ---------- Desplazamiento
  // scrollend existe desde Chromium 114. Sin él, el destino se da por terminado cuando el contenedor lleva 200 ms sin moverse (solo un temporizador, sin medir nada).
  const SIN_FIN = !('onscrollend' in window);
  const acaba = (c) => { c._destx = c._desty = undefined; };
  function espera(c) { clearTimeout(c._finScroll); c._finScroll = setTimeout(() => acaba(c), 200); }
  function lleva(c, eje, destino) {
    const max = eje === 'x' ? c.scrollWidth - c.clientWidth : c.scrollHeight - c.clientHeight, v = Math.round(Math.max(0, Math.min(max, destino)));
    const clave = '_dest' + eje, ahora = eje === 'x' ? c.scrollLeft : c.scrollTop;
    if (Math.abs(ahora - v) < 1) { c[clave] = undefined; if (Math.abs((eje === 'x' ? c.scrollLeft : c.scrollTop) - v) > 0.01) c.scrollTo({ [eje === 'x' ? 'left' : 'top']: v, behavior: 'instant' }); return; }
    c[clave] = v;
    if (!c._oye) { c._oye = true; c.addEventListener(SIN_FIN ? 'scroll' : 'scrollend', SIN_FIN ? () => espera(c) : () => acaba(c)); }
    if (SIN_FIN) espera(c);
    c.scrollTo({ [eje === 'x' ? 'left' : 'top']: v, behavior: rapido || lento.matches ? 'instant' : 'smooth' });
    if (rapido || lento.matches) c[clave] = undefined;
  }
  function encaja(c, e, eje, margen) {
    const k = c.getBoundingClientRect(), r = e.getBoundingClientRect(), x = eje === 'x', [a, b] = x ? [0, 0] : tapa(c);
    const pos = x ? c.scrollLeft : c.scrollTop, alto = (x ? c.clientWidth : c.clientHeight) - a - b;
    const ini = (x ? r.left - k.left : r.top - k.top - a) + pos, fin = ini + (x ? r.width : r.height), base = c['_dest' + eje] === undefined ? pos : c['_dest' + eje];
    let d = base;
    if (fin + margen > base + alto) d = fin + margen - alto;
    if (ini - margen < d) d = ini - margen;
    if (!x && c.dataset.inicio !== undefined && fin + margen <= alto) d = 0; // cabe sin desplazar: se ve desde arriba
    if (d < margen * 2) d = Math.min(d, ini - margen <= margen ? 0 : d);
    lleva(c, eje, d);
  }
  function muestra(e) {
    const cx = e.closest('[data-sx]'); if (cx && cx !== e) encaja(cx, e, 'x', 48);
    for (let c = e.parentElement && e.parentElement.closest('[data-sy]'); c; c = c.parentElement && c.parentElement.closest('[data-sy]')) {
      const b = e.closest('[data-bloque]'), cabe = b && c.contains(b) && b.offsetHeight <= c.clientHeight - 24 - tapa(c)[0] - tapa(c)[1];
      encaja(c, cabe ? b : e, 'y', cabe ? 10 : 28);
    }
  }

  function enfoca(e, quieto) {
    if (!e) return false;
    e.focus({ preventScroll: true });
    const p = e.closest('.pantalla'); if (p) { const g = e.closest('[data-grupo]'); p._ultimo = e.dataset.k; p._grupo = g ? g.dataset.grupo : ''; }
    ultimoRect = e.getBoundingClientRect();
    const m = e.closest('[data-masivo]'); if (m && m._mas) m._mas(e);
    if (!quieto) muestra(e);
    alEnfocar(e); return true;
  }
  // Vuelve a un sitio sensato: mismo elemento por clave, el más cercano, el primero o la pestaña activa.
  function recupera() {
    const c = capa(), p = activa(), lista = todos();
    if (!lista.length) return false;
    if (c) return enfoca(lista.find((e) => e.dataset.k === c._ultimo) || lista.find((e) => e.hasAttribute('data-primero')) || lista[0]);
    const dentro = lista.filter((e) => p && p.contains(e));
    let e = p && p._ultimo && dentro.find((x) => x.dataset.k === p._ultimo);
    if (!e && p && p._grupo) e = dentro.filter((x) => x.closest('[data-grupo]') && x.closest('[data-grupo]').dataset.grupo === p._grupo).sort((x, y) => y.hasAttribute('data-primero') - x.hasAttribute('data-primero'))[0];
    if (!e && p && p._ultimo && ultimoRect && ultimoRect.width && dentro.length) {
      const ux = ultimoRect.left + ultimoRect.width / 2, uy = ultimoRect.top + ultimoRect.height / 2; let mejor = Infinity;
      for (const x of dentro.filter(visible)) { const r = x.getBoundingClientRect(), d = Math.hypot(r.left + r.width / 2 - ux, (r.top + r.height / 2 - uy) * 2); if (d < mejor) { mejor = d; e = x; } }
    }
    return enfoca(e || dentro.find((x) => x.hasAttribute('data-primero')) || dentro[0] || $('#barra .activa') || lista[0]);
  }
  function asegura() {
    const a = document.activeElement;
    if (a && a.tagName === 'INPUT' && a.isConnected) return;
    const e = actual(); if (!e || !alcanza(e)) recupera();
  }

  // ---------- Movimiento
  const hueco = (a1, a2, b1, b2) => Math.max(0, b1 - a2, a1 - b2);
  function busca(lista, r, dir) {
    const horiz = dir === 'izq' || dir === 'der', cand = [];
    for (const [e, q] of lista) {
      if (horiz) {
        if (hueco(r.top + 4, r.bottom - 4, q.top, q.bottom) > 0) continue;
        const d = dir === 'der' ? q.left - r.right : r.left - q.right;
        if (d > -8) cand.push([e, d, Math.abs(q.top + q.bottom - r.top - r.bottom) / 2]);
      } else {
        const d = dir === 'aba' ? q.top - r.bottom : r.top - q.bottom;
        if (d > -8) cand.push([e, d, hueco(r.left, r.right, q.left, q.right) * 10 + Math.abs(q.left + q.right - r.left - r.right) / 2]);
      }
    }
    if (!cand.length) return null;
    const min = Math.min(...cand.map((c) => c[1]));
    return cand.filter((c) => c[1] <= min + 36).sort((a, b) => a[2] - b[2])[0][0];
  }
  // Lo que queda fuera de una lista desplazada no cuenta si se viene de fuera de esa lista
  function escondido(x, desde) {
    for (let c = x.parentElement && x.parentElement.closest('[data-sy]'); c; c = c.parentElement && c.parentElement.closest('[data-sy]')) {
      if (c.contains(desde)) return false;
      const k = c.getBoundingClientRect(), r = x.getBoundingClientRect(), y = r.top + r.height / 2;
      if (y < k.top || y > k.bottom) return true;
    }
    return false;
  }
  function mueve(dir) {
    const e = actual(), lista = todos();
    if (!e || !lista.includes(e)) return recupera();
    if (rueda && !visible(e)) { rueda = false; const v = lista.filter((x) => visible(x) && !x.closest('#barra')); if (v.length) return enfoca(v[0]); }
    rueda = false;
    if (e._desplaza && e._desplaza(dir)) return true;
    const pares = lista.filter((x) => x !== e && !escondido(x, e)).map((x) => [x, x.getBoundingClientRect()]), r = e.getBoundingClientRect();
    const enBarra = !!e.closest('#barra'), c = capa();
    for (let z = e.closest('[data-zona]'); z; z = z.parentElement && z.parentElement.closest('[data-zona]')) {
      const s = busca(pares.filter(([x]) => z.contains(x)), r, dir);
      if (s) return enfoca(s);
    }
    if (c) { const s = busca(pares, r, dir); return s ? enfoca(s) : false; }
    if (dir === 'izq' || dir === 'der') {
      const col = e.closest('[data-col]');
      if (col) {
        const k = col.getBoundingClientRect(), otra = pares.filter(([x, q]) => { const o = x.closest('[data-col]'); return o && o !== col && visible(x) && (dir === 'der' ? q.left >= k.right - 8 : q.right <= k.left + 8); });
        otra.sort((a, b) => hueco(r.top, r.bottom, a[1].top, a[1].bottom) - hueco(r.top, r.bottom, b[1].top, b[1].bottom) || a[1].left - b[1].left);
        if (otra.length) return enfoca(otra[0][0]);
      }
      return false;
    }
    if (dir === 'arr') {
      if (enBarra) return false;
      const p = activa(); if (p) for (const s of $$('[data-sy]', p).concat(p)) if (s.scrollTop > 0 && s.contains(e)) lleva(s, 'y', 0);
      const b = $('#barra .activa'); return b && enfoca(b);
    }
    if (!enBarra) return false;
    const p = activa(), ult = pares.find(([x]) => p && p.contains(x) && x.dataset.k === p._ultimo && visible(x));
    if (ult) return enfoca(ult[0]);
    const s = busca(pares.filter(([x]) => p && p.contains(x) && visible(x)), r, 'aba') || (p && lista.find((x) => p.contains(x)));
    return s ? enfoca(s) : false;
  }
  const activa_ = (e) => { if (e && e._ok) { enfoca(e, true); e._ok(e); } };

  // ---------- Campo de texto: se enfoca la caja; OK abre el teclado de la tele
  function campo({ k, marca, valor, alCambiar, alAceptar, tipo }) {
    const i = h('input', { type: 'text', inputmode: tipo || 'text', placeholder: marca, maxlength: 500, autocomplete: 'off', autocapitalize: 'off', spellcheck: 'false', tabindex: -1, 'aria-label': marca });
    const caja = h('div', { c: 'campo', k, ok: () => { i.focus({ preventScroll: true }); i.setSelectionRange(i.value.length, i.value.length); }, role: 'group', 'data-texto': true }, i);
    i.value = valor || ''; i.oninput = () => alCambiar && alCambiar(i.value);
    i._sal = () => enfoca(caja);
    i._acepta = () => { i._sal(); if (alAceptar) alAceptar(i.value); };
    caja._entrada = i; return caja;
  }

  document.addEventListener('keydown', (ev) => {
    const c = ev.keyCode, a = document.activeElement;
    if (ev.ctrlKey || ev.altKey || ev.metaKey) return;
    rapido = ev.repeat;
    if (a && a.tagName === 'INPUT') {
      if (c === 13) { ev.preventDefault(); if (!ev.repeat && !ev.isComposing) a._acepta(); }
      else if (c === 461 || c === 27) { ev.preventDefault(); a._sal(); }
      else if (c === 38 || c === 40) { ev.preventDefault(); a._sal(); mueve(DIR[c]); }
      else if (c === 9) ev.preventDefault();
      return;
    }
    const arriba = capa();
    if (DIR[c]) { ev.preventDefault(); if (arriba && arriba._tecla && arriba._tecla(DIR[c])) return; mueve(DIR[c]); }
    else if (c === 13) { ev.preventDefault(); if (!ev.repeat) { asegura(); activa_(actual()); } }
    else if (c === 461 || c === 27 || c === 8) { ev.preventDefault(); if (!ev.repeat) alAtras(); }
    else if (c === 9) ev.preventDefault();
    else if (ev.key && ev.key.length === 1 && ev.key !== ' ') { const e = actual(); if (e && e._entrada) e._ok(); }
  });
  document.addEventListener('mousemove', (ev) => {
    // Al desplazar la página el navegador repite el movimiento con el puntero quieto: no cuenta.
    if (Math.abs(ev.clientX - ratonX) + Math.abs(ev.clientY - ratonY) < 3) return;
    ratonX = ev.clientX; ratonY = ev.clientY;
    if (document.activeElement && document.activeElement.tagName === 'INPUT') return;
    const e = ev.target.closest && ev.target.closest('[data-f]');
    if (e && e !== actual() && alcanza(e)) enfoca(e, true);
  });
  // En una caja de texto sin abrir tampoco: si no, el campo se enfocaría aquí, el clic lo soltaría y lo volvería a enfocar, y el teclado de la tele aparecería y desaparecería.
  document.addEventListener('mousedown', (ev) => { if (ev.target.tagName !== 'INPUT' || ev.target !== document.activeElement) ev.preventDefault(); });
  document.addEventListener('click', (ev) => {
    const e = ev.target.closest('[data-f],[data-raton]'); if (!e) return;
    if (e.dataset.raton !== undefined) return e._raton && e._raton();
    if (e._entrada && e._entrada === document.activeElement) return; // ya se está escribiendo
    if (alcanza(e)) activa_(e);
  });
  document.addEventListener('wheel', () => { rueda = true; for (const c of $$('[data-sx],[data-sy]')) c._destx = c._desty = undefined; }, { passive: true });
  document.addEventListener('contextmenu', (ev) => ev.preventDefault());
  document.addEventListener('focusout', () => setTimeout(asegura, 0));

  return { enfoca, recupera, asegura, actual, campo, capa, lleva, muestra, lento, atras: (f) => { alAtras = f; }, enfocado: (f) => { alEnfocar = f; } };
})();

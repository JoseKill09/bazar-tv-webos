'use strict';
// Utilidades, iconos propios y conexión con el servicio.

// ---------- DOM (los datos del catálogo entran siempre como texto, nunca como HTML)
function h(etiqueta, props, ...hijos) {
  const e = document.createElement(etiqueta);
  for (const [k, v] of Object.entries(props || {})) {
    if (v === undefined || v === null || v === false) continue;
    if (k === 'c') e.className = v;
    else if (k === 'ok') { e._ok = v; e.dataset.f = ''; e.tabIndex = -1; if (!e.hasAttribute('role')) e.setAttribute('role', 'button'); }
    else if (k === 'k') e.dataset.k = v;
    else e.setAttribute(k, v === true ? '' : v);
  }
  for (const x of hijos.flat()) if (x !== null && x !== undefined && x !== false && x !== '') e.append(x);
  return e;
}
const $ = (s, r) => (r || document).querySelector(s);
const $$ = (s, r) => [...(r || document).querySelectorAll(s)];

// Actualiza los hijos por clave: solo se rehace lo que cambia, así no parpadea ni se pierde el foco.
function reconcilia(cont, piezas) {
  const claves = new Set(piezas.map((p) => p.k)), viejas = new Map();
  for (const e of [...cont.children]) if (claves.has(e._clave)) viejas.set(e._clave, e); else e.remove();
  let ref = cont.firstElementChild;
  for (const p of piezas) {
    let e = viejas.get(p.k);
    if (!e || e._firma !== p.f) {
      const antes = e; e = p.crear(); e._clave = p.k; e._firma = p.f;
      if (antes) { if (ref === antes) ref = e; antes.replaceWith(e); }
    }
    if (e === ref) ref = ref.nextElementSibling; else cont.insertBefore(e, ref);
    if (p.tras) p.tras(e);
  }
}

// ---------- Iconos propios (trazo, rejilla de 24)
const TRAZOS = {
  lupa: 'M10.5 4a6.5 6.5 0 1 0 0 13a6.5 6.5 0 0 0 0-13M15.5 15.5L20.5 20.5',
  casa: 'M3.5 11.5L12 4l8.5 7.5M6 9.8V20h12V9.8M10 20v-5.5h4V20',
  rejilla: 'M4 4h6.5v6.5H4zM13.5 4H20v6.5h-6.5zM4 13.5h6.5V20H4zM13.5 13.5H20V20h-6.5z',
  bolsa: 'M5 8.5h14l1 12H4zM8.5 11V7a3.5 3.5 0 0 1 7 0v4',
  ajustes: 'M4 7h9M17 7h3M4 17h3M11 17h9M15 4.8a2.2 2.2 0 1 0 0 4.4a2.2 2.2 0 0 0 0-4.4M9 14.8a2.2 2.2 0 1 0 0 4.4a2.2 2.2 0 0 0 0-4.4',
  derecha: 'M9 5l7 7l-7 7', izquierda: 'M15 5l-7 7l7 7', flecha: 'M4 12h15M13 6l6 6l-6 6',
  bajar: 'M12 4v11M7 10.5l5 5l5-5M4.5 20h15', subir: 'M12 20V9M7 13.5l5-5l5 5M4.5 4h15',
  abrir: 'M7 4.5l12 7.5l-12 7.5z', papelera: 'M4.5 7h15M9 7V4.5h6V7M6.5 7l1 13h9l1-13M10.3 11v5.5M13.7 11v5.5',
  bien: 'M4.5 12.5l5 5l10-11', mal: 'M6 6l12 12M18 6L6 18', duda: 'M8.5 9a3.5 3.5 0 1 1 5 3.2c-1 .5-1.5 1.1-1.5 2.3M12 18.4v.2',
  candado: 'M5.5 11h13v9.5h-13zM8.5 11V7.5a3.5 3.5 0 0 1 7 0V11M12 14.5v2.5', escudo: 'M12 3.5l7.5 3v5.5c0 4.5-3 7.5-7.5 9c-4.5-1.5-7.5-4.5-7.5-9V6.5zM8.8 12l2.4 2.4l4.2-4.6',
  desplegar: 'M5 9l7 7l7-7', plegar: 'M5 15l7-7l7 7',
  movil: 'M7 3h10a1.5 1.5 0 0 1 1.5 1.5v15A1.5 1.5 0 0 1 17 21H7a1.5 1.5 0 0 1-1.5-1.5v-15A1.5 1.5 0 0 1 7 3M10.5 18h3', tele: 'M3 5h18v12H3zM8 20.5h8', girar: 'M19.5 12a7.5 7.5 0 1 1-2.3-5.4M19.5 3.5v4.5H15', mas: 'M12 5v14M5 12h14',
  aviso: 'M12 4l9.5 16h-19zM12 10v4.5M12 17.3v.2', nube: 'M7 18.5a4.5 4.5 0 0 1-.3-9a5.8 5.8 0 0 1 11.2 1.3a3.9 3.9 0 0 1-.4 7.7zM10 12.5l4 3.5M14 12.5l-4 3.5',
  disco: 'M4 13l2.5-8h11L20 13v6.5H4zM4 13h16M16.5 16.3h.2', repo: 'M12 3.5l8 4.2v8.6l-8 4.2l-8-4.2V7.7zM4.2 7.8L12 12l7.8-4.2M12 12v8.3', info: 'M12 3.5a8.5 8.5 0 1 0 0 17a8.5 8.5 0 0 0 0-17M12 11v5.5M12 7.7v.2'
};
const SVG = 'http://www.w3.org/2000/svg';
function svg(attrs, ...formas) {
  const s = document.createElementNS(SVG, 'svg');
  for (const k in attrs) s.setAttribute(k, attrs[k]);
  s.setAttribute('aria-hidden', 'true');
  for (const [t, a] of formas) { const e = document.createElementNS(SVG, t); for (const k in a) e.setAttribute(k, a[k]); s.append(e); }
  return s;
}
const ico = (n) => svg({ viewBox: '0 0 24 24', class: 'ico' }, ['path', { d: TRAZOS[n] }]);
// Logo: una tele con toldo de puesto de mercado.
const logo = () => svg({ viewBox: '0 0 48 48', class: 'logo' },
  ['rect', { x: 8, y: 20, width: 32, height: 21, rx: 4, fill: '#10192a', stroke: '#eef2f8', 'stroke-width': 2.6 }],
  ['path', { d: 'M20.5 27.5l8 4.5l-8 4.5z', fill: '#4ade80' }],
  ['path', { d: 'M10 6h7l-2 13a5 5 0 0 1-10 0z', fill: '#4ade80' }], ['path', { d: 'M17 6h7v13a4.7 4.7 0 0 1-9 0z', fill: '#f8fafc' }],
  ['path', { d: 'M24 6h7l2 13a4.7 4.7 0 0 1-9 0z', fill: '#4ade80' }], ['path', { d: 'M31 6h7l5 13a5 5 0 0 1-10 0z', fill: '#f8fafc' }]);

// ---------- Textos
const CATS = { herramientas: tr('Herramientas'), multimedia: tr('Multimedia'), streaming: tr('Streaming'), juegos: tr('Juegos'), servidor: tr('Servidor en casa'), lanzadores: tr('Lanzadores'), personalizacion: tr('Personalización'), sistema: tr('Sistema'), otras: tr('Otras') };
const nombreCat = (c) => (Object.prototype.hasOwnProperty.call(CATS, c) ? CATS[c] : tr('Otras'));
// useGrouping: 'always' existe desde Chromium 106; antes se lee como true y el español no agrupa los miles de 4 cifras ("1234"): se inserta el separador a mano.
const FMT_NUM = new Intl.NumberFormat(LOCALE, { useGrouping: 'always' }), SEP_MIL = FMT_NUM.format(1234).length === 4 ? FMT_NUM.format(12345).replace(/\d/g, '').charAt(0) : '';
const num = (n) => { const v = Number(n || 0), s = FMT_NUM.format(v); return SEP_MIL && Math.abs(v) >= 1000 && Math.abs(v) < 10000 ? s.replace(/(\d)(\d{3})(?!\d)/, '$1' + SEP_MIL) : s; };
const cuantas = (n, uno, varios) => num(n) + ' ' + (n === 1 ? uno : varios);
function tam(b) {
  if (!(b > 0)) return '';
  const u = ['B', 'kB', 'MB', 'GB', 'TB']; let i = 0;
  while (b >= 1000 && i < 4) { b /= 1000; i++; }
  return b.toLocaleString(LOCALE, { maximumFractionDigits: b < 10 && i > 1 ? 1 : 0 }) + ' ' + u[i];
}
function hace(ms) {
  if (!ms) return tr('nunca');
  const m = Math.floor((Date.now() - ms) / 60000);
  if (m < 1) return tr('hace un momento');
  const atras = (x) => tr('hace {x}').replace('{x}', x);
  if (m < 60) return atras(m + ' min');
  if (m < 1440) return atras(Math.floor(m / 60) + ' h');
  return atras(cuantas(Math.floor(m / 1440), tr('día'), tr('días')));
}
const plano = (s) => String(s || '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase();
const conV = (v) => (v ? 'v' + String(v).replace(/^v/i, '') : '');
function semilla(s) { let n = 7; for (const c of String(s)) n = (n * 31 + c.codePointAt(0)) >>> 0; n = Math.imul(n ^ (n >>> 15), 2246822519) >>> 0; return (n ^ (n >>> 13)) >>> 0; }
function iniciales(t) {
  const p = String(t || '').split(/[^\p{L}\p{N}]+/u).filter(Boolean);
  return ((p.length > 1 ? [...p[0]][0] + [...p[1]][0] : [...(p[0] || '?')].slice(0, 2).join(''))).toUpperCase();
}

// ---------- Imágenes: solo https o data:image
const rotas = new Set();
const urlImagen = (u) => (typeof u === 'string' && /^(https:\/\/|data:image\/)/i.test(u) && !rotas.has(u) ? u : '');
function imagen(url, alCargar, alFallar, pronto) {
  const i = h('img', { alt: '', decoding: 'async', loading: pronto ? 'eager' : 'lazy', referrerpolicy: 'no-referrer', draggable: 'false' });
  i.onload = () => { if (alCargar) alCargar(i); };
  i.onerror = () => { rotas.add(url); i.remove(); if (alFallar) alFallar(); };
  i.src = url; return i;
}
function tinte(e, id) { const n = semilla(id); e.style.setProperty('--h', n % 360); e.style.setProperty('--h2', (n % 360 + 30 + n % 50) % 360); return e; }
function icono(a, clase) {
  const e = tinte(h('div', { c: 'icono ' + (clase || '') }, h('span', { c: 'iniciales' }, iniciales(a.titulo))), a.id), u = urlImagen(a.icono);
  if (u) e.append(imagen(u, (i) => { e.classList.add('con'); if (i.naturalWidth >= 180) e.classList.add('llena'); }));
  return e;
}

// ---------- Conexión con el servicio
const EN_TELE = typeof PalmServiceBridge !== 'undefined';
const base = { url: '', token: '', pidiendo: null };
function pideSesion() {
  if (base.pidiendo) return base.pidiendo;
  base.pidiendo = (async () => {
    if (EN_TELE) {
      const r = await new Promise((si, no) => {
        const b = new PalmServiceBridge(), t = setTimeout(() => no(new Error(tr('El servicio no contesta'))), 12000);
        base.puente = b;
        b.onservicecallback = (m) => { clearTimeout(t); try { si(JSON.parse(m)); } catch (e) { no(new Error(tr('Respuesta ilegible del servicio'))); } };
        b.call('luna://tv.bazar.app.service/sesion', '{}');
      });
      if (!r.returnValue || !r.token) throw new Error(r.errorText || tr('El servicio no arrancó'));
      base.url = 'http://127.0.0.1:' + (Number(r.puerto) || 8787); base.token = String(r.token);
    } else {
      const u = (new URLSearchParams(location.search).get('api') || 'http://127.0.0.1:8787').replace(/\/$/, '');
      await conPlazo(8000, async (signal) => {
        const r = await fetch(u + '/api/sim-sesion', { signal });
        if (!r.ok) throw new Error(tr('El servicio respondió con un error') + ' (' + r.status + ')');
        base.url = u; base.token = String((await r.json()).token);
      });
    }
  })().finally(() => { base.pidiendo = null; });
  return base.pidiendo;
}
// AbortSignal.timeout no existe antes de Chromium 103: controlador + temporizador. El plazo cubre también la lectura del cuerpo;
// si vence, el error se distingue por e.name === 'TimeoutError' (abort(motivo) tampoco existe en Chromium 87) y el temporizador siempre se limpia.
async function conPlazo(ms, f) {
  const ctl = new AbortController(); let vencido = false; const reloj = setTimeout(() => { vencido = true; ctl.abort(); }, ms);
  try { return await f(ctl.signal); }
  catch (e) { throw vencido && e && e.name === 'AbortError' ? new DOMException('Plazo vencido', 'TimeoutError') : e; }
  finally { clearTimeout(reloj); }
}
// Un POST solo se repite tras un 401 (no llegó a ejecutarse); un GET, también tras un corte.
async function api(metodo, ruta, datos, ms) {
  for (let intento = 0; ; intento++) {
    let r, d = null;
    try {
      if (!base.token) await pideSesion();
      const post = metodo === 'POST';
      await conPlazo(ms || 20000, async (signal) => {
        r = await fetch(base.url + '/api/' + ruta, { method: metodo, headers: Object.assign({ Authorization: 'Bearer ' + base.token }, post ? { 'Content-Type': 'application/json' } : {}), body: post ? JSON.stringify(datos || {}) : undefined, signal });
        if (r.status === 401 && !intento) return;
        try { d = await r.json(); } catch (e) {}
      });
    } catch (e) {
      base.token = '';
      if (metodo === 'GET' && !intento && e.name !== 'TimeoutError') continue;
      throw Object.assign(new Error(e.name === 'TimeoutError' ? tr('El servicio tardó demasiado en contestar') : tr('No hay conexión con el servicio de la tienda')), { red: true });
    }
    if (r.status === 401 && !intento) { base.token = ''; continue; }
    if (!r.ok) throw Object.assign(new Error((d && typeof d.error === 'string' && tr(d.error)) || 'Error ' + r.status), { codigo: r.status, motivo: d && typeof d.codigo === 'string' ? d.codigo : '', desde: d && d.desde, hacia: d && d.hacia });
    return d || {};
  }
}

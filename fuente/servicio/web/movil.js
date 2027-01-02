'use strict';
// Bazar TV en el teléfono. Todo lo que llega de los repositorios entra como texto, nunca como HTML.
const $ = (s) => document.querySelector(s);
function h(etiqueta, props, ...hijos) {
  const e = document.createElement(etiqueta);
  for (const [k, v] of Object.entries(props || {})) {
    if (v === undefined || v === null || v === false) continue;
    if (k === 'c') e.className = v; else if (k === 'ok') e.onclick = v; else e.setAttribute(k, v === true ? '' : v);
  }
  for (const x of hijos.flat()) if (x !== null && x !== undefined && x !== false && x !== '') e.append(x);
  return e;
}
const CATS = { herramientas: tr('Herramientas'), multimedia: tr('Multimedia'), streaming: tr('Streaming'), juegos: tr('Juegos'), servidor: tr('Servidor en casa'), lanzadores: tr('Lanzadores'), personalizacion: tr('Personalización'), sistema: tr('Sistema'), otras: tr('Otras') };
const ESTADOS = { espera: tr('En cola'), descargando: tr('Descargando'), comprobando: tr('Comprobando el archivo'), instalando: tr('Instalando'), quitando: tr('Desinstalando') };
// Los mismos iconos que en la tele (fuente/tele/base.js), más el de IPK
const TRAZOS = {
  rejilla: 'M4 4h6.5v6.5H4zM13.5 4H20v6.5h-6.5zM4 13.5h6.5V20H4zM13.5 13.5H20V20h-6.5z', subir: 'M12 20V9M7 13.5l5-5l5 5M4.5 4h15', bolsa: 'M5 8.5h14l1 12H4zM8.5 11V7a3.5 3.5 0 0 1 7 0v4',
  girar: 'M19.5 12a7.5 7.5 0 1 1-2.3-5.4M19.5 3.5v4.5H15', archivo: 'M6 3.5h8l4.5 4.5v12.5H6zM14 3.5V8h4.5M12 11v6M9.3 14.4L12 17l2.7-2.6', repo: 'M12 3.5l8 4.2v8.6l-8 4.2l-8-4.2V7.7zM4.2 7.8L12 12l7.8-4.2M12 12v8.3'
};
function ico(n) {
  const s = document.createElementNS('http://www.w3.org/2000/svg', 'svg'), p = document.createElementNS('http://www.w3.org/2000/svg', 'path');
  s.setAttribute('viewBox', '0 0 24 24'); s.setAttribute('class', 'ico'); s.setAttribute('aria-hidden', 'true'); p.setAttribute('d', TRAZOS[n]); s.append(p); return s;
}
// Animaciones con la API del navegador; si el teléfono pide menos movimiento, no hay
const anima = (e, pasos, ms, fin) => {
  if (!e.animate || matchMedia('(prefers-reduced-motion: reduce)').matches) return fin && fin();
  const a = e.animate(pasos, { duration: ms, easing: 'cubic-bezier(.2,.8,.2,1)' }); if (fin) a.onfinish = a.oncancel = fin;
};
const nombreCat = (c) => (Object.prototype.hasOwnProperty.call(CATS, c) ? CATS[c] : tr('Otras'));
const conV = (v) => (v ? 'v' + String(v).replace(/^v/i, '') : '');
const plano = (s) => String(s || '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase();
const tam = (b) => (b > 0 ? (b >= 1e6 ? (b / 1e6).toLocaleString(LOCALE, { maximumFractionDigits: 1 }) + ' MB' : Math.ceil(b / 1e3) + ' kB') : '');
const guardado = (k, v) => { try { if (v === undefined) return localStorage.getItem(k) || ''; if (v) localStorage.setItem(k, v); else localStorage.removeItem(k); } catch (e) { /* sin memoria */ } return v || ''; };

const S = { token: guardado('bazar.telefono'), vista: 'catalogo', apps: [], sueltas: [], repos: [], copia: null, estado: null, sello: null, cat: 'todas', texto: '', tope: 40, ficha: null, cortada: false, vistas: new Map(), primera: true };

// ---------- Servicio
async function api(metodo, ruta, datos) {
  let r;
  try {
    r = await fetch('/api/' + ruta, { method: metodo, headers: Object.assign(S.token ? { Authorization: 'Bearer ' + S.token } : {}, metodo === 'POST' ? { 'Content-Type': 'application/json' } : {}), body: metodo === 'POST' ? JSON.stringify(datos || {}) : undefined, signal: AbortSignal.timeout ? AbortSignal.timeout(60000) : undefined });
  } catch (e) { throw Object.assign(new Error(tr('No se llega a la tele. ¿Está encendida, con Bazar TV abierta alguna vez?')), { red: true }); }
  let d = {}; try { d = await r.json(); } catch (e) { /* sin cuerpo */ }
  if (r.status === 401) { desconecta(); throw new Error(tr(d.error || 'Este teléfono no está conectado')); }
  if (!r.ok) throw Object.assign(new Error(tr(d.error || '') || 'Error ' + r.status), { codigo: r.status, motivo: typeof d.codigo === 'string' ? d.codigo : '', desde: d.desde, hacia: d.hacia });
  return d;
}
let relojAviso = null;
function aviso(texto, mal) { const a = $('#aviso'); a.textContent = texto; a.className = mal ? 'mal' : ''; a.hidden = false; clearTimeout(relojAviso); relojAviso = setTimeout(() => { a.hidden = true; }, mal ? 7000 : 3500); }
const ocupado = new Set();
async function unaVez(k, f) { if (ocupado.has(k)) return; ocupado.add(k); try { await f(); } catch (e) { aviso(e.message, true); } finally { ocupado.delete(k); } }
function pregunta(t, texto, si, peligro) {
  return new Promise((fin) => {
    const d = $('#dialogo'), sal = (v) => { d.hidden = true; d.replaceChildren(); fin(v); };
    d.replaceChildren(h('div', { role: 'dialog', 'aria-modal': 'true', 'aria-label': t }, h('h2', {}, t), h('p', { c: 'suave' }, texto), h('div', { c: 'botones' }, h('button', { ok: () => sal(false) }, tr('Cancelar')), h('button', { c: peligro ? 'rojo' : 'fuerte', ok: () => sal(true) }, si))));
    d.hidden = false;
  });
}

// ---------- iPhone / iPad
// Safari no da portapapeles ni service worker por http, y la app añadida al inicio NO comparte el almacenamiento con Safari: ahí se vuelve a emparejar con PIN.
const esIos = /iPhone|iPad|iPod/.test(navigator.userAgent) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1);
const enIcono = () => !!navigator.standalone || (!!window.matchMedia && matchMedia('(display-mode: standalone)').matches);
function pintaConsejo() {
  const c = $('#consejo'); if (!c) return;
  c.hidden = !(esIos && !enIcono() && S.token && !guardado('bazar.consejoIos'));
  if (!c.hidden && !c.firstChild) c.append(h('p', {}, tr('Para tenerla como una app: toca Compartir y luego «Añadir a pantalla de inicio». Al abrirla desde el icono tendrás que conectar otra vez con un PIN nuevo.')), h('button', { ok: () => { guardado('bazar.consejoIos', '1'); c.hidden = true; } }, tr('Entendido')));
}

// ---------- Emparejar
function desconecta() { S.token = ''; guardado('bazar.telefono', ''); S.sello = null; S.ficha = null; clearTimeout(turno); pintaEntrada(); }
async function vincula(datos) {
  try {
    const nombre = /iPhone|iPad/.test(navigator.userAgent) ? 'iPhone' : /Android/.test(navigator.userAgent) ? 'Android' : 'Navegador';
    const r = await api('POST', 'vincular', Object.assign({ nombre }, datos));
    S.token = r.token; guardado('bazar.telefono', r.token); S.primera = true; arranca();
  } catch (e) { pintaEntrada(e.message); }
}
function pintaEntrada(error) {
  for (const x of ['#menu', '#tarea', '#hoja', '#dialogo', '#consejo']) $(x).hidden = true;
  barra = null; $('#cab').replaceChildren();
  const pin = h('input', { c: 'pin', inputmode: 'numeric', enterkeyhint: 'go', autocomplete: 'one-time-code', maxlength: 6, placeholder: '······', 'aria-label': tr('PIN de 6 cifras') });
  const envia = () => (/^\d{6}$/.test(pin.value.trim()) ? vincula({ pin: pin.value.trim() }) : aviso(tr('El PIN tiene 6 cifras'), true));
  pin.onkeydown = (e) => { if (e.key === 'Enter') envia(); };
  $('#vista').replaceChildren(h('div', { c: 'entrar' }, h('img', { src: '/icono.png', alt: '' }), h('h2', {}, tr('Conectar con la tele')),
    h('p', { c: 'suave' }, tr('En la tele: Ajustes → Teléfono → Mostrar código. Escanea el QR o escribe aquí el PIN.')), enIcono() && h('p', { c: 'suave' }, tr('Desde el icono de inicio no se puede escanear el QR: usa el PIN.')), error && h('p', { c: 'rojo' }, error), pin, h('button', { c: 'fuerte', ok: envia }, tr('Conectar'))));
}

// ---------- Datos
let turno = null, mirando = false;
async function sondea() {
  clearTimeout(turno); if (!S.token || mirando) return; mirando = true;
  try {
    const e = await api('GET', 'estado');
    if (e.sello !== S.sello) {
      const c = await api('GET', 'catalogo'); S.apps = c.apps || []; S.sueltas = (c.sueltas || []).filter((x) => x.id !== 'tv.bazar.app'); S.sello = c.sello;
      for (const a of S.apps) a._todo = plano([a.titulo, a.resumen, a.repo, nombreCat(a.cat), a.id].join(' '));
      if (S.vista === 'repos') S.repos = (await api('GET', 'repos')).repos;
      if (S.vista === 'mias') S.copia = await api('GET', 'copia');
      S.estado = e; pinta(); if (S.ficha) await cargaFicha();
    }
    for (const t of e.tareas || []) {
      const antes = S.vistas.get(t.n); S.vistas.set(t.n, t.fin);
      if (!t.fin || antes || (S.primera && antes === undefined)) continue;
      if (t.estado === 'hecho') aviso('«' + t.titulo + '» ' + (t.tipo === 'quitar' ? tr('se ha desinstalado') : tr('está lista')));
      else if (t.estado === 'error') aviso('«' + t.titulo + '»: ' + tr(t.error), true);
    }
    const cola = (x) => ((x && x.tareas) || []).filter((t) => !t.fin).map((t) => t.id).join();
    S.primera = false; const antes = S.estado; S.estado = e;
    if (S.refrescando && !e.cargando && e.refresco && e.refresco.n > S.refN) {
      S.refrescando = false; ocupaRefresco(); const r = e.refresco;
      aviso(!r.ok ? tr('No se pudo leer ningún repositorio: se conserva el catálogo anterior') : tr('Catálogo actualizado: ') + (r.nuevas ? r.nuevas + (r.nuevas === 1 ? tr(' app nueva') : tr(' apps nuevas')) : tr('sin novedades')), !r.ok);
    }
    if (S.cortada || !antes || cola(e) !== S.cola) { S.cola = cola(e); S.cortada = false; pinta(); }
    pintaTarea(); cabeza();
  } catch (e) { if (S.token) { if (!S.cortada) aviso(e.message, true); S.cortada = true; cabeza(); } }
  finally { mirando = false; }
  if (S.token) turno = setTimeout(sondea, (S.estado && (S.estado.tareas || []).some((t) => !t.fin)) || (S.estado && S.estado.cargando) ? 1200 : 5000);
}
const enCurso = () => ((S.estado && S.estado.tareas) || []).filter((t) => !t.fin);
// La tele solo da el porcentaje de la descarga. El resto se estima: la barra avanza cada vez más despacio y no llega al final hasta que acaba.
// Devuelve [hasta dónde, en cuántos segundos].
function avance(t) {
  if (t.estado === 'espera') return [0, 0];
  if (t.estado === 'descargando') return t.pct > 0 ? [0.04 + t.pct * 0.0066, 1.2] : [0.5, 60];
  if (t.estado === 'comprobando') return [0.74, 0.6];
  return [0.97, t.estado === 'quitando' ? 12 : 40];
}
let barra = null; // { n, estado, marca, e: {…} }: se conserva entre consultas para que la barra no vuelva a empezar
function creaBarra(t) {
  const texto = h('div', { c: 'dice' }), lleno = h('i'), hueco = h('div', { c: 'boton-tarea' });
  $('#tarea').replaceChildren(h('div', {}, texto, h('div', { c: 'barra', role: 'progressbar', 'aria-label': t.titulo }, lleno)), hueco);
  barra = { n: t.n, marca: '', texto, lleno, hueco };
}
function mueve(hasta, seg) {
  const l = barra.lleno; l.style.transition = 'none'; l.style.transform = getComputedStyle(l).transform; l.getBoundingClientRect(); // desde donde esté ahora
  l.style.transition = 'transform ' + seg + 's cubic-bezier(.15,.6,.3,1)'; l.style.transform = 'scaleX(' + hasta + ')';
}
function pintaTarea() {
  const l = enCurso(), t = l.find((x) => x.estado !== 'espera') || l[0], z = $('#tarea');
  if (!t) {
    if (!barra || z.hidden) { z.hidden = true; return; }
    const b = barra; if (b.fin) return;
    b.fin = true; b.hueco.replaceChildren(); mueve(1, 0.25); setTimeout(() => { if (barra === b) { z.hidden = true; barra = null; } }, 450); return;
  }
  if (!barra || barra.n !== t.n) creaBarra(t);
  z.hidden = false;
  const dice = (ESTADOS[t.estado] || tr('Trabajando')) + ' · ' + t.titulo + (l.length > 1 ? tr(' (y {x} más)').replace('{x}', l.length - 1) : '');
  if (barra.texto.textContent !== dice) barra.texto.textContent = dice;
  const marca = t.estado + (t.estado === 'descargando' ? t.pct : '');
  if (barra.marca !== marca) { barra.marca = marca; mueve(...avance(t)); }
  const sePuede = t.tipo === 'instalar' && (t.estado === 'espera' || t.estado === 'descargando');
  if (sePuede !== !!barra.hueco.firstChild) barra.hueco.replaceChildren(...(sePuede ? [h('button', { ok: () => unaVez('c', async () => { await api('POST', 'cancelar', { n: t.n }); sondea(); }) }, tr('Cancelar'))] : []));
}

// ---------- Acciones
// Mientras lee, el botón del Catálogo gira y no se repite; al acabar, aviso con lo ocurrido (lo dice «refresco» del servicio, no las visitas)
const ocupaRefresco = () => { const b = $('#cab .actualiza'); if (b) { b.setAttribute('aria-busy', String(!!S.refrescando)); b.classList.toggle('gira', !!S.refrescando); } };
const refrescaCatalogo = () => (S.refrescando ? aviso(tr('Ya se está actualizando')) : unaVez('refresca', async () => {
  S.refN = (S.estado && S.estado.refresco && S.estado.refresco.n) || 0; S.refrescando = true; ocupaRefresco();
  try { await api('POST', 'refrescar', {}); } catch (e) { S.refrescando = false; ocupaRefresco(); throw e; }
  sondea();
}));
const instala = (a, origen) => unaVez('i' + a.id, async () => {
  const datos = { id: a.id }; if (origen) datos.origen = origen;
  for (;;) { // los avisos se encadenan: primero root y luego huella; cada uno se confirma una vez
    try { await api('POST', 'instalar', datos); break; }
    catch (e) {
      if (e.codigo !== 409 || !['root', 'huella', 'origen'].includes(e.motivo)) throw e;
      if (e.motivo === 'origen') { if (!await pregunta(tr('¿Instalar desde otro origen?'), (e.desde ? tr('Instalaste esta app desde ') + e.desde + '.' : tr('No sabemos de dónde se instaló esta app.')) + tr(' Esta versión viene de ') + (e.hacia || tr('otro repositorio')) + tr(', que puede ser otra persona.'), tr('Instalar igualmente'))) return; datos.otroOrigen = true; }
      else if (e.motivo === 'root') { if (!await pregunta(e.actualiza ? tr('¿Actualizar sin root?') : tr('¿Instalar sin root?'), tr('«') + a.titulo + (e.actualiza ? tr('» empieza a pedir root en esta versión y tu tele no lo tiene. Puedes actualizarla, pero podría no funcionar.') : e.indicado === false ? tr('» no indica si necesita root y tu tele no lo tiene. Puedes instalarla, pero podría no funcionar.') : tr('» pide root y tu tele no lo tiene. Puedes instalarla, pero podría no funcionar.')), e.actualiza ? tr('Actualizar igualmente') : tr('Instalar igualmente'))) return; datos.conRoot = true; }
      else { if (!await pregunta(tr('¿Instalar sin comprobar el archivo?'), tr('El repositorio de «') + a.titulo + tr('» no publica la huella, así que no se puede comprobar que sea el original. Instálala solo si te fías de su autor.'), tr('Instalar igualmente'))) return; datos.sinHuella = true; }
    }
  }
  aviso(tr('En cola en la tele')); sondea();
});
const orden = (ruta, datos, texto) => unaVez(ruta, async () => { await api('POST', ruta, datos); if (texto) aviso(texto); sondea(); });
const quita = async (a) => { if (await pregunta(tr('¿Desinstalar «') + a.titulo + '»?', tr('Se borrarán la app y sus datos de la tele.'), tr('Desinstalar'), true)) orden('desinstalar', { id: a.id }); };

// ---------- Pantallas
function icono(a) {
  const e = h('div', { c: 'icono' }, String(a.titulo || '?').slice(0, 2).toUpperCase());
  if (/^(https:\/\/|data:image\/)/i.test(a.icono || '')) { const i = h('img', { alt: '', loading: 'lazy', referrerpolicy: 'no-referrer' }); i.onload = () => { e.firstChild.textContent = ''; }; i.onerror = () => i.remove(); i.src = a.icono; e.append(i); }
  return e;
}
function fila(a, sub, boton) {
  return h('div', { c: 'fila' }, icono(a), h('button', { c: 'que', ok: () => abre(a.id) }, h('strong', {}, a.titulo, a.nueva && h('span', { c: 'marca' }, tr('Nueva'))), h('span', {}, sub, esFork(a) ? ' · ' + tr('Fork') : '', sinMant(a) ? h('span', { c: 'sinmant' }, ' · ' + tr('Sin mantenimiento')) : '')), boton);
}
const sinMant = (a) => !!a.archivada || (a.actividad > 0 && Date.now() - a.actividad > 730 * 864e5);
const esFork = (a) => !!(a.matriz || a.matrizUrl);
const tareaDe = (id) => enCurso().find((t) => t.id === id);
const conNueva = (a) => !!a.actualiza || !!(a.instalada && a.otraVersion); // «otraVersion»: viene de otro repositorio y se pregunta antes
const botonDe = (a) => (tareaDe(a.id) ? h('button', { disabled: true }, tareaDe(a.id).estado === 'espera' ? tr('En cola') : tareaDe(a.id).estado === 'quitando' ? tr('Desinstalando') : tr('Instalando')) : conNueva(a) ? h('button', { c: 'fuerte', ok: () => instala(a) }, tr('Actualizar')) : a.instalada ? h('button', { ok: () => orden('abrir', { id: a.id }, tr('Abriendo en la tele')) }, tr('Abrir')) : a.compatible !== false ? h('button', { ok: () => instala(a) }, tr('Instalar')) : h('span', { c: 'suave' }, tr('No compatible')));
const VISTAS = [['catalogo', tr('Catálogo'), 'rejilla'], ['actualizaciones', tr('Actualizar'), 'subir'], ['mias', tr('Mis apps'), 'bolsa'], ['ipk', 'IPK', 'archivo'], ['repos', tr('Repositorios'), 'repo']];
const porActualizar = () => S.apps.filter(conNueva).sort((a, b) => (a.id === 'tv.bazar.app') - (b.id === 'tv.bazar.app')); // la tienda, al final: al instalarse se cierra
function cabeza() {
  const sub = S.cortada ? tr('Sin conexión') : S.estado && S.estado.cargando ? tr('Actualizando…') : S.estado && S.estado.info && S.estado.info.modelName ? S.estado.info.modelName : '';
  const s = $('#cab small'); if (s && s.textContent !== sub) s.textContent = sub;
  ocupaRefresco(); const g = $('#menu .globo'), n = porActualizar().length; if (g) { g.textContent = n || ''; g.hidden = !n; }
}
// La pantalla nueva entra por su lado y la anterior sale por el contrario
function desliza(lado, cambia) {
  const v = $('#vista'), r = v.getBoundingClientRect(), vieja = v.cloneNode(true);
  vieja.removeAttribute('id'); vieja.className = 'saliente'; vieja.inert = true; vieja.setAttribute('aria-hidden', 'true');
  for (const x of vieja.querySelectorAll('[name]')) x.removeAttribute('name');
  Object.assign(vieja.style, { top: r.top + 'px', left: r.left + 'px', width: r.width + 'px' });
  for (const x of document.querySelectorAll('.saliente')) x.remove();
  cambia(); document.body.append(vieja);
  anima(vieja, [{ transform: 'none', opacity: 1 }, { transform: 'translateX(' + -lado * 100 + '%)', opacity: 0 }], 260, () => vieja.remove());
  anima(v, [{ transform: 'translateX(' + lado * 100 + '%)' }, { transform: 'none' }], 260);
}
function ve(v) {
  const de = VISTAS.findIndex((x) => x[0] === S.vista), a = VISTAS.findIndex((x) => x[0] === v);
  if (de === a) return scrollTo({ top: 0, behavior: 'smooth' });
  desliza(a > de ? 1 : -1, () => { S.vista = v; S.tope = 40; scrollTo(0, 0); monta(); pinta(); });
  if (v === 'repos') unaVez('r', async () => { S.repos = (await api('GET', 'repos')).repos; pinta(); });
  if (v === 'mias') unaVez('m', async () => { S.copia = await api('GET', 'copia'); S.apuntes = (await api('GET', 'historial')).apuntes || []; pinta(); });
}
// Instalar un IPK suelto. La vista se crea una vez: repintar no debe borrar lo escrito ni el archivo elegido
let vistaIpk = null;
const AVISO_IPK = () => pregunta(tr('¿Instalar este archivo?'), tr('Solo instala archivos en los que confíes: la tele no puede comprobar de quién son.'), tr('Instalar'));
async function porEnlace(url, opciones) {
  const r = await api('POST', 'ipk/enlace', { url });
  if (r.opciones) return opciones.replaceChildren(h('p', { c: 'suave' }, tr('Hay varios archivos. Elige uno:')), ...r.opciones.map((x) => h('button', { ok: () => unaVez('ipk', () => porEnlace(x.url, opciones)) }, [x.nombre, tam(x.tam)].filter(Boolean).join(' · '))));
  opciones.replaceChildren(); aviso(tr('En cola en la tele') + ': ' + r.nombre); sondea();
}
function subeArchivo(f, barra, texto) {
  return new Promise((si, no) => {
    const x = new XMLHttpRequest();
    x.open('POST', '/api/ipk/archivo?nombre=' + encodeURIComponent(f.name));
    x.setRequestHeader('Authorization', 'Bearer ' + S.token); x.setRequestHeader('Content-Type', 'application/octet-stream');
    x.upload.onprogress = (e) => { if (e.lengthComputable) { barra.value = Math.round(e.loaded / e.total * 100); texto.textContent = tr('Enviando a la tele…') + ' ' + barra.value + ' %'; } };
    x.onload = () => { let d = {}; try { d = JSON.parse(x.responseText); } catch (e) {} if (x.status === 200) return si(d); if (x.status === 401) desconecta(); no(new Error(tr(d.error || '') || 'Error ' + x.status)); };
    x.onerror = () => no(new Error(tr('No se ha podido enviar el archivo')));
    x.send(f);
  });
}
function piezaIpk() {
  if (vistaIpk) return vistaIpk;
  const url = h('input', { type: 'url', placeholder: tr('https://github.com/usuario/proyecto'), 'aria-label': tr('Dirección del IPK') }), opciones = h('div', { c: 'opciones' });
  const archivo = h('input', { type: 'file', accept: '.ipk', 'aria-label': tr('Archivo IPK') }), barra = h('progress', { max: 100, value: 0 }), texto = h('p', { c: 'suave' }), envio = h('div', {}, barra, texto);
  envio.hidden = true;
  const enlace = () => unaVez('ipk', async () => { let u = url.value.trim(); if (!u) return; if (!/^[a-z]+:\/\//i.test(u)) u = 'https://' + u; if (await AVISO_IPK()) await porEnlace(u, opciones); });
  const manda = () => unaVez('subida', async () => {
    const f = archivo.files && archivo.files[0]; if (!f) return aviso(tr('Elige primero un archivo'), true);
    if (!(await AVISO_IPK())) return;
    envio.hidden = false; barra.value = 0; texto.textContent = tr('Enviando a la tele…');
    try { const r = await subeArchivo(f, barra, texto); archivo.value = ''; aviso(tr('En cola en la tele') + ': ' + r.nombre); sondea(); } finally { envio.hidden = true; }
  });
  vistaIpk = h('div', {},
    h('div', { c: 'caja' }, h('h2', {}, tr('Desde un enlace')), h('p', { c: 'suave' }, tr('El archivo .ipk, o la página del proyecto en GitHub.')), url, h('div', { c: 'botones' }, h('button', { c: 'fuerte', ok: enlace }, tr('Instalar'))), opciones),
    h('div', { c: 'caja' }, h('h2', {}, tr('Desde un archivo del teléfono')), h('p', { c: 'suave' }, tr('Se envía a la tele y se instala. No cierres esta página mientras se envía.')), archivo, h('div', { c: 'botones' }, h('button', { c: 'fuerte', ok: manda }, tr('Enviar e instalar'))), envio));
  return vistaIpk;
}
// ---------- Repositorios: el formulario se conserva entre repintados para no borrar lo que se está escribiendo
let marcoRepos = null;
const NIVEL = { propio: tr('Propio'), oficial: tr('Oficial'), autor: tr('Autor'), comunidad: tr('Comunidad') };
const leeRepos = async () => { S.repos = (await api('GET', 'repos')).repos; pinta(); };
function creaRepos() {
  const url = h('input', { type: 'url', inputmode: 'url', autocapitalize: 'none', placeholder: tr('https://ejemplo.org/apps.json'), 'aria-label': tr('Dirección del repositorio') });
  const anade = () => unaVez('anadir', async () => {
    let u = url.value.trim(); if (!u) return; if (!/^[a-z]+:\/\//i.test(u)) u = 'https://' + u;
    const r = await api('POST', 'repo', { accion: 'anadir', url: u }); url.value = ''; aviso(tr('Añadido: ') + r.n + tr(' apps')); S.nivelRepo = 'todos'; await leeRepos(); sondea();
  });
  const comprueba = () => unaVez('comprobar', async () => { await api('POST', 'refrescar', {}); aviso(tr('Comprobando los repositorios…')); sondea(); });
  const busca = h('input', { type: 'search', placeholder: tr('Buscar repositorios'), 'aria-label': tr('Buscar repositorios') }), chips = h('div', { c: 'chips' }), lista = h('div', { c: 'repos' });
  busca.oninput = () => { S.textoRepo = busca.value; pinta(); };
  url.onkeydown = (e) => { if (e.key === 'Enter') anade(); };
  const todo = h('div', {}, h('div', { c: 'caja' }, h('h2', {}, tr('Añadir repositorio')), url, h('div', { c: 'botones' }, h('button', { c: 'fuerte', ok: anade }, tr('Añadir')))),
    busca, chips, h('div', { c: 'botones' }, h('button', { ok: comprueba }, tr('Comprobar ahora'))), lista);
  return { todo, chips, lista };
}
function pintaRepos(v) {
  const m = marcoRepos = marcoRepos || creaRepos(), conMal = (q) => q.activo && q.estado.ok === false;
  if (v.firstChild !== m.todo || v.childNodes.length !== 1) v.replaceChildren(m.todo);
  const grupos = [['todos', tr('Todos'), S.repos.length], ...Object.keys(NIVEL).map((n) => [n, NIVEL[n], S.repos.filter((q) => q.nivel === n).length]), ['mal', tr('Con errores'), S.repos.filter(conMal).length], ['apagados', tr('Apagados'), S.repos.filter((q) => !q.activo).length]].filter((g) => g[2] || g[0] === 'todos');
  if (!grupos.some((g) => g[0] === S.nivelRepo)) S.nivelRepo = 'todos';
  m.chips.replaceChildren(...grupos.map(([k, t, n]) => h('button', { c: S.nivelRepo === k ? 'puesto' : '', ok: () => { S.nivelRepo = k; pinta(); } }, t + ' ' + n)));
  const pal = plano(S.textoRepo || '').split(/\s+/).filter(Boolean), sirve = (q) => S.nivelRepo === 'todos' || (S.nivelRepo === 'mal' ? conMal(q) : S.nivelRepo === 'apagados' ? !q.activo : q.nivel === S.nivelRepo);
  const l = S.repos.filter((q) => sirve(q) && pal.every((p) => plano(q.nombre + ' ' + q.url).includes(p))).sort((a, b) => (b.nivel === 'propio') - (a.nivel === 'propio'));
  const cambia = (q, accion) => unaVez('p' + q.url, async () => { await api('POST', 'repo', { accion, url: q.url }); await leeRepos(); sondea(); });
  const quitaRepo = async (q) => { if (await pregunta(tr('¿Quitar «') + q.nombre + '»?', tr('Sus apps dejarán de salir en el catálogo.'), tr('Quitar'), true)) cambia(q, 'quitar'); };
  m.lista.replaceChildren(...(l.length ? l.map((q) => h('div', { c: 'fila repo' + (q.activo ? '' : ' apagado') },
    h('div', { c: 'que' }, h('strong', {}, q.nombre, NIVEL[q.nivel] && h('b', { c: 'marca ' + q.nivel }, NIVEL[q.nivel])), h('span', { c: 'dir' }, q.url.replace(/^https:\/\//, '')),
      h('span', { c: conMal(q) ? 'rojo' : '' }, !q.activo ? tr('Apagado') : conMal(q) ? tr('Error: ') + tr(q.estado.error || 'desconocido') : (q.estado.n || 0) + (q.estado.n === 1 ? tr(' app') : tr(' apps')))),
    !q.serie && h('button', { c: 'rojo', ok: () => quitaRepo(q) }, tr('Quitar')),
    h('button', { c: 'interruptor' + (q.activo ? ' si' : ''), role: 'switch', 'aria-checked': String(!!q.activo), 'aria-label': q.nombre, ok: () => cambia(q, q.activo ? 'apagar' : 'activar') }, h('i')))) : [h('p', { c: 'suave' }, S.repos.length ? tr('Ningún repositorio coincide.') : tr('Cargando repositorios…'))]));
}
function monta() {
  const m = $('#menu'); m.hidden = false;
  // Se crea una vez: así el nombre de la pestaña se abre y se cierra con una transición
  if (!m.firstChild) m.append(...VISTAS.map(([k, t, i]) => h('button', { 'data-v': k, ok: () => ve(k) }, h('span', { c: 'dibujo' }, ico(i), k === 'actualizaciones' && h('b', { c: 'globo', hidden: true })), h('span', { c: 'nombre' }, h('span', {}, t)))));
  for (const b of m.children) { const si = b.dataset.v === S.vista; b.className = si ? 'puesto' : ''; if (si) b.setAttribute('aria-current', 'page'); else b.removeAttribute('aria-current'); }
  const buscar = h('input', { type: 'search', placeholder: tr('Buscar apps'), 'aria-label': tr('Buscar apps'), value: S.texto });
  buscar.oninput = () => { S.texto = buscar.value; S.tope = 40; pinta(); };
  $('#cab').replaceChildren(h('h1', {}, h('img', { src: '/icono.png', alt: '' }), 'Bazar TV', h('small'), S.vista === 'catalogo' && h('button', { c: 'actualiza', 'aria-label': tr('Actualizar catálogo'), title: tr('Actualizar catálogo'), ok: refrescaCatalogo }, ico('girar'))), ...(S.vista === 'catalogo' ? [buscar, h('div', { c: 'chips' })] : []));
  cabeza();
}
function pinta() {
  if (!S.token) return;
  const v = $('#vista');
  if (!S.estado) return v.replaceChildren(h('p', { c: 'suave' }, tr('Conectando con la tele…')));
  cabeza();
  if (S.vista === 'ipk') { const p = piezaIpk(); if (v.firstChild !== p || v.childNodes.length !== 1) v.replaceChildren(p); return; }
  if (S.vista === 'catalogo') {
    const visibles = S.apps.filter((a) => !a.oculta && a.id !== 'tv.bazar.app'), pal = plano(S.texto).split(/\s+/).filter(Boolean);
    const cats = Object.keys(CATS).filter((c) => visibles.some((a) => a.cat === c)), hay = visibles.some((a) => a.nueva);
    const chips = $('#cab .chips');
    if (chips) chips.replaceChildren(...[['todas', tr('Todas')], ...(hay ? [['nuevas', tr('Nuevas')]] : []), ...cats.map((c) => [c, CATS[c]])].map(([c, t]) => h('button', { c: S.cat === c ? 'puesto' : '', ok: () => { S.cat = c; S.tope = 40; pinta(); } }, t)));
    let l = visibles.filter((a) => (S.cat === 'todas' || (S.cat === 'nuevas' ? a.nueva : a.cat === S.cat)) && pal.every((p) => a._todo.includes(p))).sort((a, b) => sinMant(a) - sinMant(b) || b.descargas - a.descargas || a.titulo.localeCompare(b.titulo, 'es'));
    if (pal.length && typeof Relevancia !== 'undefined') { // con texto: orden por relevancia (comun/relevancia.js) y, detrás, lo que solo encaja con el criterio de siempre (repositorio, id…)
      try { const dePor = visibles.filter((a) => S.cat === 'todas' || (S.cat === 'nuevas' ? a.nueva : a.cat === S.cat)), r = Relevancia.ordena(dePor, S.texto, !!(S.estado && S.estado.conRoot), Date.now()), en = new Set(r); l = r.concat(l.filter((a) => !en.has(a))); } catch (e) { /* se queda el orden de siempre */ }
    }
    const e = S.estado, viejo = e.catalogoViejo && S.apps.length ? h('div', { c: 'viejo', role: 'note' }, h('span', {}, tr('Catálogo guardado el ' + (e.catalogoDe ? new Date(e.catalogoDe).toLocaleDateString(LOCALE) : '—') + '. Puede no estar al día.')), h('button', { ok: () => unaVez('rv', async () => { await api('POST', 'refrescar', {}); aviso(tr('Actualizando el catálogo…')); }) }, tr('Reintentar'))) : '';
    v.replaceChildren(viejo, h('p', { c: 'suave' }, l.length + (l.length === 1 ? tr(' app') : tr(' apps'))), ...l.slice(0, S.tope).map((a) => fila(a, nombreCat(a.cat) + ' · ' + a.repo + (a.root ? ' · Root' : ''), botonDe(a))), l.length > S.tope ? h('div', { c: 'botones' }, h('button', { ok: () => { S.tope += 40; pinta(); } }, tr('Ver más'))) : '');
  } else if (S.vista === 'actualizaciones') {
    const l = porActualizar();
    v.replaceChildren(h('h2', {}, l.length ? l.length + (l.length === 1 ? tr(' actualización') : tr(' actualizaciones')) : tr('Todo al día')),
      h('div', { c: 'botones' }, l.length ? h('button', { c: 'fuerte', ok: () => unaVez('todo', async () => { let sin = 0; for (const a of l) { if (a.sinHuella || a.otraVersion) { sin++; continue; } try { await api('POST', 'instalar', { id: a.id }); } catch (e) { aviso(e.message, true); } } if (sin) aviso(sin + tr(' piden confirmación: actualízalas una a una'), true); sondea(); }) }, tr('Actualizar todo')) : '', h('button', { ok: () => orden('refrescar', {}, tr('Comprobando…')) }, tr('Comprobar ahora'))),
      ...l.map((a) => fila(a, conV(a.instalada) + ' → ' + conV(a.version), botonDe(a))));
  } else if (S.vista === 'mias') {
    const orden_ = (a, b) => (S.porTam ? (b.ocupa || 0) - (a.ocupa || 0) : 0) || String(a.titulo || a.id).localeCompare(String(b.titulo || b.id), LOCALE);
    const ins = S.apps.filter((a) => a.instalada && a.id !== 'tv.bazar.app').sort(orden_), faltan = ((S.copia && S.copia.faltan) || []).filter((x) => !tareaDe(x.id)), todas = ins.length + S.sueltas.length;
    v.replaceChildren(
      faltan.length ? h('div', { c: 'caja copia' }, h('p', {}, faltan.length + (faltan.length === 1 ? tr(' app de tu copia no está instalada') : tr(' apps de tu copia no están instaladas'))),
        ...faltan.map((x) => h('div', { c: 'renglon' }, h('div', {}, h('p', {}, x.titulo), RAZONES[x.estado] && h('p', { c: 'ambar chico' }, RAZONES[x.estado]), x.estado === 'lista' && x.root && h('p', { c: 'ambar chico' }, tr('pide root: podría no funcionar'))), h('button', { ok: () => ignora([x]) }, tr('Ignorar')))),
        h('div', { c: 'botones' }, faltan.length > 1 && h('button', { ok: () => ignora(faltan) }, tr('Ignorar todas')), faltan.some((x) => x.estado === 'lista') && h('button', { c: 'fuerte', ok: () => unaVez('res', async () => { const r = await api('POST', 'restaurar'); aviso(r.puestas + tr(' en cola') + (r.omitidas.length ? ', ' + r.omitidas.length + tr(' se quedan fuera') : '')); S.copia = await api('GET', 'copia'); sondea(); }) }, tr('Restaurar')))) : '',
      S.apuntes && S.apuntes.length ? h('div', { c: 'caja' }, h('h2', {}, tr('Historial')), ...S.apuntes.slice(0, 10).map((x) => h('div', { c: 'renglon' }, h('div', {}, h('p', {}, (x.quita ? tr('Desinstalada') : tr('Instalada')) + ': ' + (x.titulo || x.id)), h('p', { c: 'suave chico' }, [conV(x.version), x.repo, x.quien, new Date(x.cuando).toLocaleString(LOCALE, { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })].filter(Boolean).join(' · ')))))) : '',
      S.estado && S.estado.espacio && h('div', { c: 'caja' }, h('p', { c: 'suave' }, tr('Espacio de la tele') + ': ' + (tam(S.estado.espacio.libre) || '0 kB') + ' ' + tr('libres') + (S.estado.espacio.total > 0 ? ' ' + tr('de') + ' ' + tam(S.estado.espacio.total) : '')), usoEspacio()),
      h('div', { c: 'cab-lista' }, h('div', {}, h('h2', {}, tr('Instaladas') + ' (' + todas + ')')),
        todas > 1 && h('button', { ok: () => { S.porTam = !S.porTam; pinta(); } }, S.porTam ? tr('Ordenar por nombre') : tr('Ordenar por tamaño'))),
      ...ins.map((a) => fila(a, [conV(a.instalada), a.ocupa ? tam(a.ocupa) : '', a.fijada ? tr('fijada') : ''].filter(Boolean).join(' · '), botonDe(a))),
      ...[...S.sueltas].sort(orden_).map((a) => h('div', { c: 'fila' }, icono(a), h('div', { c: 'que' }, h('strong', {}, a.titulo), h('span', {}, [conV(a.version), a.ocupa ? tam(a.ocupa) : '', tr('fuera del catálogo')].filter(Boolean).join(' · '))), h('button', { ok: () => orden('abrir', { id: a.id }, tr('Abriendo en la tele')) }, tr('Abrir')), h('button', { c: 'rojo', ok: () => quita(a) }, tr('Desinstalar')))));
  } else pintaRepos(v);
}

// Barra de uso del almacenamiento: la misma cuenta que «Espacio para apps» en la tele (libre y total del estado)
function usoEspacio() {
  const x = S.estado && S.estado.espacio; if (!x || !(x.total > 0)) return '';
  const u = Math.min(1, Math.max(0, 1 - x.libre / x.total)), b = h('i'); b.style.transform = 'scaleX(' + u + ')';
  return h('div', { c: 'uso' + (u > 0.9 ? ' lleno' : ''), role: 'img', 'aria-label': Math.round(u * 100) + ' %' }, b);
}
const RAZONES = { sinhuella: tr('sin huella: instálala desde su ficha'), sincatalogo: tr('ya no está en ningún repositorio'), origen: tr('ahora viene de otro repositorio: instálala desde su ficha'), incompatible: tr('no es compatible con esta tele') };
const ignora = async (l) => {
  if (await pregunta(tr('¿Ignorar ') + (l.length === 1 ? '«' + l[0].titulo + '»' : l.length + tr(' apps')) + '?', tr('No se restaurarán y saldrán de la copia. Podrás instalarlas desde el catálogo si están en él.'), tr('Ignorar'), true)) unaVez('olvida', async () => { await api('POST', 'olvidar', { ids: l.map((x) => x.id) }); S.copia = await api('GET', 'copia'); pinta(); });
};

// ---------- Ficha
function abre(id, apila) { S.ficha = { id, origen: '', pila: apila && S.ficha ? S.ficha.pila.concat(S.ficha.id) : [] }; history.pushState({ ficha: id }, ''); $('#hoja').hidden = false; $('#hoja').scrollTop = 0; pintaFicha(); anima($('#hoja'), [{ transform: 'translateX(100%)' }, { transform: 'none' }], 240); cargaFicha(); }
function cierra() {
  const z = $('#hoja'); if (!S.ficha) return; S.ficha = null;
  anima(z, [{ transform: 'none' }, { transform: 'translateX(100%)' }], 200, () => { if (!S.ficha) { z.hidden = true; z.replaceChildren(); } });
}
addEventListener('popstate', () => { const f = S.ficha; if (f && f.pila.length) { const p = f.pila.slice(), id = p.pop(); S.ficha = { id, origen: '', pila: p }; $('#hoja').scrollTop = 0; pintaFicha(); cargaFicha(); } else cierra(); });
async function cargaFicha() {
  const f = S.ficha; if (!f) return;
  try { const d = await api('GET', 'app?id=' + encodeURIComponent(f.id)); if (S.ficha !== f) return; f.datos = d; if (!d.origenes.some((o) => o.clave === f.origen)) f.origen = d.elegido; pintaFicha(); }
  catch (e) { if (S.ficha === f) aviso(e.message, true); }
}
// Los orígenes con la misma huella (el mismo archivo) van juntos
const agrupaOrigenes = (l) => { const g = []; for (const x of l) { const k = x.grupo || x.clave; if (!g.includes(k)) g.push(k); } return l.map((x, i) => [g.indexOf(x.grupo || x.clave), i, x]).sort((a, b) => a[0] - b[0] || a[1] - b[1]).map((t) => t[2]); };
function pintaFicha() {
  const f = S.ficha; if (!f) return;
  const d = f.datos, a = d || S.apps.find((x) => x.id === f.id), z = $('#hoja'), volver = h('div', {}, h('button', { ok: () => history.back() }, tr('← Volver')));
  if (!a) return z.replaceChildren(volver, h('p', {}, tr('Esta app ya no está en el catálogo')));
  if (!d) return z.replaceChildren(volver, h('p', { c: 'suave' }, tr('Cargando…')));
  const o = d.origenes.find((x) => x.clave === f.origen) || d.origenes[0];
  const hijos = (d.forks || []).map((x) => S.apps.find((y) => y.id === x)).filter(Boolean).slice(0, 12);
  const motivo = o.compatible === false ? tr('No es compatible con tu tele.') : '', conRoot = !!(S.estado && S.estado.conRoot);
  const ori = d.matriz && S.apps.find((x) => x.id === d.matriz), año = d.actividad > 0 ? new Date(d.actividad).getFullYear() : 0, sinRoot = o.root === true && !conRoot;
  const otro = o.clave !== d.elegido, texto = String(d.larga || d.resumen || '').trim();
  const elige = h('select', { 'aria-label': tr('Categoría') }, ...Object.entries(CATS).map(([k, t]) => h('option', { value: k, selected: k === d.cat }, t)));
  elige.onchange = () => orden('categoria', { id: d.id, cat: elige.value }, tr('Categoría guardada'));
  const capturas = (d.capturas || []).filter((u) => /^(https:\/\/|data:image\/)/i.test(u));
  z.replaceChildren(volver, h('div', { c: 'cab-app' }, icono(d), h('div', {}, h('h2', {}, d.titulo), h('p', { c: 'suave' }, [nombreCat(d.cat), conV(o.version), tam(o.tam)].filter(Boolean).join(' · ')), d.instalada && h('p', { c: 'verde' }, tr('Tienes la ') + conV(d.instalada)), d.instalada && d.masNueva && !conNueva(d) && h('p', { c: 'suave' }, tr('Hay una más nueva en otro origen')))),
    esFork(d) ? h('div', { c: 'caja es-fork' }, h('p', {}, tr('Es un fork de ') + (ori ? ori.titulo : (d.matrizUrl || '').replace(/^https?:\/\//, ''))), h('button', { ok: () => (ori ? abre(ori.id, true) : window.open(d.matrizUrl, '_blank', 'noopener')) }, tr('Ver la original'))) : '',
    sinMant(d) ? h('p', { c: 'ambar', role: 'note' }, h('b', {}, tr('Sin mantenimiento') + '. '), año && !d.archivada ? tr('Sin cambios desde ' + año + '. Puede que no funcione.') : tr('Archivada por su autor. Puede que no funcione.')) : '',
    o.root === true ? h('p', { c: 'ambar', role: 'note' }, (conRoot ? tr('Usa el root de tu tele.') : tr('Pide root y tu tele no lo tiene. Puedes instalarla, pero podría no funcionar.')) + ' ' + tr('Con root, una app puede controlar toda la tele.')) : '',
    motivo ? h('p', { c: 'ambar' }, motivo) : !o.verificable ? h('p', { c: 'ambar' }, tr('Sin huella: se te pedirá confirmación.')) : '',
    d.noCabe && d.noCabe.clave === o.clave ? h('p', { c: 'ambar' }, tr(d.noCabe.ocupa ? 'No cabe en la tele: instalada ocupa {x} y quedan {y}.' : 'No cabe en la tele: la descarga pesa {x} y quedan {y}.').replace('{x}', tam(d.noCabe.ocupa || d.noCabe.descarga)).replace('{y}', tam(d.noCabe.libre) || '0 kB')) : '',
    h('div', { c: 'botones' },
      (!d.instalada || conNueva(d) || otro) && h('button', { c: !d.instalada && sinRoot ? 'ambar-b' : 'fuerte', disabled: !!motivo, ok: () => instala(d, o.clave) }, !d.instalada ? (sinRoot && !motivo ? tr('Instalar de todos modos') : tr('Instalar')) : otro ? tr('Instalar la ') + conV(o.version) : tr('Actualizar')),
      d.instalada && d.id !== 'tv.bazar.app' && h('button', { ok: () => orden('abrir', { id: d.id }, tr('Abriendo en la tele')) }, tr('Abrir en la tele')),
      d.instalada && d.id !== 'tv.bazar.app' && h('button', { c: 'rojo', ok: () => quita(d) }, tr('Desinstalar'))),
    h('div', { c: 'botones' },
      d.anterior && d.instalada && h('button', { ok: async () => { if (await pregunta(tr('¿Volver a la ') + conV(d.anterior.version) + '?', tr('Quedará fijada. Algunas apps pueden perder sus ajustes al volver atrás.'), tr('Volver'))) orden('volver', { id: d.id }, tr('En cola en la tele')); } }, tr('Volver a la ') + conV(d.anterior.version)),
      d.instalada && h('button', { ok: () => orden('marca', { id: d.id, fijada: !d.fijada }) }, d.fijada ? tr('Volver a actualizar') : tr('No actualizar')),
      h('button', { ok: () => orden('marca', { id: d.id, oculta: !d.oculta }) }, d.oculta ? tr('Mostrar en el catálogo') : tr('Ocultar'))),
    capturas.length ? h('div', { c: 'capturas' }, ...capturas.map((u) => h('img', { src: u, alt: '', loading: 'lazy', referrerpolicy: 'no-referrer' }))) : '',
    h('div', { c: 'caja largo' }, texto || tr('El repositorio no incluye una descripción.')),
    d.origenes.length > 1 || hijos.length ? h('div', { c: 'caja' }, h('h2', {}, tr('Versión')), ...(f.masVersiones ? agrupaOrigenes(d.origenes) : [o]).map((x) => { const r = h('input', { type: 'radio', name: 'origen', checked: x.clave === f.origen }); r.onchange = () => { f.origen = x.clave; pintaFicha(); }; return h('label', { c: 'origen' }, r, h('span', {}, [x.repoNombre, conV(x.version), x.root === true ? 'root' : '', x.compatible === false ? tr('no compatible') : '', x.grupo && d.origenes.filter((y) => y.grupo === x.grupo).length > 1 ? tr('mismo archivo') : '', x.deFork ? 'fork' : ''].filter(Boolean).join(' · '))); }),
      ...(f.masVersiones ? hijos : []).map((y) => h('button', { c: 'enlace', ok: () => abre(y.id, true) }, [y.titulo, conV(y.version), 'Fork'].filter(Boolean).join(' · '))),
      h('button', { c: 'enlace', 'aria-expanded': String(!!f.masVersiones), ok: () => { f.masVersiones = !f.masVersiones; pintaFicha(); } }, f.masVersiones ? tr('Mostrar menos versiones') : tr('Mostrar más versiones') + ' (' + (d.origenes.length - 1 + hijos.length) + ')')) : h('p', { c: 'suave' }, tr('Se instala desde ') + o.repoNombre + (NIVEL[o.nivel] ? ' · ' + NIVEL[o.nivel] : '')),
    h('div', { c: 'caja' }, h('h2', {}, tr('Categoría')), elige),
    h('div', { c: 'botones' }, h('button', { ok: () => unaVez('n', async () => { const n = await api('GET', 'novedades?id=' + encodeURIComponent(d.id) + '&origen=' + encodeURIComponent(o.clave)); f.novedades = n; pintaFicha(); }) }, tr('Ver novedades'))),
    f.novedades ? h('div', { c: 'caja largo' }, f.novedades.aviso || '', ...(f.novedades.versiones || []).map((x) => h('p', {}, h('b', {}, conV(x.version)), '\n' + (tr(x.texto) || tr('Sin detalles.')) + '\n'))) : '');
}

// ---------- Arranque
function arranca() {
  if (!S.token) return pintaEntrada();
  S.sello = null; S.estado = null; monta(); pinta(); pintaConsejo(); sondea();
  api('POST', 'refrescar', { siHaceMas: 3600 }).catch(() => {});
}
document.addEventListener('visibilitychange', () => { if (!document.hidden && S.token) sondea(); });
function codigoDeLaDireccion() {
  const m = /^#v=([A-Za-z0-9_-]{8,64})$/.exec(location.hash); if (!m) return '';
  history.replaceState(null, '', '/'); return m[1]; // el código no se queda en el historial
}
const codigo = codigoDeLaDireccion();
addEventListener('hashchange', () => { const c = codigoDeLaDireccion(); if (c) vincula({ codigo: c }); });
if (codigo) vincula({ codigo }); else arranca();

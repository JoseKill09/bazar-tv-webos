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
  if (!r.ok) throw Object.assign(new Error(tr(d.error || '') || 'Error ' + r.status), { codigo: r.status });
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
  for (const x of ['#menu', '#tarea', '#hoja', '#dialogo']) $(x).hidden = true;
  $('#cab').replaceChildren();
  const pin = h('input', { c: 'pin', inputmode: 'numeric', autocomplete: 'one-time-code', maxlength: 6, placeholder: '······', 'aria-label': tr('PIN de 6 cifras') });
  const envia = () => (/^\d{6}$/.test(pin.value.trim()) ? vincula({ pin: pin.value.trim() }) : aviso(tr('El PIN tiene 6 cifras'), true));
  pin.onkeydown = (e) => { if (e.key === 'Enter') envia(); };
  $('#vista').replaceChildren(h('div', { c: 'entrar' }, h('img', { src: '/icono.png', alt: '' }), h('h2', {}, tr('Conectar con la tele')),
    h('p', { c: 'suave' }, tr('En la tele: Ajustes → Teléfono → Mostrar código. Escanea el QR o escribe aquí el PIN.')), error && h('p', { c: 'rojo' }, error), pin, h('button', { c: 'fuerte', ok: envia }, tr('Conectar'))));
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
    S.primera = false; const antes = S.estado; S.estado = e;
    if (S.cortada || !antes) { S.cortada = false; pinta(); }
    pintaTarea(); cabeza();
  } catch (e) { if (S.token) { if (!S.cortada) aviso(e.message, true); S.cortada = true; cabeza(); } }
  finally { mirando = false; }
  if (S.token) turno = setTimeout(sondea, (S.estado && (S.estado.tareas || []).some((t) => !t.fin)) || (S.estado && S.estado.cargando) ? 1200 : 5000);
}
const enCurso = () => ((S.estado && S.estado.tareas) || []).filter((t) => !t.fin);
function pintaTarea() {
  const l = enCurso(), t = l.find((x) => x.estado !== 'espera') || l[0], z = $('#tarea');
  z.hidden = !t; if (!t) return;
  const sePuede = t.tipo === 'instalar' && (t.estado === 'espera' || t.estado === 'descargando');
  z.replaceChildren(h('div', {}, h('div', {}, (ESTADOS[t.estado] || tr('Trabajando')) + ' · ' + t.titulo + (l.length > 1 ? tr(' (y {x} más)').replace('{x}', l.length - 1) : '')), h('progress', t.estado === 'descargando' ? { max: 100, value: t.pct } : {})),
    sePuede && h('button', { ok: () => unaVez('c', async () => { await api('POST', 'cancelar', { n: t.n }); sondea(); }) }, tr('Cancelar')));
}

// ---------- Acciones
const instala = (a, origen) => unaVez('i' + a.id, async () => {
  const datos = { id: a.id }; if (origen) datos.origen = origen;
  try { await api('POST', 'instalar', datos); }
  catch (e) {
    if (e.codigo !== 409) throw e;
    if (!await pregunta(tr('¿Instalar sin comprobar el archivo?'), tr('El repositorio de «') + a.titulo + tr('» no publica la huella, así que no se puede comprobar que sea el original. Instálala solo si te fías de su autor.'), tr('Instalar igualmente'))) return;
    await api('POST', 'instalar', Object.assign(datos, { sinHuella: true }));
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
  return h('div', { c: 'fila' }, icono(a), h('button', { c: 'que', ok: () => abre(a.id) }, h('strong', {}, a.titulo, a.nueva && h('span', { c: 'marca' }, tr('Nueva'))), h('span', {}, sub)), boton);
}
const botonDe = (a) => (a.actualiza ? h('button', { c: 'fuerte', ok: () => instala(a) }, tr('Actualizar')) : a.instalada ? h('button', { ok: () => orden('abrir', { id: a.id }, tr('Abriendo en la tele')) }, tr('Abrir')) : !a.root && a.compatible !== false ? h('button', { ok: () => instala(a) }, tr('Instalar')) : h('span', { c: 'suave' }, a.root ? 'Root' : tr('No compatible')));
const VISTAS = [['catalogo', tr('Catálogo')], ['actualizaciones', tr('Actualizar')], ['mias', tr('Mis apps')], ['ipk', 'IPK'], ['repos', tr('Repositorios')]];
const porActualizar = () => S.apps.filter((a) => a.actualiza).sort((a, b) => (a.id === 'tv.bazar.app') - (b.id === 'tv.bazar.app')); // la tienda, al final: al instalarse se cierra
function cabeza() {
  const sub = S.cortada ? tr('Sin conexión') : S.estado && S.estado.cargando ? tr('Actualizando…') : S.estado && S.estado.info && S.estado.info.modelName ? S.estado.info.modelName : '';
  const s = $('#cab small'); if (s && s.textContent !== sub) s.textContent = sub;
  const b = $('#menu').children[1], n = porActualizar().length; if (b) b.textContent = tr('Actualizar') + (n ? ' (' + n + ')' : '');
}
function ve(v) {
  S.vista = v; S.tope = 40; scrollTo(0, 0); monta(); pinta();
  if (v === 'repos') unaVez('r', async () => { S.repos = (await api('GET', 'repos')).repos; pinta(); });
  if (v === 'mias') unaVez('m', async () => { S.copia = await api('GET', 'copia'); pinta(); });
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
  $('#menu').hidden = false;
  $('#menu').replaceChildren(...VISTAS.map(([k, t]) => h('button', { c: S.vista === k ? 'puesto' : '', ok: () => ve(k) }, t)));
  const buscar = h('input', { type: 'search', placeholder: tr('Buscar apps'), 'aria-label': tr('Buscar apps'), value: S.texto });
  buscar.oninput = () => { S.texto = buscar.value; S.tope = 40; pinta(); };
  $('#cab').replaceChildren(h('h1', {}, h('img', { src: '/icono.png', alt: '' }), 'Bazar TV', h('small')), ...(S.vista === 'catalogo' ? [buscar, h('div', { c: 'chips' })] : []));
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
    const l = visibles.filter((a) => (S.cat === 'todas' || (S.cat === 'nuevas' ? a.nueva : a.cat === S.cat)) && pal.every((p) => a._todo.includes(p))).sort((a, b) => b.descargas - a.descargas || a.titulo.localeCompare(b.titulo, 'es'));
    v.replaceChildren(h('p', { c: 'suave' }, l.length + (l.length === 1 ? tr(' app') : tr(' apps'))), ...l.slice(0, S.tope).map((a) => fila(a, nombreCat(a.cat) + ' · ' + a.repo, botonDe(a))), l.length > S.tope ? h('div', { c: 'botones' }, h('button', { ok: () => { S.tope += 40; pinta(); } }, tr('Ver más'))) : '');
  } else if (S.vista === 'actualizaciones') {
    const l = porActualizar();
    v.replaceChildren(h('h2', {}, l.length ? l.length + (l.length === 1 ? tr(' actualización') : tr(' actualizaciones')) : tr('Todo al día')),
      h('div', { c: 'botones' }, l.length ? h('button', { c: 'fuerte', ok: () => unaVez('todo', async () => { let sin = 0; for (const a of l) { if (a.sinHuella) { sin++; continue; } try { await api('POST', 'instalar', { id: a.id }); } catch (e) { aviso(e.message, true); } } if (sin) aviso(sin + tr(' sin huella: actualízalas una a una'), true); sondea(); }) }, tr('Actualizar todo')) : '', h('button', { ok: () => orden('refrescar', {}, tr('Comprobando…')) }, tr('Comprobar ahora'))),
      ...l.map((a) => fila(a, conV(a.instalada) + ' → ' + conV(a.version), botonDe(a))));
  } else if (S.vista === 'mias') {
    const orden_ = (a, b) => (S.porTam ? (b.ocupa || 0) - (a.ocupa || 0) : 0) || String(a.titulo || a.id).localeCompare(String(b.titulo || b.id), LOCALE);
    const ins = S.apps.filter((a) => a.instalada && a.id !== 'tv.bazar.app').sort(orden_), faltan = (S.copia && S.copia.faltan) || [];
    v.replaceChildren(
      faltan.length ? h('div', { c: 'caja' }, h('p', {}, faltan.length + (faltan.length === 1 ? tr(' app de tu copia no está instalada') : tr(' apps de tu copia no están instaladas'))), h('p', { c: 'suave' }, faltan.slice(0, 8).map((x) => x.titulo).join(', ')), h('div', { c: 'botones' }, h('button', { c: 'fuerte', ok: () => unaVez('res', async () => { const r = await api('POST', 'restaurar'); aviso(r.puestas + tr(' en cola') + (r.omitidas.length ? ', ' + r.omitidas.length + tr(' se quedan fuera') : '')); S.copia = await api('GET', 'copia'); sondea(); }) }, tr('Restaurar')))) : '',
      h('h2', {}, tr('Instaladas') + ' (' + (ins.length + S.sueltas.length) + ')'),
      h('div', { c: 'botones' }, S.estado && S.estado.espacio ? h('span', { c: 'suave' }, tr('Quedan libres en la tele: ') + (tam(S.estado.espacio.libre) || '0 kB')) : '', h('button', { ok: () => { S.porTam = !S.porTam; pinta(); } }, S.porTam ? tr('Ordenar por nombre') : tr('Ordenar por tamaño'))),
      ...ins.map((a) => fila(a, [conV(a.instalada), a.ocupa ? tam(a.ocupa) : '', a.fijada ? tr('fijada') : ''].filter(Boolean).join(' · '), botonDe(a))),
      ...[...S.sueltas].sort(orden_).map((a) => h('div', { c: 'fila' }, icono(a), h('div', { c: 'que' }, h('strong', {}, a.titulo), h('span', {}, [conV(a.version), a.ocupa ? tam(a.ocupa) : '', tr('fuera del catálogo')].filter(Boolean).join(' · '))), h('button', { ok: () => orden('abrir', { id: a.id }, tr('Abriendo en la tele')) }, tr('Abrir')), h('button', { c: 'rojo', ok: () => quita(a) }, tr('Desinstalar')))));
  } else pintaRepos(v);
}

// ---------- Ficha
function abre(id) { S.ficha = { id, origen: '' }; history.pushState({ ficha: id }, ''); $('#hoja').hidden = false; $('#hoja').scrollTop = 0; pintaFicha(); cargaFicha(); }
function cierra() { S.ficha = null; $('#hoja').hidden = true; $('#hoja').replaceChildren(); }
addEventListener('popstate', cierra);
async function cargaFicha() {
  const f = S.ficha; if (!f) return;
  try { const d = await api('GET', 'app?id=' + encodeURIComponent(f.id)); if (S.ficha !== f) return; f.datos = d; if (!d.origenes.some((o) => o.clave === f.origen)) f.origen = d.elegido; pintaFicha(); }
  catch (e) { if (S.ficha === f) aviso(e.message, true); }
}
function pintaFicha() {
  const f = S.ficha; if (!f) return;
  const d = f.datos, a = d || S.apps.find((x) => x.id === f.id), z = $('#hoja'), volver = h('div', {}, h('button', { ok: () => history.back() }, tr('← Volver')));
  if (!a) return z.replaceChildren(volver, h('p', {}, tr('Esta app ya no está en el catálogo')));
  if (!d) return z.replaceChildren(volver, h('p', { c: 'suave' }, tr('Cargando…')));
  const o = d.origenes.find((x) => x.clave === f.origen) || d.origenes[0];
  const motivo = o.root === true ? tr('Requiere root, y tu tele no lo tiene.') : o.compatible === false ? tr('No es compatible con tu tele.') : '';
  const otro = o.clave !== d.elegido, texto = String(d.larga || d.resumen || '').trim();
  const elige = h('select', { 'aria-label': tr('Categoría') }, ...Object.entries(CATS).map(([k, t]) => h('option', { value: k, selected: k === d.cat }, t)));
  elige.onchange = () => orden('categoria', { id: d.id, cat: elige.value }, tr('Categoría guardada'));
  const capturas = (d.capturas || []).filter((u) => /^(https:\/\/|data:image\/)/i.test(u));
  z.replaceChildren(volver, h('div', { c: 'cab-app' }, icono(d), h('div', {}, h('h2', {}, d.titulo), h('p', { c: 'suave' }, [nombreCat(d.cat), conV(o.version), tam(o.tam)].filter(Boolean).join(' · ')), d.instalada && h('p', { c: 'verde' }, tr('Tienes la ') + conV(d.instalada)))),
    motivo ? h('p', { c: 'ambar' }, motivo) : !o.verificable ? h('p', { c: 'ambar' }, tr('Sin huella: se te pedirá confirmación.')) : '',
    d.noCabe && d.noCabe.clave === o.clave ? h('p', { c: 'ambar' }, tr(d.noCabe.ocupa ? 'No cabe en la tele: instalada ocupa {x} y quedan {y}.' : 'No cabe en la tele: la descarga pesa {x} y quedan {y}.').replace('{x}', tam(d.noCabe.ocupa || d.noCabe.descarga)).replace('{y}', tam(d.noCabe.libre) || '0 kB')) : '',
    h('div', { c: 'botones' },
      (!d.instalada || d.actualiza || otro) && h('button', { c: 'fuerte', disabled: !!motivo, ok: () => instala(d, o.clave) }, !d.instalada ? tr('Instalar') : otro ? tr('Instalar la ') + conV(o.version) : tr('Actualizar')),
      d.instalada && d.id !== 'tv.bazar.app' && h('button', { ok: () => orden('abrir', { id: d.id }, tr('Abriendo en la tele')) }, tr('Abrir en la tele')),
      d.instalada && d.id !== 'tv.bazar.app' && h('button', { c: 'rojo', ok: () => quita(d) }, tr('Desinstalar'))),
    h('div', { c: 'botones' },
      d.anterior && d.instalada && h('button', { ok: async () => { if (await pregunta(tr('¿Volver a la ') + conV(d.anterior.version) + '?', tr('Quedará fijada. Algunas apps pueden perder sus ajustes al volver atrás.'), tr('Volver'))) orden('volver', { id: d.id }, tr('En cola en la tele')); } }, tr('Volver a la ') + conV(d.anterior.version)),
      d.instalada && h('button', { ok: () => orden('marca', { id: d.id, fijada: !d.fijada }) }, d.fijada ? tr('Volver a actualizar') : tr('No actualizar')),
      h('button', { ok: () => orden('marca', { id: d.id, oculta: !d.oculta }) }, d.oculta ? tr('Mostrar en el catálogo') : tr('Ocultar'))),
    capturas.length ? h('div', { c: 'capturas' }, ...capturas.map((u) => h('img', { src: u, alt: '', loading: 'lazy', referrerpolicy: 'no-referrer' }))) : '',
    h('div', { c: 'caja largo' }, texto || tr('El repositorio no incluye una descripción.')),
    d.origenes.length > 1 ? h('div', { c: 'caja' }, h('h2', {}, tr('De dónde instalarla')), ...d.origenes.map((x) => { const r = h('input', { type: 'radio', name: 'origen', checked: x.clave === f.origen }); r.onchange = () => { f.origen = x.clave; pintaFicha(); }; return h('label', { c: 'origen' }, r, h('span', {}, [x.repoNombre, conV(x.version), x.root === true ? 'root' : '', x.compatible === false ? tr('no compatible') : ''].filter(Boolean).join(' · '))); })) : h('p', { c: 'suave' }, tr('Repositorio: ') + o.repoNombre),
    h('div', { c: 'caja' }, h('h2', {}, tr('Categoría')), elige),
    h('div', { c: 'botones' }, h('button', { ok: () => unaVez('n', async () => { const n = await api('GET', 'novedades?id=' + encodeURIComponent(d.id) + '&origen=' + encodeURIComponent(o.clave)); f.novedades = n; pintaFicha(); }) }, tr('Ver novedades'))),
    f.novedades ? h('div', { c: 'caja largo' }, f.novedades.aviso || '', ...(f.novedades.versiones || []).map((x) => h('p', {}, h('b', {}, conV(x.version)), '\n' + (tr(x.texto) || tr('Sin detalles.')) + '\n'))) : '');
}

// ---------- Arranque
function arranca() {
  if (!S.token) return pintaEntrada();
  S.sello = null; S.estado = null; monta(); pinta(); sondea();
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

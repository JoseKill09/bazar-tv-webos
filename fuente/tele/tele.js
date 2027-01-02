'use strict';
// Pantallas de Bazar TV.
const S = { apps: [], mapa: new Map(), sueltas: [], estado: null, repos: null, sello: null, listo: false, error: '', cortada: false, seccion: 'inicio', ficha: null, intacta: true, refrescando: false, refN: 0,
  pila: [], ajuste: 'repos', movil: null, cat: 'todas', filtro: { compat: false, inst: false }, orden: 'popular', texto: '', sinHuella: new Set(), nov: new Map(), abierta: '', nivelRepo: 'todos', anadido: '', hero: 0, filas: 1, subiendo: false };
const YO = 'tv.bazar.app';
const SECCIONES = [['buscar', tr('Buscar'), 'lupa'], ['inicio', tr('Inicio'), 'casa'], ['catalogo', tr('Catálogo'), 'rejilla'], ['actualizaciones', tr('Actualizaciones'), 'subir'], ['mias', tr('Mis apps'), 'bolsa'], ['ajustes', tr('Ajustes'), 'ajustes']];

// ---------- Datos derivados
const titulo = (a) => String(a.titulo || a.id || tr('App sin nombre'));
// Comparar textos es carísimo en la tele (230 ms por repintado con 700 apps): se hace una vez al recibir el catálogo y luego se comparan los puestos (_n y _f).
const COTEJO = new Intl.Collator('es', { sensitivity: 'base', numeric: true });
const porNombre = (a, b) => (a._n >= 0 && b._n >= 0 ? a._n - b._n : COTEJO.compare(titulo(a), titulo(b)));
const sinMant = (a) => !!a.archivada || (a.actividad > 0 && Date.now() - a.actividad > 730 * 864e5);
const esFork = (a) => !!(a.matriz || a.matrizUrl);
const porFama = (a, b) => (a._f >= 0 && b._f >= 0 ? a._f - b._f : sinMant(a) - sinMant(b) || (b.descargas || 0) - (a.descargas || 0) || porNombre(a, b));
const vale = (a) => !a.root && a.compatible !== false; // filtro «Compatibles sin root»
const instalable = (a) => a.compatible !== false; // el root ya no impide instalar
const aLaVista = () => S.apps.filter((a) => a.id !== YO && !a.oculta); // lo ocultado sigue en Mis apps y Actualizaciones
const instaladas = () => S.apps.filter((a) => a.instalada && a.id !== YO).sort(porNombre);
const conNueva = (a) => !!a.instalada && !!(a.actualiza || a.otraVersion); // «otraVersion»: viene de otro repositorio y se pregunta antes
const porActualizar = () => S.apps.filter(conNueva).sort((a, b) => (b.id === YO) - (a.id === YO) || porNombre(a, b)); // la tienda, la primera
const enCurso = () => ((S.estado && S.estado.tareas) || []).filter((t) => !t.fin);
const tareaDe = (id) => enCurso().find((t) => t.id === id);
function categorias() {
  const n = new Map(); for (const a of aLaVista()) n.set(a.cat, (n.get(a.cat) || 0) + 1);
  return [...n].sort((a, b) => (a[0] === 'otras') - (b[0] === 'otras') || b[1] - a[1] || nombreCat(a[0]).localeCompare(nombreCat(b[0])));
}
// Con texto: primero el orden por relevancia (nombre exacto, empieza por, errata de una letra, popularidad…; comun/relevancia.js) y, detrás, lo que solo encaja con el criterio de siempre
// (repositorio, id, categoría traducida). Sin relevancia.js cargado, queda solo el criterio de siempre. El coste por pulsación se mide en tests/ui (700 apps).
function buscaApps(visibles, punt) {
  const viejo = (l) => l.map((a) => [a, punt(a)]).filter((x) => x[1]).sort((a, b) => b[1] - a[1] || porFama(a[0], b[0])).map((x) => x[0]);
  if (typeof Relevancia === 'undefined') return viejo(visibles);
  let r; try { r = Relevancia.ordena(visibles, S.texto, !!(S.estado && S.estado.conRoot), Date.now()); } catch (e) { return viejo(visibles); }
  const en = new Set(r); return r.concat(viejo(visibles.filter((a) => !en.has(a))));
}
const ESTADOS = { espera: tr('En cola'), descargando: tr('Descargando'), comprobando: tr('Comprobando el archivo'), instalando: tr('Instalando'), quitando: tr('Desinstalando') };
const textoTarea = (t) => (Object.prototype.hasOwnProperty.call(ESTADOS, t.estado) ? ESTADOS[t.estado] : tr('Trabajando'));
const seCancela = (t) => t.tipo === 'instalar' && (t.estado === 'espera' || t.estado === 'descargando');
const pct = (t) => Math.max(0, Math.min(100, Math.round(Number(t.pct) || 0)));

// ---------- Piezas
function boton(texto, k, ok, { i, c, primero, motivo, etiqueta } = {}) {
  return h('div', { c: 'boton ' + (c || ''), k, 'data-primero': primero, 'aria-disabled': motivo ? 'true' : null, 'aria-label': etiqueta, ok: motivo ? () => aviso(motivo, 'info') : ok }, i && ico(i), texto && h('span', {}, texto));
}
function chip(texto, n, k, ok, puesto, i) {
  return h('div', { c: 'chip' + (puesto ? ' puesto' : ''), k, ok, 'aria-pressed': puesto === undefined ? null : String(!!puesto) }, i && ico(i), h('span', {}, texto), n !== null && n !== undefined && h('small', {}, num(n)));
}
function marca(a) {
  if (conNueva(a)) return h('b', { c: 'marca sube' }, tr('Actualizar'));
  if (a.instalada) return h('b', { c: 'marca esta' }, ico('bien'), tr('Instalada'));
  if (a.compatible === false) return h('b', { c: 'marca nova' }, tr('No compatible'));
  return null;
}
function tarjeta(a, pref) {
  return { k: a.id, f: [a.titulo, a.icono, a.cat, a.repo, a.version, a.instalada, conNueva(a), a.root, a.compatible, a.fijada, a.archivada, a.actividad, a.matriz, a.matrizUrl].join('|'), crear: () =>
    h('div', { c: 'tarjeta' + (instalable(a) || a.instalada ? '' : ' apagada'), k: pref + a.id, ok: () => abreFicha(a.id), 'aria-label': titulo(a) },
      h('div', { c: 'cuadro' }, icono(a), a.root && h('b', { c: 'marca root' }, ico('candado'), 'Root'), marca(a)), h('strong', {}, titulo(a)), h('em', {}, nombreCat(a.cat) + (a.repo ? ' · ' + a.repo : '') + (esFork(a) ? ' · ' + tr('Fork') : ''), sinMant(a) && h('span', { c: 'sinmant' }, ' · ' + tr('Sin mantenimiento')))) };
}
const cabecera = (texto, n, ...mas) => h('div', { c: 'titular' }, h('h2', {}, texto), n !== null && n !== undefined && h('small', {}, typeof n === 'number' ? num(n) : n), h('i', { c: 'aire' }), ...mas);

const TOPE_FILA = 18, DE_ENTRADA = 10; // en pantalla caben 8: el resto de la fila se crea al empezar a recorrerla (la mitad de nodos en Inicio)
const largas = new Set(); // filas ya recorridas: si se rehacen, siguen enteras
function carrusel(k, texto, apps, verTodas) {
  const lista = apps.slice(0, TOPE_FILA);
  return { k: 'fila-' + k, f: texto + '|' + apps.length, crear: () => {
    const pista = h('div', { c: 'pista', 'data-sx': true, 'data-zona': true, 'data-masivo': true });
    const crece = () => { if (!largas.has(k)) { largas.add(k); if (pista._pinta) pista._pinta(); } };
    pista._mas = (e) => { if ([...pista.children].indexOf(e) >= DE_ENTRADA - 6) crece(); };
    pista.addEventListener('scroll', crece, { passive: true });
    const mueve = (s) => () => { crece(); mueveFila(s); }, mueveFila = (s) => Foco.lleva(pista, 'x', pista.scrollLeft + s * (pista.clientWidth - 260));
    const flecha = (i, s) => { const e = h('span', { c: 'flecha', 'data-raton': true, 'aria-hidden': 'true' }, ico(i)); e._raton = mueve(s); return e; };
    const e = h('section', { c: 'fila', 'data-bloque': true }, cabecera(texto, apps.length, ...(apps.length > 8 ? [flecha('izquierda', -1), flecha('derecha', 1)] : [])), pista);
    e._pista = pista; return e;
  }, tras: (e) => {
    const piezas = lista.map((a) => tarjeta(a, k + ':'));
    if (apps.length > TOPE_FILA) piezas.push({ k: '_todas', f: String(apps.length), crear: () => h('div', { c: 'tarjeta mas', k: k + ':_todas', ok: verTodas }, h('div', { c: 'cuadro' }, h('div', { c: 'icono' }, ico('flecha'))), h('strong', {}, tr('Ver todas')), h('em', {}, cuantas(apps.length, tr('app'), tr('apps')))) });
    e._pista._pinta = () => reconcilia(e._pista, largas.has(k) ? piezas : piezas.slice(0, DE_ENTRADA)); e._pista._pinta();
  } };
}
// Rejilla por tandas: solo crea las tarjetas a las que se va llegando.
const TANDA = 48;
function rejilla(k, apps, sello) {
  return { k: 'rejilla-' + k, f: 'r', crear: () => {
    const g = h('div', { c: 'rejilla', 'data-masivo': true, 'data-zona': true });
    g._pinta = () => reconcilia(g, g._apps.slice(0, g._n).map((a) => tarjeta(a, k + ':')));
    g._crece = () => { if (g._n < g._apps.length) { g._n += TANDA; g._pinta(); } };
    g._mas = (e) => { if ([...g.children].indexOf(e) >= g._n - 24) g._crece(); };
    return g;
  }, tras: (g) => { g._apps = apps; if (g._sello !== sello || !g._n) { g._sello = sello; g._n = TANDA; } g._pinta(); } };
}
function vacio(i, t, texto, ...botones) {
  return { k: 'vacio', f: t + '|' + texto + '|' + botones.length, crear: () => h('div', { c: 'vacio' }, h('div', { c: 'dibujo' }, ico(i)), h('h2', {}, t), h('p', {}, texto), h('div', { c: 'botones' }, botones)) };
}
const esqueleto = (texto) => ({ k: 'esqueleto', f: texto, crear: () => h('div', { c: 'esqueleto' }, h('div', { c: 'hueso grande' }, h('div', { c: 'girando' }), h('p', {}, texto)), h('div', { c: 'huesos bajos' }, ...Array.from({ length: 7 }, () => h('div', { c: 'hueso' }))), h('div', { c: 'huesos' }, ...Array.from({ length: 8 }, () => h('div', { c: 'hueso' })))) });
// Estados comunes a las pantallas que necesitan el catálogo. null = hay catálogo.
function sinCatalogo() {
  if (!S.listo) return S.error ? vacio('nube', tr('La tienda no responde'), tr(S.error) + '. ' + tr('Se seguirá intentando sola cada pocos segundos.'), boton(tr('Reintentar ahora'), 'reintentar', () => { S.error = ''; pinta(); sondea(); }, { i: 'girar', c: 'fuerte', primero: true })) : esqueleto(tr('Preparando la tienda…'));
  if (S.apps.length) return null;
  if (S.estado.cargando) return esqueleto(tr('Descargando el catálogo de los repositorios…'));
  return vacio('nube', tr('No hay apps que enseñar'), tr('No se pudo leer ningún repositorio, o están todos apagados. Comprueba que la tele tiene internet y vuelve a intentarlo.'),
    boton(tr('Reintentar'), 'reintentar', refresca, { i: 'girar', c: 'fuerte', primero: true }), boton(tr('Ver repositorios'), 'ver-repos', () => { S.ajuste = 'repos'; ve('ajustes'); }, { i: 'repo' }));
}

// ---------- Navegación entre pantallas
const pantallas = {};
function creaPantalla(id) {
  const p = h('section', { c: 'pantalla', id: 'p-' + id, 'data-zona': true, 'data-sy': id === 'ficha' || id === 'ajustes' ? null : true });
  p.addEventListener('scroll', () => { const g = $('.rejilla', p); if (g && p.scrollTop + p.clientHeight > p.scrollHeight - 900) g._crece(); }, { passive: true });
  $('#contenido').append(p); pantallas[id] = p;
}
const visible = () => (S.ficha ? 'ficha' : S.seccion);
function muestraPantalla() { Extra.ambiente(); for (const [id, p] of Object.entries(pantallas)) p.classList.toggle('activa', id === visible()); }
function ve(seccion, conFoco) {
  const cambia = S.seccion !== seccion || S.ficha; S.ficha = null; S.pila = []; S.seccion = seccion;
  if (cambia) { muestraPantalla(); pinta(); }
  if (seccion === 'ajustes') veAjuste(S.ajuste);
  if (seccion === 'actualizaciones' && cambia && S.listo) comprueba();
  if (conFoco !== false) Foco.recupera();
}
function abreFicha(id, apila, resto) {
  if (!S.mapa.has(id)) return aviso(tr('Esta app ya no está en el catálogo'), 'mal');
  S.pila = resto || (apila && S.ficha ? S.pila.concat(S.ficha.id) : []);
  S.ficha = { id, datos: null, error: '', origen: '', ver: 'desc' };
  pantallas.ficha.replaceChildren(); pantallas.ficha._ultimo = null;
  muestraPantalla(); pinta(); Foco.recupera(); cargaFicha();
}
function atras() {
  const c = Foco.capa();
  if (c) return c._cierra();
  if (S.ficha && S.pila.length) { const r = S.pila.slice(), id = r.pop(); if (S.mapa.has(id)) return abreFicha(id, false, r); }
  if (S.ficha) { S.ficha = null; muestraPantalla(); pinta(); return Foco.recupera(); }
  if (S.seccion !== 'inicio') return ve('inicio');
  const P = window.PalmSystem || window.webOSSystem;
  if (P && P.platformBack) P.platformBack();
}

// ---------- Barra y pie
function pintaBarra() {
  const b = $('#barra'), n = porActualizar().length;
  if (!b.firstChild) {
    b.append(h('div', { c: 'marca-tv' }, logo(), h('strong', {}, 'Bazar TV'), h('div', { c: 'cuentas' }, h('span'), h('span'))), h('i', { c: 'raya' }));
    for (const [id, t, i] of SECCIONES) {
      if (id === 'ajustes') b.append(h('div', { c: 'hueco-tarea' }), h('i', { c: 'raya' }));
      b.append(h('div', { c: 'pestana', k: 'tab-' + id, ok: () => entra(id), 'data-id': id }, ico(i), h('span', {}, t), id === 'actualizaciones' && h('b', { c: 'globo' })));
    }
  }
  const c = $$('.cuentas span', b), inst = instaladas().length + S.sueltas.filter((x) => x.id !== YO).length;
  c[0].textContent = S.listo ? cuantas(S.apps.length, tr('app'), tr('apps')) : ''; c[1].textContent = S.listo ? cuantas(inst, tr('instalada'), tr('instaladas')) : '';
  for (const p of $$('.pestana', b)) p.classList.toggle('activa', p.dataset.id === S.seccion);
  const g = $('.globo', b); g.textContent = n || ''; g.hidden = !n;
  // Tarea en curso, a la vista desde cualquier pantalla
  const ts = enCurso(), t = ts.find((x) => x.estado !== 'espera') || ts[0], cola = t ? ts.length - 1 : 0, zona = $('.hueco-tarea', b);
  reconcilia(zona, t ? [{ k: 'tarea', f: 't', crear: () => h('div', { c: 'tarea', k: 'tarea', ok: () => { const x = enCurso()[0]; if (x && S.mapa.has(x.id)) abreFicha(x.id); else ve('actualizaciones'); } }, svg({ viewBox: '0 0 44 44', class: 'aro' }, ['circle', { cx: 22, cy: 22, r: 18 }], ['circle', { cx: 22, cy: 22, r: 18, pathLength: 100, class: 'lleno' }]), h('div', {}, h('strong'), h('em'))),
    tras: (x) => { const sinPct = t.estado !== 'descargando'; x.classList.toggle('vueltas', sinPct); $('.lleno', x).style.strokeDasharray = (sinPct ? 25 : pct(t)) + ' 100'; $('strong', x).textContent = t.titulo || t.id; $('em', x).textContent = textoTarea(t) + (sinPct ? '' : ' · ' + pct(t) + ' %') + (cola ? ' ' + tr('(y {x} más)').replace('{x}', cola) : ''); } }]
    : []);
}
function entra(id) {
  ve(id);
  if (id === 'buscar' && !S.texto && !sinCatalogo()) { const c = $('.campo', pantallas.buscar); if (c) { Foco.enfoca(c); c._ok(); } }
}
function pintaPie() {
  const p = $('#pie'), a = document.activeElement, e = Foco.actual(), c = Foco.capa();
  let est = tr('Conectando…'), clase = 'gris';
  if (S.cortada || S.error) { est = tr('Sin conexión con el servicio. Reintentando…'); clase = 'rojo'; }
  else if (S.listo && !S.deCopia) { est = S.estado.cargando ? tr('Actualizando el catálogo…') : tr('Catálogo actualizado ') + hace(S.estado.ultima); clase = 'verde'; }
  const pistas = [];
  if (a && a.tagName === 'INPUT') pistas.push(['OK', tr('Aceptar')], ['↓', tr('Salir del campo')]);
  else if (c && c._visor) pistas.push(['◀ ▶', tr('Cambiar')]);
  else if (e) pistas.push(e._desplaza ? ['▲ ▼', tr('Leer')] : ['OK', e.dataset.texto !== undefined ? tr('Escribir') : e.classList.contains('chip') || e.classList.contains('origen') ? tr('Elegir') : e.classList.contains('tarjeta') || e.classList.contains('quien') ? tr('Ver ficha') : tr('Aceptar')]);
  pistas.push([tr('Atrás'), c ? tr('Cerrar') : S.ficha ? tr('Volver') : S.seccion === 'inicio' ? tr('Salir') : tr('Ir a Inicio')]);
  const nombre = S.ficha ? tr('Ficha') : SECCIONES.find((x) => x[0] === S.seccion)[1], f = [est, clase, nombre, pistas.join()].join('|');
  if (p._f === f) return; p._f = f;
  p.replaceChildren(h('i', { c: 'punto ' + clase }), h('strong', {}, nombre), h('span', {}, est), h('i', { c: 'aire' }), ...pistas.map(([t, x]) => h('span', { c: 'pista-tecla' }, h('kbd', {}, t), x)));
}

// ---------- Inicio
const destacadas = () => { const l = aLaVista().filter(vale).sort(porFama), con = l.filter((a) => a.captura); return (con.length >= 4 ? con : con.concat(l.filter((a) => !a.captura))).slice(0, 7); };
function portada() {
  const l = destacadas();
  return { k: 'portada', f: l.map((a) => a.id).join(), crear: () => {
    S.hero = 0;
    const e = h('section', { c: 'portada', 'data-bloque': true, 'data-zona': true }, h('div', { c: 'fondo' }), h('div', { c: 'velo' }), h('div', { c: 'lado' }), h('div', { c: 'texto' }, h('small'), h('h1'), h('p', { c: 'meta' }), h('p', { c: 'frase' }),
      h('div', { c: 'botones' }, boton(tr('Ver ficha'), 'hero-ver', () => abreFicha(e._app.id), { i: 'flecha', c: 'fuerte', primero: true }), boton('', 'hero-ant', () => gira(-1), { i: 'izquierda', c: 'solo', etiqueta: tr('Destacada anterior') }), boton('', 'hero-sig', () => gira(1), { i: 'derecha', c: 'solo', etiqueta: tr('Destacada siguiente') }))),
      h('div', { c: 'puntos' }, ...l.map(() => h('i'))));
    return e;
  }, tras: (e) => ponPortada(e, l) };
}
function fondoDe(a) {
  const f = tinte(h('div', { c: 'capa-fondo' }), a.id), u = urlImagen(a.captura);
  if (u) f.append(imagen(u, () => f.classList.add('con'), null, true));
  return f;
}
function ponPortada(e, l) {
  const a = l[S.hero % l.length]; if (!a) return;
  const f = JSON.stringify([a.id, a.titulo, a.resumen, a.captura, a.icono, a.version, a.instalada]);
  if (e._pone === f) return; e._pone = f; e._app = a;
  const fondo = $('.fondo', e), nuevo = fondoDe(a); fondo.append(nuevo);
  requestAnimationFrame(() => requestAnimationFrame(() => nuevo.classList.add('dentro')));
  while (fondo.children.length > 2) fondo.firstChild.remove();
  setTimeout(() => { while (fondo.children.length > 1 && fondo.lastChild === nuevo) fondo.firstChild.remove(); }, 900);
  $('.lado', e).replaceChildren(icono(a, 'gigante'));
  $('small', e).textContent = tr('Destacada · ') + nombreCat(a.cat); $('h1', e).textContent = titulo(a);
  $('.meta', e).textContent = [a.repo, conV(a.version), a.descargas ? cuantas(a.descargas, tr('descarga'), tr('descargas')) : '', a.instalada ? tr('Instalada') : ''].filter(Boolean).join(' · ');
  $('.frase', e).textContent = a.resumen || tr('El repositorio no incluye una descripción corta.');
  $$('.puntos i', e).forEach((p, i) => p.classList.toggle('si', i === S.hero % l.length));
  if (visible() === 'inicio') Extra.ambiente(Foco.actual());
}
function gira(s) { const e = $('.portada'), l = destacadas(); if (!e || !l.length) return; S.hero = (S.hero + s + l.length) % l.length; ponPortada(e, l); }
setInterval(() => {
  const p = $('.portada');
  if (p && visible() === 'inicio' && !document.hidden && !Foco.capa() && !Foco.lento.matches && !p.contains(document.activeElement) && !p.matches(':hover')) gira(1);
}, 8000);

function avisoViejo() {
  const e = S.estado; if (!e || !e.catalogoViejo || !S.apps.length) return null;
  const f = e.catalogoDe ? new Date(e.catalogoDe).toLocaleDateString(LOCALE) : '—';
  return { k: 'viejo', f: f, crear: () => h('div', { c: 'viejo', 'data-zona': true, 'data-bloque': true, role: 'note' }, ico('aviso'), h('span', {}, tr('Catálogo guardado el ' + f + '. Puede no estar al día.')), boton(tr('Reintentar'), 'reintentar-viejo', refresca, { i: 'girar' })) };
}
// Al abrir, Inicio enseña primero lo que cabe en pantalla; las demás filas se añaden de tres en tres entre fotogramas.
let creciendo = false;
function masFilas() {
  if (creciendo) return; creciendo = true;
  const sigue = () => { creciendo = false; S.filas = visible() === 'inicio' ? S.filas + 3 : Infinity; pinta(); };
  if (document.hidden) setTimeout(sigue, 50); else requestAnimationFrame(() => setTimeout(sigue, 0));
}
const conViejo = (id, l) => { const a = ['inicio', 'catalogo', 'buscar'].includes(id) && l.length && l[0].k !== 'espera' ? avisoViejo() : null; return a ? [a].concat(l) : l; };
const piezas = {
  inicio() {
    const v = sinCatalogo(); if (v) return [v];
    const cats = categorias(), act = porActualizar(), fama = aLaVista().sort(porFama), p = [], nuevas = fama.filter((a) => a.nueva);
    if (destacadas().length) p.push(portada());
    p.push({ k: 'chips', f: JSON.stringify([cats, fama.length]), crear: () => h('div', { c: 'chips', 'data-sx': true, 'data-zona': true, 'data-bloque': true }, chip(tr('Todas'), fama.length, 'cat:todas', () => veCatalogo('todas'), undefined, 'rejilla'), ...cats.map(([c, n]) => chip(nombreCat(c), n, 'cat:' + c, () => veCatalogo(c)))) });
    if (nuevas.length) p.push(carrusel('nuevas', tr('Nuevo desde tu última visita'), nuevas, () => veCatalogo('todas')));
    p.push(carrusel('pop', tr('Más populares'), fama, () => veCatalogo('todas')));
    if (act.length) p.push(carrusel('act', tr('Actualizaciones'), act, () => ve('actualizaciones')));
    if (S.filas < cats.length) masFilas();
    for (const [c, n] of cats.slice(0, S.filas)) p.push(carrusel('c-' + c, nombreCat(c), fama.filter((a) => a.cat === c), () => veCatalogo(c)));
    return p;
  },
  catalogo() {
    const v = sinCatalogo(); if (v) return [v];
    const f = S.filtro, base = aLaVista().filter((a) => (!f.compat || vale(a)) && (!f.inst || a.instalada)), l = base.filter((a) => S.cat === 'todas' || a.cat === S.cat).sort(S.orden === 'nombre' ? porNombre : porFama);
    const n = (c) => base.filter((a) => a.cat === c).length, sello = [S.cat, f.compat, f.inst, S.orden].join();
    const pon = (g) => () => { g(); pinta(); };
    const p = [
      { k: 'cab', f: [l.length, S.cat, f.compat, f.inst, S.orden].join(), crear: () => h('div', { c: 'filtros', 'data-zona': true, 'data-bloque': true }, h('h1', {}, S.cat === 'todas' ? tr('Catálogo') : nombreCat(S.cat)), h('small', {}, cuantas(l.length, tr('app'), tr('apps'))), h('i', { c: 'aire' }),
        chip(tr('Compatibles sin root'), null, 'f-compat', pon(() => { f.compat = !f.compat; }), f.compat, f.compat ? 'bien' : 'escudo'), chip(tr('Instaladas'), null, 'f-inst', pon(() => { f.inst = !f.inst; }), f.inst, f.inst ? 'bien' : 'bajar'), h('i', { c: 'raya' }), h('small', {}, tr('Orden')),
        chip(tr('Popularidad'), null, 'o-pop', pon(() => { S.orden = 'popular'; }), S.orden === 'popular'), chip(tr('Nombre'), null, 'o-nom', pon(() => { S.orden = 'nombre'; }), S.orden === 'nombre'), h('i', { c: 'raya' }), boton(tr('Actualizar catálogo'), 'refrescar-cat', refresca, { i: 'girar' })), tras: () => ocupaRefresco() },
      { k: 'chips', f: JSON.stringify([categorias().map(([c]) => [c, n(c)]), S.cat]), crear: () => h('div', { c: 'chips', 'data-sx': true, 'data-zona': true, 'data-bloque': true }, chip(tr('Todas'), base.length, 'cat:todas', pon(() => { S.cat = 'todas'; }), S.cat === 'todas'), ...categorias().map(([c]) => chip(nombreCat(c), n(c), 'cat:' + c, pon(() => { S.cat = c; }), S.cat === c))) }
    ];
    p.push(l.length ? rejilla('cat', l, sello) : vacio('lupa', tr('Nada con estos filtros'), tr('Prueba con otra categoría o quita algún filtro.'), boton(tr('Quitar filtros'), 'sin-filtros', pon(() => { S.cat = 'todas'; f.compat = f.inst = false; }), { i: 'mal', c: 'fuerte' })));
    return p;
  },
  buscar() {
    const v = sinCatalogo(); if (v) return [v];
    const q = plano(S.texto).trim(), pal = q.split(/\s+/).filter(Boolean);
    const punt = (a) => { const t = a._t; return !pal.every((x) => a._todo.includes(x)) ? 0 : t.startsWith(q) ? 4 : t.includes(q) ? 3 : pal.every((x) => t.includes(x)) ? 2 : 1; };
    const l = q ? buscaApps(S.apps.filter((a) => !a.oculta), punt) : aLaVista().sort(porFama).slice(0, 48);
    const p = [{ k: 'campo', f: 'c', crear: () => h('div', { c: 'busqueda', 'data-bloque': true, 'data-zona': true }, ponCampo(), boton(tr('Borrar'), 'borrar', () => { S.texto = ''; $('.busqueda input').value = ''; pinta(); Foco.enfoca($('.busqueda .campo')); }, { i: 'mal' })), tras: (e) => { $('.boton', e).hidden = !S.texto; } }];
    p.push({ k: 'cuenta', f: q + '|' + l.length, crear: () => (q ? cabecera(tr('Resultados'), l.length) : cabecera(tr('Ideas para empezar'), tr('Las más populares del catálogo'))) });
    p.push(l.length ? rejilla('bus', l, q) : vacio('lupa', tr('Sin resultados'), tr('Ninguna app coincide con «') + S.texto.trim().slice(0, 60) + tr('». Prueba con menos letras o con el nombre en inglés.')));
    return p;
  },
  mias() {
    const v = !S.listo && sinCatalogo(); if (v) return [v];
    const orden = S.porTam ? (a, b) => (b.ocupa || 0) - (a.ocupa || 0) || porNombre(a, b) : porNombre;
    const act = porActualizar(), ins = instaladas().sort(orden), su = S.sueltas.filter((a) => a.id !== YO).sort(orden), p = [];
    const libre = S.estado && S.estado.espacio && tam(S.estado.espacio.libre);
    if (!act.length && !ins.length && !su.length) return [vacio('bolsa', tr('Aún no has instalado nada'), tr('Lo que instales desde Bazar TV aparecerá aquí, con sus actualizaciones.'), boton(tr('Explorar el catálogo'), 'explorar', () => veCatalogo('todas'), { i: 'rejilla', c: 'fuerte', primero: true }))];
    if (act.length) p.push({ k: 'hay', f: String(act.length), crear: () => h('div', { c: 'al-dia', k: 'hay', ok: () => ve('actualizaciones') }, ico('subir'), h('span', {}, cuantas(act.length, tr('actualización pendiente'), tr('actualizaciones pendientes'))), h('i', { c: 'aire' }), h('span', {}, tr('Ver')), ico('derecha')) });
    if (ins.length || su.length) p.push({ k: 'cab-orden', f: [libre, !!S.porTam].join('|'), crear: () => h('div', { c: 'en-linea hueco-libre', 'data-zona': true }, h('p', {}, libre ? tr('Quedan libres en la tele: ') + libre : ''), boton(S.porTam ? tr('Ordenar por nombre') : tr('Ordenar por tamaño'), 'orden', () => { S.porTam = !S.porTam; pinta(); }, { i: 'rejilla' })) });
    if (ins.length) p.push({ k: 'cab-ins', f: String(ins.length), crear: () => cabecera(tr('Instaladas'), ins.length) }, filas('ins', ins));
    if (su.length) p.push({ k: 'cab-su', f: String(su.length), crear: () => cabecera(tr('Instaladas por otra vía'), su.length + tr(' · no están en el catálogo, así que no se actualizan solas')) }, filas('su', su));
    return p;
  },
  actualizaciones: piezasActualizaciones,
  ficha: piezasFicha,
  ajustes: piezasAjustes
};
function veCatalogo(c) { S.cat = c; pantallas.catalogo._ultimo = 'cat:' + c; ve('catalogo'); pantallas.catalogo.scrollTo({ top: 0, behavior: 'instant' }); }
const ponCampo = () => { const c = Foco.campo({ k: 'campo', marca: tr('Busca por nombre, descripción o repositorio'), valor: S.texto, alCambiar: (t) => { S.texto = t; pinta(); pantallas.buscar.scrollTo({ top: 0, behavior: 'instant' }); }, alAceptar: () => { const t = S.texto.trim() && $('.rejilla .tarjeta', pantallas.buscar); if (t) Foco.enfoca(t); } }); c.prepend(ico('lupa')); c.dataset.primero = ''; return c; };

function filas(k, l) {
  return { k: 'filas-' + k, f: 'f', crear: () => h('div', { c: 'filas' }), tras: (e) => reconcilia(e, l.map((a) => {
    const t = tareaDe(a.id), enCat = S.mapa.has(a.id);
    return { k: a.id, f: [a.titulo, a.icono, a.version, a.instalada, conNueva(a), a.ocupa, t && t.estado].join('|'), crear: () => h('div', { c: 'renglon', 'data-bloque': true, 'data-grupo': k + a.id },
      h('div', { c: 'quien', k: k + ':' + a.id, ok: () => (enCat ? abreFicha(a.id) : aviso(tr('Esta app no está en el catálogo: solo se puede abrir o desinstalar'), 'info')) }, icono(a, 'chico'), h('div', {}, h('strong', {}, titulo(a)),
        h('em', { c: conNueva(a) ? 'nueva' : '' }, [conV(a.instalada || a.version), conNueva(a) ? tr('hay una versión nueva') : a.fijada ? tr('versión fijada') : enCat ? nombreCat(a.cat) : a.id, a.ocupa ? tam(a.ocupa) : ''].filter(Boolean).join(' · ')))),
      t ? h('div', { c: 'en-curso' }, h('i', { c: 'girando' }), textoTarea(t)) : [boton(tr('Abrir'), k + '-abre:' + a.id, () => abreApp(a.id), { i: 'abrir' }), boton('', k + '-quita:' + a.id, () => quitaApp(a), { i: 'papelera', c: 'solo rojo', etiqueta: tr('Desinstalar ') + titulo(a) })]) };
  })) };
}

// ---------- Actualizaciones y novedades
const NIVELES = { oficial: tr('Oficial'), autor: tr('Autor'), comunidad: tr('Comunidad'), propio: tr('Propio') };
const nivel = (n) => (Object.prototype.hasOwnProperty.call(NIVELES, n) ? h('b', { c: 'nivel ' + n }, NIVELES[n]) : null);
const comprueba = () => api('POST', 'refrescar', { siHaceMas: 60 }).then(sondea, () => {});
const claveNov = (a, origen) => [a.id, origen || '', a.instalada, a.version].join('|');
async function pideNovedades(a, origen) { // solo al desplegar: las consultas están limitadas
  const k = claveNov(a, origen), v = S.nov.get(k); if (v && !v.fallo) return;
  S.nov.set(k, { espera: true }); pinta();
  try { S.nov.set(k, await api('GET', 'novedades?id=' + encodeURIComponent(a.id) + (origen ? '&origen=' + encodeURIComponent(origen) : ''), null, 45000)); }
  catch (e) { S.nov.set(k, { fallo: true, versiones: [], aviso: tr('No se pudieron consultar las novedades: ') + e.message }); }
  pinta();
}
function historial(n) {
  if (!n || n.espera) return [h('p', { c: 'cargando' }, h('i', { c: 'girando' }), tr('Buscando las novedades…'))];
  const l = Array.isArray(n.versiones) ? n.versiones : [], fecha = (f) => (f > 0 ? new Date(f).toLocaleDateString(LOCALE, { day: 'numeric', month: 'long', year: 'numeric' }) : '');
  return [n.aviso && h('p', { c: 'aviso-nov' }, ico('info'), h('span', {}, tr(n.aviso))), !l.length && !n.aviso && h('p', { c: 'aviso-nov' }, tr('El autor no ha publicado las novedades de esta app.')),
    ...l.map((v) => h('article', { c: 'entrada' + (v.nueva ? ' nueva' : '') }, h('header', {}, h('b', {}, conV(v.version)), v.nueva && h('i', { c: 'nuevo' }, tr('Nuevo')), h('em', {}, fecha(v.fecha))), h('p', {}, tr(String(v.texto || '').trim()) || tr('Sin detalles.'))))];
}
// Convierte una caja con texto largo en algo que se enfoca y se lee con ▲ ▼. Si el texto cabe, no estorba.
function legible(e, k) {
  requestAnimationFrame(() => {
    if (e._ok || !e.isConnected || e.scrollHeight <= e.clientHeight + 4) return;
    e._ok = () => Foco.lleva(e, 'y', e.scrollTop + e.clientHeight * 0.8); e.dataset.f = ''; e.dataset.k = k; e.tabIndex = -1; e.classList.add('sigue');
    e.addEventListener('scroll', () => e.classList.toggle('sigue', e.scrollTop + e.clientHeight < e.scrollHeight - 4), { passive: true });
    e._desplaza = (dir) => { const y = e._desty === undefined ? e.scrollTop : e._desty, max = e.scrollHeight - e.clientHeight; if (dir === 'aba' && y < max - 2) { Foco.lleva(e, 'y', y + 150); return true; } if (dir === 'arr' && y > 2) { Foco.lleva(e, 'y', y - 150); return true; } return false; };
  });
}
function piezasActualizaciones() {
  if (!S.listo) return [sinCatalogo()];
  const l = porActualizar(), ins = instaladas(), e = S.estado, mirando = !!e.cargando, p = [];
  p.push({ k: 'cab', f: [l.length > 0, S.subiendo].join(), crear: () => h('div', { c: 'cab-act', 'data-bloque': true, 'data-zona': true, 'data-grupo': 'cab-act' }, h('div', { c: 'sello' }, ico(l.length ? 'subir' : 'bien')), h('div', {}, h('h1'), h('p')), h('i', { c: 'aire' }),
    l.length ? boton(S.subiendo ? tr('Preparando…') : tr('Actualizar todo'), 'todo', actualizaTodo, { i: 'subir', c: 'fuerte', primero: true }) : boton(tr('Mis apps'), 'ir-mias', () => ve('mias'), { i: 'bolsa' }), boton(tr('Comprobar ahora'), 'comprobar', refresca, { i: 'girar', c: l.length ? '' : 'fuerte', primero: !l.length })),
  tras: (x) => { const t = l.length ? cuantas(l.length, tr('actualización disponible'), tr('actualizaciones disponibles')) : tr('Todo al día'), s = mirando ? tr('Comprobando…') : tr('Última comprobación: ') + hace(e.ultima) + ' · ' + cuantas(ins.length, tr('app instalada'), tr('apps instaladas')); if ($('h1', x).textContent !== t) $('h1', x).textContent = t; if ($('p', x).textContent !== s) $('p', x).textContent = s; $('.boton:last-child .ico', x).classList.toggle('gira', mirando); } });
  for (const a of l) {
    const t = tareaDe(a.id), ab = S.abierta === a.id, n = S.nov.get(claveNov(a)), sin = a.sinHuella || S.sinHuella.has(a.id);
    p.push({ k: 'act-' + a.id, f: JSON.stringify([a.titulo, a.icono, a.version, a.instalada, a.tam, a.repo, a.nivel, sin, ab, ab && n, t && [t.n, t.estado]]), crear: () => h('div', { c: 'novedad' + (ab ? ' abierta' : ''), 'data-bloque': true, 'data-grupo': 'act:' + a.id }, h('div', { c: 'linea' },
      h('div', { c: 'quien', k: 'act:' + a.id, ok: () => abreFicha(a.id) }, icono(a, 'chico'), h('div', {}, h('strong', {}, titulo(a)), h('em', {}, [a.repo, tam(a.tam) || tr('tamaño no indicado')].filter(Boolean).join(' · ')), sin && h('em', { c: 'ojo' }, tr('Sin huella: te pedirá confirmación')), a.id === YO && h('em', { c: 'ojo' }, tr('Al actualizarse se cierra la tienda: vuelve a abrirla después')))),
      h('div', { c: 'salto' }, h('span', {}, conV(a.instalada)), ico('flecha'), h('b', {}, conV(a.version))),
      boton(tr('Novedades'), 'nov:' + a.id, () => { S.abierta = ab ? '' : a.id; pinta(); if (!ab) pideNovedades(a); const x = Foco.actual(); if (x) Foco.muestra(x); }, { i: ab ? 'plegar' : 'desplegar', etiqueta: (ab ? tr('Ocultar') : tr('Ver')) + tr(' novedades de ') + titulo(a) }),
      t ? h('div', { c: 'avance' }, h('div', {}, h('span', {}, textoTarea(t)), h('b', { c: 'cifra' })), h('div', { c: 'barra-pct' + (t.estado === 'descargando' ? '' : t.estado === 'espera' ? ' quieta' : ' sin-pct') }, h('i'))) : null,
      t ? boton('', 'para:' + a.id, () => cancela(t), { i: 'mal', c: 'solo rojo', primero: true, etiqueta: tr('Cancelar'), motivo: seCancela(t) ? '' : tr('Ya se está instalando: ahora no se puede cancelar') }) : boton(tr('Actualizar'), 'sube:' + a.id, () => instala(a.id), { i: 'subir', c: 'fuerte', primero: true })),
    ab && h('div', { c: 'historial', 'data-sy': true }, historial(n))),
    tras: (x) => { const c = $('.historial', x); if (c) legible(c, 'hist:' + a.id); const b = $('.barra-pct i', x); if (b && t) { const s = t.estado === 'descargando'; b.style.transform = 'scaleX(' + (s ? pct(t) / 100 : 1) + ')'; $('.cifra', x).textContent = s ? pct(t) + ' %' : ''; } } });
  }
  if (!l.length && ins.length) p.push({ k: 'cab-ins', f: String(ins.length), crear: () => cabecera(tr('Tus apps, en su última versión'), ins.length) }, rejilla('aldia', ins, ''));
  else if (!l.length) p.push(vacio('bolsa', tr('Aún no has instalado nada'), tr('Cuando instales apps desde Bazar TV, sus versiones nuevas saldrán aquí.'), boton(tr('Explorar el catálogo'), 'explorar', () => veCatalogo('todas'), { i: 'rejilla' })));
  return p;
}

// ---------- Ficha
async function cargaFicha() {
  const f = S.ficha; if (!f) return;
  try { const d = await api('GET', 'app?id=' + encodeURIComponent(f.id), null, 40000); if (S.ficha !== f) return; f.datos = d; f.error = ''; if (!f.origen || !(d.origenes || []).some((o) => o.clave === f.origen)) f.origen = d.elegido; }
  catch (e) { if (S.ficha !== f) return; f.error = e.message; }
  pinta();
}
function piezasFicha() {
  const f = S.ficha; if (!f) return [];
  const a = f.datos && S.mapa.has(f.id) ? Object.assign({}, f.datos, S.mapa.get(f.id)) : S.mapa.get(f.id);
  if (!a) return [vacio('repo', tr('Esta app ya no está en el catálogo'), tr('Puede que su repositorio la haya retirado o que lo hayas apagado.'), boton(tr('Volver'), 'volver', atras, { i: 'izquierda', c: 'fuerte', primero: true }))];
  const d = f.datos, origenes = (d && d.origenes) || [], o = origenes.find((x) => x.clave === f.origen) || null;
  const capturas = d ? (d.capturas || []).map(urlImagen).filter(Boolean) : [];
  const version = o ? o.version : a.version, root = o ? o.root : a.root ? true : undefined, comp = o ? o.compatible : a.compatible, t = tareaDe(a.id);
  const ultima = ((S.estado && S.estado.tareas) || []).filter((x) => x.id === a.id).pop(), fallo = ultima && ultima.fin && ultima.estado === 'error' ? tr(String(ultima.error || 'No se pudo completar')) : '';
  const motivo = comp === false ? tr('No es compatible con la versión de webOS de tu tele.') : '';
  const izq = [
    { k: 'cab', f: JSON.stringify([a.titulo, a.resumen, a.icono, version, a.instalada, o ? o.tam : a.tam, a.cat, a.descargas, o ? [o.repoNombre, o.nivel] : [a.repo, a.nivel], root]), crear: () => h('div', { c: 'cab-ficha' }, icono(a, 'gigante'), h('div', { c: 'texto' }, h('small', {}, nombreCat(a.cat)), h('h1', {}, titulo(a)), h('p', {}, a.resumen || tr('El repositorio no incluye una descripción corta.')),
      h('div', { c: 'datos' }, ...[[tr('Versión'), String(version || '—')], [tr('Tamaño'), tam(o ? o.tam : a.tam) || tr('No indicado')], [tr('Descargas'), a.descargas ? num(a.descargas) : tr('Sin datos')], [tr('Repositorio'), (o ? o.repoNombre : a.repo) || '—']].map(([n, v]) => h('div', {}, h('em', {}, n), h('b', {}, v))), nivel(o ? o.nivel : a.nivel), root === true && h('b', { c: 'etiqueta-root' }, ico('candado'), 'Root')))) },
    { k: 'acciones', f: JSON.stringify([!!d, t ? [t.n, t.estado] : 0, a.instalada, conNueva(a), version, motivo, f.origen, d && d.elegido, d && d.masNueva, fallo, !!f.pidiendo, S.estado && S.estado.conRoot]), crear: () => h('div', { c: 'acciones', 'data-zona': true, 'data-grupo': 'acciones' }, ...acciones(a, o, t, motivo, fallo, d)), tras: (e) => { const b = $('.barra-pct i', e); if (b && t) { const s = t.estado === 'descargando'; b.style.transform = 'scaleX(' + (s ? pct(t) / 100 : 1) + ')'; $('.cifra', e).textContent = s ? pct(t) + ' %' : ''; } } }
  ];
  const eti = etiquetasFicha(a); if (eti) izq.splice(1, 0, eti);
  if (d) izq.push(opcionesFicha(a, d), avisoRoot(root, origenes, o));
  const hijos = (a.forks || []).filter((x) => S.mapa.has(x)).slice(0, 12);
  const nc = d && d.noCabe && d.noCabe.clave === f.origen ? d.noCabe : null;
  if (nc) izq.push({ k: 'sitio', f: JSON.stringify(nc), crear: () => h('p', { c: 'fallo' }, ico('aviso'), h('span', {}, textoNoCabe(nc))) });
  if (capturas.length) izq.push({ k: 'capturas', f: capturas.join('|'), crear: () => h('div', { c: 'capturas', 'data-sx': true, 'data-zona': true }, ...capturas.map((u, i) => { const m = h('div', { c: 'captura', k: 'cap:' + i, ok: () => visor(capturas, i), 'aria-label': tr('Ampliar captura ') + (i + 1) }); m.append(imagen(u, () => m.classList.add('con'), () => m.replaceChildren(h('span', {}, tr('Imagen no disponible'))))); return m; })) });
  const texto = !d ? '' : String(d.larga || '').trim() || a.resumen || '';
  const nov = f.ver === 'nov' ? S.nov.get(claveNov(a, f.origen)) : null;
  izq.push({ k: 'larga', f: JSON.stringify([!!d, f.error, texto, capturas.length > 0, f.ver, nov]), crear: () => {
    if (!d) return h('div', { c: 'larga' }, h('h3', {}, tr('Descripción')), f.error ? h('div', { c: 'fallo-ficha' }, h('p', {}, tr('No se pudieron cargar los detalles: ') + f.error), boton(tr('Reintentar'), 'otra', () => { f.error = ''; pinta(); cargaFicha(); }, { i: 'girar' })) : h('p', { c: 'cargando' }, h('i', { c: 'girando' }), tr('Cargando detalles…')));
    const seg = (v, t) => h('div', { c: 'segmento' + (f.ver === v ? ' puesto' : ''), k: 'seg:' + v, ok: () => { f.ver = v; if (v === 'nov') pideNovedades(a, f.origen); else pinta(); }, role: 'tab', 'aria-selected': String(f.ver === v) }, t);
    return h('div', { c: 'larga', 'data-grupo': 'larga', 'data-bloque': true }, h('div', { c: 'segmentos', 'data-zona': true }, seg('desc', tr('Descripción')), seg('nov', tr('Novedades'))), h('div', { c: 'cuerpo', 'data-sy': true }, f.ver === 'nov' ? historial(nov) : texto || tr('El repositorio no incluye una descripción.')));
  }, tras: (e) => { const c = $('.cuerpo', e); if (c) legible(c, 'larga'); } });
  const der = [{ k: 'estado', f: JSON.stringify([!!d, root, comp, o && [o.verificable, o.webos, o.soc, o.nivel]]), crear: () => h('div', { c: 'panel' }, h('h3', {}, tr('¿Funciona en tu tele?')), ...(!d ? [h('p', { c: 'cargando' }, f.error ? tr('Sin datos') : tr('Comprobando…'))] : [
    luz(comp === true ? 'bien' : comp === false ? 'mal' : 'duda', comp === true ? tr('Compatible con tu tele') : comp === false ? tr('No es compatible') : tr('Compatibilidad sin confirmar'), o && o.webos ? tr('Pide webOS ') + o.webos + (S.estado.info && S.estado.info.sdkVersion ? tr(' y tienes la ') + S.estado.info.sdkVersion : '') : tr('El repositorio no lo indica')),
    luz(o && o.verificable ? 'bien' : 'duda', o && o.verificable ? tr('Archivo verificable') : tr('Archivo sin huella'), o && o.verificable ? tr('Se comprueba antes de instalar') : tr('No se puede comprobar que sea el original')),
    o && o.nivel === 'comunidad' && luz('duda', tr('Origen de la comunidad'), tr('Recopilación de la comunidad, sin revisar')),
    o && o.soc && luz('duda', tr('Solo para algunos procesadores'), o.soc)])) }];
  if (d) der.push({ k: 'origenes', f: JSON.stringify([origenes, f.origen, d.elegido, !!f.masVersiones, hijos]), crear: () => h('div', { c: 'panel crece' }, origenes.length === 1 && !hijos.length ? h('p', { c: 'unico-origen' }, tr('Se instala desde ') + (origenes[0].repoNombre || tr('Repositorio')), ' · ', nivel(origenes[0].nivel)) : h('h3', {}, tr('Versión')), (origenes.length > 1 || hijos.length > 0) && h('div', { c: 'lista-origenes', 'data-sy': true }, ...(f.masVersiones ? agrupaOrigenes(origenes) : [o || origenes[0]].filter(Boolean)).map((x) => {
    const c = [h('i', { c: 'radio' }), h('div', {}, h('strong', {}, x.repoNombre || tr('Repositorio')), h('em', {}, [conV(x.version), tam(x.tam), x.deFork ? 'fork' : '', x.clave === d.elegido && origenes.length > 1 ? tr('recomendado') : '', x.root === true ? 'root' : '', x.compatible === false ? tr('no compatible') : '', x.grupo && origenes.filter((y) => y.grupo === x.grupo).length > 1 ? tr('mismo archivo') : ''].filter(Boolean).join(' · '))), h('i', { c: 'aire' }), nivel(x.nivel)];
    return origenes.length > 1 ? h('div', { c: 'origen' + (x.clave === f.origen ? ' puesto' : ''), k: 'or:' + x.clave, ok: () => { f.origen = x.clave; if (f.ver === 'nov') pideNovedades(a, f.origen); else pinta(); }, role: 'radio', 'aria-checked': String(x.clave === f.origen) }, ...c) : h('div', { c: 'origen unico puesto' }, ...c);
  }), ...(f.masVersiones ? hijos : []).map((x) => { const y = S.mapa.get(x); return h('div', { c: 'origen', k: 'fk:' + x, ok: () => abreFicha(x, true), role: 'button' }, h('div', {}, h('strong', {}, titulo(y)), h('em', {}, [y.autor, conV(y.version)].filter(Boolean).join(' · '))), h('i', { c: 'aire' }), h('span', { c: 'nivel' }, 'Fork')); }),
  origenes.length + hijos.length > 1 && h('div', { c: 'origen mas-versiones', k: 'or:mas', ok: () => { f.masVersiones = !f.masVersiones; pinta(); }, role: 'button', 'aria-expanded': String(!!f.masVersiones) }, h('strong', {}, f.masVersiones ? tr('Mostrar menos versiones') : tr('Mostrar más versiones') + ' (' + (origenes.length - 1 + hijos.length) + ')'))), o && o.fuente && h('p', { c: 'fuente' }, tr('Código o web: '), h('span', {}, o.fuente.replace(/^https?:\/\//, ''))), h('p', { c: 'fuente' }, tr('Identificador: '), h('span', {}, a.id))) });
  return [{ k: 'fondo:' + a.id, f: a.captura || '', crear: () => { const e = h('div', { c: 'fondo-ficha' }, fondoDe(a), h('div', { c: 'velo' })); $('.capa-fondo', e).classList.add('dentro'); return e; } },
    { k: 'cols:' + a.id, f: 'c', crear: () => h('div', { c: 'cols' }, h('div', { c: 'izq ficha', 'data-col': true, 'data-zona': true, 'data-sy': true, 'data-inicio': true }), h('div', { c: 'der', 'data-col': true, 'data-zona': true })), tras: (e) => { reconcilia(e.children[0], izq); reconcilia(e.children[1], der); } }];
}
const textoNoCabe = (n) => tr(n.ocupa ? 'No cabe en la tele: instalada ocupa {x} y quedan {y}.' : 'No cabe en la tele: la descarga pesa {x} y quedan {y}.').replace('{x}', tam(n.ocupa || n.descarga)).replace('{y}', tam(n.libre) || '0 kB');
const luz = (tipo, t, sub) => h('div', { c: 'luz ' + tipo }, h('i', {}, ico(tipo)), h('div', {}, h('strong', {}, t), h('em', {}, sub)));
// Los orígenes con la misma huella (el mismo archivo) van juntos
const agrupaOrigenes = (l) => { const g = []; for (const x of l) { const k = x.grupo || x.clave; if (!g.includes(k)) g.push(k); } return l.map((x, i) => [g.indexOf(x.grupo || x.clave), i, x]).sort((a, b) => a[0] - b[0] || a[1] - b[1]).map((t) => t[2]); };
// Aviso propio de root, junto a los botones. Cambia con el origen elegido.
function etiquetasFicha(a) {
  const ori = a.matriz && S.mapa.get(a.matriz), fork = esFork(a), sm = sinMant(a);
  if (!fork && !sm) return null;
  const año = a.actividad > 0 ? new Date(a.actividad).getFullYear() : 0;
  return { k: 'etiquetas', f: JSON.stringify([fork, ori && ori.id, ori && ori.titulo, a.matrizUrl, sm, año]), crear: () => h('div', { c: 'etiquetas' },
    fork && h('div', { c: 'es-fork', 'data-zona': true }, ico('rejilla'), h('span', {}, tr('Es un fork de ') + (ori ? titulo(ori) : (a.matrizUrl || '').replace(/^https?:\/\//, ''))),
      boton(tr('Ver la original'), 'ver-original', () => (ori ? abreFicha(ori.id, true) : aviso(tr('Este repositorio está en: ') + a.matrizUrl, 'info', 12000)), { i: 'flecha' })),
    sm && h('div', { c: 'sin-mant', role: 'note' }, ico('aviso'), h('span', {}, h('b', {}, tr('Sin mantenimiento') + '. '), año && !a.archivada ? tr('Sin cambios desde ' + año + '. Puede que no funcione.') : tr('Archivada por su autor. Puede que no funcione.')))) };
}
function avisoRoot(root, origenes, o) {
  const libre = root === false ? null : origenes.find((x) => x !== o && x.root === false && x.compatible !== false);
  const otro = libre ? tr(' El origen «') + (libre.repoNombre || 'alternativo') + tr('» no pide root: puedes elegirlo en la lista.') : '';
  return { k: 'root', f: root + otro + (S.estado && S.estado.conRoot), crear: () => (root === true
    ? (S.estado && S.estado.conRoot
      ? h('div', { c: 'aviso-root duda', role: 'note' }, ico('candado'), h('span', {}, tr('Usa el root de tu tele.') + ' ' + tr('Con root, una app puede controlar toda la tele.')))
      : h('div', { c: 'aviso-root si', role: 'note' }, h('i', {}, ico('candado')), h('div', {}, h('strong', {}, tr('Requiere root')), h('p', {}, tr('Pide root y tu tele no lo tiene. Puedes instalarla, pero podría no funcionar.') + ' ' + tr('Con root, una app puede controlar toda la tele.') + otro))))
    : root === false ? h('div', { c: 'aviso-root no' }, ico('bien'), h('span', {}, tr('No necesita root')))
      : h('div', { c: 'aviso-root duda', role: 'note' }, ico('duda'), h('span', {}, tr('El repositorio no indica si necesita root. Puede que no funcione del todo.') + otro))) };
}
function acciones(a, o, t, motivo, fallo, d) {
  if (t) return [h('div', { c: 'progreso' }, h('div', {}, h('strong', {}, textoTarea(t) + (t.estado === 'espera' ? tr(': empezará cuando acabe la anterior') : '…')), h('b', { c: 'cifra' })), h('div', { c: 'barra-pct' + (t.estado === 'descargando' ? '' : t.estado === 'espera' ? ' quieta' : ' sin-pct') }, h('i'))),
    boton(tr('Cancelar'), 'cancelar', () => cancela(t), { i: 'mal', c: 'rojo', primero: true, motivo: seCancela(t) ? '' : t.tipo === 'quitar' ? tr('La desinstalación no se puede cancelar') : tr('Ya se está instalando: ahora no se puede cancelar') })];
  const l = [], otro = d && o && o.clave !== d.elegido, ini = [];
  if (a.instalada) {
    const cambia = conNueva(a) || otro;
    if (cambia) l.push(boton(otro ? tr('Instalar la ') + conV(o.version) : tr('Actualizar a la ') + conV(a.version), 'instalar', () => instala(a.id, o && o.clave), { i: 'subir', c: 'fuerte', primero: !motivo, motivo }));
    if (a.id !== YO) l.push(boton(tr('Abrir'), 'abrir', () => abreApp(a.id), { i: 'abrir', c: cambia ? '' : 'fuerte', primero: !cambia || !!motivo }), boton(tr('Desinstalar'), 'quitar', () => quitaApp(a), { i: 'papelera', c: 'rojo' }));
    l.push(h('div', { c: 'nota' }, h('b', {}, tr('Tienes la ') + conV(a.instalada)), h('em', {}, motivo && cambia ? motivo : conNueva(a) ? tr('Hay una versión nueva') : d && d.masNueva ? tr('Hay una más nueva en otro origen') : tr('Está al día'))));
  } else {
    const sinRoot = !motivo && (o ? o.root : a.root) === true && S.estado && !S.estado.conRoot;
    l.push(boton(sinRoot ? tr('Instalar de todos modos') : tr('Instalar'), 'instalar', () => instala(a.id, o && o.clave), { i: 'bajar', c: sinRoot ? 'ambar' : 'fuerte', primero: true, motivo }));
    l.push(motivo ? h('div', { c: 'nota mal' }, h('b', {}, tr('No se puede instalar')), h('em', {}, motivo)) : h('div', { c: 'nota' }, h('b', {}, tr('App de terceros')), h('em', {}, o && !o.verificable ? tr('Sin huella: te pediremos confirmación') : tr('Se instala con el modo desarrollador'))));
  }
  if (fallo) ini.push(h('p', { c: 'fallo' }, ico('aviso'), h('span', {}, tr('La última vez falló: ') + fallo)));
  return [...l, ...ini];
}
// Segunda fila de la ficha: lo que no es instalar ni abrir
function opcionesFicha(a, d) {
  const atrasa = a.instalada && d.anterior;
  return { k: 'opciones', f: JSON.stringify([a.oculta, a.fijada, !!a.instalada, atrasa && d.anterior.version, a.cat]), crear: () => h('div', { c: 'chips opciones', 'data-sx': true, 'data-zona': true },
    atrasa && chip(tr('Volver a la ') + conV(d.anterior.version), null, 'op-volver', () => vuelve(a, d.anterior), undefined, 'girar'),
    a.instalada && a.id !== YO && chip(a.fijada ? tr('Versión fijada') : tr('No actualizar'), null, 'op-fijar', () => marcaApp(a.id, { fijada: !a.fijada }, a.fijada ? tr('Volverá a actualizarse') : tr('«Actualizar todo» la saltará')), a.fijada, a.fijada ? 'bien' : 'candado'),
    a.id !== YO && chip(a.oculta ? tr('Oculta') : tr('Ocultar'), null, 'op-ocultar', () => marcaApp(a.id, { oculta: !a.oculta }, a.oculta ? tr('Vuelve a salir en el catálogo') : tr('Ya no saldrá en el catálogo. Se recupera en Ajustes')), a.oculta, a.oculta ? 'bien' : 'mal'),
    chip(tr('Categoría: ') + nombreCat(a.cat), null, 'op-cat', () => dialogoCategoria(a, d), undefined, 'rejilla')) };
}
const marcaApp = (id, cambio, texto) => unaVez('m' + id, async () => { await api('POST', 'marca', Object.assign({ id }, cambio)); if (texto) aviso(texto, 'bien'); await sondea(); if (S.ficha) await cargaFicha(); });
const vuelve = (a, ant) => unaVez('v' + a.id, async () => {
  if (!await dialogo('girar', tr('¿Volver a la ') + conV(ant.version) + '?', tr('Se instalará encima de la ') + conV(a.instalada) + tr(' desde «') + ant.repoNombre + tr('» y la versión quedará fijada. Algunas apps pueden perder sus ajustes al volver atrás.'), tr('Volver a esa versión'))) return;
  await api('POST', 'volver', { id: a.id }); await sondea(); await cargaFicha();
});
function dialogoCategoria(a, d) {
  const c = capaNueva('dialogo alto'), elige = (cat) => { c._cierra(); unaVez('g' + a.id, async () => { await api('POST', 'categoria', { id: a.id, cat }); await sondea(); await cargaFicha(); }); };
  c.append(h('div', { c: 'caja ancha', role: 'dialog', 'aria-modal': 'true', 'aria-label': tr('Categoría') }, h('h2', {}, tr('Categoría de «') + titulo(a) + '»'),
    h('div', { c: 'eleccion', 'data-zona': true }, ...Object.entries(CATS).map(([k, n]) => chip(n, null, 'ct:' + k, () => elige(k), a.cat === k))),
    h('div', { c: 'botones' }, boton(tr('Cancelar'), 'd-no', () => c._cierra(), { primero: true }), d.catManual && boton(tr('La automática'), 'd-si', () => elige(null), { i: 'girar' }))));
  Foco.recupera();
}
function visor(l, i) {
  const img = h('div', { c: 'lienzo', ok: () => cambia(1), 'data-primero': true, k: 'lienzo' }), cuenta = h('span', { c: 'cuenta' });
  const v = capaNueva('visor', img, cuenta); v._visor = true;
  const cambia = (s) => { i = (i + s + l.length) % l.length; img.replaceChildren(imagen(l[i], null, () => img.replaceChildren(h('p', {}, tr('Imagen no disponible'))), true)); cuenta.textContent = (i + 1) + tr(' de ') + l.length; img.setAttribute('aria-label', tr('Captura ') + cuenta.textContent); };
  if (l.length > 1) for (const [n, s] of [['izquierda', -1], ['derecha', 1]]) { const f = h('span', { c: 'flecha ' + n, 'data-raton': true }, ico(n)); f._raton = () => cambia(s); v.append(f); }
  v._tecla = (d) => { if (d === 'izq') cambia(-1); if (d === 'der') cambia(1); return true; };
  cambia(0); Foco.recupera();
}

// ---------- Ajustes
let pideRepos = false;
async function cargaRepos() {
  if (pideRepos) return; pideRepos = true;
  try { S.repos = (await api('GET', 'repos')).repos || []; S.errorRepos = ''; } catch (e) { S.errorRepos = e.message; }
  pideRepos = false; if (visible() === 'ajustes') pinta();
}
const APARTADOS = [['repos', tr('Repositorios'), 'repo'], ['app', tr('La app'), 'ajustes'], ['apps', tr('Tus apps'), 'bolsa'], ['movil', tr('Teléfono'), 'movil'], ['tele', tr('Tu tele'), 'tele']];
function veAjuste(k) { S.ajuste = k; pinta(); if (k === 'movil') cargaMovil(); if (k === 'tele') cargaSesion(); if (k === 'repos') cargaRepos(); }
const panel = (k, f, t, hijos, tras) => ({ k, f: String(f), tras, crear: () => h('div', { c: 'panel', 'data-bloque': true }, t && h('h3', {}, t), ...hijos()) });
const conInterruptor = (k, t, sub, si, ok) => h('div', { c: 'en-linea' }, h('p', {}, h('b', {}, t), h('em', { c: 'suave' }, sub)), h('div', { c: 'interruptor' + (si ? ' si' : ''), k, ok, role: 'switch', 'aria-checked': String(!!si), 'aria-label': t }, h('i')));
const dosColumnas = (izq, der) => [{ k: 'cols', f: 'c', crear: () => h('div', { c: 'cols mitades' }, h('div', { c: 'izq', 'data-col': true, 'data-zona': true, 'data-sy': true }), h('div', { c: 'der', 'data-col': true, 'data-zona': true, 'data-sy': true })), tras: (x) => { reconcilia(x.children[0], izq); reconcilia(x.children[1], der); } }];
function piezasAjustes() {
  if (!S.listo) return [sinCatalogo()];
  const de = { repos: ajRepos, app: ajApp, apps: ajApps, movil: ajMovil, tele: ajTele }[S.ajuste];
  return [{ k: 'apartados', f: S.ajuste, crear: () => h('div', { c: 'chips apartados', 'data-zona': true, 'data-sx': true }, ...APARTADOS.map(([k, t, i]) => chip(t, null, 'aj:' + k, () => veAjuste(k), S.ajuste === k, i))) },
    { k: 'cuerpo-' + S.ajuste, f: 'c', crear: () => h('div', { c: 'cuerpo-aj', 'data-zona': true }), tras: (x) => reconcilia(x, de()) }];
}
function ajRepos() {
  const r = S.repos || [], activos = r.filter((x) => x.activo).length, conMal = (x) => x.activo && x.estado && x.estado.ok === false, mal = r.filter(conMal).length;
  const grupos = [['todos', tr('Todos'), r.length], ...Object.entries({ propio: tr('Propios'), oficial: tr('Oficiales'), autor: tr('De autores'), comunidad: tr('Comunidad') }).map(([c, t]) => [c, t, r.filter((x) => x.nivel === c).length]), ['mal', tr('Con errores'), mal]].filter((x) => x[2] || x[0] === 'todos');
  if (!grupos.some((x) => x[0] === S.nivelRepo)) S.nivelRepo = 'todos';
  const vistos = r.filter((x) => S.nivelRepo === 'todos' || (S.nivelRepo === 'mal' ? conMal(x) : x.nivel === S.nivelRepo)).sort((x, y) => (y.nivel === 'propio') - (x.nivel === 'propio'));
  return [
    { k: 'nuevo', f: S.anadido, crear: () => h('div', { c: 'nuevo-repo' }, h('div', { c: 'dibujo' }, ico('mas')), h('div', { c: 'que' }, h('strong', {}, tr('Añadir repositorio')), h('em', { c: S.anadido ? 'nueva' : '' }, S.anadido || tr('Ejemplo: https://ejemplo.org/apps.json'))), boton(tr('Añadir'), 'anadir', dialogoRepo, { i: 'mas', c: 'fuerte', primero: true, etiqueta: tr('Añadir repositorio') })) },
    { k: 'niveles', f: JSON.stringify([grupos, S.nivelRepo, activos]), crear: () => h('div', { c: 'chips niveles', 'data-sx': true, 'data-zona': true }, ...grupos.map(([c, t, n]) => chip(t, n, 'niv:' + c, () => { S.nivelRepo = c; pinta(); const x = $('.lista-repos'); if (x) x.scrollTo({ top: 0, behavior: 'instant' }); }, S.nivelRepo === c))) },
    { k: 'lista', f: 'l', crear: () => h('div', { c: 'lista-repos', 'data-sy': true }), tras: (x) => reconcilia(x, !S.repos ? [{ k: 'espera', f: S.errorRepos || '', crear: () => (S.errorRepos ? h('div', { c: 'fallo-ficha' }, h('p', {}, S.errorRepos), boton(tr('Reintentar'), 'otra', cargaRepos, { i: 'girar' })) : h('p', { c: 'cargando' }, h('i', { c: 'girando' }), tr('Cargando repositorios…'))) }]
      : vistos.map((q) => { const s = q.estado || {}, ok = !q.activo ? 'gris' : s.ok === false ? 'rojo' : s.ok ? 'verde' : 'gris';
        return { k: q.url, f: JSON.stringify(q), crear: () => h('div', { c: 'repo' + (q.activo ? '' : ' apagado') }, h('i', { c: 'punto ' + ok }), h('div', { c: 'que' }, h('strong', {}, q.nombre || q.url, nivel(q.nivel)), h('em', {}, String(q.url).replace(/^https:\/\//, ''))),
          h('div', { c: 'cuanto' + (q.activo && s.ok === false ? ' ojo' : '') }, !q.activo ? tr('Apagado') : s.ok === false ? tr('Error: ') + tr(s.error || 'desconocido') : s.ok ? cuantas(s.n, tr('app'), tr('apps')) : s.n ? cuantas(s.n, tr('app guardada'), tr('apps guardadas')) : tr('Sin leer aún')),
          !q.serie && boton('', 'quita:' + q.url, () => quitaRepo(q), { i: 'papelera', c: 'solo rojo', etiqueta: tr('Quitar ') + q.nombre }),
          h('div', { c: 'interruptor' + (q.activo ? ' si' : ''), k: 'int:' + q.url, ok: () => cambiaRepo(q), role: 'switch', 'aria-checked': String(!!q.activo), 'aria-label': (q.activo ? tr('Apagar ') : tr('Activar ')) + q.nombre }, h('i'))) }; })) }
  ];
}
function ajApp() {
  const e = S.estado;
  return dosColumnas([
    ...Extra.paneles(),
    panel('letra', Letra.puesta, tr('Tamaño del texto'), () => [h('div', { c: 'eleccion', 'data-zona': true }, ...[tr('Normal'), tr('Grande'), tr('Muy grande')].map((n, i) => chip(n, null, 'letra:' + i, () => { Letra.pon(i, true); pinta(); }, Letra.puesta === i)))]),
    panel('puntero', Puntero.orilla, tr('Mando con puntero'), () => [conInterruptor('orilla', tr('Desplazar en los bordes'), tr('Con el puntero en un borde, la pantalla avanza sola'), Puntero.orilla, () => { Puntero.pon(!Puntero.orilla); pinta(); })])
  ], [
    panel('idioma', ELEGIDO, tr('Idioma'), () => [h('div', { c: 'eleccion idiomas', 'data-zona': true }, ...[['', tr('Automático')], ...IDIOMAS].map(([k, n]) => chip(n, null, 'id:' + k, () => ponIdioma(k), ELEGIDO === k)))]),
    panel('tienda', [e.version, S.descargas].join(), 'Bazar TV', () => { pideDescargas(); return [h('p', {}, tr('Versión') + ' ' + e.version), typeof S.descargas === 'number' ? h('p', { c: 'suave' }, tr(S.descargas === 1 ? 'Descargada 1 vez' : 'Descargada {x} veces').replace('{x}', num(S.descargas))) : null]; }),
    { k: 'catalogo', f: 'c', crear: () => h('div', { c: 'panel', 'data-bloque': true }, h('h3', {}, tr('Catálogo')), h('div', { c: 'en-linea' }, h('p'), boton(tr('Actualizar'), 'refrescar', refresca, { i: 'girar', etiqueta: tr('Actualizar catálogo') }))), tras: (x) => { const p = $('p', x), t = e.cargando ? tr('Leyendo los repositorios…') : cuantas(aLaVista().length, tr('app'), tr('apps')) + tr(', actualizado ') + hace(e.ultima); if (p.textContent !== t) p.textContent = t; $('.ico', x).classList.toggle('gira', !!e.cargando); } }
  ]);
}
let pidiendoDescargas = false;
function pideDescargas() {
  if (pidiendoDescargas) return; pidiendoDescargas = true;
  api('GET', 'descargas').then((r) => { if (r.n !== S.descargas) { S.descargas = r.n; pinta(); } }, () => { pidiendoDescargas = false; });
}
// Cambiar de idioma recarga la app: así no queda ningún texto a medias
function ponIdioma(k) {
  try { if (k) localStorage.setItem('bazar.idioma', k); else localStorage.removeItem('bazar.idioma'); } catch (e) { return; }
  location.reload();
}
function lineaApp(a, k, texto, etiqueta, ok) {
  return h('div', { c: 'en-linea linea-app' }, h('div', { c: 'quien', k: k + ':' + a.id, ok: () => abreFicha(a.id) }, icono(a, 'chico'), h('div', {}, h('strong', {}, titulo(a)), h('em', {}, texto))), boton(etiqueta, k + '-x:' + a.id, ok));
}
function ajApps() {
  const e = S.estado; if (S.apuntesSello !== e.sello) pideHistorial(e.sello);
  const ocultas = S.apps.filter((a) => a.oculta).sort(porNombre), fijadas = S.apps.filter((a) => a.fijada).sort(porNombre);
  const lista = (k, t, l, vacio, sub, etiqueta, cambio) => panel(k, l.map((a) => a.id + a.titulo + a.instalada).join(), t, () => (l.length ? l.map((a) => lineaApp(a, k, sub(a), etiqueta, () => marcaApp(a.id, cambio))) : [h('p', { c: 'suave' }, vacio)]));
  return dosColumnas([
    panel('historial', JSON.stringify([S.apuntes, S.apuntesSello]), tr('Historial'), () => [
      S.apuntes && S.apuntes.length ? h('div', { c: 'historial' }, ...S.apuntes.slice(0, 12).map((x) => h('p', {}, h('b', {}, (x.quita ? tr('Desinstalada') : tr('Instalada')) + ': ' + (x.titulo || x.id)), h('em', { c: 'suave' }, [conV(x.version), x.repo, x.quien, new Date(x.cuando).toLocaleString(LOCALE, { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })].filter(Boolean).join(' · '))))) : h('p', { c: 'suave' }, tr('Aún no hay nada. Aquí verás lo que se instala o se quita, y desde qué móvil.')),
      S.apuntes && S.apuntes.length ? h('div', { c: 'botones' }, boton(tr('Borrar historial'), 'borra-historial', borraHistorial, { i: 'papelera' })) : null]),
    panel('copia', JSON.stringify([e.copiadas, e.faltan]), tr('Copia de tus apps'), () => [
      h('p', {}, e.copiadas ? h('b', {}, cuantas(e.copiadas, tr('app guardada'), tr('apps guardadas'))) : tr('Se hará sola al instalar apps'), e.faltan ? ', ' + e.faltan + tr(' sin instalar') : ''),
      e.faltan ? h('div', { c: 'botones' }, boton(tr('Restaurar'), 'restaurar', restaura, { i: 'bajar', c: 'fuerte' }), boton(tr('Olvidar'), 'olvidar', olvidaCopia, { i: 'papelera', etiqueta: tr('Olvidar las apps que faltan') })) : null,
      h('p', { c: 'suave nota' }, tr('Si caduca el modo desarrollador, se borran las apps, pero la copia se queda.'))]),
    lista('fijadas', tr('Versiones fijadas'), fijadas, tr('Ninguna. Desde la ficha de una app instalada puedes pedir que no se actualice.'), (a) => conV(a.instalada || a.version), tr('Soltar'), { fijada: false })
  ], [lista('ocultas', tr('Apps ocultas'), ocultas, tr('Ninguna. Desde la ficha de una app puedes quitarla del catálogo.'), (a) => nombreCat(a.cat), tr('Mostrar'), { oculta: false })]);
}

// ---------- Teléfono
let turnoMovil = null;
async function cargaMovil() {
  clearTimeout(turnoMovil);
  try { S.movil = await api('GET', 'movil'); } catch (e) { S.movil = null; }
  if (visible() === 'ajustes' && S.ajuste === 'movil') { pinta(); turnoMovil = setTimeout(cargaMovil, 2000); }
}
const ordenMovil = (ruta, datos) => unaVez('movil', async () => { S.movil = await api('POST', ruta, datos || {}); pinta(); });
function dibujoQR(texto) {
  const m = QR(texto), n = m.length; let d = '';
  for (let y = 0; y < n; y++) for (let x = 0; x < n; x++) if (m[y][x]) d += 'M' + x + ' ' + y + 'h1v1h-1z';
  return h('div', { c: 'qr', role: 'img', 'aria-label': tr('Código QR para conectar el teléfono') }, svg({ viewBox: '-4 -4 ' + (n + 8) + ' ' + (n + 8), 'shape-rendering': 'crispEdges' }, ['path', { d, fill: '#000' }]));
}
const mmss = (ms) => { const s = Math.max(0, Math.round(ms / 1000)); return Math.floor(s / 60) + ':' + String(s % 60).padStart(2, '0'); };
function ajMovil() {
  const m = S.movil;
  if (!m) return [{ k: 'espera', f: '', crear: () => h('p', { c: 'cargando' }, h('i', { c: 'girando' }), tr('Consultando…')) }];
  const e = m.emparejando;
  return dosColumnas([
    panel('activar', JSON.stringify([m.activo, m.url, m.error]), tr('iPhone, iPad y Android'), () => [conInterruptor('movil', tr('Conexión con el móvil'), tr('Sin instalar nada: iPhone, iPad y cualquier navegador'), m.activo, () => ordenMovil('movil', { activo: !m.activo })),
      m.error ? h('p', { c: 'fallo' }, ico('aviso'), h('span', {}, tr(m.error))) : m.activo && m.url ? h('p', { c: 'suave nota' }, tr('Dirección: '), h('b', {}, m.url.replace(/^http:\/\/|\/$/g, ''))) : null,
      h('p', { c: 'suave nota' }, tr('En Android, además, hay una app.')), // la web sirve a iPhone/iPad; en Android hay app propia además
      h('p', { c: 'suave nota' }, tr('Es una conexión sin cifrar dentro de casa. Tras apagar la tele, abre Bazar TV una vez para que el móvil vuelva a encontrarla.'))]),
    panel('telefonos', JSON.stringify(m.telefonos), tr('Teléfonos conectados'), () => (m.telefonos.length ? m.telefonos.map((p) => h('div', { c: 'en-linea linea-app' }, h('p', {}, h('b', {}, p.nombre), h('em', { c: 'suave' }, tr('Usado ') + hace(p.visto))), boton(tr('Quitar'), 'tel:' + p.id, () => ordenMovil('movil/quitar', { id: p.id }), { i: 'papelera', c: 'rojo' }))) : [h('p', { c: 'suave' }, tr('Ninguno todavía'))]))
  ], !m.activo ? [] : [
    { k: 'pareja-' + (e ? e.url : 'no'), f: 'p', crear: () => h('div', { c: 'panel emparejar', 'data-bloque': true }, h('h3', {}, tr('Conectar un teléfono')), ...(e
      ? [dibujoQR(e.url), h('p', {}, tr('Escanéalo con la cámara del móvil, o escribe en su navegador la dirección y este PIN:')), h('p', { c: 'pin' }, e.pin), h('p', { c: 'suave caduca' }), boton(tr('Cancelar'), 'emp-no', () => ordenMovil('movil/cerrar'))]
      : [h('p', { c: 'suave' }, tr('Se mostrará un código que sirve una sola vez y caduca en 5 minutos.')), boton(tr('Mostrar código'), 'emp', () => ordenMovil('movil/emparejar'), { i: 'mas', c: 'fuerte', primero: true })])),
      tras: (x) => { const c = $('.caduca', x); if (c && S.movil.emparejando) c.textContent = tr('Caduca en ') + mmss(S.movil.emparejando.caduca); } }
  ]);
}

// ---------- Tu tele
const cargaSesion = () => api('GET', 'sesiontele', null, 60000).then(sondea, () => {});
const ordenSesion = (datos, texto) => unaVez('sesion', async () => { await api('POST', 'sesiontele', datos, 60000); if (texto) aviso(texto, 'bien'); await sondea(); });
function ajTele() {
  const e = S.estado, i = e.info || {}, s = e.sesion || {};
  const dato = (n, v) => h('div', { c: 'dato' }, h('em', {}, n), h('b', {}, v || tr('No disponible')));
  return dosColumnas([
    { k: 'tele', f: JSON.stringify([i, e.version]), crear: () => h('div', { c: 'panel tu-tele', 'data-bloque': true }, h('h3', {}, tr('Tu tele')), dato(tr('Modelo'), i.modelName), dato('webOS', i.sdkVersion), dato('Firmware', i.firmwareVersion), dato('Bazar TV', e.version)) },
    panel('espacio', JSON.stringify(e.espacio && [tam(e.espacio.libre), e.espacio.total]), tr('Espacio para apps'), () => { const x = e.espacio, u = x && x.total ? 1 - x.libre / x.total : 0, b = h('i'); b.style.transform = 'scaleX(' + u + ')';
      return x ? [h('div', { c: 'barra-pct quieto' + (u > 0.9 ? ' lleno' : '') }, b), h('div', { c: 'en-linea' }, h('p', {}, h('b', {}, tam(x.libre)), tr(' libres')), h('p', { c: 'suave' }, tr('de ') + tam(x.total)))] : [h('p', { c: 'suave' }, tr('La tele no da este dato'))]; })
  ], [
    panel('sesion', JSON.stringify([s.quedan, s.auto, s.error]), tr('Modo desarrollador'), () => [
      h('p', {}, s.quedan ? h('b', {}, tr('Quedan ') + s.quedan.replace(':', ' ').replace('h', ' h').replace('m', ' min')) : s.error ? tr('La tele no da el tiempo restante') : tr('Consultando…')),
      conInterruptor('renovar', tr('Mantenerlo activo'), tr('Renueva el contador al abrir Bazar TV y cada pocas horas'), s.auto, () => ordenSesion({ auto: !s.auto })),
      h('div', { c: 'botones' }, boton(tr('Renovar ahora'), 'renovar-ya', () => ordenSesion({ renovar: true }, tr('Sesión renovada')), { i: 'girar' })),
      h('p', { c: 'suave nota' }, tr('Necesita internet. Si la tele pasa más tiempo apagada que el que queda, caducará igualmente.'))])
  ]);
}

// ---------- Acciones
const ocupado = new Set();
async function unaVez(k, f) { if (ocupado.has(k)) return; ocupado.add(k); try { return await f(); } catch (e) { aviso(e.message, 'mal'); } finally { ocupado.delete(k); } }
const instala = (id, origen) => unaVez('i' + id, async () => {
  const a = S.mapa.get(id) || { id }, datos = { id }; if (origen) datos.origen = origen;
  for (;;) { // los avisos se encadenan: primero root y luego huella; cada uno se confirma una vez
    try { await api('POST', 'instalar', datos); S.sinHuella.delete(id); break; }
    catch (e) {
      if (e.codigo !== 409 || !['root', 'huella', 'origen'].includes(e.motivo)) throw e;
      if (e.motivo === 'origen') { if (!await dialogo('escudo', tr('¿Instalar desde otro origen?'), (e.desde ? tr('Instalaste esta app desde ') + e.desde + '.' : tr('No sabemos de dónde se instaló esta app.')) + tr(' Esta versión viene de ') + (e.hacia || tr('otro repositorio')) + tr(', que puede ser otra persona.'), tr('Instalar igualmente'))) return; datos.otroOrigen = true; }
      else if (e.motivo === 'root') { if (!await dialogo('candado', e.actualiza ? tr('¿Actualizar sin root?') : tr('¿Instalar sin root?'), tr('«') + titulo(a) + (e.actualiza ? tr('» empieza a pedir root en esta versión y tu tele no lo tiene. Puedes actualizarla, pero podría no funcionar.') : e.indicado === false ? tr('» no indica si necesita root y tu tele no lo tiene. Puedes instalarla, pero podría no funcionar.') : tr('» pide root y tu tele no lo tiene. Puedes instalarla, pero podría no funcionar.')), e.actualiza ? tr('Actualizar igualmente') : tr('Instalar igualmente'))) return; datos.conRoot = true; }
      else { if (!await dialogo('escudo', tr('¿Instalar sin comprobar el archivo?'), tr('El repositorio de «') + titulo(a) + tr('» no publica la huella del archivo, así que Bazar TV no puede comprobar que sea el original. Instálala solo si te fías de su autor.'), tr('Instalar igualmente'))) return; datos.sinHuella = true; }
    }
  }
  await sondea();
});
const quitaApp = (a) => unaVez('q' + a.id, async () => { if (await dialogo('papelera', tr('¿Desinstalar «') + titulo(a) + '»?', tr('Se borrarán la app y sus datos de la tele.') + (S.mapa.has(a.id) ? tr(' Podrás volver a instalarla desde el catálogo.') : tr(' No está en el catálogo, así que no podrás recuperarla desde aquí.')), tr('Desinstalar'), true)) { await api('POST', 'desinstalar', { id: a.id }); await sondea(); } });
const abreApp = (id) => unaVez('a' + id, async () => { await api('POST', 'abrir', { id }); });
const cancela = (t) => unaVez('c' + t.n, async () => { const r = await api('POST', 'cancelar', { n: t.n }); if (!r.ok) aviso(tr('Ya no se puede cancelar'), 'info'); await sondea(); });
// Mientras lee, el botón queda ocupado; al acabar, el aviso dice qué ha pasado. Se mira «refresco» del servicio, no las visitas.
const refresca = () => S.refrescando ? aviso(tr('Ya se está actualizando'), 'info') : unaVez('r', async () => {
  S.refN = (S.estado && S.estado.refresco && S.estado.refresco.n) || 0; S.refrescando = true; ocupaRefresco();
  try { await api('POST', 'refrescar', {}); } catch (e) { S.refrescando = false; ocupaRefresco(); throw e; }
  await sondea();
});
const ocupaRefresco = () => { for (const b of document.querySelectorAll('[data-k=refrescar-cat]')) { b.setAttribute('aria-busy', String(S.refrescando)); const i = b.querySelector('.ico'); if (i) i.classList.toggle('gira', S.refrescando); } };
const actualizaTodo = () => unaVez('todo', async () => {
  const l = porActualizar().filter((a) => !tareaDe(a.id)).sort((a, b) => (a.id === YO) - (b.id === YO)); if (!l.length) return aviso(tr('Ya están todas en cola'), 'info');
  let bien = 0, sin = 0; const mal = []; S.subiendo = true; pinta();
  try { for (const a of l) try { if (a.sinHuella || a.otraVersion) { sin++; continue; } await api('POST', 'instalar', { id: a.id }); bien++; } catch (e) { if (e.codigo === 409) { sin++; if (e.motivo === 'huella') S.sinHuella.add(a.id); } else if (e.red) throw e; else mal.push(titulo(a) + ': ' + e.message); } }
  finally { S.subiendo = false; await sondea(); }
  aviso([bien ? cuantas(bien, tr('actualización en cola'), tr('actualizaciones en cola')) : tr('No se ha puesto nada en cola'), sin ? cuantas(sin, tr('omitida'), tr('omitidas')) + tr(' porque piden confirmación: ') + (sin === 1 ? tr('actualízala con su botón') : tr('actualízalas una a una')) : '', mal.length ? mal[0] + (mal.length > 1 ? ' ' + tr('(y {x} más)').replace('{x}', mal.length - 1) : '') : ''].filter(Boolean).join('. '), mal.length || !bien ? 'mal' : sin ? 'info' : 'bien', 8000);
});
const RAZONES = { sinhuella: tr('sin huella: instálala desde su ficha'), sincatalogo: tr('ya no está en ningún repositorio'), origen: tr('ahora viene de otro repositorio: instálala desde su ficha'), incompatible: tr('no es compatible con esta tele') };
const nombres = (l) => l.slice(0, 6).map((x) => '«' + x.titulo + '»').join(', ') + (l.length > 6 ? ' ' + tr('(y {x} más)').replace('{x}', l.length - 6) : '');
const restaura = () => unaVez('copia', async () => {
  const l = (await api('GET', 'copia')).faltan, van = l.filter((x) => x.estado === 'lista'), no = l.filter((x) => x.estado !== 'lista'), raices = van.filter((x) => x.root);
  const porque = no.slice(0, 4).map((x) => '«' + x.titulo + '» (' + RAZONES[x.estado] + ')').join(', ') + (no.length > 4 ? ' ' + tr('(y {x} más)').replace('{x}', no.length - 4) : '');
  if (!van.length) return aviso(no.length ? tr('No se puede restaurar sola: ') + porque : tr('No falta ninguna app'), 'info', 8000);
  if (!await dialogo('bajar', tr('¿Restaurar ') + cuantas(van.length, tr('app'), tr('apps')) + '?', tr('Se instalarán ') + nombres(van) + '.' + (raices.length ? ' ' + nombres(raices) + ' (' + tr('pide root: podría no funcionar') + ').' : '') + (no.length ? tr(' Se quedan fuera: ') + porque + '.' : ''), tr('Restaurar'))) return;
  const r = await api('POST', 'restaurar', {});
  aviso(cuantas(r.puestas, tr('app en cola'), tr('apps en cola')), 'bien'); await sondea();
});
let pidiendoHistorial = false;
function pideHistorial(sello) { if (pidiendoHistorial) return; pidiendoHistorial = true; api('GET', 'historial').then((r) => { S.apuntes = r.apuntes || []; }, () => {}).finally(() => { S.apuntesSello = sello; pidiendoHistorial = false; pinta(); }); }
const borraHistorial = () => unaVez('hist', async () => { if (await dialogo('papelera', tr('¿Borrar el historial?'), tr('Se olvidará lo que se ha instalado o quitado hasta ahora. Las apps no se tocan.'), tr('Borrar historial'), true)) { await api('POST', 'historial/borrar', {}); S.apuntes = []; S.apuntesSello = null; await sondea(); } });
const olvidaCopia = () => unaVez('copia', async () => {
  const l = (await api('GET', 'copia')).faltan;
  if (l.length && await dialogo('papelera', tr('¿Olvidar ') + cuantas(l.length, tr('app'), tr('apps')) + '?', tr('Saldrán de la copia: ') + nombres(l) + '.', tr('Olvidar'), true)) { await api('POST', 'olvidar', {}); await sondea(); }
});
const cambiaRepo = (q) => unaVez('p' + q.url, async () => { await api('POST', 'repo', { accion: q.activo ? 'apagar' : 'activar', url: q.url }); await sondea(); await cargaRepos(); });
const quitaRepo = (q) => unaVez('p' + q.url, async () => { if (await dialogo('papelera', tr('¿Quitar «') + q.nombre + '»?', tr('Sus apps dejarán de salir en el catálogo. Las que ya tengas instaladas seguirán en la tele.'), tr('Quitar repositorio'), true)) { await api('POST', 'repo', { accion: 'quitar', url: q.url }); aviso(tr('Repositorio quitado'), 'bien'); await sondea(); await cargaRepos(); } });

// ---------- Diálogos y avisos
function capaNueva(clase, ...hijos) {
  const c = h('div', { c: clase }, ...hijos); c._cierra = () => { c.remove(); Foco.asegura(); Foco.recupera(); pintaPie(); };
  $('#capas').append(c); return c;
}
function dialogo(i, t, texto, si, peligro, no) {
  return new Promise((fin) => {
    const c = capaNueva('dialogo'), cierra = c._cierra, sal = (v) => { cierra(); fin(v); };
    c._cierra = () => sal(false);
    c.append(h('div', { c: 'caja', role: 'dialog', 'aria-modal': 'true', 'aria-label': t }, h('div', { c: 'dibujo' + (peligro ? ' rojo' : '') }, ico(i)), h('h2', {}, t), h('p', {}, texto), h('div', { c: 'botones' }, boton(no || tr('Cancelar'), 'd-no', () => sal(false), { primero: true }), boton(si, 'd-si', () => sal(true), { c: peligro ? 'peligro' : 'fuerte' }))));
    Foco.recupera();
  });
}
function dialogoRepo() {
  const c = capaNueva('dialogo alto'), err = h('p', { c: 'fallo', hidden: true }); let ocup = false;
  const anade = async () => {
    if (ocup) return; let url = campo._entrada.value.trim(); if (url && !/^[a-z]+:\/\//i.test(url)) url = 'https://' + url;
    const di = (t) => { err.replaceChildren(ico('aviso'), h('span', {}, t)); err.hidden = false; };
    if (!url) return di(tr('Escribe la dirección del repositorio')); if (!/^https:\/\//i.test(url)) return di(tr('La dirección tiene que empezar por https://'));
    ocup = true; err.hidden = true; $('span', bien).textContent = tr('Comprobando…');
    try { const r = await api('POST', 'repo', { accion: 'anadir', url }, 60000); if (c.isConnected) c._cierra(); S.anadido = tr('Añadido: ') + cuantas(r.n, tr('app'), tr('apps')) + ' · ' + url.replace(/^https:\/\//i, ''); aviso(tr('Añadido: ') + cuantas(r.n, tr('app'), tr('apps')), 'bien'); await sondea(); await cargaRepos(); }
    catch (e) { if (c.isConnected) di(e.message); else aviso(e.message, 'mal'); }
    ocup = false; $('span', bien).textContent = tr('Añadir');
  };
  const campo = Foco.campo({ k: 'd-campo', marca: 'https://ejemplo.org/apps.json', tipo: 'url', alAceptar: anade }); campo.prepend(ico('repo')); campo.dataset.primero = '';
  const bien = boton(tr('Añadir'), 'd-si', anade, { c: 'fuerte' });
  c.append(h('div', { c: 'caja ancha', role: 'dialog', 'aria-modal': 'true', 'aria-label': tr('Añadir repositorio') }, h('div', { c: 'dibujo' }, ico('repo')), h('h2', {}, tr('Añadir repositorio')), h('p', {}, tr('Escribe la dirección de un repositorio con el formato de Homebrew Channel, por ejemplo https://ejemplo.org/apps.json. Se comprobará antes de añadirlo.')), campo, err, h('div', { c: 'botones' }, boton(tr('Cancelar'), 'd-no', () => c._cierra()), bien)));
  Foco.recupera(); campo._ok();
}
function aviso(texto, tipo, ms) {
  const z = $('#avisos'), a = h('div', { c: 'aviso ' + (tipo || 'info') }, ico({ bien: 'bien', mal: 'aviso' }[tipo] || 'info'), h('span', {}, texto));
  while (z.children.length > 2) z.firstChild.remove();
  z.append(a); setTimeout(() => a.remove(), ms || 5500);
}

// ---------- Pintado y sondeo
function pinta() {
  pintaBarra();
  const id = visible(); reconcilia(pantallas[id], conViejo(id, piezas[id]()));
  Foco.asegura(); pintaPie();
}
const vistas = new Map(); let turno = null, sondeando = null, otraVez = false, fallos = 0, primera = true;
function miraTareas(l) {
  for (const t of l) {
    const antes = vistas.get(t.n); vistas.set(t.n, t.fin);
    if (!t.fin || antes || (primera && antes === undefined)) continue;
    const n = '«' + String(t.titulo || t.id).slice(0, 60) + '»';
    if (t.estado === 'hecho') aviso(t.tipo === 'quitar' ? n + tr(' se ha desinstalado') : n + tr(' está lista para usar'), 'bien');
    else if (t.estado === 'cancelada') aviso(tr('Instalación de ') + n + tr(' cancelada'), 'info');
    else if (t.estado === 'error') aviso((t.tipo === 'quitar' ? tr('No se pudo desinstalar ') : tr('No se pudo instalar ')) + n + '. ' + tr(t.error || ''), 'mal', 9000);
  }
  primera = false;
}
// Una sola consulta a la vez. Si piden otra mientras tanto, se repite al acabar para no quedarse con datos viejos.
function sondea() {
  if (sondeando) { otraVez = true; return sondeando; }
  clearTimeout(turno);
  sondeando = (async () => { do { otraVez = false; await consulta(); } while (otraVez); })().finally(() => {
    sondeando = null; clearTimeout(turno);
    turno = setTimeout(sondea, fallos ? Math.min(10000, 1000 * fallos) : enCurso().length || S.estado.cargando ? 1000 : 5000);
  });
  return sondeando;
}
async function consulta() {
  try {
    const e = await api('GET', 'estado'); e.tareas = Array.isArray(e.tareas) ? e.tareas : [];
    const antes = S.estado, acaba = antes && antes.cargando && !e.cargando;
    let nuevo = false;
    if (e.sello !== S.sello || !S.listo) {
      const c = await api('GET', 'catalogo', null, 40000);
      ponCatalogo(c); S.sello = c.sello === undefined ? e.sello : c.sello; nuevo = true;
    }
    S.estado = e; fallos = 0; S.error = ''; S.cortada = false; S.listo = true; S.deCopia = false;
    if (nuevo) requestIdleCallback(guardaCopia, { timeout: 3000 }); // cuando la tele no tenga nada que pintar
    miraTareas(e.tareas);
    if (!S.visitado) { S.visitado = true; api('POST', 'visita', {}).then(sondea, () => { S.visitado = false; }); }
    // Tras un borrado de la tele faltan todas: se avisa una vez
    if (!S.avisadoCopia && e.faltan && e.faltan === e.copiadas && !e.cargando) { S.avisadoCopia = true; aviso(tr('Tienes ') + cuantas(e.faltan, tr('app guardada'), tr('apps guardadas')) + tr(' sin instalar. Restáuralas en Ajustes, en «Tus apps».'), 'info', 10000); }
    if (S.refrescando && !e.cargando && e.refresco && e.refresco.n > S.refN) {
      S.refrescando = false; ocupaRefresco(); const r = e.refresco;
      aviso(!r.ok ? tr('No se pudo leer ningún repositorio: se conserva el catálogo anterior') : tr('Catálogo actualizado: ') + (r.nuevas ? cuantas(r.nuevas, tr('app nueva'), tr('apps nuevas')) : tr('sin novedades')), r.ok ? 'bien' : 'mal', r.ok ? undefined : 8000);
    }
    if ((nuevo || acaba) && S.seccion === 'ajustes') cargaRepos();
    if (nuevo && S.ficha) cargaFicha();
  } catch (e) { fallos++; if (S.listo) S.cortada = fallos > 1; else if (fallos > 3) S.error = e.message; }
  const quieto = S.intacta && S.listo;
  pinta();
  if (quieto) enfocaPrimero();
}
function enfocaPrimero() {
  if (visible() !== 'inicio' || Foco.capa()) return;
  const b = $('[data-primero]', pantallas.inicio); if (b) { S.intacta = false; Foco.enfoca(b); }
}
function ponCatalogo(c) {
  const sirve = (a) => a && typeof a.id === 'string';
  S.apps = (Array.isArray(c.apps) ? c.apps : []).filter(sirve);
  for (const a of S.apps) { a._t = plano(titulo(a)); a._todo = [a._t, plano(a.resumen), plano(a.repo), plano(nombreCat(a.cat)), a.id.toLowerCase()].join(' '); }
  const puestos = (campo, orden) => { const l = S.apps.slice().sort(orden); l.forEach((a, i) => { a[campo] = i; }); };
  for (const a of S.apps) a._n = a._f = -1;
  puestos('_n', porNombre); puestos('_f', porFama);
  S.mapa = new Map(S.apps.map((a) => [a.id, a])); S.sueltas = (Array.isArray(c.sueltas) ? c.sueltas : []).filter(sirve);
}
// Copia del último catálogo: al abrir se pinta al instante, sin esperar al servicio; luego se sustituye por lo que él diga.
const COPIA = 'bazar.copia';
function guardaCopia() {
  if (!S.apps.length) return;
  try { localStorage.setItem(COPIA, JSON.stringify({ v: 1, apps: S.apps.map(({ _t, _todo, _n, _f, ...a }) => a), sueltas: S.sueltas, estado: Object.assign({}, S.estado, { tareas: [], cargando: false }) })); }
  catch (e) { try { localStorage.removeItem(COPIA); } catch (x) { /* sin memoria */ } } // no cabe: se arranca como siempre
}
function recuperaCopia() {
  try {
    const c = JSON.parse(localStorage.getItem(COPIA));
    if (!c || c.v !== 1 || !c.estado) return;
    ponCatalogo(c); if (!S.apps.length) return;
    S.estado = Object.assign({}, c.estado, { tareas: [] }); S.listo = true; S.deCopia = true;
  } catch (e) { S.apps = []; S.sueltas = []; S.mapa = new Map(); S.listo = false; }
}

// Puntero pegado a un borde: a los lados avanza la fila; arriba (bajo la barra) y abajo, la pantalla. Hasta que se aparta.
const Puntero = {
  orilla: true,
  pon(si) { this.orilla = si; try { localStorage.setItem('bazar.orilla', si ? '1' : '0'); } catch (e) { /* sin memoria */ } }
};
try { Puntero.orilla = localStorage.getItem('bazar.orilla') !== '0'; } catch (e) { /* encendido */ }
// Las flechas de las filas son solo para el puntero: se esconden mientras se usa el mando
document.addEventListener('mousemove', () => document.documentElement.classList.add('puntero'));
document.addEventListener('keydown', () => document.documentElement.classList.remove('puntero'), true);
const BORDE = 90, ARRIBA = 170, PASO = 900; // px de margen (lados y abajo), franja de arriba y px por segundo
const sube = (e) => e && e.scrollHeight > e.clientHeight + 1 && /auto|scroll|hidden/.test(getComputedStyle(e).overflowY);
function destinoOrilla(ev) {
  const t = ev.target;
  if (!Puntero.orilla || !t.closest || Foco.capa() || t.closest('#barra')) return null;
  const pista = t.closest('.pista'), lado = ev.clientX <= BORDE ? -1 : ev.clientX >= innerWidth - BORDE ? 1 : 0;
  if (pista && lado) return { el: pista, eje: 'left', lado };
  const v = ev.clientY <= ARRIBA ? -1 : ev.clientY >= innerHeight - BORDE ? 1 : 0, p = pantallas[visible()];
  const el = v && [t.closest('[data-sy]'), p, ...$$('[data-sy]', p)].find(sube);
  return el ? { el, eje: 'top', lado: v } : null;
}
let orilla = null;
function paraOrilla(enfoca) {
  if (!orilla) return;
  cancelAnimationFrame(orilla.id); const { x, y } = orilla; orilla = null;
  const e = enfoca && document.elementFromPoint(x, y), f = e && e.closest('.tarjeta'); if (f) Foco.enfoca(f, true);
}
function avanzaOrilla(ahora) {
  const o = orilla; if (!o) return;
  if (!o.el.isConnected || Foco.capa()) return paraOrilla();
  o.el.scrollBy({ [o.eje]: o.lado * PASO * Math.min(50, ahora - o.antes) / 1000, behavior: 'instant' }); o.antes = ahora;
  o.id = requestAnimationFrame(avanzaOrilla);
}
document.addEventListener('mousemove', (ev) => {
  const d = destinoOrilla(ev);
  if (!d) return paraOrilla();
  if (orilla && orilla.el === d.el && orilla.eje === d.eje && orilla.lado === d.lado) { orilla.x = ev.clientX; orilla.y = ev.clientY; return; }
  paraOrilla(); orilla = Object.assign(d, { x: ev.clientX, y: ev.clientY, antes: performance.now() }); orilla.id = requestAnimationFrame(avanzaOrilla);
});
document.addEventListener('keydown', () => paraOrilla(), true);
document.addEventListener('wheel', () => paraOrilla(), { passive: true });
document.addEventListener('mouseout', (ev) => { if (!ev.relatedTarget) paraOrilla(); });
document.addEventListener('cursorStateChange', (ev) => { if (ev.detail && !ev.detail.visibility) paraOrilla(true); }); // la tele esconde el puntero

for (const id of ['inicio', 'catalogo', 'buscar', 'mias', 'actualizaciones', 'ajustes', 'ficha']) creaPantalla(id);
Foco.atras(atras); Foco.enfocado((e) => { pintaPie(); Extra.ambiente(e); });
document.addEventListener('keydown', () => { S.intacta = false; }, true);
document.addEventListener('focusin', () => pintaPie());
// Cada vez que se abre la tienda (o vuelve a primer plano) se mira si hay una versión suya
let mirandoNueva = false;
async function avisaNueva() {
  if (mirandoNueva) return; mirandoNueva = true;
  try {
    const n = await api('POST', 'propia', {}, 40000);
    if (!n.hay) return;
    await sondea();
    if (document.hidden || Foco.capa() || tareaDe(YO)) return;
    const texto = tr('Tienes la {x} y ya está la {y}. Al actualizarse, la tienda se cierra: vuelve a abrirla después. Los cambios están en Actualizaciones.').replace('{x}', n.instalada).replace('{y}', n.version);
    if (await dialogo('subir', tr('Hay una versión nueva de Bazar TV'), texto, tr('Actualizar'), false, tr('Más tarde'))) { ve('actualizaciones'); await instala(YO); }
  } catch (e) { /* sin red o sin servicio: se mirará la próxima vez */ }
  finally { mirandoNueva = false; }
}
document.addEventListener('visibilitychange', () => { if (!document.hidden) { sondea(); avisaNueva(); } });
recuperaCopia(); muestraPantalla(); pinta(); if (S.deCopia) { enfocaPrimero(); S.intacta = true; }
performance.mark('bazar-pintada'); sondea(); avisaNueva();

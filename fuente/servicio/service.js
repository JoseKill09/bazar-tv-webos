const http = require('http'), fs = require('fs'), path = require('path'), os = require('os'), crypto = require('crypto');
const Manual = require('./manual'), C = require('./catalogo'), idDelIpk = require('./ipk'), Novedades = require('./novedades');
const Categorias = require('./categorias'), Emparejador = require('./emparejar'), PuertaMovil = require('./movil'), Red = require('./red'), Disco = require('./disco');
// fs.rmSync no existe antes de Node 14.14
const quita = (p) => { if (fs.rmSync) return fs.rmSync(p, { recursive: true, force: true }); try { if (fs.lstatSync(p).isDirectory()) fs.rmdirSync(p, { recursive: true }); else fs.unlinkSync(p); } catch (e) { if (e.code !== 'ENOENT') throw e; } };
// Simulador para desarrollo. construir.py cambia esta línea por «const SIM = false;» en el IPK; además se ignora si existe la herramienta de la tele.
const SIM = process.env.BAZAR_SIMULADO === '1' && !fs.existsSync('/usr/bin/luna-send-pub');
if (SIM) C.permiteLocal();
if (SIM && process.env.BAZAR_SIN_STATFS === '1') Disco.fija({ statfs: false }); // prueba: el camino de df aunque Node tenga statfsSync
if (SIM && process.env.BAZAR_DF) Disco.fija({ df: [process.env.BAZAR_DF] });
const tele = SIM ? require(process.env.BAZAR_TELE) : require('./tele');
const DATOS = SIM ? process.env.BAZAR_DATOS : '/media/internal/.bazar-tv', TMP = SIM ? os.tmpdir() : '/tmp';
process.on('unhandledRejection', (e) => console.error('PROMESA SIN CAPTURAR', e)); // última red: un descuido no debe cerrar la tienda
const YO = 'tv.bazar.app', VERSION = '1.1.1', TOPE = 400e6;

// ---------- Estado en disco
fs.mkdirSync(DATOS, { recursive: true, mode: 0o700 });
// Carpeta propia en cada arranque: la de un servicio anterior puede ser de otro usuario
for (const f of fs.readdirSync(TMP)) if (/^bazar-tv-/.test(f)) try { quita(path.join(TMP, f)); } catch (e) {}
const BAJADAS = fs.mkdtempSync(path.join(TMP, 'bazar-tv-')); fs.chmodSync(BAJADAS, 0o755); // el instalador de la tele tiene que poder leerla
const lee = (n, def) => { try { return JSON.parse(fs.readFileSync(path.join(DATOS, n), 'utf8')); } catch (e) { return def; } };
const guarda = (n, d) => { const f = path.join(DATOS, n); try { const fd = fs.openSync(f + '.tmp', 'w', 0o600); try { fs.writeFileSync(fd, JSON.stringify(d)); fs.fsyncSync(fd); } finally { fs.closeSync(fd); } fs.renameSync(f + '.tmp', f); } catch (e) { console.error('guardar', n, e.message); } };
// Lo leído del disco también se revisa: un archivo dañado no puede impedir el arranque
const objeto = (v) => (v && typeof v === 'object' && !Array.isArray(v) ? v : {}), lista = (v) => (Array.isArray(v) ? v : []), leido = objeto(lee('ajustes.json', {}));
const ajustes = {
  apagados: lista(leido.apagados).filter((u) => typeof u === 'string'),
  propios: lista(leido.propios).filter((r) => r && typeof r.nombre === 'string' && typeof r.url === 'string' && C.enlace(r.url) === r.url).map(({ nombre, url }) => ({ nombre, url })),
  seguidos: Object.assign(Object.create(null), objeto(leido.seguidos)), ultima: Number(leido.ultima) || 0,
  ocultas: lista(leido.ocultas).filter((x) => typeof x === 'string'), fijadas: lista(leido.fijadas).filter((x) => typeof x === 'string'),
  categorias: Object.assign(Object.create(null), objeto(leido.categorias)), visita: { ultima: Number(objeto(leido.visita).ultima) || 0, anterior: Number(objeto(leido.visita).anterior) || 0 },
  serie: String(leido.serie || ''), movil: leido.movil === true, renovar: leido.renovar === true, renovada: Number(leido.renovada) || 0,
  telefonos: lista(leido.telefonos).filter((x) => x && typeof x.id === 'string' && typeof x.hash === 'string' && typeof x.nombre === 'string').map((x) => ({ id: x.id, nombre: x.nombre, hash: x.hash, alta: Number(x.alta) || 0, visto: Number(x.visto) || 0 }))
};
const guardaAjustes = () => guarda('ajustes.json', ajustes);
const DE_SERIE = SIM && process.env.BAZAR_REPOS ? JSON.parse(process.env.BAZAR_REPOS) : require('./repos');
// Los tuyos que viajan dentro de la app: fijos como los de serie, pero marcados como propios
for (const r of SIM ? [] : require('./mis-repos')) if (!DE_SERIE.some((x) => x.url === r.url)) DE_SERIE.push({ nombre: r.nombre, url: r.url, nivel: 'propio' });
const CANAL = (SIM && process.env.BAZAR_CANAL) || require('./repos').CANAL; // en el simulador se puede probar otro canal
const PROPIO = (SIM && process.env.BAZAR_PROPIO) || require('./repos').PROPIO; C.fijaPropio(PROPIO);
// tv.bazar.app y sus servicios: ningún paquete ajeno puede llamarse así
const esMio = (id) => String(id).toLowerCase() === YO || String(id).toLowerCase().startsWith(YO + '.');
const TOKEN_TELE = Emparejador.aleatorio(32);
let info = {}, instaladas = [], apps = new Map(), sello = 0, cargando = false, estadoRepos = {}, puerto = 0;
const cambia = () => { sello = Math.max(Date.now(), sello + 1); };
const cacheRepos = {};
for (const [u, f] of Object.entries(objeto(lee('catalogo.json', {})))) if (Array.isArray(f)) cacheRepos[u] = f.filter(C.fichaValida);

// ---------- Red
const abreUrl = (url, ms, corte, cabeceras, tolera, identidad) => Red.abre(url, { ms, corte, cabeceras, tolera, identidad, agente: 'BazarTV/' + VERSION });
const baja = async (url, tope, ms) => leeCuerpo(await abreUrl(url, ms || 25000), tope);
async function leeCuerpo(r, tope) {
  const t = []; let n = 0; if (!r.body) return '';
  for await (const b of r.body) { n += b.length; if (n > tope) throw new Error('respuesta demasiado grande'); t.push(b); }
  return Buffer.concat(t).toString('utf8').replace(/^\ufeff/, '');
}

// ---------- Catálogo
const repos = () => DE_SERIE.map((r) => Object.assign({ serie: true, nivel: 'autor' }, r)).concat(ajustes.propios.filter((p) => !DE_SERIE.some((r) => r.url === p.url)).map((r) => Object.assign({}, r, { nivel: 'propio' }))).map((r) => Object.assign({}, r, { activo: !ajustes.apagados.includes(r.url) }));
const TABLA = objeto(require('./categorias.json'));
const clasifica = (a) => Categorias.clasifica(Object.assign({}, a, { cat: a.catRepo }), ajustes.categorias[a.id], TABLA).cat;
function monta(aMedias) {
  const pasa = (r, f) => (r.url === PROPIO || !esMio(f.id)) && (r.nivel === 'propio' || !C.esAdulta(f)); // la tienda solo se actualiza desde su repositorio; las apps para adultos, solo si el usuario añade uno que las traiga
  apps = new Map(C.une(repos().filter((r) => r.activo && cacheRepos[r.url]).map((r) => ({ repo: r, fichas: cacheRepos[r.url].filter((f) => pasa(r, f)) })), info.sdkVersion, datos).filter((a) => !a.rota || instaladas.some((i) => i.id === a.id)).map((a) => { a.catRepo = a.cat; a.cat = clasifica(a); return [a.id, a]; }));
  if (!aMedias) estrena(); // a medio cargar, lo que falta no debe contar luego como nuevo
  larga.clear(); cambia();
}
// Cuándo apareció cada app en el catálogo. Las de la primera vez no cuentan como nuevas.
const vistos = Object.assign(Object.create(null), objeto(lee('vistos.json', {})));
function estrena() {
  const primera = !Object.keys(vistos).length, ahora = primera ? 1 : Date.now(); let hay = false;
  for (const id of apps.keys()) if (id !== YO && !vistos[id]) { vistos[id] = ahora; hay = true; }
  if (hay) guarda('vistos.json', vistos);
}
// Versiones que se han visto instaladas y de dónde salen, para poder volver a la anterior
const historial = Object.assign(Object.create(null), objeto(lee('historial.json', {})));
function recuerdaVersiones() {
  let hay = false;
  for (const i of instaladas) {
    const a = apps.get(i.id); if (!a || i.id === YO) continue;
    const de = a.origenes.filter((o) => o.sha && C.compara(o.version, i.version) === 0), o = de.find((x) => x.repo === ajustes.seguidos[i.id]) || de[0];
    const l = lista(historial[i.id]);
    if (!o || (l[0] && l[0].version === o.version)) continue;
    historial[i.id] = [{ version: o.version, ipk: o.ipk, sha: o.sha, tam: o.tam, repo: o.repo, repoNombre: o.repoNombre, root: o.root }].concat(l.filter((x) => x.version !== o.version)).slice(0, 3); hay = true;
  }
  if (hay) guarda('historial.json', historial);
}
function anterior(id) {
  const i = instaladas.find((x) => x.id === id);
  return (i && lista(historial[id]).find((x) => x && typeof x.ipk === 'string' && C.enlace(x.ipk) === x.ipk && typeof x.sha === 'string' && C.compara(x.version, i.version) < 0)) || null;
}
const motivo = (e) => (e.name === 'TimeoutError' ? 'Tardó demasiado en responder' : e.name === 'SyntaxError' ? 'No es un JSON válido' : e.corte ? 'La conexión se cortó' : C.texto(e.message, 120));
// datos.json del robot: se guarda en disco con su ETag y se valida entero; sin él (404, sin red, dañado) todo sigue igual y en silencio
let reintentar = 0, datos = null, datosCrudos = objeto(lee('datos.json', {})), incompleta = false, viejo = false;
if (typeof datosCrudos.texto === 'string') datos = C.validaDatos(datosCrudos.texto); else datosCrudos = {};
const URL_DATOS = SIM && process.env.BAZAR_DATOS ? process.env.BAZAR_DATOS : 'https://raw.githubusercontent.com/JoseKill09/bazar-tv-webos/index/datos.json';
async function leeDatos() {
  try {
    const r = await abreUrl(URL_DATOS, 15000, null, datosCrudos.etag && datos ? { 'If-None-Match': datosCrudos.etag } : null, [304, 404, 410]);
    if (r.status !== 200) { r.descarta(); return; }
    const texto = await leeCuerpo(r, 4e6), nuevo = C.validaDatos(texto);
    if (!nuevo) return; // dañado: se conserva la última copia buena
    datos = nuevo; datosCrudos = { etag: r.headers.get('etag') || '', texto }; guarda('datos.json', datosCrudos);
  } catch (e) { /* sin red o sin archivo: se sigue con lo que haya */ }
}
async function cargaRepo(r) {
  let f, mal, aviso; try { f = await C.leeRepo(r, baja, (a) => { aviso = a; }, cacheRepos[r.url]); } catch (e) { mal = motivo(e); }
  if (!f && r.url === PROPIO && /^HTTP (404|410)$/.test(mal)) { f = []; mal = ''; } // sin índice para esta tele: aún no hay versión, y no es un error que enseñar
  if (!repos().some((x) => x.url === r.url)) return false; // lo quitaron mientras se leía
  if (f && f.incompleta) incompleta = true; // algún manifiesto falló por red: se conservó su ficha anterior y se reintenta pronto
  if (aviso && f && f.length < (cacheRepos[r.url] || []).length / 2) { f = null; mal = 'El archivo está dañado; se conserva la última copia'; }
  if (f) cacheRepos[r.url] = f;
  estadoRepos[r.url] = f ? Object.assign({ ok: true, n: f.length }, aviso && { error: aviso }, f.incompleta && { incompleta: true }) : { ok: false, error: mal, n: (cacheRepos[r.url] || []).length };
  return !!f;
}
// Resultado de la última lectura de repositorios (para avisar tras «Actualizar catálogo»). «nuevas» son apps que no estaban en el catálogo; no tiene que ver con «nueva» (visitas).
let refresco = { n: 0, nuevas: 0, ok: null };
async function refresca() {
  if (cargando) return; cargando = true;
  const antesIds = new Set(apps.keys()); let leido = false; incompleta = false;
  try {
    await leeDatos();
    const l = repos().filter((r) => r.activo), antes = apps.size ? [] : l.filter((r) => r.nivel === 'oficial'); // la primera vez, el oficial se enseña ya
    const bien = await C.limita(antes, 3, cargaRepo); if (bien.some(Boolean)) monta(true);
    bien.push(...await C.limita(l.filter((r) => !antes.includes(r)), 10, cargaRepo)); const hay = new Set(repos().map((r) => r.url));
    for (const u of Object.keys(cacheRepos)) if (!hay.has(u)) delete cacheRepos[u];
    leido = bien.some(Boolean);
    if (bien.some(Boolean)) { ajustes.ultima = Date.now(); ajustes.serie = SERIE; } // sin red no cuenta: se reintenta en unos minutos
    viejo = !leido; reintentar = incompleta ? Date.now() + 30 * 60e3 : 0; // con manifiestos que fallaron por red, se vuelve a intentar en media hora
    guarda('catalogo.json', cacheRepos); guardaAjustes(); monta(); recuerdaVersiones();
  } catch (e) { console.error('refrescar', e); } finally { refresco = { n: refresco.n + 1, nuevas: antesIds.size && leido ? [...apps.keys()].filter((id) => id !== YO && !antesIds.has(id)).length : 0, ok: leido }; cargando = false; }
}
const SERIE = require('crypto').createHash('sha256').update(DE_SERIE.map((r) => r.url).join('\n')).digest('hex').slice(0, 16); // una versión nueva puede traer otros repositorios
const toca = () => !apps.size || ajustes.serie !== SERIE || Math.abs(Date.now() - ajustes.ultima) > 6 * 3600e3 || (reintentar > 0 && Date.now() > reintentar); // abs: el reloj de la tele puede saltar atrás
// Lo último que dijo la tele: permite contestar nada más arrancar, sin esperar a preguntarle otra vez
const recordado = objeto(lee('tele.json', {}));
info = objeto(recordado.info); instaladas = lista(recordado.instaladas).filter((x) => x && typeof x.id === 'string' && typeof x.version === 'string');
const recuerda = () => guarda('tele.json', { info, instaladas });
let infoFresca = false;
// ¿Tiene la tele root? Solo lo sabe Homebrew Channel; sin él, sin respuesta o con error se da por no. Nunca bloquea nada.
let conRoot = false, mirandoRaiz = false;
async function miraRaiz() {
  if (mirandoRaiz) return; mirandoRaiz = true;
  try { const r = (await tele.raiz()) === true; if (r !== conRoot) { conRoot = r; cambia(); } } catch (e) { if (conRoot) { conRoot = false; cambia(); } }
  finally { mirandoRaiz = false; }
}
// ---------- Copia de tus apps: se rellena sola y SOLO se borra algo si lo quitas desde Bazar TV.
// Así, cuando la tele borra las apps al caducar el modo desarrollador, la lista sigue entera.
const copia = lista(objeto(lee('copia.json', {})).apps).filter((x) => x && typeof x.id === 'string').map((x) => ({ id: x.id, titulo: C.texto(x.titulo, 80) || x.id, version: String(x.version || ''), repo: typeof x.repo === 'string' ? x.repo : '' }));
const guardaCopia = () => { guarda('copia.json', { apps: copia }); exporta(); cambia(); };
function apunta() {
  let cambiada = false;
  for (const i of instaladas) {
    if (i.id === YO) continue;
    const vieja = copia.find((x) => x.id === i.id), n = { id: i.id, titulo: i.titulo, version: i.version, repo: ajustes.seguidos[i.id] || (vieja ? vieja.repo : '') };
    if (!vieja) { copia.push(n); cambiada = true; } else if (JSON.stringify(vieja) !== JSON.stringify(n)) { Object.assign(vieja, n); cambiada = true; }
  }
  if (cambiada) guardaCopia();
}
const olvida = (vale) => { const antes = copia.length; for (let k = copia.length - 1; k >= 0; k--) if (vale(copia[k])) copia.splice(k, 1); if (copia.length !== antes) guardaCopia(); };
// Tus repositorios, en un archivo legible para poder traerlos al ordenador e incluirlos en la app (sin direcciones que lleven claves)
const EXPORTA = SIM ? path.join(DATOS, 'repos-exportados.json') : '/media/internal/.bazar-tv-repos.json';
function exporta() {
  const l = DE_SERIE.filter((r) => r.nivel === 'propio').concat(ajustes.propios).filter((r) => !/[?@]/.test(r.url)).map(({ nombre, url }) => ({ nombre, url }));
  try { fs.writeFileSync(EXPORTA, JSON.stringify(l), { mode: 0o644 }); fs.chmodSync(EXPORTA, 0o644); } catch (e) { console.error('exportar', e.message); }
}
function faltan() {
  return copia.filter((x) => !instaladas.some((i) => i.id === x.id)).map((x) => {
    const guardado = ajustes.seguidos[x.id] || x.repo, a = apps.get(x.id), o = a && C.elige(a, guardado);
    const otro = !!o && !!guardado && o.repo !== guardado && !(o.sha && a.origenes.some((y) => y.repo === guardado && y.sha === o.sha));
    const estado = !o ? 'sincatalogo' : otro ? 'origen' : o.compatible === false ? 'incompatible' : !o.sha ? 'sinhuella' : 'lista';
    return { id: x.id, titulo: x.titulo, version: x.version, estado, root: !!o && o.root === true && !conRoot }; // (restaurar: solo cuenta lo que pide root; lo no indicado se avisa al instalar cada una)
  });
}
async function miraInstaladas() {
  try {
    const l = (await tele.lista()).filter((x) => x && typeof x.id === 'string').map((x) => ({ id: x.id, version: String(x.version || '0'), titulo: C.texto(x.titulo, 80) || x.id, ocupa: ocupaInstalada(x.id) }));
    if (JSON.stringify(l) !== JSON.stringify(instaladas)) { instaladas = l; recuerda(); cambia(); }
    apunta(); recuerdaVersiones();
  } catch (e) { console.error('listar', e.message); }
}
async function miraInfo() {
  if (infoFresca) return;
  try { const i = await tele.info(), n = { modelName: i.modelName, sdkVersion: i.sdkVersion, firmwareVersion: i.firmwareVersion }, cambiada = JSON.stringify(n) !== JSON.stringify(info); infoFresca = true; if (cambiada) { info = n; recuerda(); if (sello) monta(); } } catch (e) { console.error('info', e.message); }
}
// Lo que hay instalado. De la propia tienda manda la versión que está corriendo
const puesta = (id) => { const i = instaladas.find((x) => x.id === id); return id === YO ? Object.assign({ id }, i, { version: VERSION }) : i; };
// ¿Instalar `o` cambia de dónde viene la app? Devuelve el nombre del origen anterior ('' si no se sabe) o null si no cambia.
// Se pregunta cuando la app ya está instalada y la versión viene de un repositorio distinto al que seguías (o no se sabe de cuál se instaló
// y alguien ofrece una versión mayor). Si el archivo es el mismo (misma huella) que el del repositorio seguido, no hay nada que preguntar.
const nombreRepo = (url) => { const r = repos().find((x) => x.url === url); return r ? r.nombre : ''; };
function cambioDeOrigen(a, o, instalada) {
  if (a.id === YO || !o) return null;
  const inst = instalada === undefined ? puesta(a.id) : instalada, seguido = ajustes.seguidos[a.id];
  if (!inst) return null;
  if (seguido) {
    if (o.repo === seguido || (o.sha && a.origenes.some((x) => x.repo === seguido && x.sha === o.sha))) return null;
    return nombreRepo(seguido) || ''; // el repositorio que seguías puede haber desaparecido
  }
  return C.compara(o.version, inst.version) > 0 ? '' : null;
}
// La tienda solo se actualiza con una versión firmada por una de las llaves incluidas en ella; sin llaves o sin firma válida, nada
const firmaOk = (o) => !!o && C.firmaValida(SIM, YO, o.version, o.sha, o.firma, CANAL);
function resumen(a) {
  const inst = puesta(a.id), o = C.elige(a, ajustes.seguidos[a.id]), cambio = cambioDeOrigen(a, o, inst);
  return {
    cambiaOrigen: cambio !== null, origenAnterior: cambio || '',
    // Hay una versión mayor, pero viene de otro sitio (p. ej. se instaló desde un archivo): se ofrece y se pregunta; nunca cuenta como actualización automática
    otraVersion: !!inst && cambio !== null && a.id !== YO && !ajustes.fijadas.includes(a.id) && o.compatible !== false && C.compara(o.version, inst.version) > 0,
    ocupa: (inst && inst.ocupa) || 0, id: a.id, titulo: a.titulo, resumen: a.resumen, icono: a.icono, cat: a.cat, captura: a.capturas[0] || '', descargas: a.descargas, version: o.version, tam: o.tam, repo: o.repoNombre, nivel: o.nivel, sinHuella: !o.sha,
    root: o.root === true, compatible: o.compatible, instalada: inst ? inst.version : '', actualiza: !!inst && cambio === null && (a.id !== YO || firmaOk(o)) && !ajustes.fijadas.includes(a.id) && o.compatible !== false && C.compara(o.version, inst.version) > 0,
    autor: a.autor || '', estrellas: a.estrellas || 0, actividad: a.actividad || 0, archivada: !!a.archivada, matriz: a.matriz || '', matrizUrl: a.matrizUrl || '', forks: a.forks || [], descargas30: a.descargas30 || 0,
    oculta: ajustes.ocultas.includes(a.id), fijada: ajustes.fijadas.includes(a.id), nueva: !!ajustes.visita.anterior && vistos[a.id] > ajustes.visita.anterior
  };
}
const actualizables = () => [...new Set(instaladas.map((i) => i.id).concat(YO))].filter((id) => apps.has(id) && resumen(apps.get(id)).actualiza).length;
function espacio() { if (SIM && process.env.BAZAR_LIBRE) return { libre: Number(process.env.BAZAR_LIBRE), total: 1e9 }; return Disco.libre(SIM ? '/' : __dirname); }

// ---------- Cola de tareas (una cada vez)
const tareas = []; let nTarea = 0, trabajando = false;
const fallo = (m, codigo, motivo, extra) => Object.assign(new Error(m), { publico: true, codigo: codigo || 400 }, motivo ? { motivo, extra } : {}); // «motivo»: texto estable para que los clientes distingan avisos sin leer el mensaje
function encola(t) {
  if (tareas.some((x) => x.id === t.id && !x.fin)) throw fallo('Ya hay una tarea en marcha para esta app');
  if (tareas.some((x) => x.id === YO && !x.fin)) throw fallo('Bazar TV se está actualizando: espera a que termine');
  t = Object.assign({ n: ++nTarea, estado: 'espera', pct: 0, fin: false }, t); tareas.push(t); t.corte = Red.corte();
  while (tareas.length > 30 && tareas[0].fin) tareas.shift();
  trabaja(); return t;
}
const encolaSuelto = (origen, titulo, quien) => encola({ tipo: 'instalar', id: 'ipk:' + (nTarea + 1), manual: true, titulo, origen, quien }).n;
// El archivo llega tal cual desde el teléfono, sin pasar por memoria
let subiendo = false;
async function recibeIpk(q, nombre, quien) {
  const tam = Number(q.headers['content-length']);
  if (subiendo) throw fallo('Ya se está enviando otro archivo', 409);
  if (!(tam > 0)) throw fallo('El archivo está vacío');
  if (tam > TOPE) throw fallo('El archivo es demasiado grande', 413);
  await frescoDisco(); if (subiendo) throw fallo('Ya se está enviando otro archivo', 409);
  if (tam + MARGEN > sitioTemporal()) throw fallo('No queda espacio temporal en la tele para recibirlo', 413);
  subiendo = true;
  const f = path.join(BAJADAS, 'movil-' + crypto.randomBytes(6).toString('hex') + '.ipk'), limpio = Manual.nombre(nombre);
  try {
    let n = 0; const fd = fs.openSync(f, 'wx', 0o644);
    try { for await (const b of q) { n += b.length; if (n > tam || fs.writeSync(fd, b) !== b.length) throw fallo('No queda espacio temporal en la tele'); } } finally { fs.closeSync(fd); }
    if (n !== tam) throw fallo('El archivo no ha llegado entero');
    if (!idDelIpk(f)) throw fallo('El archivo no es un IPK válido');
    return { tarea: encolaSuelto({ archivo: f, tam }, limpio, quien), nombre: limpio };
  } catch (e) { quita(f); if (e.publico) throw e; throw fallo(e.code === 'ENOSPC' ? 'No queda espacio temporal en la tele' : 'El archivo no ha llegado entero'); }
  finally { subiendo = false; }
}
// Historial: lo que se ha instalado, actualizado o quitado, quién lo pidió y desde qué repositorio (200 como mucho)
const apuntes = lista(objeto(lee('apuntes.json', {})).lista).filter((x) => x && typeof x.id === 'string' && Number.isFinite(x.cuando)).map((x) => ({ cuando: x.cuando, id: x.id, titulo: C.texto(x.titulo, 80), version: C.texto(String(x.version || ''), 30), repo: C.texto(x.repo, 80), quien: C.texto(x.quien, 40) || 'Tele', quita: x.quita === true })).slice(-200);
function apunta1(t) {
  const o = t.origen || {}; apuntes.push({ cuando: Date.now(), id: String(t.id).slice(0, 128), titulo: C.texto(t.titulo, 80), version: t.tipo === 'quitar' ? '' : C.texto(String(o.version || ''), 30), repo: t.tipo === 'quitar' || t.manual ? '' : C.texto(o.repoNombre, 80), quien: !t.quien || t.quien === 'la tele' ? 'Tele' : C.texto(t.quien, 40), quita: t.tipo === 'quitar' });
  while (apuntes.length > 200) apuntes.shift(); guarda('apuntes.json', { lista: apuntes });
}
async function trabaja() {
  if (trabajando) return; trabajando = true;
  let t;
  while ((t = tareas.find((x) => !x.fin))) {
    let mal = null; try { await (t.tipo === 'quitar' ? hazQuitar(t) : hazInstalar(t)); } catch (e) { mal = e; }
    await miraInstaladas(); // antes de darla por acabada, para que la interfaz ya vea la lista nueva
    if (!mal) { t.estado = 'hecho'; t.pct = 100; try { apunta1(t); } catch (e) { console.error('historial', e.message); } }
    else { t.estado = t.cancelada ? 'cancelada' : 'error'; t.error = t.cancelada ? '' : C.texto(mal.name === 'TimeoutError' ? 'La descarga tardó demasiado' : /no available space|not enough (free )?space/i.test(mal.message) ? 'No hay espacio en la tele para instalarla. Libera sitio desde «Mis apps».' : mal.message, 200); }
    t.fin = true; t.cuando = Date.now(); cambia();
  }
  trabajando = false;
}
async function hazQuitar(t) { t.estado = 'quitando'; await tele.quita(t.id); delete ajustes.seguidos[t.id]; guardaAjustes(); olvida((x) => x.id === t.id); }
const sitioTemporal = () => { if (SIM && process.env.BAZAR_TMP_LIBRE) try { return Number(fs.readFileSync(process.env.BAZAR_TMP_LIBRE, 'utf8')); } catch (e) { /* sin archivo: el real */ } const e = Disco.libre(BAJADAS); return e ? e.libre : Infinity; }; // sin saberlo, no se bloquea nada
// Antes de decidir sobre una instalación se pide una lectura reciente del disco (con statfs no hace falta; con df, sin bloquear nunca más de unos segundos)
const frescoDisco = async () => { try { await Promise.all([Disco.fresco(SIM ? '/' : __dirname, 3000), Disco.fresco(BAJADAS, 3000)]); } catch (e) { /* sin lectura: se sigue */ } };
const mb = (b) => (b >= 1e6 ? (b / 1e6).toFixed(1).replace('.', ',') + ' MB' : Math.ceil(b / 1e3) + ' kB');

// Cuánto ocupa una app ya instalada, sabido sin bajarla: un IPK acaba en data.tar.gz, y el final de un gzip dice su
// tamaño sin comprimir. Se piden solo la cabecera y esos últimos cuatro bytes.
const MARGEN = 5e6;
async function trozo(url, desde, hasta, corte) {
  const r = await abreUrl(url, 10000, corte, { Range: `bytes=${desde}-${hasta}` });
  if (r.status !== 206) { r.descarta(); return null; } // ese servidor no sirve trozos
  const partes = []; let n = 0;
  for await (const b of r.body) { n += b.length; if (n > hasta - desde + 1) return null; partes.push(b); }
  return Buffer.concat(partes);
}
async function ocupaIpk(o, corte) {
  try {
    const c = await trozo(o.ipk, 0, 8191, corte);
    if (!c || c.toString('latin1', 0, 8) !== '!<arch>\n') return null;
    for (let i = 8; i + 60 <= c.length;) {
      const nombre = c.toString('latin1', i, i + 16).trim().replace(/\/$/, ''), tam = Number(c.toString('latin1', i + 48, i + 58));
      if (!Number.isInteger(tam) || tam < 0) return null;
      if (nombre === 'data.tar.gz') { const fin = i + 60 + tam, u = await trozo(o.ipk, fin - 4, fin - 1, corte); return u && u.length === 4 ? u.readUInt32LE(0) : null; }
      i += 60 + tam + (tam & 1);
    }
  } catch (e) {} // si no se puede saber, se sigue con el tamaño de la descarga
  return null;
}
// Lo que ocupa cada app instalada. La jaula del servicio no deja mirar sus carpetas, así que sale del paquete
const medidas = objeto(lee('medidas.json', {})), intentadas = new Set(); let midiendo = false;
const ocupaInstalada = (id) => (Object.prototype.hasOwnProperty.call(medidas, id) ? Number(medidas[id].n) || 0 : 0);
const recuperable = ocupaInstalada; // al actualizar se libera la versión que había
async function mide() {
  if (midiendo) return; midiendo = true;
  let hay = false;
  try {
    for (const i of instaladas.slice()) {
      const a = apps.get(i.id), marca = i.id + '@' + i.version;
      if (!a || intentadas.has(marca) || (ocupaInstalada(i.id) && medidas[i.id].v === i.version)) continue;
      intentadas.add(marca);
      const o = a.origenes.find((x) => x.version === i.version) || C.elige(a, ajustes.seguidos[a.id]), c = corteEn(20000); let n; try { n = await ocupaIpk(o, c); } finally { c.libera(); }
      if (n && C.ID.test(i.id)) { medidas[i.id] = { v: i.version, n }; hay = true; }
    }
    if (hay) { guarda('medidas.json', medidas); instaladas = instaladas.map((i) => Object.assign({}, i, { ocupa: ocupaInstalada(i.id) })); cambia(); }
  } catch (e) { console.error('medir', e.message); }
  midiendo = false;
}
// Corte que se dispara solo a los «ms» (AbortSignal.timeout no existe en Node 12/16); libera() quita el reloj
function corteEn(ms) { const c = Red.corte(), t = setTimeout(() => c.abort(), ms); t.unref(); c.libera = () => clearTimeout(t); return c; }
const medidos = new Map(); // los tamaños ya preguntados, por versión
async function faltaSitio(o, id, corte) { // null si cabe o no se puede saber
  const e = espacio(); if (!e) return null;
  const clave = o.sha || o.ipk; let real = medidos.get(clave);
  if (real === undefined) { real = await ocupaIpk(o, corte); if (real) { if (medidos.size >= 500) medidos.clear(); medidos.set(clave, real); } }
  const libre = e.libre, sitio = libre + recuperable(id);
  return (real ? real + MARGEN > sitio : o.tam > sitio) ? { ocupa: real || 0, descarga: o.tam || 0, libre } : null;
}
const sinSitio = (real, libre, fin) => new Error(`No hay espacio en la tele: instalada ocupa ${mb(real)} y quedan ${mb(libre)}. ${fin}`);
// IPK suelto por enlace: aún no se sabe qué app es, así que solo se descarta lo que no cabría ni actualizando la mayor
async function compruebaEnlace(t) {
  const e = espacio(); if (!e || !t.origen.ipk) return;
  const real = await ocupaIpk(t.origen, t.corte), mayor = Math.max(0, ...instaladas.map((i) => i.ocupa || 0));
  if (real && real + MARGEN > e.libre + mayor) throw sinSitio(real, e.libre, 'No se ha descargado.');
}
// Ya descargado o recibido: se mira qué app es y se vuelve a comprobar el sitio, ahora con exactitud
function identifica(t, f, real) {
  if (!real || !C.ID.test(real)) throw new Error('El archivo no es un IPK válido');
  if (esMio(real)) throw new Error('Bazar TV no puede instalarse a sí misma');
  if (tareas.some((x) => x !== t && x.id === real && !x.fin)) throw new Error('Ya hay una tarea en marcha para esta app');
  t.id = real; if (apps.has(real)) t.titulo = apps.get(real).titulo;
  const e = espacio(), ocupa = Manual.ocupaArchivo(f);
  if (e && ocupa && ocupa + MARGEN > e.libre + recuperable(real)) throw sinSitio(ocupa, e.libre, 'No se ha instalado.');
  return ocupa;
}
async function compruebaSitio(t) {
  const f = await faltaSitio(t.origen, t.id, t.corte);
  if (f) throw new Error(f.ocupa ? `No hay espacio en la tele: instalada ocupa ${mb(f.ocupa)} y quedan ${mb(f.libre)}. No se ha descargado.` : `No hay espacio en la tele: la descarga ya pesa ${mb(f.descarga)} y quedan ${mb(f.libre)}. No se ha descargado.`);
}
// Si el origen elegido no responde, se prueba otro SOLO si es el mismo archivo (misma huella)
async function abreOrigen(t, o) {
  const a = apps.get(t.id), otros = a ? C.respaldos(a, o) : []; let ultimo;
  for (const x of [o].concat(otros)) {
    try { return await abreUrl(x.ipk, 15 * 60000, t.corte, null, null, true); /* IPK: sin compresión (content-length es el progreso) */ } catch (e) { ultimo = e; if (t.cancelada || (t.corte.aborted)) throw e; }
  }
  throw ultimo;
}
async function hazInstalar(t) {
  const o = t.origen, f = o.archivo || path.join(BAJADAS, t.n + '.ipk'), h = crypto.createHash('sha256');
  const corta = () => { if (t.cancelada) throw new Error('cancelada'); };
  try {
   let n = 0;
   if (!o.archivo) {
    corta(); t.estado = 'descargando'; await frescoDisco(); corta();
    await (t.manual ? compruebaEnlace(t) : compruebaSitio(t)); corta();
    const r = await abreOrigen(t, o), total = Number(r.headers.get('content-length')) || o.tam; let fd;
    try {
      if (total > TOPE) throw new Error('El archivo es demasiado grande');
      if (total > sitioTemporal()) throw new Error('No queda espacio temporal en la tele para descargarla');
      fd = fs.openSync(f, 'w', 0o644);
      let comprobado = 0;
      for await (const b of r.body) { corta(); n += b.length; if (n > TOPE) throw new Error('El archivo es demasiado grande'); if (n - comprobado >= 2e6) { comprobado = n; if (sitioTemporal() < MARGEN) throw new Error('No queda espacio temporal en la tele'); } // sin tamaño anunciado, el sitio se vigila durante la descarga
        h.update(b); if (fs.writeSync(fd, b) !== b.length) throw new Error('No queda espacio temporal en la tele'); if (total) t.pct = Math.min(99, Math.round(n / total * 100)); }
    } catch (e) { throw e.corte ? new Error('La descarga se cortó') : e.code === 'ENOSPC' ? new Error('No queda espacio temporal en la tele') : e; }
    finally { t.corte.abort(); if (fd !== undefined) fs.closeSync(fd); }
   }
    t.estado = 'comprobando';
    if (o.sha && h.digest('hex') !== o.sha) throw new Error(o.tam && Math.abs(n - o.tam) > o.tam / 20 ? `El repositorio anuncia ${mb(o.tam)} y ha llegado ${mb(n)}: su ficha está mal. No se ha instalado.` : 'El archivo no coincide con la huella del repositorio. No se ha instalado.');
    let ocupa = null, real = idDelIpk(f);
    if (real && !await idDelIpk.coincide(f, real)) real = null; // lo que dice ser y lo que instala tienen que ser lo mismo
    if (t.manual) { await frescoDisco(); ocupa = identifica(t, f, real); }
    if (!t.manual && !real) throw new Error('El archivo descargado no es un IPK válido');
    if (!t.manual && real !== t.id) throw new Error(`El paquete dice ser «${C.texto(real, 60)}» y no la app elegida. No se ha instalado.`);
    corta(); t.estado = 'instalando'; await tele.instala(t.id, f);
    if (t.manual) { delete ajustes.seguidos[t.id]; if (ocupa) { medidas[t.id] = { v: '', n: ocupa }; guarda('medidas.json', medidas); } }
    else ajustes.seguidos[t.id] = o.repo;
    if (t.fija && !ajustes.fijadas.includes(t.id)) ajustes.fijadas.push(t.id); // si vuelves atrás, no se vuelve a actualizar sola
    guardaAjustes();
  } finally { try { fs.unlinkSync(f); } catch (e) {} }
}

// ---------- Novedades
const API_GITHUB = SIM && process.env.BAZAR_GITHUB ? process.env.BAZAR_GITHUB : 'https://api.github.com';
const novedades = Novedades({
  api: API_GITHUB, cache: objeto(lee('novedades.json', {})), guarda: (d) => guarda('novedades.json', d),
  pide: async (url, cabeceras) => { const r = await abreUrl(url, 12000, null, cabeceras, [304, 403, 404, 410, 429]); return { codigo: r.status, cab: (n) => r.headers.get(n) || '', texto: r.ok ? await leeCuerpo(r, 6e6) : (r.descarta(), '') }; }
});

// Descargas de la propia tienda: la cuenta la lleva GitHub por cada archivo publicado. No se envía nada de esta tele.
const REPO_TIENDA = require('./repos').TIENDA;
let descargas = objeto(lee('descargas.json', {}));
async function cuentaDescargas() {
  const vale = Number.isFinite(descargas.n);
  if ((SIM && !process.env.BAZAR_GITHUB) || Math.abs(Date.now() - descargas.cuando) < 6 * 3600e3) return vale ? descargas.n : null;
  let n = vale ? descargas.n : null;
  try {
    const l = JSON.parse(await baja(`${API_GITHUB}/repos/${REPO_TIENDA}/releases?per_page=100`, 6e6, 8000));
    n = lista(l).reduce((t, r) => t + lista(r && r.assets).reduce((s, a) => s + (a && /\.ipk$/i.test(a.name) && !(/-webos\d\.ipk$/i.test(a.name) && !(CANAL && a.name.toLowerCase() === 'bazar-tv-' + CANAL + '.ipk')) ? Number(a.download_count) || 0 : 0), 0), 0);
  } catch (e) {} // sin publicar todavía, sin red o GitHub limitando: se vuelve a mirar más tarde
  descargas = { n, cuando: Date.now() }; guarda('descargas.json', descargas);
  return n;
}

// ---------- Sesión de modo desarrollador
let sesionTele = { quedan: '', mirada: 0, error: '' };
const horas = (s) => { const m = /^(\d{1,4})h:(\d{2})m$/.exec(s); return m ? Number(m[1]) + Number(m[2]) / 60 : null; };
async function miraSesion() {
  try { sesionTele = { quedan: C.texto(await tele.sesion(), 20), mirada: Date.now(), error: '' }; }
  catch (e) { sesionTele = { quedan: '', mirada: Date.now(), error: C.texto(e.message, 120) }; }
  return sesionTele;
}
async function renueva() {
  await tele.renueva(); ajustes.renovada = Date.now(); guardaAjustes(); await miraSesion();
}
// Con la opción encendida: si quedan menos de 9 días, o hace más de un día de la última vez
async function renuevaSiToca() {
  if (!ajustes.renovar) return;
  try { const h = horas((await miraSesion()).quedan); if ((h !== null && h < 216) || Math.abs(Date.now() - ajustes.renovada) > 86400e3) await renueva(); }
  catch (e) { sesionTele.error = C.texto(e.message, 120); console.error('renovar', e.message); }
}
const datosSesion = () => ({ quedan: sesionTele.quedan, horas: horas(sesionTele.quedan), error: sesionTele.error, auto: ajustes.renovar, renovada: ajustes.renovada });

// ---------- Teléfono
const pareja = new Emparejador(ajustes.telefonos, guardaAjustes);
let puerta = null, falloPuerta = '';
async function abrePuerta() {
  try { await puerta.abre(); falloPuerta = ''; } catch (e) { falloPuerta = 'No se pudo abrir el puerto en la red de casa'; console.error('movil', e.message); }
}
function datosMovil() {
  const a = pareja.vigente(), url = puerta.url();
  return { activo: ajustes.movil, url, error: falloPuerta || (ajustes.movil && !url ? 'La tele no está en una red de casa' : ''), telefonos: pareja.publica(), emparejando: a && url ? { pin: a.pin, url: url + '#v=' + a.codigo, caduca: a.caduca - Date.now() } : null };
}

// ---------- API
const laApp = (b) => { const a = apps.get(b.id); if (!a) throw fallo('App no encontrada', 404); return a; };
const larga = new Map();
let miradaPropia = 0;
const api = {
  'GET estado': async () => { const acabadas = tareas.filter((t) => t.fin).slice(-8); return { sello, cargando, version: VERSION, catalogoDe: ajustes.ultima || 0, catalogoViejo: viejo, conRoot, refresco, movil: ajustes.movil, telefonos: ajustes.telefonos.length, sesion: datosSesion(), info, espacio: espacio(), ultima: ajustes.ultima, actualizables: actualizables(), copiadas: copia.length, faltan: faltan().length, tareas: tareas.filter((t) => !t.fin || acabadas.includes(t)).map(({ origen, corte, cancelada, ...t }) => t) }; },
  'GET catalogo': async () => (mide(), { sello, apps: [...apps.values()].map(resumen), sueltas: instaladas.filter((i) => !apps.has(i.id)) }),
  'GET app': async (b) => {
    const a = laApp(b);
    let t = larga.get(a.id);
    if (t === undefined) {
      t = a.larga2;
      if (a.larga) try { t = C.sinHtml(await baja(a.larga, 3e5, 8000)) || t; if (apps.get(a.id) === a) larga.set(a.id, t); } catch (e) {} // si falla se reintentará
    }
    const atras = anterior(a.id);
    // Se avisa en la ficha antes de pulsar; si tarda, se comprobará igualmente al instalar
    const o = C.elige(a, ajustes.seguidos[a.id]), suya = puesta(a.id);
    const noCabe = (suya && suya.version === o.version) ? null : await Promise.race([faltaSitio(o, a.id), new Promise((si) => setTimeout(si, 3000, null).unref())]);
    // Se sigue un origen y no se cambia sin preguntar; pero si otro tiene una versión mayor, se dice
    const nueva = suya && a.id !== YO ? a.origenes.filter((x) => x.compatible !== false && x.root !== true && C.compara(x.version, suya.version) > 0 && C.compara(x.version, o.version) > 0).sort((x, y) => C.compara(y.version, x.version))[0] : null;
    const cuenta = a.id === YO ? { descargas: (await cuentaDescargas()) || 0 } : null;
    return Object.assign(resumen(a), cuenta, { masNueva: nueva ? { version: nueva.version, repoNombre: nueva.repoNombre } : null, noCabe: noCabe && Object.assign({ clave: o.clave }, noCabe), anterior: atras && { version: atras.version, repoNombre: atras.repoNombre }, catManual: !!ajustes.categorias[a.id], larga: t, capturas: a.capturas, elegido: o.clave, descargasVersion: (a.dv && a.dv[o.version]) || 0, origenes: C.porVersion(a, o).map(({ ipk, sha, cambios, firma, ...o }) => Object.assign(o, { verificable: !!sha, grupo: sha ? sha.slice(0, 12) : '' })) });
  },
  'POST instalar': async (b, q) => {
    const a = laApp(b), o = b.origen ? a.origenes.find((x) => x.clave === b.origen) : C.elige(a, ajustes.seguidos[a.id]);
    if (!o) throw fallo('Esa versión ya no está en el catálogo');
    if (a.id === YO && (o.repo !== PROPIO || !o.sha)) throw fallo('Bazar TV solo se actualiza desde su repositorio');
    if (a.id === YO && C.compara(o.version, VERSION) <= 0) throw fallo('Ya tienes esta versión de Bazar TV');
    if (a.id === YO && !firmaOk(o)) throw fallo('Esta versión de Bazar TV no trae una firma válida: no se instala');
    if (o.compatible === false) throw fallo('No es compatible con tu versión de webOS');
    { const antes = cambioDeOrigen(a, o); if (antes !== null && b.otroOrigen !== true) throw fallo('Esta versión viene de otro origen distinto al de tu app instalada', 409, 'origen', { desde: antes, hacia: o.repoNombre }); }
    // Avisos que se encadenan: primero root (si la app lo pide y la tele no lo tiene), luego huella. El cliente reenvía con conRoot / sinHuella.
    // Al instalar: avisa si pide root o no dice si lo pide. Al actualizar: solo si esta versión EMPIEZA a pedirlo (la anterior, conocida, no lo pedía); lo ya avisado no vuelve a preguntar.
    { const puesta = instaladas.find((x) => x.id === a.id), h = puesta && lista(historial[a.id]).find((x) => x && x.version === puesta.version), v = puesta && a.origenes.find((x) => x.version === puesta.version);
      const antes = h && 'root' in h ? h.root : v ? v.root : undefined; // lo que decía la versión puesta (undefined: no se sabe, y entonces no se avisa)
      const nuevo = !puesta && o.root !== false, empieza = !!puesta && o.root === true && antes !== undefined && antes !== true;
      if ((nuevo || empieza) && !conRoot && b.conRoot !== true && a.id !== YO) throw fallo(empieza ? 'Esta versión empieza a pedir root y tu tele no lo tiene: podría no funcionar' : o.root === true ? 'Esta app pide root y tu tele no lo tiene: podría no funcionar' : 'Esta app no indica si necesita root y tu tele no lo tiene: podría no funcionar', 409, 'root', empieza ? { indicado: true, actualiza: true } : o.root === null ? { indicado: false } : undefined); }
    if (!o.sha && b.sinHuella !== true) throw fallo('Falta confirmar: esta app no trae huella de verificación', 409, 'huella');
    const e = espacio(); if (e && o.tam && o.tam > e.libre + recuperable(a.id)) throw fallo('No queda espacio suficiente en la tele'); // lo que salta a la vista, sin esperar
    return { tarea: encola({ tipo: 'instalar', id: a.id, titulo: a.titulo, origen: o, quien: q.nombre }).n };
  },
  'POST volver': async (b, q) => {
    const a = laApp(b), o = a.id === YO ? null : anterior(a.id);
    if (!o) throw fallo('No se conserva ninguna versión anterior de esta app');
    return { tarea: encola({ tipo: 'instalar', id: a.id, titulo: a.titulo, origen: o, fija: true, quien: q.nombre }).n };
  },
  'POST marca': async (b) => {
    const id = String(b.id || ''); if (id === YO) throw fallo('La propia tienda no se puede fijar ni ocultar');
    if (!C.ID.test(id) || (!apps.has(id) && !instaladas.some((x) => x.id === id) && !ajustes.ocultas.includes(id) && !ajustes.fijadas.includes(id))) throw fallo('App no encontrada', 404);
    for (const [campo, clave] of [['oculta', 'ocultas'], ['fijada', 'fijadas']]) if (typeof b[campo] === 'boolean') {
      ajustes[clave] = ajustes[clave].filter((x) => x !== id); if (b[campo]) { if (ajustes[clave].length >= 500) throw fallo('Demasiadas apps marcadas'); ajustes[clave].push(id); }
    }
    guardaAjustes(); cambia(); return { ok: true };
  },
  'POST categoria': async (b) => {
    const a = laApp(b);
    if (b.cat === null) delete ajustes.categorias[a.id]; else if (Categorias.LISTA.includes(b.cat)) ajustes.categorias[a.id] = b.cat; else throw fallo('Categoría desconocida');
    a.cat = clasifica(a); guardaAjustes(); cambia(); return { ok: true, cat: a.cat };
  },
  // Al abrir la app: lo aparecido desde la visita anterior es «nuevo». Volver a entrar en menos de media hora no lo borra.
  // Cada vez que se abre la app: se mira solo el repositorio de la tienda
  'POST propia': async () => {
    const r = repos().find((x) => x.url === PROPIO);
    if (!r || !r.activo) return { hay: false };
    if (Math.abs(Date.now() - miradaPropia) > 60e3) { miradaPropia = Date.now(); if (await cargaRepo(r)) { guarda('catalogo.json', cacheRepos); monta(); } }
    const a = apps.get(YO); if (!a) return { hay: false };
    const s = resumen(a);
    return { hay: s.actualiza && s.compatible !== false, version: s.version, instalada: VERSION };
  },
  'GET historial': async () => ({ apuntes: apuntes.slice().reverse() }),
  'POST historial/borrar': async () => { apuntes.length = 0; guarda('apuntes.json', { lista: [] }); return { ok: true }; },
  'GET descargas': async () => ({ n: await cuentaDescargas() }),
  'POST visita': async () => {
    const ahora = Date.now(), v = ajustes.visita;
    if (!v.ultima) v.anterior = ahora; else if (ahora - v.ultima > 30 * 60e3) v.anterior = v.ultima;
    v.ultima = ahora; guardaAjustes(); cambia(); return { ok: true };
  },
  'GET sesiontele': async () => { await miraSesion(); return datosSesion(); },
  'POST sesiontele': async (b) => {
    if (typeof b.auto === 'boolean') { ajustes.renovar = b.auto; guardaAjustes(); if (b.auto) await renuevaSiToca(); }
    if (b.renovar === true) try { await renueva(); } catch (e) { throw fallo(C.texto(e.message, 120)); }
    return datosSesion();
  },
  'GET movil': async () => datosMovil(),
  'POST movil': async (b) => {
    ajustes.movil = b.activo === true; guardaAjustes();
    if (ajustes.movil) await abrePuerta(); else { pareja.cierra(); puerta.cierra(); falloPuerta = ''; }
    return datosMovil();
  },
  'POST movil/emparejar': async () => { if (!ajustes.movil || !puerta.url()) throw fallo('Activa primero la conexión con el móvil'); pareja.abre(); return datosMovil(); },
  'POST movil/cerrar': async () => { pareja.cierra(); return datosMovil(); },
  'POST movil/quitar': async (b) => { pareja.quita(String(b.id || '')); return datosMovil(); },
  'POST desinstalar': async (b, q) => {
    const i = instaladas.find((x) => x.id === b.id);
    if (!i) throw fallo('Esa app no está instalada', 404);
    if (i.id === YO) throw fallo('Bazar TV no puede quitarse a sí misma');
    return { tarea: encola({ tipo: 'quitar', id: i.id, titulo: i.titulo, quien: q.nombre }).n };
  },
  'POST cancelar': async (b) => {
    const t = tareas.find((x) => x.n === b.n && !x.fin), vale = !!t && ['espera', 'descargando'].includes(t.estado);
    if (vale) { t.cancelada = true; t.corte.abort(); if (t.estado === 'espera') { Object.assign(t, { estado: 'cancelada', fin: true, cuando: Date.now() }); if (t.origen && t.origen.archivo) quita(t.origen.archivo); } }
    return { ok: vale };
  },
  // IPK suelto. Primero por enlace; si de un repositorio salen varios archivos, se devuelven para elegir
  'POST ipk/enlace': async (b, q) => {
    const url = C.enlace(String(b.url || '').trim());
    if (!url || url.startsWith('data:') || url.length > 1000) throw fallo('La dirección tiene que empezar por https://');
    let l; try { l = await Manual.resuelve(url, baja, API_GITHUB); } catch (e) { throw fallo('No se pudo leer: ' + motivo(e)); }
    if (!l.length) throw fallo('Ahí no hay ningún archivo .ipk');
    if (l.length > 1) return { opciones: l };
    const destino = C.enlace(l[0].url); if (!destino) throw fallo('La dirección tiene que empezar por https://');
    const nombre = Manual.nombre(l[0].nombre || destino);
    return { tarea: encolaSuelto({ ipk: destino, sha: '', tam: l[0].tam || 0 }, nombre, q.nombre), nombre };
  },
  'POST abrir': async (b) => { if (!instaladas.some((x) => x.id === b.id)) throw fallo('Esa app no está instalada', 404); await tele.abre(b.id); return { ok: true }; },
  'POST refrescar': async (b) => {
    const edad = Math.abs(Date.now() - ajustes.ultima) / 1000, iniciado = !cargando && !(typeof b.siHaceMas === 'number' && edad < b.siHaceMas);
    if (iniciado) refresca();
    miraRaiz(); await Promise.all([miraInstaladas(), miraInfo()]); return { ok: true, iniciado };
  },
  'GET novedades': async (b) => {
    const a = laApp(b), o = b.origen ? a.origenes.find((x) => x.clave === b.origen) : C.elige(a, ajustes.seguidos[a.id]), inst = instaladas.find((x) => x.id === a.id);
    if (!o) throw fallo('Esa versión ya no está en el catálogo');
    const vecinas = [...apps.values()].filter((x) => x.id !== a.id).flatMap((x) => x.origenes.map((y) => ({ id: x.id, ipk: y.ipk })));
    return Object.assign({ instalada: inst ? inst.version : '', disponible: o.version }, await novedades(a.id, o, vecinas, inst ? inst.version : ''));
  },
  'GET copia': async () => ({ total: copia.length, faltan: faltan() }),
  'POST restaurar': async (b, q) => {
    if (cargando) throw fallo('Aún se están leyendo los repositorios. Prueba en unos segundos');
    let puestas = 0; const omitidas = [];
    for (const x of faltan()) {
      if (x.estado !== 'lista') { omitidas.push(x); continue; }
      if (tareas.some((t) => t.id === x.id && !t.fin)) continue;
      const guardado = copia.find((y) => y.id === x.id).repo; if (guardado) ajustes.seguidos[x.id] = guardado;
      const a = apps.get(x.id); encola({ tipo: 'instalar', id: x.id, titulo: a.titulo, origen: C.elige(a, ajustes.seguidos[x.id]), quien: q.nombre }); puestas++;
    }
    return { puestas, omitidas };
  },
  // Solo se olvidan apps que faltan: lo instalado sigue siempre en la copia. Sin «ids», todas
  'POST olvidar': async (b) => { const pide = Array.isArray(b && b.ids) ? b.ids : null, fuera = new Set(faltan().map((x) => x.id).filter((id) => !pide || pide.includes(id))); olvida((x) => fuera.has(x.id)); return { ok: true }; },
  'GET repos': async () => ({ repos: repos().map((r) => Object.assign({}, r, { estado: estadoRepos[r.url] || { ok: null, n: (cacheRepos[r.url] || []).length } })) }),
  'POST repo': async (b) => {
    const url = String(b.url || '').trim();
    if (b.accion === 'activar' || b.accion === 'apagar') {
      if (!repos().some((r) => r.url === url)) throw fallo('Repositorio desconocido', 404);
      ajustes.apagados = ajustes.apagados.filter((u) => u !== url); if (b.accion === 'apagar') ajustes.apagados.push(url);
      guardaAjustes(); monta(); if (b.accion === 'activar' && !cacheRepos[url]) cargaRepo(repos().find((r) => r.url === url)).then(() => { guarda('catalogo.json', cacheRepos); monta(); }).catch((e) => console.error('activar', e));
    } else if (b.accion === 'quitar') {
      if (!ajustes.propios.some((r) => r.url === url)) throw fallo('Solo se pueden quitar los repositorios que has añadido tú', 404);
      ajustes.propios = ajustes.propios.filter((r) => r.url !== url); ajustes.apagados = ajustes.apagados.filter((u) => u !== url); delete cacheRepos[url]; delete estadoRepos[url];
      guardaAjustes(); guarda('catalogo.json', cacheRepos); monta(); exporta();
    }
    else if (b.accion === 'anadir') {
      const limpio = C.enlace(url); if (!limpio || limpio.startsWith('data:') || limpio.length > 500) throw fallo('La dirección tiene que empezar por https://');
      const cabe = () => { if (repos().some((r) => r.url === limpio)) throw fallo('Ese repositorio ya está'); if (ajustes.propios.length >= 40) throw fallo('Demasiados repositorios'); };
      cabe();
      const r = { nombre: new URL(limpio).hostname === 'raw.githubusercontent.com' ? limpio.split('/').slice(3, 5).join('/') : new URL(limpio).hostname, url: limpio };
      let f, aviso; try { f = await C.leeRepo(r, baja, (a) => { aviso = a; }); } catch (e) { throw fallo('No se pudo leer: ' + motivo(e)); }
      cabe(); // pudo añadirse a la vez desde otra petición
      cacheRepos[limpio] = f; estadoRepos[limpio] = Object.assign({ ok: true, n: f.length }, aviso && { error: aviso }); ajustes.propios.push(r); guardaAjustes(); guarda('catalogo.json', cacheRepos); monta(); return { ok: true, n: f.length };
    } else throw fallo('Acción desconocida');
    return { ok: true };
  }
};
const cuerpo = (q) => new Promise((si, no) => { let s = ''; q.setEncoding('utf8'); q.on('data', (d) => { s += d; if (s.length > 16384) { q.removeAllListeners('data'); q.resume(); no(fallo('Petición demasiado grande', 413)); } }); q.on('end', () => { try { const o = s ? JSON.parse(s) : {}; si(o && typeof o === 'object' ? o : {}); } catch (e) { no(fallo('Petición ilegible')); } }); q.on('error', no); });

async function atiende(q, r) {
  let u; try { u = new URL('http://x' + q.url); } catch (e) { r.statusCode = 400; return r.end(); }
  const origen = q.headers.origin;
  r.setHeader('X-Content-Type-Options', 'nosniff'); r.setHeader('Referrer-Policy', 'no-referrer');
  // La app de la tele se carga desde archivo: su origen es «null» o «file://». El token sigue siendo obligatorio.
  if (origen === 'null' || origen === 'file://' || (SIM && origen)) { r.setHeader('Access-Control-Allow-Origin', origen); r.setHeader('Access-Control-Allow-Headers', 'authorization,content-type'); r.setHeader('Access-Control-Allow-Private-Network', 'true'); r.setHeader('Access-Control-Max-Age', '600'); r.setHeader('Vary', 'Origin'); }
  if (q.method === 'OPTIONS') { r.statusCode = 204; return r.end(); }
  if (!u.pathname.startsWith('/api/')) {
    r.statusCode = 404; return r.end('No encontrado');
  }
  const manda = (c, o) => { if (r.headersSent || r.destroyed) return; r.statusCode = c; if (c === 413) { r.setHeader('Connection', 'close'); r.on('finish', () => setTimeout(() => q.destroy(), 1000).unref()); } r.setHeader('Content-Type', 'application/json; charset=utf-8'); r.setHeader('Cache-Control', 'no-store'); r.end(JSON.stringify(o)); };
  try {
    const clave = q.method + ' ' + u.pathname.slice(5);
    if (SIM && clave === 'GET sim-sesion') return manda(200, { token: TOKEN_TELE });
    const token = (q.headers.authorization || '').replace(/^Bearer /, ''), quien = token === TOKEN_TELE ? { nombre: 'la tele' } : null;
    if (!quien) return manda(401, { error: 'Sesión no válida' });
    const f = Object.prototype.hasOwnProperty.call(api, clave) ? api[clave] : null;
    if (!f) return manda(404, { error: 'No existe' });
    manda(200, await f(q.method === 'POST' ? await cuerpo(q) : Object.fromEntries(u.searchParams), quien));
  } catch (e) { if (!e.publico) console.error(q.url, e); manda(e.codigo && e.publico ? e.codigo : 500, e.publico ? Object.assign({ error: e.message }, e.motivo ? Object.assign({ codigo: e.motivo }, e.extra) : {}) : { error: 'Error interno: ' + C.texto(e.message, 100) }); }
}

// Si el 8787 sigue ocupado (por ejemplo, por el servicio anterior a una actualización) se usa el siguiente; la app recibe el puerto en «sesion»
const escucha = (p) => new Promise((si, no) => {
  const s = http.createServer(atiende); s.on('error', (e) => (e.code === 'EADDRINUSE' && p < 8797 ? si(escucha(p + 1)) : no(e)));
  s.listen(p, SIM ? '0.0.0.0' : '127.0.0.1', () => si(p)); // la red de casa va aparte (movil.js)
});
// Al reinstalar Bazar TV este proceso puede seguir vivo con el código viejo: cuando no tenga trabajo, se retira
const firma = () => { try { const s = fs.statSync(__filename); return s.ino + '-' + s.ctimeMs; } catch (e) { return ''; } }, FIRMA = firma();
const caducado = () => FIRMA !== firma() && !tareas.some((t) => !t.fin);
const arranque = (async () => {
  const fresco = Promise.all([miraInfo(), miraInstaladas()]); miraRaiz();
  if (!info.sdkVersion) await fresco; // primera vez: no hay nada recordado
  monta(); exporta();
  puerto = await escucha(8787);
  puerta = PuertaMovil({ api, cuerpo, recibeIpk, pareja, carpeta: path.join(__dirname, SIM ? '../servicio/web' : 'web'), puertoBase: SIM ? Number(process.env.BAZAR_PUERTO_MOVIL || 0) : 8788, escuchaEn: SIM && !process.env.BAZAR_MOVIL_RED ? '127.0.0.1' : '0.0.0.0', direccionFija: SIM ? process.env.BAZAR_DIRECCION || '127.0.0.1' : '' });
  if (ajustes.movil) await abrePuerta();
  if (toca()) refresca();
  setInterval(() => { if (toca()) refresca(); }, 15 * 60000).unref();
  setInterval(miraRaiz, 10 * 60000).unref();
  setTimeout(renuevaSiToca, SIM ? 50 : 20000).unref(); setInterval(renuevaSiToca, 6 * 3600e3).unref();
})();
if (!SIM) {
  const Service = require('webos-service'), s = new Service('tv.bazar.app.service');
  s.activityManager.create('bazarTV', () => {}); // que una instalación no se corte al salir de la app
  s.register('sesion', (m) => {
    // El token solo se entrega a la app de la tienda. El identificador lo pone el bus de la tele: otra app o luna-send-pub no pueden suplantarlo.
    let app = ''; try { app = String(m.ls2Message.applicationID() || '').split(' ')[0]; } catch (e) { /* sin identificar: se rechaza */ }
    if (app !== YO) return void m.respond({ returnValue: false, errorText: 'Solo Bazar TV puede pedir la sesión' });
    if (caducado()) { m.respond({ returnValue: false, errorText: 'Bazar TV se ha actualizado; reiniciando el servicio' }); return void setTimeout(() => process.exit(0), 200); }
    arranque.then(() => { m.respond({ returnValue: true, token: TOKEN_TELE, puerto }); miraInstaladas(); miraInfo(); }, (e) => { m.respond({ returnValue: false, errorText: String(e.message) }); setTimeout(() => process.exit(1), 200); });
  });
} else arranque.then(() => console.log('listo ' + puerto), (e) => { console.error(e); process.exit(1); });

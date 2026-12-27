// Descarga, limpia y une los repositorios. Todo lo que llega de fuera se trata como no fiable.
const crypto = require('crypto');
const corto = (s) => crypto.createHash('sha1').update(s).digest('hex').slice(0, 12);
const texto = (v, n) => (typeof v === 'string' ? v.replace(/[\u0000-\u0008\u000b-\u001f\u202a-\u202e\u2066-\u2069]/g, '').trim().slice(0, n) : '');
const ID = /^[a-z0-9][a-z0-9.+-]{1,127}$/i;

let propio = ''; const fijaPropio = (u) => { propio = u; };
const PRESUPUESTO = 8e6, PRESUPUESTO_ICONOS = 1.5e6; // por repositorio: lo que se lee y lo que se guarda
// Solo https. El simulador puede admitir además http hacia su propia máquina (ver SIM en service.js).
let local = false;
const permiteLocal = () => { local = true; };
// Direcciones que no son de internet (loopback, red de casa, enlace local, CGNAT, reservadas y sus formas dentro de IPv6): la tele no debe pedirlas por orden de un repositorio.
const v4 = (h) => { const m = /^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/.exec(h); return m && m.slice(1).map(Number).every((x) => x < 256) ? m.slice(1).map(Number) : null; };
const privada4 = ([a, b, c]) => a === 0 || a === 10 || a === 127 || a >= 224 || (a === 100 && b >= 64 && b < 128) || (a === 169 && b === 254) || (a === 172 && b >= 16 && b < 32) || (a === 192 && b === 168)
  || (a === 192 && b === 0 && (c === 0 || c === 2)) || (a === 198 && (b === 18 || b === 19 || (b === 51 && c === 100))) || (a === 203 && b === 0 && c === 113);
function grupos6(h) { // las 8 palabras de una IPv6 (acepta «::», cola con IPv4 y zona «%»), o null
  h = h.replace(/%.*$/, '').toLowerCase(); let cola = [];
  const t = /^(.*:)(\d+\.\d+\.\d+\.\d+)$/.exec(h);
  if (t) { const q = v4(t[2]); if (!q) return null; cola = [q[0] * 256 + q[1], q[2] * 256 + q[3]]; h = t[1] + '0:0'; }
  const d = h.split('::'); if (d.length > 2) return null;
  const parte = (x) => (x ? x.split(':') : []), a = parte(d[0]), b = d.length === 2 ? parte(d[1]) : [];
  if (d.length === 1 ? a.length !== 8 : a.length + b.length > 7) return null;
  const todo = a.concat(d.length === 2 ? new Array(8 - a.length - b.length).fill('0') : [], b);
  if (!todo.every((x) => /^[0-9a-f]{1,4}$/.test(x))) return null;
  const g = todo.map((x) => parseInt(x, 16)); if (t) { g[6] = cola[0]; g[7] = cola[1]; } return g;
}
function privada(host) { // true si es una IP no pública (o ilegible); false si es una IP pública o un nombre (los nombres se validan al resolver, en red.js)
  host = String(host || '').replace(/^\[|\]$/g, '');
  const q = v4(host); if (q) return privada4(q);
  if (!host.includes(':')) return false;
  const g = grupos6(host); if (!g) return true;
  const v = (i) => [g[i] >> 8, g[i] & 255, g[i + 1] >> 8, g[i + 1] & 255];
  if (g.slice(0, 6).every((x) => !x)) return true; // ::, ::1 y ::a.b.c.d
  if (g.slice(0, 5).every((x) => !x) && g[5] === 0xffff) return privada4(v(6)); // ::ffff:a.b.c.d
  if (g[0] === 0x64 && g[1] === 0xff9b) return g.slice(2, 6).every((x) => !x) ? privada4(v(6)) : true; // NAT64: la IPv4 va dentro
  if (g[0] === 0x2002) return privada4(v(1)); // 6to4
  if (g[0] === 0x2001 && (g[1] === 0 || g[1] === 0xdb8)) return true; // Teredo y documentación
  return (g[0] & 0xfe00) === 0xfc00 || (g[0] & 0xffc0) === 0xfe80 || (g[0] & 0xffc0) === 0xfec0 || (g[0] & 0xff00) === 0xff00 || (g[0] === 0x100 && !g[1] && !g[2] && !g[3]);
}
// El simulador solo admite 127.0.0.1 tal cual (http o https); nunca otro destino privado ni nombres como «localhost»
const hostLocal = (h) => local && h === '127.0.0.1';
const segura = (u) => (u.protocol === 'https:' || (local && u.protocol === 'http:' && u.hostname === '127.0.0.1')) && !u.username && !u.password && !(privada(u.hostname) && !hostLocal(u.hostname));
function enlace(v, base) {
  if (typeof v !== 'string' || !v) return '';
  if (/^data:image\/(png|jpeg|webp|gif);base64,/.test(v)) return v.length < 60000 ? v : '';
  if (v.length > 2000) return ''; // una dirección de ese largo no es de una app: solo gasta memoria
  try { const u = new URL(v, base); return segura(u) && u.href.length <= 2000 ? u.href : ''; } catch (e) { return ''; }
}
function compara(a, b) {
  const p = (v) => String(v || '0').replace(/^v/i, '').split(/[-+]/)[0].split('.').map((x) => parseInt(x, 10) || 0);
  const x = p(a), y = p(b);
  for (let i = 0; i < Math.max(x.length, y.length); i++) if ((x[i] || 0) !== (y[i] || 0)) return (x[i] || 0) > (y[i] || 0) ? 1 : -1;
  return 0;
}
// true / false, o null si no se puede saber
function compatible(regla, version) {
  if (!regla) return null;
  if (!version) return null;
  let visto = false;
  for (const t of String(regla).trim().split(/\s+(?=[<>=])/)) {
    const m = /^(>=|<=|>|<|=)?\s*v?(\d+(?:\.\d+)*)/.exec(t);
    if (!m) continue;
    visto = true;
    // «=6» o «<=6» abarcan toda la rama 6.x: se compara con la misma precisión que trae la regla
    const c = compara(String(version).split('.').slice(0, m[2].split('.').length).join('.'), m[2]);
    if (!{ '>=': c >= 0, '<=': c <= 0, '>': c > 0, '<': c < 0, '=': c === 0 }[m[1] || '=']) return false;
  }
  return visto ? true : null;
}
// Expresiones sin retroceso cuadrático: un texto hostil no debe poder bloquear el servicio
function sinHtml(h) {
  let dentro = false;
  return texto(String(h).slice(0, 200000)
    .split(/(<\/?(?:script|style)\b[^<>]*>)/i).filter((x, i) => { if (i % 2) { dentro = x[1] !== '/'; return false; } return !dentro; }).join('')
    .replace(/<li\b[^<>]*>/gi, '\n• ').replace(/<(br|\/p|\/h\d|\/div|\/ul)\b[^<>]*>/gi, '\n')
    .replace(/<[a-z!\/][^<>]*>/gi, '').replace(/&nbsp;/g, ' ').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&#0?39;|&apos;/g, "'").replace(/&amp;/g, '&')
    .replace(/[ \t]+/g, ' ').replace(/ *\n */g, '\n').replace(/\n{3,}/g, '\n\n'), 6000);
}
// Los resúmenes salen en una línea: sin las etiquetas ni los saltos que algunos autores ponen
const unaLinea = (v) => (typeof v === 'string' ? texto(sinHtml(v).replace(/[ \n\t]+/g, ' '), 240) : '');
const CATS = { __proto__: null, game: 'juegos', multimedia: 'multimedia', homemedia: 'servidor', streaming: 'streaming', entertainment: 'streaming', utility: 'herramientas', internet: 'herramientas', system: 'sistema', launcher: 'lanzadores', amblight: 'personalizacion', screensaver: 'personalizacion' };

async function limita(lista, n, fn) {
  const sal = []; let i = 0;
  await Promise.all(Array.from({ length: Math.min(n, lista.length) }, async () => { while (i < lista.length) { const k = i++; sal[k] = await fn(lista[k]); } }));
  return sal;
}
// Una entrada de repositorio -> ficha limpia, o null si no sirve
const numero = (v) => { const n = Number(v); return n > 0 && n < 1e15 ? Math.floor(n) : 0; };
function limpia(p, m, repo, base, pagina) {
  pagina = pagina || repo.url;
  if (!p || !m || typeof m.id !== 'string' || !ID.test(m.id)) return null;
  const ipk = enlace(m.ipkUrl, base);
  if (!ipk || ipk.startsWith('data:')) return null;
  const sha = m.ipkHash && typeof m.ipkHash.sha256 === 'string' && /^[0-9a-f]{64}$/i.test(m.ipkHash.sha256) ? m.ipkHash.sha256.toLowerCase() : '';
  const req = p.requirements || {};
  return {
    id: m.id, titulo: texto(p.title || m.title, 80) || m.id, resumen: unaLinea(p.shortDescription || m.appDescription),
    icono: enlace(p.iconUri, pagina) || enlace(m.iconUri, base), cat: CATS[p.category] || 'otras',
    capturas: (Array.isArray(p.screenshots) ? p.screenshots : []).map((s) => enlace(typeof s === 'string' ? s : s && (s.url || s.uri || s.src), pagina)).filter((s) => s && (local || !s.startsWith('data:'))).slice(0, 8),
    descargas: numero(p.stats && p.stats.downloads),
    larga: enlace(p.fullDescriptionUrl, pagina).replace(/^data:.*/, ''), larga2: sinHtml(m.longDescription || p.description || ''),
    origen: {
      clave: corto(repo.url + '\n' + ipk), repo: repo.url, repoNombre: repo.nombre, version: texto(String(m.version || '0'), 30), ipk, sha, tam: numero(m.ipkSize),
      root: m.rootRequired === true || m.rootRequired === 'true' ? true : (m.rootRequired === false ? false : null), cambios: enlace(p.changelogUrl || m.changelogUrl, pagina).replace(/^data:.*/, ''), webos: texto(req.webosRelease || '', 40) || (m.minWebOSVersion ? '>=' + texto(String(m.minWebOSVersion), 12) : ''),
      firma: m.id === 'tv.bazar.app' && repo.url === propio ? texto(m.firma, 200) : '', // solo la versión de la propia tienda, y solo de su repositorio
      soc: Array.isArray(req.deviceSoC) ? req.deviceSoC.map((s) => texto(s, 20)).join(', ') : '', fuente: enlace(m.sourceUrl, base).replace(/^data:.*/, '')
    }
  };
}
// Rescata los paquetes completos de un repositorio con el JSON mal formado. Una sola pasada: cada byte se
// recorre una vez y se interpreta como mucho otra (si un objeto ya contiene un candidato, no se vuelve a mirar).
function rescata(t) {
  const pila = [], sal = [];
  for (let i = 0; i < t.length && sal.length < 1000; i++) {
    const c = t.charCodeAt(i);
    if (c === 34) { // cadena; un salto de línea sin escapar significa que le falta la comilla
      const ini = i + 1; for (i++; i < t.length; i++) { const d = t.charCodeAt(i); if (d === 92) i++; else if (d === 34 || d === 10) break; }
      const o = pila[pila.length - 1], n = i - ini;
      if (o && n >= 2 && n <= 11) { let k = i + 1; while (/\s/.test(t[k] || '')) k++; if (t[k] === ':') { const q = t.slice(ini, i); if (q === 'id' || q === 'title') o[q] = true; else if (q === 'manifest' || q === 'manifestUrl') o.manifiesto = true; } }
    } else if (c === 123) { if (pila.length >= 200) break; pila.push({ ini: i }); }
    else if (c === 125 && pila.length) {
      const o = pila.pop(), sirve = o.id && o.title && o.manifiesto;
      if (sirve && !o.hijo) try { sal.push(JSON.parse(t.slice(o.ini, i + 1))); } catch (e) {}
      if ((sirve || o.hijo) && pila.length) pila[pila.length - 1].hijo = true;
    }
  }
  return sal;
}
// Un manifiesto que da 404/410 ya no existe (se descarta); cualquier otro fallo de red (límite de peticiones, corte, 5xx) es pasajero.
const definitivo = (e) => /^HTTP (404|410)$/.test(e && e.message);
// previas: las fichas de la copia guardada de este repositorio. Lo que falle por red conserva su ficha anterior y la lectura queda `incompleta` (se reintenta).
async function leeRepo(repo, baja, avisa, previas) {
  let gasto = 0, excedido = false, incompleta = false; const vistos = new Set(); let url = repo.url, paquetes = [];
  const antes = new Map((Array.isArray(previas) ? previas : []).filter((f) => f && typeof f.id === 'string').map((f) => [f.id, f]));
  while (url && !vistos.has(url) && vistos.size < 10) {
    vistos.add(url);
    const t = await baja(url, 4e6); gasto += t.length; if (gasto > PRESUPUESTO) throw new Error('El repositorio es demasiado grande (más de 8 MB)'); let d;
    try { d = JSON.parse(t); } catch (e) { const r = rescata(t); if (!r.length) throw e; d = { packages: r }; if (avisa) avisa(`El archivo está mal formado: se han recuperado ${r.length} entradas`); }
    if (!d || !Array.isArray(d.packages)) throw new Error('no tiene formato de repositorio');
    for (const p of d.packages.slice(0, 1000 - paquetes.length)) paquetes.push([p, url]);
    url = d.paging && d.paging.nextUrl && paquetes.length < 1000 ? enlace(d.paging.nextUrl, url) : '';
  }
  const fichas = (await limita(paquetes, 6, async ([p, pagina]) => {
    let falloRed = false;
    try { // una entrada rota no puede llevarse por delante al resto
      let m = p && p.manifest, base = pagina;
      if (p && !m && p.manifestUrl) {
        base = enlace(p.manifestUrl, pagina); if (!base) return null;
        let txt; try { txt = await baja(base, 3e5); } catch (e) { falloRed = !definitivo(e); throw e; }
        gasto += txt.length; if (gasto > PRESUPUESTO) { excedido = true; return null; }
        m = JSON.parse(txt);
      } else if (m && p.manifestUrl && !/^https?:/.test(m.ipkUrl || '')) base = enlace(p.manifestUrl, pagina) || base;
      return limpia(p, m, repo, base, pagina);
    } catch (e) {
      if (!falloRed) return null; // inválido o desaparecido: se descarta
      incompleta = true; const v = p && typeof p.id === 'string' && antes.get(p.id);
      return v || null;
    }
  })).filter(Boolean);
  if (excedido || JSON.stringify(fichas).length > PRESUPUESTO) throw new Error('El repositorio es demasiado grande (más de 8 MB)');
  // Las imágenes incrustadas (data:) tienen su propio presupuesto: pasado el límite se quedan sin imagen
  let iconos = 0; const cabe = (s) => { if (!s || !s.startsWith('data:')) return true; iconos += s.length; return iconos <= PRESUPUESTO_ICONOS; };
  for (const f of fichas) { if (!cabe(f.icono)) f.icono = ''; f.capturas = f.capturas.filter(cabe); }
  if (paquetes.length && !fichas.length) throw new Error('ninguna app se pudo leer');
  if (incompleta) fichas.incompleta = true;
  return fichas;
}
// ¿Sirve una ficha leída del disco? (archivo dañado o de una versión anterior)
function fichaValida(f) {
  const t = (o, l) => l.every((k) => typeof o[k] === 'string');
  return !!f && t(f, ['id', 'titulo', 'resumen', 'icono', 'cat', 'larga', 'larga2']) && ID.test(f.id) && Array.isArray(f.capturas) && f.capturas.every((x) => typeof x === 'string')
    && !!f.origen && t(f.origen, ['clave', 'repo', 'repoNombre', 'version', 'ipk', 'sha', 'webos']);
}
// ---- datos.json del robot (rama «index»). Es texto ajeno: se valida todo y lo que no cuadra se ignora; un archivo que se pasa de tope se rechaza entero.
const FECHA = /^\d{4}-\d{2}-\d{2}/, PROY = /^[\w.-]{1,100}\/[\w.-]{1,100}$/, MAX_DATOS = 20000;
const entero = (v) => (typeof v === 'number' && Number.isFinite(v) && v >= 0 && v < 1e15 ? Math.floor(v) : null);
const ids = (v) => (Array.isArray(v) ? v.filter((x) => typeof x === 'string' && ID.test(x)).slice(0, 200) : []);
function validaDatos(t) {
  let d; try { d = typeof t === 'string' ? JSON.parse(t) : t; } catch (e) { return null; }
  if (!d || typeof d !== 'object' || d.v !== 1 || !d.apps || typeof d.apps !== 'object' || Array.isArray(d.apps)) return null;
  const claves = Object.keys(d.apps); if (claves.length > MAX_DATOS) return null;
  const sal = { apps: Object.create(null), forks: Object.create(null), rotos: new Set(), fecha: typeof d.fecha === 'string' ? Date.parse(d.fecha) || 0 : 0 };
  for (const id of claves) {
    const x = d.apps[id]; if (!ID.test(id) || !x || typeof x !== 'object') continue;
    const r = {}, dd = entero(x.d), d30 = entero(x.d30), e = entero(x.e);
    if (dd > 0) r.d = dd; if (d30 > 0) r.d30 = d30; if (e > 0) r.e = e;
    if (x.dv && typeof x.dv === 'object' && !Array.isArray(x.dv)) { r.dv = Object.create(null); for (const k of Object.keys(x.dv).slice(0, 200)) { const n = entero(x.dv[k]); if (k.length <= 30 && n > 0) r.dv[k] = n; } }
    if (typeof x.u === 'string' && FECHA.test(x.u)) { const ms = Date.parse(x.u); if (ms > 0) r.u = ms; }
    if (x.arch === true) r.arch = true;
    if (typeof x.proy === 'string' && PROY.test(x.proy)) r.proy = x.proy;
    if (typeof x.matriz === 'string' && ID.test(x.matriz) && x.matriz !== id) r.matriz = x.matriz;
    const mu = enlace(x.matrizUrl); if (mu && !mu.startsWith('data:') && mu.startsWith('https:')) r.matrizUrl = mu;
    const f = ids(x.forks).filter((y) => y !== id); if (f.length) r.forks = f;
    sal.apps[id] = r;
  }
  if (d.forks && typeof d.forks === 'object' && !Array.isArray(d.forks)) {
    const k = Object.keys(d.forks); if (k.length > MAX_DATOS) return null;
    for (const f of k) if (PROY.test(f) && typeof d.forks[f] === 'string' && PROY.test(d.forks[f])) sal.forks[f.toLowerCase()] = d.forks[f];
  }
  if (Array.isArray(d.rotos)) { if (d.rotos.length > MAX_DATOS) return null; for (const u of d.rotos) { const e = enlace(u); if (e && e.startsWith('https:')) sal.rotos.add(e); } }
  return sal;
}
// «dueño/nombre» del proyecto de GitHub de donde sale un origen (por su IPK o su código), o ''
const GH = /^https:\/\/(?:github\.com|raw\.githubusercontent\.com)\/([\w.-]+)\/([\w.-]+)/i;
function proyectoDe(o) {
  for (const u of [o.ipk, o.fuente]) { const m = GH.exec(u || ''); if (m) return m[1] + '/' + m[2].replace(/\.git$/i, ''); }
  return '';
}
// Rango de la fuente: autor > oficial > comunidad y propios
const rango = (o) => (o.nivel === 'autor' ? 0 : o.nivel === 'oficial' ? 1 : 2); // los repositorios que añade la persona (propio) cuentan como comunidad: no suplantan
// porRepo: [{repo, fichas}] en orden de prioridad. datos: salida de validaDatos, o null.
function une(porRepo, webos, datos) {
  const mapa = new Map();
  porRepo.forEach(({ repo, fichas }) => fichas.forEach((f) => {
    let a = mapa.get(f.id);
    if (!a) { a = Object.assign({}, f, { origenes: [] }); delete a.origen; mapa.set(f.id, a); }
    if (!a.icono) a.icono = f.icono;
    if (!a.capturas.length) a.capturas = f.capturas;
    if (!a.resumen) a.resumen = f.resumen;
    if (!a.larga && !a.larga2) { a.larga = f.larga; a.larga2 = f.larga2; }
    if (a.cat === 'otras') a.cat = f.cat;
    a.descargas = Math.max(a.descargas, f.descargas);
    const o = Object.assign({}, f.origen, { nivel: (repo && repo.nivel) || 'propio', compatible: compatible(f.origen.webos, webos) });
    o.clave = corto(o.repo + '\n' + o.ipk); // siempre única por repositorio, también con copias guardadas con el formato anterior
    // Un repetido solo se quita dentro de su propio repositorio: otro no puede ocupar el sitio del que sigues
    if (!a.origenes.some((x) => x.repo === o.repo && (x.clave === o.clave || (o.sha && x.sha === o.sha)))) a.origenes.push(o);
  }));
  const lista = [...mapa.values()];
  for (const a of lista) {
    const x = datos && datos.apps[a.id], proy = (x && x.proy) || proyectoDe(a.origenes[0]);
    a.autor = proy ? proy.split('/')[0] : '';
    if (datos) {
      for (const o of a.origenes) { const p = proyectoDe(o); if (p && datos.forks[p.toLowerCase()]) o.deFork = p; }
      const vivos = a.origenes.filter((o) => !datos.rotos.has(o.ipk));
      a.rota = !vivos.length; // sin ningún origen vivo: solo se enseña si ya está instalada (lo decide quien llama)
      if (vivos.length) a.origenes = vivos;
    }
    if (x) {
      if (x.d) a.descargas = x.d;
      if (x.d30) a.descargas30 = x.d30;
      if (x.dv) a.dv = x.dv;
      if (x.e) a.estrellas = x.e;
      if (x.u) a.actividad = x.u;
      if (x.arch) a.archivada = true;
      if (x.matriz) a.matriz = x.matriz;
      if (x.matrizUrl) a.matrizUrl = x.matrizUrl;
      if (x.forks) { const f = x.forks.filter((y) => mapa.has(y)); if (f.length) a.forks = f; }
    }
  }
  return lista.map((a) => { a.principal = elige(a, null).clave; return a; });
}
const usable = (o) => o.compatible !== false && o.root !== true;
const mejorVersion = (l) => l.slice().sort((x, y) => compara(y.version, x.version))[0];
// Fuente de una versión: con huella antes que sin ella (lo que no se puede verificar solo si no hay otra), y dentro, autor > oficial > comunidad; a igualdad, el de más prioridad
function fuenteDe(l) {
  return l.slice().sort((x, y) => (!x.sha) - (!y.sha) || rango(x) - rango(y))[0];
}
// Mejor versión del repositorio seguido o, si no hay, la más nueva de autor u oficial (comunidad solo si no hay de otra). Una app instalada sigue en su origen: cambiar pide permiso (A1)
function elige(a, repoSeguido) {
  const delSeguido = a.origenes.filter((o) => o.repo === repoSeguido && o.compatible !== false), seguidos = delSeguido.filter(usable);
  if (seguidos.length) return mejorVersion(seguidos);
  if (delSeguido.length) return mejorVersion(delSeguido); // solo pide root: se sigue ofreciendo desde el mismo repositorio (el aviso de root se pide al instalar)
  const buenos = a.origenes.filter(usable), propios = buenos.filter((o) => rango(o) < 2), pool = propios.length ? propios : buenos;
  if (pool.length) { const v = mejorVersion(pool); return fuenteDe(pool.filter((o) => compara(o.version, v.version) === 0)); }
  // Nada sirve sin root o es incompatible: se ofrece lo mismo de antes (el aviso de root se pide al instalar)
  const sinRoot = a.origenes.filter((o) => o.compatible !== false), resto = sinRoot.length ? sinRoot : a.origenes;
  const buenosR = resto.filter((o) => rango(o) < 2), p2 = buenosR.length ? buenosR : resto, v = mejorVersion(p2);
  return fuenteDe(p2.filter((o) => compara(o.version, v.version) === 0));
}
// La lista de la ficha: un origen por VERSIÓN (la mejor fuente de cada una), la más nueva primero. El elegido siempre está.
function porVersion(a, elegido) {
  const grupos = [];
  for (const o of a.origenes) { const g = grupos.find((x) => compara(x[0].version, o.version) === 0); if (g) g.push(o); else grupos.push([o]); }
  const sal = grupos.map((g) => (elegido && g.includes(elegido) ? elegido : fuenteDe(g.filter(usable).length ? g.filter(usable) : g)));
  return sal.sort((x, y) => compara(y.version, x.version));
}
// Otros orígenes del mismo archivo (misma huella), por si el elegido está caído. Sin huella no hay respaldo.
function respaldos(a, o) {
  if (!o.sha) return [];
  return a.origenes.filter((x) => x !== o && x.sha === o.sha && x.ipk !== o.ipk).sort((x, y) => rango(x) - rango(y));
}
// Apps para adultos: por su id o por lo que dicen el título y el resumen (la descripción larga daría falsos avisos)
const ADULTAS = new Set(['org.malagueta.app', 'io.github.pustal.stashwebos', 'com.lust.webos']);
const DE_ADULTOS = /\bporn|\bnsfw\b|\bhentai\b|\bxxx\b|\badults?[ -]only|\badult (web ?sites?|videos?|content|tube|movies?|streams?)|(^|[^\w+])(18\s?\+|\+18)(?!\w)|para adultos|per adulti|pour adultes/i;
const esAdulta = (f) => ADULTAS.has(f.id) || DE_ADULTOS.test(f.titulo + ' ' + f.resumen);
// ---- Firma de la tienda (antes llaves.js: va aquí para no añadir archivos al IPK sin tocar construir.py)
const fs = require('fs'), path = require('path');
const INCRUSTADAS = null;
function llaves(simulado) {
  let l = INCRUSTADAS;
  if (!l && simulado && process.env.BAZAR_LLAVES) try { l = JSON.parse(process.env.BAZAR_LLAVES); } catch (e) { l = null; }
  if (!l && simulado) try { l = JSON.parse(fs.readFileSync(path.join(__dirname, '../comun/llaves-publicas.json'), 'utf8')).llaves; } catch (e) { l = null; }
  return Array.isArray(l) ? l.filter((x) => typeof x === 'string' && x.length < 400) : [];
}
// Texto firmado: id, versión y huella separados por saltos de línea, sin salto final; fuera del canal moderno ('') se añade una cuarta línea con el canal
function firmaValida(simulado, id, version, sha, firma, canal) {
  canal = canal || ''; if (!/^[a-z0-9]{0,16}$/.test(canal)) return false;
  if (typeof firma !== 'string' || !firma || firma.length > 200 || !/^[0-9a-f]{64}$/.test(sha || '') || !/^\d+(\.\d+){1,3}$/.test(version || '')) return false;
  const texto = Buffer.from(id + '\n' + version + '\n' + sha + (canal ? '\n' + canal : ''), 'utf8'), f = Buffer.from(firma, 'base64');
  for (const k of llaves(simulado)) {
    try { if (crypto.verify('sha256', texto, { key: crypto.createPublicKey({ key: Buffer.from(k, 'base64'), format: 'der', type: 'spki' }), dsaEncoding: 'der' }, f)) return true; } catch (e) { /* llave o firma ilegible: no vale */ }
  }
  return false;
}
module.exports = { validaDatos, proyectoDe, porVersion, respaldos, llaves, firmaValida, fijaPropio, esAdulta, compara, compatible, sinHtml, enlace, limpia, leeRepo, rescata, une, elige, limita, corto, texto, ID, permiteLocal, fichaValida, privada, hostLocal };

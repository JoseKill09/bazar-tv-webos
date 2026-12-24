// Descarga, limpia y une los repositorios. Todo lo que llega de fuera se trata como no fiable.
const crypto = require('crypto');
const corto = (s) => crypto.createHash('sha1').update(s).digest('hex').slice(0, 12);
const texto = (v, n) => (typeof v === 'string' ? v.replace(/[\u0000-\u0008\u000b-\u001f\u202a-\u202e\u2066-\u2069]/g, '').trim().slice(0, n) : '');
const ID = /^[a-z0-9][a-z0-9.+-]{1,127}$/i;

// Solo https. El simulador puede admitir además http hacia su propia máquina (ver SIM en service.js).
let local = false;
const permiteLocal = () => { local = true; };
const segura = (u) => u.protocol === 'https:' || (local && u.protocol === 'http:' && u.hostname === '127.0.0.1');
function enlace(v, base) {
  if (typeof v !== 'string' || !v) return '';
  if (/^data:image\/(png|jpeg|webp|gif);base64,/.test(v)) return v.length < 60000 ? v : '';
  try { const u = new URL(v, base); return segura(u) ? u.href : ''; } catch (e) { return ''; }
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
    id: m.id, titulo: texto(p.title || m.title, 80) || m.id, resumen: texto(p.shortDescription || m.appDescription, 240),
    icono: enlace(p.iconUri, pagina) || enlace(m.iconUri, base), cat: CATS[p.category] || 'otras',
    capturas: (Array.isArray(p.screenshots) ? p.screenshots : []).map((s) => enlace(typeof s === 'string' ? s : s && (s.url || s.uri || s.src), pagina)).filter((s) => s && (local || !s.startsWith('data:'))).slice(0, 8),
    descargas: numero(p.stats && p.stats.downloads),
    larga: enlace(p.fullDescriptionUrl, pagina).replace(/^data:.*/, ''), larga2: sinHtml(m.longDescription || p.description || ''),
    origen: {
      clave: corto(ipk), repo: repo.url, repoNombre: repo.nombre, version: texto(String(m.version || '0'), 30), ipk, sha, tam: numero(m.ipkSize),
      root: m.rootRequired === true || m.rootRequired === 'true' ? true : (m.rootRequired === false ? false : null), cambios: enlace(p.changelogUrl || m.changelogUrl, pagina).replace(/^data:.*/, ''), webos: texto(req.webosRelease || '', 40) || (m.minWebOSVersion ? '>=' + texto(String(m.minWebOSVersion), 12) : ''),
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
async function leeRepo(repo, baja, avisa) {
  const vistos = new Set(); let url = repo.url, paquetes = [];
  while (url && !vistos.has(url) && vistos.size < 10) {
    vistos.add(url);
    const t = await baja(url, 4e6); let d;
    try { d = JSON.parse(t); } catch (e) { const r = rescata(t); if (!r.length) throw e; d = { packages: r }; if (avisa) avisa(`El archivo está mal formado: se han recuperado ${r.length} entradas`); }
    if (!d || !Array.isArray(d.packages)) throw new Error('no tiene formato de repositorio');
    for (const p of d.packages.slice(0, 1000 - paquetes.length)) paquetes.push([p, url]);
    url = d.paging && d.paging.nextUrl && paquetes.length < 1000 ? enlace(d.paging.nextUrl, url) : '';
  }
  const fichas = (await limita(paquetes, 6, async ([p, pagina]) => {
    try { // una entrada rota no puede llevarse por delante al resto
      let m = p && p.manifest, base = pagina;
      if (p && !m && p.manifestUrl) {
        base = enlace(p.manifestUrl, pagina); if (!base) return null;
        m = JSON.parse(await baja(base, 3e5));
      } else if (m && p.manifestUrl && !/^https?:/.test(m.ipkUrl || '')) base = enlace(p.manifestUrl, pagina) || base;
      return limpia(p, m, repo, base, pagina);
    } catch (e) { return null; }
  })).filter(Boolean);
  if (paquetes.length && !fichas.length) throw new Error('ninguna app se pudo leer');
  return fichas;
}
// ¿Sirve una ficha leída del disco? (archivo dañado o de una versión anterior)
function fichaValida(f) {
  const t = (o, l) => l.every((k) => typeof o[k] === 'string');
  return !!f && t(f, ['id', 'titulo', 'resumen', 'icono', 'cat', 'larga', 'larga2']) && ID.test(f.id) && Array.isArray(f.capturas) && f.capturas.every((x) => typeof x === 'string')
    && !!f.origen && t(f.origen, ['clave', 'repo', 'repoNombre', 'version', 'ipk', 'sha', 'webos']);
}
// porRepo: [{repo, fichas}] en orden de prioridad
function une(porRepo, webos) {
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
    if (!a.origenes.some((x) => x.clave === o.clave || (o.sha && x.sha === o.sha))) a.origenes.push(o);
  }));
  return [...mapa.values()].map((a) => { a.principal = elige(a, null).clave; return a; });
}
// Mejor versión del repositorio seguido o, si no hay, del primero por prioridad
function elige(a, repoSeguido) {
  const usable = (o) => o.compatible !== false && o.root !== true;
  const mejor = (l) => l.slice().sort((x, y) => compara(y.version, x.version))[0];
  const seguidos = a.origenes.filter((o) => o.repo === repoSeguido && usable(o));
  if (seguidos.length) return mejor(seguidos);
  // Si el repositorio con más prioridad dice que necesita root, se le cree; el usuario aún puede elegir otro origen.
  const primero = a.origenes[0].root === true ? a.origenes[0] : (a.origenes.find(usable) || a.origenes[0]);
  return mejor(a.origenes.filter((o) => o.repo === primero.repo && usable(o) === usable(primero)));
}
// Apps para adultos: por su id o por lo que dicen el título y el resumen (la descripción larga daría falsos avisos)
const ADULTAS = new Set(['org.malagueta.app', 'io.github.pustal.stashwebos', 'com.lust.webos']);
const DE_ADULTOS = /\bporn|\bnsfw\b|\bhentai\b|\bxxx\b|\badults?[ -]only|\badult (web ?sites?|videos?|content|tube|movies?|streams?)|(^|[^\w+])(18\s?\+|\+18)(?!\w)|para adultos|per adulti|pour adultes/i;
const esAdulta = (f) => ADULTAS.has(f.id) || DE_ADULTOS.test(f.titulo + ' ' + f.resumen);
module.exports = { esAdulta, compara, compatible, sinHtml, enlace, limpia, leeRepo, rescata, une, elige, limita, corto, texto, ID, permiteLocal, fichaValida };

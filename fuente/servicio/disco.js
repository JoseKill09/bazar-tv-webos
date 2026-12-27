// Espacio libre. Con fs.statfsSync (Node 18.15+) se pregunta directamente; en Node 12 y 16 se usa `df -P -k` sin bloquear el servicio:
// la respuesta se guarda unos segundos y se renueva aparte. Si no se puede saber (sin df, jaula, error) devuelve null y nada se bloquea.
const fs = require('fs'), cp = require('child_process');
let usaStatfs = typeof fs.statfsSync === 'function', candidatos = ['df', '/bin/df', '/usr/bin/df'];
const cache = new Map(); // ruta → { valor, cuando, pidiendo }
const EDAD = 10e3, EDAD_FALLO = 60e3;
// Solo para pruebas: forzar el camino de df o apuntarlo a otro programa
const fija = (o) => { if ('statfs' in o) usaStatfs = !!o.statfs && typeof fs.statfsSync === 'function'; if (o.df) candidatos = o.df; cache.clear(); };

// Salida de `df -P -k ruta`: cabecera y una línea «sistema bloques usados libres uso% montaje» (con -P nunca se parte)
function analiza(t) {
  const l = String(t).split('\n').filter((x) => x.trim()), m = l.length >= 2 && /^.*?\s+(\d+)\s+(\d+)\s+(\d+)\s+\d+%\s+.*$/.exec(l[l.length - 1]);
  return m ? { libre: Number(m[3]) * 1024, total: Number(m[1]) * 1024 } : null;
}
function pregunta(ruta, i) {
  return new Promise((si) => {
    if (i >= candidatos.length) return si(null);
    const siguiente = () => si(pregunta(ruta, i + 1));
    try {
      cp.execFile(candidatos[i], ['-P', '-k', ruta], { timeout: 5000, maxBuffer: 65536, env: Object.assign({}, process.env, { LC_ALL: 'C' }) }, (e, salida) => {
        const v = e ? null : analiza(salida); if (v) si(v); else siguiente();
      });
    } catch (e) { siguiente(); }
  });
}
function renueva(ruta) {
  let c = cache.get(ruta); if (!c) { c = { valor: null, cuando: 0, pidiendo: null }; cache.set(ruta, c); }
  if (!c.pidiendo) c.pidiendo = pregunta(ruta, 0).then((v) => { c.valor = v; c.cuando = Date.now(); c.pidiendo = null; }, () => { c.valor = null; c.cuando = Date.now(); c.pidiendo = null; });
  return c.pidiendo;
}
// Síncrona: {libre, total} o null si no se sabe. Con df devuelve lo último sabido y, si ya es viejo, pide una lectura nueva sin esperar
function libre(ruta) {
  if (usaStatfs) { try { const s = fs.statfsSync(ruta); return { libre: s.bavail * s.bsize, total: s.blocks * s.bsize }; } catch (e) { return null; } }
  const c = cache.get(ruta), edad = c ? Date.now() - c.cuando : Infinity;
  if (!c || (!c.pidiendo && edad > (c.valor ? EDAD : EDAD_FALLO))) renueva(ruta).catch(() => {});
  return c && c.valor ? { libre: c.valor.libre, total: c.valor.total } : null;
}
// Antes de decisiones importantes (empezar una instalación): espera a tener una lectura de menos de «ms» ms. No falla nunca.
async function fresco(ruta, ms) {
  if (usaStatfs) return;
  const c = cache.get(ruta); if (c && c.pidiendo) { await c.pidiendo; return; }
  if (!c || Date.now() - c.cuando > ms) await renueva(ruta);
}
module.exports = { libre, fresco, analiza, fija };

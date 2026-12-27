// Prueba con red real de red.js (solo GET, sin datos personales, User-Agent BazarTV/1.0.0): abre cada URL de repos.js, con pocas a la vez,
// y devuelve una línea JSON por URL. Se compara después entre versiones de Node. Uso (dentro de docker, con red): node internet-red.js [concurrencia]
const path = require('path'), S = path.join(process.env.SIM_FUENTE || path.join(__dirname, '../../../fuente'), 'servicio');
const Red = require(path.join(S, 'red')), repos = require(path.join(S, 'repos')), N = Number(process.argv[2]) || 3;
const leeTodo = async (r) => { let n = 0; for await (const b of r.body) { n += b.length; if (n > 6e6) { r.descarta(); break; } } return n; };
async function una(r) {
  const t0 = Date.now();
  try { const x = await Red.abre(r.url, { ms: 30000, agente: 'BazarTV/1.0.0' }); const bytes = await leeTodo(x); return { nombre: r.nombre, url: r.url, ok: true, status: x.status, bytes, ms: Date.now() - t0 }; }
  catch (e) { return { nombre: r.nombre, url: r.url, ok: false, error: e.message, causa: e.causa || '', nombreError: e.name, ms: Date.now() - t0 }; }
}
(async () => {
  const res = new Array(repos.length); let i = 0;
  await Promise.all(Array.from({ length: N }, async () => { for (;;) { const k = i++; if (k >= repos.length) return; res[k] = await una(repos[k]); } }));
  for (const r of res) console.log(JSON.stringify(r)); console.log(JSON.stringify({ fin: true, node: process.version, openssl: process.versions.openssl, total: res.length, vivas: Red.vivas() })); process.exit(0);
})();

// Utilidades de los tests: servidor local de repositorios y servicio arrancado como proceso aparte.
const http = require('http'), fs = require('fs'), path = require('path'), os = require('os'), cp = require('child_process'), crypto = require('crypto');
const GEN = process.env.SIM_GENERADO, RAIZ = process.env.SIM_FUENTE || path.join(__dirname, '../../fuente');
const PIEZAS = JSON.parse(fs.readFileSync(path.join(GEN, 'piezas/indice.json')));
const espera = (ms) => new Promise((si) => setTimeout(si, ms));
const hasta = async (fn, que, ms = 8000) => { const fin = Date.now() + ms; for (;;) { const v = await fn(); if (v) return v; if (Date.now() > fin) throw new Error('No llegó: ' + que); await espera(15); } };

// rutas: { '/x.json': objeto | texto | Buffer | (q, r) => … }
async function servidor() {
  const rutas = {}, visitas = {};
  const s = http.createServer((q, r) => {
    visitas[q.url] = (visitas[q.url] || 0) + 1; const v = rutas[q.url];
    if (v === undefined) { r.statusCode = 404; return r.end(); }
    if (typeof v === 'function') return v(q, r);
    r.end(typeof v === 'string' || Buffer.isBuffer(v) ? v : JSON.stringify(v));
  });
  await new Promise((si) => s.listen(0, '127.0.0.1', si));
  for (const n of Object.keys(PIEZAS)) rutas[`/${n}.ipk`] = fs.readFileSync(path.join(GEN, `piezas/${n}.ipk`));
  return { rutas, visitas, url: `http://127.0.0.1:${s.address().port}`, cierra: () => { s.closeAllConnections(); s.close(); } };
}
// Entrada de repositorio que apunta a una pieza real
function entrada(pieza, cambios = {}, manifiesto = {}) {
  const p = PIEZAS[pieza];
  return Object.assign({ id: p.id, title: 'App ' + p.id.split('.').pop(), category: 'utility', requirements: { webosRelease: '>=4.0' },
    manifest: Object.assign({ id: p.id, version: p.version, ipkUrl: `/${pieza}.ipk`, ipkSize: p.tam, rootRequired: false, ipkHash: { sha256: p.sha } }, manifiesto) }, cambios);
}
async function arranca(repos, op = {}) {
  const base = op.base || fs.mkdtempSync(path.join(os.tmpdir(), 'prueba-')), datos = path.join(base, 'datos'), tmp = path.join(base, 'tmp'), estado = path.join(base, 'tele.json');
  fs.mkdirSync(datos, { recursive: true }); fs.mkdirSync(tmp, { recursive: true });
  if (!fs.existsSync(estado) || op.tele) fs.writeFileSync(estado, JSON.stringify(Object.assign({ falla: {}, diario: [] }, op.tele)));
  for (const [n, t] of Object.entries(op.archivos || {})) fs.writeFileSync(path.join(datos, n), t);
  const h = cp.spawn(process.env.NODE_SERVICIO || process.execPath, [path.join(RAIZ, 'servicio/service.js')], { env: Object.assign({}, process.env, { NODE_TEST_CONTEXT: '', BAZAR_SIMULADO: '1', BAZAR_TELE: path.join(__dirname, '../sim/tele.js'), BAZAR_SIM_ESTADO: estado, BAZAR_DATOS: datos, TMPDIR: tmp }, op.env, repos ? { BAZAR_REPOS: JSON.stringify(repos.map((r, i) => (typeof r === 'string' ? { nombre: 'Repo ' + (i + 1), url: r } : r))) } : {}) });
  let err = '', sal = '', codigo = null; h.stderr.on('data', (d) => { err += d; }); h.stdout.on('data', (d) => { sal += d; }); h.on('exit', (c, s) => { codigo = c === null ? s : c; });
  await hasta(() => { if (codigo !== null) throw new Error('El servicio murió: ' + err); return /listo (\d+)/.test(sal); }, 'arranque');
  const puerto = Number(/listo (\d+)/.exec(sal)[1]), api = `http://127.0.0.1:${puerto}/api/`;
  const token = (await (await fetch(api + 'sim-sesion')).json()).token;
  const S = {
    base, datos, tmp, puerto, token, pid: h.pid, errores: () => err, vivo: () => codigo === null,
    pide: async (metodo, ruta, cuerpo) => { const r = await fetch(api + ruta, { method: metodo, headers: { Authorization: 'Bearer ' + token }, body: cuerpo === undefined ? undefined : JSON.stringify(cuerpo) }); return { codigo: r.status, d: await r.json() }; },
    get: async (ruta) => { const r = await S.pide('GET', ruta); if (r.codigo !== 200) throw new Error(ruta + ' → ' + r.codigo + ' ' + JSON.stringify(r.d)); return r.d; },
    post: (ruta, c) => S.pide('POST', ruta, c || {}),
    quieto: () => hasta(async () => { const e = await S.get('estado'); return !e.cargando && e; }, 'fin de la carga'),
    refresca: async () => { await S.post('refrescar'); return S.quieto(); },
    tarea: (n) => S.get('estado').then((e) => e.tareas.find((t) => t.n === n)),
    fin: (n) => hasta(async () => { const t = await S.tarea(n); return t && t.fin && t; }, 'fin de la tarea ' + n),
    tele: () => JSON.parse(fs.readFileSync(estado)), ponTele: (c) => fs.writeFileSync(estado, JSON.stringify(Object.assign(S.tele(), c))),
    temporales: () => fs.readdirSync(tmp, { recursive: true }).filter((f) => f.endsWith('.ipk')),
    para: async () => { if (codigo === null) { h.kill('SIGKILL'); await hasta(() => codigo !== null, 'parada'); } }
  };
  await S.quieto(); return S;
}
// Cada test tiene su servidor y su servicio; al acabar se comprueba que sigue vivo y sin promesas perdidas ni temporales
const A = require('node:assert/strict');
function caso(nombre, fn) {
  require('node:test')(nombre, async () => {
    const w = await servidor(), vivos = [];
    const inicia = async (repos, op) => { const S = await arranca(repos && repos.map((r) => (typeof r === 'string' ? w.url + r : r)), op); vivos.push(S); return S; };
    try {
      await fn(w, inicia);
      for (const S of vivos) if (!S.parado) { A.ok(S.vivo(), 'el servicio ha muerto: ' + S.errores()); A.doesNotMatch(S.errores(), /SIN CAPTURAR|uncaught/i); A.deepEqual(S.temporales(), []); }
    } finally { for (const S of vivos) await S.para(); w.cierra(); }
  });
}
module.exports = { caso, servidor, entrada, arranca, espera, hasta, PIEZAS, crypto };

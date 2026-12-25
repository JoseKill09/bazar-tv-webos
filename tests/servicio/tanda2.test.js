// Tanda 2: relevancia, datos.json, origen por versión y lecturas incompletas
const test = require('node:test'), A = require('node:assert/strict'), C = require('../../fuente/servicio/catalogo'), Rel = require('../../fuente/comun/relevancia');
const R = (n, nivel) => ({ nombre: n, url: `https://${n}.ejemplo.org/api/apps.json`, nivel: nivel || 'autor' }), H = (c) => c.repeat(64);
const ficha = (repo, m = {}, p = {}) => C.limpia(p, Object.assign({ id: 'org.ejemplo.a', version: '1.0.0', ipkUrl: `https://${repo.nombre}.ejemplo.org/${m.version || 1}.ipk` }, m), repo, repo.url);
const une = (...l) => C.une(l.map(([repo, ...fichas]) => ({ repo, fichas })), '11.2.0');
const AHORA = Date.UTC(2026, 11, 25);

test('relevancia: grupos, sin tildes, errata y popularidad sin saltar de grupo', () => {
  const app = (id, titulo, o = {}) => Object.assign({ id, titulo, resumen: '', autor: '', cat: 'otras', descargas: 0, estrellas: 0, actividad: 0, archivada: false, compatible: true, root: false, nivel: 'autor' }, o);
  const l = [app('a', 'Reproductor de vídeo', { descargas: 900000 }), app('b', 'Video', {}), app('c', 'Videoclub', { descargas: 100 }), app('d', 'Otro', { resumen: 've video aquí', descargas: 1e6 }), app('e', 'Mi video'), app('f', 'Zeta', { autor: 'videolab' })];
  A.deepEqual(Rel.ordena(l, 'VIDEO', false, AHORA).map((x) => x.id), ['b', 'c', 'a', 'e', 'f', 'd'], 'exacto > empieza por > palabra del nombre (por popularidad) > autor > descripción');
  A.deepEqual(Rel.ordena(l, 'vídeo', false, AHORA).map((x) => x.id)[0], 'b');
  A.equal(Rel.ordena(l, 'reproduktor', false, AHORA).length, 1, 'una errata en palabras de 5+ letras');
  A.equal(Rel.ordena(l, 'vidxx', false, AHORA).length, 0, 'dos erratas no se toleran');
  A.equal(Rel.ordena(l, 'xyz', false, AHORA).length, 0);
  A.equal(Rel.ordena(l, '', false, AHORA).length, 6, 'sin buscar: todas, por popularidad');
  A.equal(Rel.ordena(l, '', false, AHORA)[0].id, 'd');
});
test('relevancia: root y sin mantener', () => {
  const a = { id: 'a', titulo: 'Reloj', resumen: '', autor: '', cat: 'otras', descargas: 5000, estrellas: 50, actividad: AHORA - 10 * 86400e3, compatible: true, root: true, nivel: 'autor' };
  const b = Object.assign({}, a, { id: 'b', root: false, descargas: 10 }), c = Object.assign({}, a, { id: 'c', root: false, actividad: AHORA - 800 * 86400e3 }), d = Object.assign({}, c, { id: 'd', archivada: true, actividad: AHORA });
  A.deepEqual(Rel.ordena([a, b], 'reloj', false, AHORA).map((x) => x.id), ['b', 'a'], 'pide root y no lo tengo: debajo');
  A.deepEqual(Rel.ordena([a, b], 'reloj', true, AHORA).map((x) => x.id), ['a', 'b']);
  A.deepEqual(Rel.ordena([c, d, Object.assign({}, c, { id: 'e', actividad: AHORA })], '', true, AHORA).map((x) => x.id), ['e', 'c', 'd'], 'sin mantener se hunde');
});
test('datos.json: se valida y lo ajeno se ignora', () => {
  A.equal(C.validaDatos('no es json'), null); A.equal(C.validaDatos({ v: 2, apps: {} }), null); A.equal(C.validaDatos({ v: 1, apps: [] }), null);
  const d = C.validaDatos({ v: 1, fecha: '2026-12-25T07:07:00Z', apps: {
    'org.ejemplo.a': { d: 131754, dv: { '0.8.0': 24395, x: -4 }, d30: 5200, e: 812, u: '2026-11-02', arch: true, proy: 'dueno/nombre', matriz: 'org.ejemplo.m', matrizUrl: 'https://github.com/dueno/orig', forks: ['org.ejemplo.f', 'no valido!'] },
    'org.ejemplo.b': { d: 0, e: -1, u: 'ayer', proy: 'sin barra', matrizUrl: 'http://malo.org/x', arch: 'si' }, 'mal id!': { d: 5 }, 'org.ejemplo.c': 7 },
  forks: { 'Dueno/Fork': 'dueno/orig', malo: 3 }, rotos: ['https://x.org/a.ipk', 'http://x.org/b.ipk', 5] });
  A.deepEqual(Object.keys(d.apps), ['org.ejemplo.a', 'org.ejemplo.b']);
  const a = d.apps['org.ejemplo.a']; A.equal(a.d, 131754); A.equal(a.dv['0.8.0'], 24395); A.ok(!('x' in a.dv)); A.equal(a.e, 812); A.equal(a.u, Date.UTC(2026, 10, 2)); A.equal(a.arch, true); A.deepEqual(a.forks, ['org.ejemplo.f']);
  A.deepEqual(d.apps['org.ejemplo.b'], {}, 'nada de lo inválido pasa (y 0 nunca se toma por «sin dato»)');
  A.deepEqual(Object.keys(d.forks), ['dueno/fork']); A.deepEqual([...d.rotos], ['https://x.org/a.ipk']);
  const grande = { v: 1, apps: {} }; for (let i = 0; i < 20001; i++) grande.apps['org.x' + i] = {}; A.equal(C.validaDatos(grande), null, 'más de 20.000 entradas: se rechaza');
});
test('datos.json: se aplican descargas, estrellas, actividad, forks y rotos', () => {
  const repo = R('uno'), otro = R('dos');
  const f = ficha(repo, { ipkUrl: 'https://github.com/dueno/orig/releases/download/v1/a.ipk' }, { stats: { downloads: 7 } });
  const g = ficha(otro, { ipkUrl: 'https://github.com/Otro/Fork/releases/download/v1/a.ipk' });
  const datos = C.validaDatos({ v: 1, apps: { 'org.ejemplo.a': { d: 900, e: 3, u: '2026-12-01', proy: 'dueno/orig', forks: ['org.ejemplo.a'] } }, forks: { 'otro/fork': 'dueno/orig' }, rotos: [] });
  const [a] = C.une([{ repo, fichas: [f] }, { repo: otro, fichas: [g] }], '11.2.0', datos);
  A.deepEqual([a.descargas, a.estrellas, a.actividad, a.autor], [900, 3, Date.UTC(2026, 11, 1), 'dueno']); A.deepEqual(a.origenes.map((o) => o.deFork || ''), ['', 'Otro/Fork']); A.ok(!a.forks, 'una app no es fork de sí misma');
  const [b] = C.une([{ repo, fichas: [f] }], '11.2.0', null); A.equal(b.descargas, 7, 'sin datos, lo que traía el repositorio');
  const rotos = C.validaDatos({ v: 1, apps: {}, rotos: [g.origen.ipk] }), [c] = C.une([{ repo, fichas: [f] }, { repo: otro, fichas: [g] }], '11.2.0', rotos);
  A.equal(c.origenes.length, 1); A.equal(c.rota, false);
  const [d] = C.une([{ repo: otro, fichas: [g] }], '11.2.0', rotos); A.equal(d.rota, true, 'sin ningún origen vivo'); A.equal(d.origenes.length, 1, 'se conservan por si está instalada');
});
test('origen por versión: autor > oficial > comunidad, huella primero, comunidad nunca sola', () => {
  const au = R('autor', 'autor'), of = R('oficial', 'oficial'), co = R('comun', 'comunidad');
  let [a] = une([of, ficha(of, { version: '1.0.0', ipkHash: { sha256: H('a') } })], [au, ficha(au, { version: '1.0.0' })], [co, ficha(co, { version: '2.0.0', ipkHash: { sha256: H('c') } })]);
  let o = C.elige(a); A.equal(o.repoNombre, 'oficial', 'la del autor no trae huella y la oficial sí'); A.equal(o.version, '1.0.0', 'la comunidad no gana aunque diga ser más nueva');
  A.deepEqual(C.porVersion(a, o).map((x) => [x.version, x.repoNombre]), [['2.0.0', 'comun'], ['1.0.0', 'oficial']], 'una fila por versión, la más nueva primero');
  [a] = une([of, ficha(of, { version: '1.0.0', ipkHash: { sha256: H('a') } })], [au, ficha(au, { version: '1.0.0', ipkHash: { sha256: H('b') } })]);
  A.equal(C.elige(a).repoNombre, 'autor'); A.deepEqual(C.respaldos(a, C.elige(a)), [], 'otra huella: ningún respaldo');
  [a] = une([of, ficha(of, { version: '1.0.0', ipkHash: { sha256: H('a') } })], [au, ficha(au, { version: '1.0.0', ipkHash: { sha256: H('a') } })]);
  A.deepEqual(C.respaldos(a, C.elige(a)).map((x) => x.repoNombre), ['oficial'], 'misma huella: respaldo');
  [a] = une([co, ficha(co, { version: '3.0.0' })]); A.equal(C.elige(a).version, '3.0.0', 'solo en comunidad: se ofrece');
  [a] = une([au, ficha(au, { version: '1.0.0' })], [of, ficha(of, { version: '1.5.0' })]); A.equal(C.elige(a).repoNombre, 'oficial', 'la más nueva de autor u oficial');
  A.equal(C.elige(a, au.url).repoNombre, 'autor', 'A1: el repositorio seguido manda');
  [a] = une([au, ficha(au, { version: '1.0.0', rootRequired: true })]); A.equal(C.elige(a, au.url).version, '1.0.0', 'seguido con solo versión con root: se sigue ofreciendo');
});
test('leeRepo: un fallo pasajero conserva la ficha anterior y marca la lectura incompleta; un 404 la descarta', async () => {
  const repo = R('uno'), m = (id) => ({ id, version: '1.0.0', ipkUrl: 'https://x.org/' + id + '.ipk' });
  const previas = [ficha(repo, m('org.ejemplo.a')), ficha(repo, Object.assign(m('org.ejemplo.b'), {}), {})].map((f, i) => Object.assign(f, { id: i ? 'org.ejemplo.b' : 'org.ejemplo.a' }));
  const indice = JSON.stringify({ packages: [{ id: 'org.ejemplo.a', title: 'A', manifestUrl: 'a.json' }, { id: 'org.ejemplo.b', title: 'B', manifestUrl: 'b.json' }, { id: 'org.ejemplo.c', title: 'C', manifestUrl: 'c.json' }, { id: 'org.ejemplo.d', title: 'D', manifestUrl: 'd.json' }] });
  const baja = async (u) => { if (u === repo.url) return indice; if (u.endsWith('/a.json')) throw new Error('HTTP 429'); if (u.endsWith('/b.json')) throw new Error('HTTP 404'); if (u.endsWith('/c.json')) return JSON.stringify(m('org.ejemplo.c')); throw new Error('La conexión se cortó'); };
  const l = await C.leeRepo(repo, baja, null, previas);
  A.deepEqual(l.map((f) => f.id), ['org.ejemplo.a', 'org.ejemplo.c'], 'a (429) se conserva; b (404) se descarta; d (corte, sin ficha previa) falta'); A.equal(l.incompleta, true);
  const ok = await C.leeRepo(repo, async (u) => (u === repo.url ? indice : JSON.stringify(m(u.slice(-6, -5) === 'b' ? 'org.ejemplo.b' : 'org.ejemplo.' + u.slice(-6, -5)))), null, previas);
  A.equal(ok.length, 4); A.ok(!ok.incompleta);
});

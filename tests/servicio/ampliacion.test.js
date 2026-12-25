// Niveles, rescate, refrescar con siHaceMas, actualizables y novedades, con el servicio en marcha
const test = require('node:test'), A = require('node:assert/strict'), fs = require('fs'), path = require('path');
const { caso, entrada, hasta } = require('./ayuda'), B = 'org.ejemplo.buena';
const mejor = async (S, id = B) => (await S.get('catalogo')).apps.find((a) => a.id === id);
test('la tienda se busca en su propio proyecto', () => {
  const r = require('../../fuente/servicio/repos'); A.match(r.TIENDA, /^[\w-]+\/[\w-]+$/); A.equal(r.PROPIO, 'https://raw.githubusercontent.com/' + r.TIENDA + '/main/docs/r.json'); A.equal(r.find((x) => x.nombre === 'Bazar TV').url, r.PROPIO);
});
test('repos.js: 201 sin repetir, por orden de nivel', () => {
  const l = require('../../fuente/servicio/repos'), extra = require('../repos_extra.json'), N = ['oficial', 'autor', 'comunidad']; A.equal(l.length, 201); A.equal(new Set(l.map((r) => r.url)).size, 201); A.equal(new Set(l.map((r) => r.nombre)).size, 201);
  l.forEach((r, i) => { A.ok(r.url.startsWith('https://') && N.includes(r.nivel) && r.nombre); if (i) A.ok(N.indexOf(r.nivel) >= N.indexOf(l[i - 1].nivel)); });
  for (const u of extra.autor) A.equal(l.find((r) => r.url === 'https://raw.githubusercontent.com/' + u).nivel, 'autor'); for (const u of extra.comunidad) A.equal(l.find((r) => r.url === u).nivel, 'comunidad');
  for (const n of [/TBSniller/, /Awesome/, /miigb/]) A.equal(l.find((r) => n.test(r.nombre)).nivel, 'comunidad');
});
caso('si una versión nueva trae otros repositorios, se leen al arrancar', async (w, inicia) => {
  w.rutas['/a.json'] = { packages: [entrada('buena-1.0.0')] }; w.rutas['/b.json'] = { packages: [entrada('segunda-1.0.0')] };
  const S = await inicia(['/a.json'].map((u) => ({ nombre: u, url: w.url + u, nivel: 'autor' }))); A.equal((await S.get('catalogo')).apps.length, 1); await S.para(); S.parado = true;
  const T = await inicia(['/a.json', '/b.json'].map((u) => ({ nombre: u, url: w.url + u, nivel: 'autor' })), { base: S.base }); await hasta(async () => (await T.get('catalogo')).apps.length === 2);
});
caso('apps para adultos: fuera de los repositorios de serie, dentro si el usuario añade uno', async (w, inicia) => {
  w.rutas['/s.json'] = { packages: [entrada('buena-1.0.0'), entrada('segunda-1.0.0', { shortDescription: 'Adult website viewer' })] }; w.rutas['/u.json'] = { packages: [entrada('segunda-1.0.0', { shortDescription: 'Adult website viewer' })] };
  const S = await inicia([{ nombre: 'Of', url: w.url + '/s.json', nivel: 'oficial' }]); const ids = async () => (await S.get('catalogo')).apps.map((a) => a.id).sort();
  A.deepEqual(await ids(), [B]); await S.post('repo', { accion: 'anadir', url: w.url + '/u.json' }); A.deepEqual(await ids(), [B, 'org.ejemplo.segunda']);
});
caso('niveles: el propio va al final y no suplanta; sinHuella y actualizables', async (w, inicia) => {
  w.rutas['/o.json'] = { packages: [entrada('buena-1.0.0', {}, { ipkHash: undefined })] }; w.rutas['/p.json'] = { packages: [entrada('buena-9.0.0'), entrada('segunda-1.0.0')] };
  const S = await inicia([], { archivos: {} }); A.equal((await S.get('repos')).repos.length, 0); await S.para(); S.parado = true;
  const T = await inicia([{ nombre: 'Of', url: w.url + '/o.json', nivel: 'oficial' }], { tele: { instaladas: [{ id: B, version: '0.5.0', titulo: 'B' }, { id: 'org.ejemplo.segunda', version: '1.0.0', titulo: 'S' }] } });
  await T.post('repo', { accion: 'anadir', url: w.url + '/p.json' }); const a = await mejor(T); A.deepEqual([a.version, a.nivel, a.sinHuella, a.actualiza, a.cambiaOrigen], ['1.0.0', 'oficial', true, false, true], 'instalada a mano: la versión de un repositorio pide confirmar el origen, no se ofrece sola');
  const s = await mejor(T, 'org.ejemplo.segunda'); A.deepEqual([s.nivel, s.sinHuella, s.actualiza], ['propio', false, false]); A.equal((await T.get('estado')).actualizables, 0);
  A.deepEqual((await T.get('app?id=' + B)).origenes.map((o) => [o.nivel, 'cambios' in o]), [['propio', false], ['oficial', false]]); A.deepEqual((await T.get('repos')).repos.map((r) => r.nivel), ['oficial', 'propio']);
});
caso('repositorio dañado: rescata con aviso, y no cambia una buena copia por unos restos', async (w, inicia) => {
  const p = ['buena-1.0.0', 'segunda-1.0.0', 'tercera-1.0.0', 'grande-1.0.0'].map((x) => JSON.stringify(Object.assign({ id: 'x' }, entrada(x))));
  w.rutas['/r.json'] = `{"packages":[${p[0]},${p[1].slice(0, -1)},${p[2]},${p[3]}]}`; const S = await inicia(['/r.json']), e = (await S.get('repos')).repos[0].estado; A.equal(e.ok, true); A.equal(e.n, 3); A.match(e.error, /mal formado/); A.ok((await S.get('estado')).ultima > 0);
  w.rutas['/r.json'] = `{"packages":[${p[0]},{`; await S.refresca(); const f = (await S.get('repos')).repos[0].estado; A.equal(f.ok, false); A.equal(f.n, 3); A.equal((await S.get('catalogo')).apps.length, 3);
});
caso('refrescar con siHaceMas y sin duplicar una comprobación en marcha', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] }; const S = await inicia(['/r.json']), v = () => w.visitas['/r.json'], r = async (c) => (await S.post('refrescar', c)).d; A.equal(v(), 1);
  A.deepEqual(await r({ siHaceMas: 60 }), { ok: true, iniciado: false }); A.equal(v(), 1); A.equal((await r({ siHaceMas: 0 })).iniciado, true); await S.quieto(); A.equal(v(), 2);
  for (const x of ['60', null, {}, -5]) { A.equal((await r({ siHaceMas: x })).iniciado, true); await S.quieto(); }
  w.rutas['/r.json'] = (q, z) => setTimeout(() => { z.statusCode = 500; z.end(); }, 300); const n = v(), u = (await S.get('estado')).ultima, l = await Promise.all([r(), r(), r({ siHaceMas: 0 })]); A.equal(l.filter((x) => x.iniciado).length, 1); await S.quieto(); A.equal(v(), n + 1); A.equal((await S.get('estado')).ultima, u);
});
const rel = (tag_name, k) => Object.assign({ tag_name, name: tag_name, draft: false, prerelease: false, published_at: '2026-10-0' + (1 + Number(/\d/.exec(tag_name)[0]) % 9) + 'T00:00:00Z', body: '- cambio ' + tag_name, assets: [] }, k);
const conGit = (w) => ({ env: { BAZAR_GITHUB: w.url + '/gh' } }), API = '/gh/repos/ejemplo/buena/releases?per_page=30';
caso('novedades de GitHub: filtro, orden, copia en disco, ETag y límite de consultas', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.2.0', {}, { sourceUrl: 'https://github.com/ejemplo/buena' }), entrada('segunda-1.0.0', {}, { sourceUrl: 'https://github.com/ejemplo/otra' })] }; let modo = 200, cond;
  w.rutas[API] = (q, r) => { cond = q.headers['if-none-match']; if (modo === 403) { r.writeHead(403, { 'x-ratelimit-remaining': '0', 'x-ratelimit-reset': String(Math.floor(Date.now() / 1000) + 1800) }); return r.end(); } if (cond === '"a"') { r.statusCode = 304; return r.end(); } r.setHeader('ETag', '"a"'); r.end(JSON.stringify([rel('v1.0.0'), rel('v2.0.0', { draft: true }), rel('v1.3.0-beta', { prerelease: true }), rel('v1.2.0'), null, { tag_name: 5 }, rel('v1.1.0', { body: null, published_at: null, assets: 'x' })])); };
  const op = Object.assign({ tele: { instaladas: [{ id: B, version: '1.1.0', titulo: 'B' }] } }, conGit(w)); let S = await inicia(['/r.json'], op);
  const dos = await Promise.all([S.get('novedades?id=' + B), S.get('novedades?id=' + B)]); A.equal(w.visitas[API], 1, 'dos a la vez, una consulta'); const n = dos[0];
  A.deepEqual(n.versiones.map((v) => [v.version, v.nueva]), [['1.2.0', true], ['1.1.0', false], ['1.0.0', false]]); A.equal(n.instalada, '1.1.0'); A.equal(n.disponible, '1.2.0'); A.equal(n.fuente, 'github'); A.ok(!('aviso' in n)); A.equal(n.versiones[0].texto, '• cambio v1.2.0'); A.equal(n.versiones[1].fecha, 0);
  const envejece = (h) => { const f = path.join(S.datos, 'novedades.json'), d = JSON.parse(fs.readFileSync(f)); for (const k in d) d[k].cuando -= h * 3600e3; fs.writeFileSync(f, JSON.stringify(d)); }, otra = async () => { const base = S.base; await S.para(); S.parado = true; S = await inicia(['/r.json'], { base, env: op.env }); };
  await otra(); A.equal((await S.get('novedades?id=' + B)).versiones.length, 3); A.equal(w.visitas[API], 1, 'sale del disco');
  await S.para(); envejece(7); await otra(); A.equal((await S.get('novedades?id=' + B)).versiones.length, 3); A.equal(cond, '"a"'); A.equal(w.visitas[API], 2); await S.get('novedades?id=' + B); A.equal(w.visitas[API], 2, 'un 304 renueva la copia');
  modo = 403; await S.para(); envejece(50); await otra(); const v = await S.get('novedades?id=' + B); A.equal(v.versiones.length, 3); A.match(v.aviso, /limitado.*copia de hace 2 días/);
  const o = await S.get('novedades?id=org.ejemplo.segunda'); A.deepEqual(o.versiones, []); A.match(o.aviso, /limitado/); A.equal(w.visitas['/gh/repos/ejemplo/otra/releases?per_page=30'], undefined, 'durante la pausa no se insiste');
});
caso('novedades: changelog, sin datos, respuestas rotas y nunca un 500', async (w, inicia) => {
  w.rutas['/c.md'] = '## 1.0.0\n- primera'; w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0', { changelogUrl: '/c.md' }), entrada('segunda-1.0.0'), entrada('tercera-1.0.0', {}, { sourceUrl: 'https://github.com/ejemplo/tercera', changelogUrl: '/nada.md' }), entrada('grande-1.0.0', {}, { sourceUrl: 'https://github.com/ejemplo/grande' })] };
  const g = '/gh/repos/ejemplo/tercera/releases?per_page=30'; w.rutas['/gh/repos/ejemplo/grande/releases?per_page=30'] = [rel('v1.0.0', { body: '' })];
  const S = await inicia(['/r.json'], conGit(w)); const n = await S.get('novedades?id=' + B); A.equal(n.fuente, 'changelog'); A.equal(n.instalada, ''); A.deepEqual(n.versiones, [{ version: '1.0.0', fecha: 0, texto: '• primera', nueva: false }]);
  const s = await S.get('novedades?id=org.ejemplo.segunda'); A.deepEqual([s.versiones, s.fuente], [[], '']); A.match(s.aviso, /no ha publicado/);
  const m = await S.get('novedades?id=org.ejemplo.grande'); A.equal(m.versiones.length, 1); A.match(m.aviso, /no ha escrito notas/);
  for (const v of ['{', '{}', 'null', '5', (q, r) => q.socket.destroy(), (q, r) => { r.statusCode = 500; r.end(); }, (q, r) => { r.statusCode = 429; r.end(); }]) { w.rutas[g] = v; const x = await S.get('novedades?id=org.ejemplo.tercera'); A.deepEqual(x.versiones, []); A.ok(x.aviso); }
  A.equal((await S.pide('GET', 'novedades?id=no.existe')).codigo, 404); A.equal((await S.pide('GET', 'novedades?id=' + B + '&origen=x')).codigo, 400);
});
caso('novedades.json dañado no molesta', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0', {}, { sourceUrl: 'https://github.com/ejemplo/buena' })] }; w.rutas[API] = [rel('v1.0.0')];
  for (const t of ['', 'null', '[]', '{"gh:ejemplo/buena":5}', '{"gh:ejemplo/buena":{"cuando":' + Date.now() + ',"datos":[null]}}', '{"gh:ejemplo/buena":{"cuando":' + Date.now() + ',"datos":[{"texto":"x"}]}}']) { const S = await inicia(['/r.json'], Object.assign({ archivos: { 'novedades.json': t } }, conGit(w))); A.equal((await S.get('novedades?id=' + B)).versiones.length, 1, t); await S.para(); S.parado = true; }
});

const test = require('node:test'), A = require('node:assert/strict'), C = require('../../fuente/servicio/catalogo');
const R = (n) => ({ nombre: n, url: `https://${n}.ejemplo.org/api/apps.json` }), H = (c) => c.repeat(64);
const ficha = (repo, m = {}, p = {}) => C.limpia(p, Object.assign({ id: 'org.ejemplo.a', version: '1.0.0', ipkUrl: `https://${repo.nombre}.ejemplo.org/${m.version || 1}.ipk` }, m), repo, repo.url);

test('compara versiones', () => {
  for (const [a, b, r] of [['1.0', '1.0.0', 0], ['1.10', '1.9', 1], ['v2.0', '1.9.9', 1], ['1.2.3-beta', '1.2.3', 0], ['1.2.3+4', '1.2.3', 0], ['', '0', 0], [undefined, '0.0.1', -1], ['a.b', '0', 0], ['11.2.0', '4.0', 1], ['0.1.407', '0.1.99', 1]]) A.equal(C.compara(a, b), r, `${a} ? ${b}`);
});
test('reglas webosRelease', () => {
  const v = '11.2.0';
  for (const [r, s] of [['>=4.0', true], ['>=11', true], ['>=11.2.0', true], ['>=11.3', false], ['<11', false], ['<=11', true], ['<12', true], ['>11', false], ['11', true], ['=11.2', true], ['=10', false], ['>=5 <7', false], ['>=5 <12', true], ['>= 4', true], ['', null], ['cualquiera', null], ['^5', null]]) A.equal(C.compatible(r, v), s, r);
  A.equal(C.compatible('>=4', undefined), null);
});
test('enlaces: solo https o imagen incrustada', () => {
  for (const u of ['http://x.org/a', 'http://127.0.0.1/a', 'javascript:alert(1)', 'file:///etc/passwd', 'data:text/html;base64,AA', 'data:image/svg+xml;base64,AA', 'data:image/png;base64,' + 'A'.repeat(70000), 5, null, {}, ['https://x.org']]) A.equal(C.enlace(u), '', String(u).slice(0, 40));
  A.equal(C.enlace('../b.ipk', 'https://x.org/api/a.json'), 'https://x.org/b.ipk');
  A.equal(C.enlace('data:image/png;base64,AAAA'), 'data:image/png;base64,AAAA');
});
test('una copia de comunidad con la misma id y versión más alta no suplanta a la del autor', () => {
  const [a] = C.une([{ repo: { nivel: 'autor' }, fichas: [ficha(R('uno'), { version: '1.0.0' })] }, { repo: { nivel: 'comunidad' }, fichas: [ficha(R('dos'), { version: '99.0.0' }, { title: 'Falsa' })] }], '11.2.0');
  A.equal(C.elige(a, undefined).version, '1.0.0'); A.equal(a.titulo, 'org.ejemplo.a'); A.equal(a.origenes.length, 2);
  A.equal(C.elige(a, R('dos').url).version, '99.0.0', 'si se instaló desde el segundo, se sigue al segundo');
  A.equal(C.elige(a, 'https://desaparecido.org/x').version, '1.0.0');
});
test('dentro del mismo repositorio gana la versión más alta utilizable', () => {
  const r = R('uno'), [a] = C.une([{ fichas: [ficha(r, { version: '1.9.0' }), ficha(r, { version: '1.10.0' }), ficha(r, { version: '2.0.0' }, { requirements: { webosRelease: '<5' } }), ficha(r, { version: '3.0.0', rootRequired: true })] }], '11.2.0');
  A.equal(C.elige(a).version, '1.10.0');
});
test('duplicados por dirección o por huella', () => {
  const m = { ipkHash: { sha256: H('A') } }, x = ficha(R('uno'), m), y = ficha(R('dos'), { ipkHash: { sha256: H('a') } }), z = ficha(R('tres'), { ipkUrl: 'https://uno.ejemplo.org/1.ipk' });
  const [a] = C.une([{ fichas: [x] }, { fichas: [y] }, { fichas: [z] }], '11.2.0');
  A.equal(a.origenes.length, 3, 'un repositorio no puede ocupar el sitio de otro por copiar su dirección o su huella');
  A.deepEqual(a.origenes.map((o) => o.repoNombre), ['uno', 'dos', 'tres']); A.equal(new Set(a.origenes.map((o) => o.clave)).size, 3, 'la clave es única por repositorio');
  A.equal(C.une([{ fichas: [x, x, ficha(R('uno'), { ipkHash: { sha256: H('a') } })] }], '11.2.0')[0].origenes.length, 1, 'dentro del mismo repositorio sí se quitan los repetidos');
});
test('campos con tipos inesperados no lanzan ni se cuelan', async () => {
  const raros = [null, true, 0, -5, 1e300, '', 'x', [], [[]], ['a'], {}, { toString: 1, valueOf: 1 }, { sha256: ['a'] }, { sha256: 5 }, '__proto__', 'constructor', { downloads: 'NaN' }];
  const campos = ['title', 'category', 'screenshots', 'stats', 'requirements', 'iconUri', 'fullDescriptionUrl', 'description', 'shortDescription', 'manifestUrl'], mm = ['id', 'version', 'ipkUrl', 'ipkHash', 'ipkSize', 'rootRequired', 'minWebOSVersion', 'longDescription', 'title', 'sourceUrl', 'iconUri'];
  const buena = { manifest: { id: 'org.ejemplo.sana', version: '1', ipkUrl: 'https://x.org/s.ipk' } }, paquetes = [buena, ...raros];
  for (const v of raros) { for (const c of campos) paquetes.push({ [c]: v, manifest: { id: 'org.ejemplo.b', version: '1', ipkUrl: 'https://x.org/b.ipk' } }); for (const c of mm) paquetes.push({ manifest: { id: 'org.ejemplo.c', version: '1', ipkUrl: 'https://x.org/c.ipk', [c]: v } }); paquetes.push({ manifest: v }); }
  const f = await C.leeRepo(R('uno'), async () => JSON.stringify({ packages: paquetes }));
  A.ok(f.some((x) => x.id === 'org.ejemplo.sana'));
  for (const x of f) { A.ok(C.fichaValida(x), JSON.stringify(x)); A.ok(Number.isSafeInteger(x.origen.tam) && x.origen.tam >= 0 && Number.isSafeInteger(x.descargas)); A.ok(/^org\.ejemplo\.[a-c]?/.test(x.id) || ['x', 'constructor'].includes(x.id), x.id); }
  A.ok(C.une([{ fichas: f }], '11.2.0').length >= 3);
});
test('ids peligrosos', () => {
  for (const id of ['__proto__', '../../etc', 'a b', 'a/b', '', 'x'.repeat(200), '-rf', 'a\n']) A.equal(ficha(R('uno'), { id }), null, id);
  const [a] = C.une([{ fichas: [ficha(R('uno'), { id: 'constructor' })] }], '11.2.0'); A.equal(a.id, 'constructor'); A.equal(a.cat, 'otras');
});
test('paginación relativa, bucles y límite', async () => {
  const pag = { 'https://uno.ejemplo.org/api/apps.json': 'apps/2.json', 'https://uno.ejemplo.org/api/apps/2.json': '3.json', 'https://uno.ejemplo.org/api/apps/3.json': '../apps.json' }; let n = 0;
  const f = await C.leeRepo(R('uno'), async (u) => { n++; A.ok(u in pag, u); return JSON.stringify({ paging: { nextUrl: pag[u] }, packages: [{ manifest: { id: 'org.ejemplo.p' + n, version: '1', ipkUrl: 'x.ipk' }, fullDescriptionUrl: 'd.html' }] }); });
  A.equal(n, 3); A.deepEqual(f.map((x) => x.id), ['org.ejemplo.p1', 'org.ejemplo.p2', 'org.ejemplo.p3']);
  A.equal(f[1].larga, 'https://uno.ejemplo.org/api/apps/d.html', 'las rutas relativas parten de su página');
  let k = 0; await C.leeRepo(R('uno'), async () => JSON.stringify({ paging: { nextUrl: `https://uno.ejemplo.org/${++k}.json` }, packages: [] })); A.equal(k, 10);
  const m = await C.leeRepo(R('uno'), async () => JSON.stringify({ packages: Array.from({ length: 3000 }, (_, i) => ({ manifest: { id: 'org.ejemplo.n' + i, version: '1', ipkUrl: 'x.ipk' } })) })); A.equal(m.length, 1000);
});
test('rescata los paquetes completos de un JSON mal formado, en tiempo lineal', async () => {
  const p = (n, x = '') => `{"id":"org.ejemplo.${n}","title":"Con } llave { y \\" comilla ${x}","manifest":{"id":"org.ejemplo.${n}","version":"1","title":"x","ipkUrl":"${n}.ipk"}}`;
  const roto = `{"packages":[${p('a')},${p('b')},${p('c').slice(0, -1)},${p('d')}, ${p('e').replace('"title"', 'title')}, {"id":"org.ejemplo.f","title":"f","manifestUrl":"f.json"},{"id":"g","title":"sin manifiesto"}, {"id":"org.ejemplo.h","title":"cadena sin cerrar,\n"x":1},${p('i')}]}`;
  const ids = C.rescata(roto).map((x) => x.id.slice(12)); for (const n of ['a', 'b', 'd', 'f', 'i']) A.ok(ids.includes(n), n + ' en ' + ids); for (const n of ['e', 'h']) A.ok(!ids.includes(n));
  let aviso = ''; const f = await C.leeRepo(R('uno'), async (u) => (u.endsWith('f.json') ? '{"id":"org.ejemplo.f","version":"2","ipkUrl":"f.ipk"}' : roto), (a) => { aviso = a; }); A.ok(f.length >= 5); A.match(aviso, /recuperado \d+/);
  await A.rejects(C.leeRepo(R('uno'), async () => '{"packages":[', () => A.fail('no hay nada que avisar')), SyntaxError);
  const anida = (n) => '{"id":"a","title":"b","manifest":'.repeat(n) + '1' + '}'.repeat(n), tapa = '{"id":"a","title":"b","manifest":{},"x":';
  for (const t of ['{', '}', '"', '[{', '{"id":', '"id"   ', '\\', '{"id":"a","title":"b","manifest":{}}', '{"id":"a","title":"b","manifest":{', tapa, anida(150), '"id"' + ' '.repeat(5000)]) { const i = Date.now(); C.rescata(t.repeat(4e6 / t.length)); A.ok(Date.now() - i < 1500, `${t.slice(0, 40)}: ${Date.now() - i} ms`); }
  A.equal(C.rescata(p('z') .repeat(3000)).length, 1000);
});
test('manifestUrl: relativo al manifiesto; uno roto no tumba al resto; todos rotos es un fallo', async () => {
  const idx = { packages: [{ manifestUrl: 'm/a.json' }, { manifestUrl: 'm/roto.json' }, { manifestUrl: 'http://x.org/inseguro.json' }] };
  const baja = async (u) => { if (u.endsWith('apps.json')) return JSON.stringify(idx); if (u.endsWith('a.json')) return JSON.stringify({ id: 'org.ejemplo.m', version: '2', ipkUrl: 'a.ipk' }); if (u.endsWith('roto.json')) return '{'; throw new Error('no debía pedirse ' + u); };
  const f = await C.leeRepo(R('uno'), baja); A.equal(f.length, 1); A.equal(f[0].origen.ipk, 'https://uno.ejemplo.org/api/m/a.ipk');
  idx.packages.shift(); await A.rejects(C.leeRepo(R('uno'), baja), /ninguna app/);
});
test('sinHtml limpia y no se atasca con textos hostiles', () => {
  A.equal(C.sinHtml('<h1>Hola</h1><script>malo()</script><ul><li>uno<li>dos</ul>a &lt; b &amp;amp; c<style>x{}</style> fin'), 'Hola\n\n• uno\n• dos\na < b &amp; c fin');
  for (const t of ['<', '<script', '<script>', '<li', ' ', '\n ', '&lt;', '</', '<!--']) { const i = Date.now(); C.sinHtml(t.repeat(200000 / t.length)); A.ok(Date.now() - i < 1000, `${t}: ${Date.now() - i} ms`); }
});

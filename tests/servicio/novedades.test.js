const test = require('node:test'), A = require('node:assert/strict'), N = require('../../fuente/servicio/novedades');
const pub = (etiqueta, ipks = [], texto = 'x', previa = false) => ({ etiqueta, nombre: '', previa, fecha: 0, texto, ipks }), vs = (l) => l.map((x) => x.version).sort();
test('versión y familia de una etiqueta', () => {
  for (const [e, v, f] of [['v1.2.3', '1.2.3', ''], ['1.2.3', '1.2.3', ''], ['app-1.2.3', '1.2.3', 'app'], ['app-v1.2.3-beta.1', '1.2.3-beta.1', 'app'], ['app/v1.2', '1.2', 'app'], ['app@2.0.0', '2.0.0', 'app'], ['release-1.4.0', '1.4.0', ''], ['v1.0.0-rc1', '1.0.0-rc1', ''], ['v12', '12', ''], ['v1.2.3-tizen', '1.2.3', '|tizen'], ['nav1.0', '1.0', 'nav'], ['latest', '', 'latest'], ['', '', ''], [null, '', '']]) A.deepEqual(N.partes(e), { version: v, familia: f }, String(e));
});
test('solo repositorios válidos de github.com', () => {
  A.equal(N.repoDe('https://github.com/ejemplo/app.git'), 'ejemplo/app'); A.equal(N.repoDe('https://www.github.com/a-b/c_d.e/releases'), 'a-b/c_d.e');
  for (const u of ['', null, 'https://github.com/', 'https://github.com/solo', 'https://github.com/a/..', 'https://github.com/a/.', 'https://github.com/-a/b', 'https://github.com/a%2fb/c', 'https://github.com/a/b%3Fx', 'https://github.com.malo.org/a/b', 'https://malo.org/github.com/a/b', 'http://github.com/a/b', 'https://api.github.com/a/b', 'https://github.com/a//b']) A.equal(N.repoDe(u), null, String(u));
});
test('no atribuye versiones de otra app del mismo repositorio', () => {
  const o = (ipk, version) => ({ ipk: 'https://github.com/x/y/releases/download/' + ipk, version });
  let l = [pub('reloj-v2.0.0'), pub('notas-v9.0.0'), pub('reloj-v1.0.0'), pub('v5.0.0')]; A.deepEqual(vs(N.deLaApp(l, 'org.e.reloj', o('reloj-v2.0.0/reloj.ipk', '2.0.0'), [])), ['1.0.0', '2.0.0']);
  l = [pub('v3', ['org.e.notas_3.0.0_all.ipk']), pub('v2', ['org.e.reloj_1.1.0_all.ipk', 'org.e.notas_2.0.0_all.ipk']), pub('v1', ['org.e.reloj_1.0.0_all.ipk']), pub('v4', ['org.e.reloj.lite_4.0.0_all.ipk'])];
  A.deepEqual(vs(N.deLaApp(l, 'org.e.reloj', o('v2/org.e.reloj_1.1.0_all.ipk', '1.1.0'), [{ id: 'org.e.notas', familia: 'org.e.notas' }, { id: 'org.e.reloj.lite', familia: 'org.e.reloj.lite' }])), ['1.0.0', '1.1.0']);
  l = [pub('v1.2.0', ['nuevo-nombre.ipk']), pub('v1.1.0', ['viejo.ipk']), pub('v1.0.0')]; A.deepEqual(vs(N.deLaApp(l, 'org.e.reloj', o('v1.2.0/nuevo-nombre.ipk', '1.2.0'), [])), ['1.0.0', '1.1.0', '1.2.0'], 'un cambio de nombre no pierde historial');
  l = [pub('latest', ['reloj.ipk']), pub('v0.9.0', ['reloj.ipk'])]; A.deepEqual(vs(N.deLaApp(l, 'org.e.reloj', o('latest/reloj.ipk', '1.0.0'), [])), ['0.9.0', '1.0.0']);
  l = [pub('v1.0.0-tizen'), pub('v1.0.0')]; A.equal(N.deLaApp(l, 'org.e.reloj', { ipk: 'https://x.org/a.ipk', version: '1.0.0' }, []).length, 1);
  A.match(N.deLaApp([pub('v1.0.0', [], 'hola', true)], 'a.b', o('v1.0.0/a.ipk', '1.0.0'), [])[0].texto, /^Versión preliminar\.\nhola$/);
});
test('Markdown a texto', () => {
  A.equal(N.mdATexto('## Cambios\r\n\r\n- **Uno** con `codigo` y [enlace](https://x.org)\r\n* [x] dos por @ana in https://github.com/a/b/pull/12\r\n![foto](https://x.org/a.png)\n> cita\n<!-- oculto -->\n| a | b |\n|---|---|\n| 1 | 2 |\n\n\n\n```sh\nnpm\n```\n<details><b>más</b></details> nombre_con_guiones y _cursiva_, 3 < 4\n**Full Changelog**: https://github.com/a/b/compare/1...2'), 'Cambios\n\n• Uno con codigo y enlace\n• dos por @ana in #12\n\ncita\n\na · b\n1 · 2\n\nnpm\nmás nombre_con_guiones y cursiva, 3 < 4');
  A.ok(N.mdATexto('palabra '.repeat(5000)).length <= 1800); for (const x of [null, undefined, '', 5]) A.equal(typeof N.mdATexto(x), 'string');
  for (const t of ['[', '![', '![a](', '_a', '*', '**', '`', '<!--', '|', '-', '- ', '#', '>', ' ', '| -', '__', '\\', '(_a']) for (const s of ['', '\n']) { const i = Date.now(); N.mdATexto((t + s).repeat(20000)); A.ok(Date.now() - i < 500, `${JSON.stringify(t + s)} ${Date.now() - i} ms`); }
});
test('archivo de cambios partido por versiones', () => {
  const l = N.deCambios('# Cambios\n\n## [1.2.0] - 2026-11-05\n- a\n### Arreglos\n- b\n## v1.1.0\nc\n1.0.0 (2026-01-02)\nd', '1.2.0'); A.deepEqual(l.map((x) => [x.version, x.texto]), [['1.2.0', '• a\nArreglos\n• b'], ['1.1.0', 'c'], ['1.0.0', 'd']]); A.equal(l[0].fecha, Date.parse('2026-11-05'));
  A.deepEqual(N.deCambios('solo texto', '3.0'), [{ version: '3.0', fecha: 0, texto: 'solo texto' }]); A.deepEqual(N.deCambios('', '1'), []); A.equal(N.deCambios('<html><body><h2>2.0.0</h2><p>uno</p><h2>1.0.0</h2>dos', '2').length, 2);
  for (const t of ['#', '# ', '1.', '1.1', '[', '**', '# 1.1 ']) { const i = Date.now(); N.deCambios(t.repeat(200000 / t.length), '1'); N.deCambios((t + '\n').repeat(60000), '1'); A.ok(Date.now() - i < 1500, `${t} ${Date.now() - i}`); }
});

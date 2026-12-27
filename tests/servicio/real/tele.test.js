// Servicio tal como va en el IPK (sin simulador), con una luna-send-pub de mentira en el contenedor.
const test = require('node:test'), A = require('node:assert/strict'), fs = require('fs'), cp = require('child_process'), path = require('path');
fs.copyFileSync(path.join(__dirname, 'luna.js'), '/usr/bin/luna-send-pub'); fs.chmodSync('/usr/bin/luna-send-pub', 0o755);
const caso = (x) => { const e = fs.existsSync('/tmp/luna.json') ? JSON.parse(fs.readFileSync('/tmp/luna.json')) : { apps: [] }; e.caso = x; fs.writeFileSync('/tmp/luna.json', JSON.stringify(e)); };
const ORIGEN = process.env.SERVICIO; fs.cpSync(ORIGEN, '/tmp/servicio', { recursive: true });
const IPK = path.join(process.env.SIM_GENERADO, 'piezas/buena-1.0.0.ipk'), espera = (ms) => new Promise((s) => setTimeout(s, ms));
test('tele.js: líneas partidas, ruido, rechazo, fallo, corte y final sin salto', async () => {
  const T = require('/tmp/servicio/tele.js'); caso('');
  const l = await T.lista(); A.equal(l[0].titulo, 'ñandú ' + '€'.repeat(3000)); A.equal((await T.info()).sdkVersion, '11.2.0'); A.equal((await T.abre('org.larga')).returnValue, true);
  await T.instala('org.x', IPK); A.ok((await T.lista()).some((a) => a.id === 'org.x')); await T.quita('org.x'); A.ok(!(await T.lista()).some((a) => a.id === 'org.x'));
  caso('sinsalto'); await T.instala('org.x', IPK); caso('rechaza'); await A.rejects(T.instala('org.x', IPK), /Denied/); caso('falla'); await A.rejects(T.quita('org.x'), /FAILED_IPKG_INSTALL/); caso('corta'); await A.rejects(T.quita('org.x'), /cortó/); caso('');
  await espera(200); A.equal(cp.execSync('grep -l luna-send-pu[b] /proc/[0-9]*/cmdline 2>/dev/null | grep -v self | wc -l', { shell: '/bin/sh' }).toString().trim(), '0', 'quedan procesos luna vivos');
});
// tele.js con el node de la versión probada (NODE_SERVICIO): lo que ve la persona cuando la herramienta no está, no se puede ejecutar o falla
const HERRAMIENTA = '/usr/bin/luna-send-pub', SIN = 'Esta tele no permite instalar apps desde Bazar TV';
const conNodo = (que) => new Promise((si) => cp.execFile(process.env.NODE_SERVICIO || process.execPath, [path.join(__dirname, 'tele-nodo.js'), que, IPK], { timeout: 30000 }, (e, o) => si(JSON.parse(o.trim().split('\n').pop() || '{"ok":false,"error":"sin salida"}'))));
test('tele.js: sin luna-send-pub (ENOENT) o sin permiso (EACCES) se dice claramente; otros fallos no cambian', async () => {
  caso(''); fs.renameSync(HERRAMIENTA, HERRAMIENTA + '.ausente');
  try { for (const q of ['lista', 'instala']) A.deepEqual(await conNodo(q), { ok: false, error: SIN }, 'ENOENT ' + q); } finally { fs.renameSync(HERRAMIENTA + '.ausente', HERRAMIENTA); }
  fs.chmodSync(HERRAMIENTA, 0o644);
  try { for (const q of ['lista', 'instala']) A.deepEqual(await conNodo(q), { ok: false, error: SIN }, 'EACCES ' + q); } finally { fs.chmodSync(HERRAMIENTA, 0o755); }
  caso('sale1'); A.deepEqual(await conNodo('lista'), { ok: false, error: 'La tele no responde' }); // existe pero falla: el mensaje de siempre
  caso('rechaza'); A.deepEqual(await conNodo('instala'), { ok: false, error: 'Denied method call' }); caso('corta'); A.deepEqual(await conNodo('instala'), { ok: false, error: 'La tele cortó la operación' });
  caso(''); A.deepEqual(await conNodo('lista'), { ok: true });
});
test('tele.js: instalar acaba bien con «installed» exacto o con un estado que empiece por SUCCESS (sin mayúsculas); «not installed» no', async () => {
  for (const [c, ok] of [['', true], ['exito', true], ['exitominus', true], ['noinst', false], ['parcial', false]]) {
    caso(c); const x = await conNodo('instala');
    A.equal(x.ok, ok, `caso «${c}»: ${JSON.stringify(x)}`); if (!ok) A.match(x.error, /cortó/);
  }
  caso('');
});
test('tele.raiz: solo root:true cuenta; sin Homebrew Channel, denegado o ilegible es sin root', async () => {
  const T = require('/tmp/servicio/tele.js');
  for (const [c, v] of [['raiz', true], ['sinraiz', false], ['raizmal', false], ['raizbasura', false], ['', false]]) { caso(c); A.strictEqual(await T.raiz(), v, 'caso «' + c + '»'); }
  caso('');
});
test('el servicio real ignora el modo simulado, exige https y se retira al reinstalarse', async () => {
  const env = Object.assign({}, process.env, { NODE_TEST_CONTEXT: '', NODE_PATH: path.join(__dirname, 'modulos'), BAZAR_SIMULADO: '1', BAZAR_TELE: '/no/existe.js', BAZAR_DATOS: '/tmp/no-usar', BAZAR_REPOS: '[]', TMPDIR: '/tmp/otra' });
  const nace = () => { const h = cp.fork('/tmp/servicio/service.js', { env, silent: true, execArgv: [], execPath: process.env.NODE_SERVICIO || process.execPath }); h.err = ''; h.stderr.on('data', (d) => { h.err += d; }); let n = 0; h.sesion = (app = 'tv.bazar.app') => new Promise((si, no) => { const k = ++n, f = (m) => { if (m.n === k) { h.off('message', f); si(m.r); } }; h.on('message', f); h.on('exit', () => no(new Error('murió: ' + h.err))); h.send({ n: k, metodo: 'sesion', app }); }); return h; };
  const a = nace(), s = await a.sesion(); A.equal(s.returnValue, true); A.equal(s.puerto, 8787); A.ok(!fs.existsSync('/tmp/no-usar')); A.ok(fs.existsSync('/media/internal/.bazar-tv')); A.equal(fs.statSync('/media/internal/.bazar-tv').mode & 0o777, 0o700);
  for (const ajena of ['', 'com.otra.app', 'tv.bazar.app.falsa']) { const x = await a.sesion(ajena); A.equal(x.returnValue, false, 'sesión para «' + ajena + '»'); A.equal(x.token, undefined); }
  const u = `http://127.0.0.1:${s.puerto}/api/`, h = { Authorization: 'Bearer ' + s.token };
  A.equal((await fetch(u + 'sim-sesion')).status, 401); const e = await (await fetch(u + 'estado', { headers: h })).json(); A.equal(e.info.sdkVersion, '11.2.0');
  A.equal((await (await fetch(u + 'repos', { headers: h })).json()).repos.length, require('/tmp/servicio/repos.js').length);
  A.equal((await fetch(u + 'repo', { method: 'POST', headers: h, body: JSON.stringify({ accion: 'anadir', url: 'http://127.0.0.1:9/x.json' }) })).status, 400);
  A.equal((await fetch(u + 'estado', { headers: { Origin: 'http://malo.org' } })).headers.get('access-control-allow-origin'), null);
  A.equal(cp.execSync('cat /proc/net/tcp | awk \'$4=="0A"{print $2}\' | grep -c "^0100007F:2253"', { shell: '/bin/sh' }).toString().trim(), '1', 'solo escucha en 127.0.0.1');
  const b = nace(), sb = await b.sesion(); A.equal(sb.puerto, 8788, 'el puerto ocupado no impide arrancar'); b.kill();
  const f = '/tmp/servicio/service.js', t = fs.readFileSync(f); fs.renameSync(f, f + '.viejo'); fs.writeFileSync(f, t); // lo que hace una reinstalación
  const r = await a.sesion(); A.equal(r.returnValue, false); await Promise.race([new Promise((si) => a.on('exit', si)), espera(3000).then(() => { throw new Error('no se retiró'); })]);
  A.doesNotMatch(a.err, /SIN CAPTURAR/); const c = nace(); A.equal((await c.sesion()).returnValue, true); c.kill();
});

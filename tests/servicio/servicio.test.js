const test = require('node:test'), A = require('node:assert/strict'), fs = require('fs'), path = require('path'), net = require('net');
const { servidor, entrada, arranca, caso, hasta, PIEZAS } = require('./ayuda');
const B = 'org.ejemplo.buena', instala = async (S, c) => { const r = await S.post('instalar', c); A.equal(r.codigo, 200, JSON.stringify(r.d)); return S.fin(r.d.tarea); };
const mejor = async (S, id = B) => (await S.get('catalogo')).apps.find((a) => a.id === id);

caso('instala, actualiza, abre y quita', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] };
  const S = await inicia(['/r.json']), t = await instala(S, { id: B });
  A.equal(t.estado, 'hecho'); A.equal(t.pct, 100); A.equal((await mejor(S)).instalada, '1.0.0');
  A.deepEqual(Object.keys(t).sort(), ['cuando', 'estado', 'fin', 'id', 'n', 'pct', 'quien', 'tipo', 'titulo']);
  w.rutas['/r.json'] = { packages: [entrada('buena-1.2.0')] }; await S.refresca(); A.equal((await mejor(S)).actualiza, true);
  A.equal((await instala(S, { id: B })).estado, 'hecho'); A.equal((await mejor(S)).actualiza, false);
  A.equal((await S.post('abrir', { id: B })).d.ok, true); A.equal((await S.post('abrir', { id: 'org.no.esta' })).codigo, 404);
  const q = await S.post('desinstalar', { id: B }); A.equal((await S.fin(q.d.tarea)).estado, 'hecho'); A.equal((await mejor(S)).instalada, '');
  A.equal((await S.post('desinstalar', { id: B })).codigo, 404);
});
caso('prioridad y seguimiento del repositorio de origen, también tras reiniciar', async (w, inicia) => {
  w.rutas['/1.json'] = { packages: [entrada('buena-1.0.0')] }; w.rutas['/2.json'] = { packages: [entrada('buena-1.2.0')] };
  let S = await inicia(['/1.json', '/2.json']); A.equal((await mejor(S)).version, '1.2.0', 'a igual nivel, la versión más nueva');
  await instala(S, { id: B, origen: (await S.get('app?id=' + B)).origenes.find((o) => o.version === '1.0.0').clave }); A.equal((await mejor(S)).actualiza, false, 'la copia más alta del segundo no se ofrece como actualización');
  const f = await S.get('app?id=' + B), otro = f.origenes.find((o) => o.version === '1.2.0'); A.equal(f.origenes.length, 2); A.ok(!('ipk' in otro) && otro.verificable);
  A.equal((await S.post('instalar', { id: B, origen: 'inventado' })).codigo, 400);
  A.equal((await S.post('instalar', { id: B, origen: otro.clave })).d.codigo, 'origen', 'otro repositorio distinto al seguido pide confirmar'); await instala(S, { id: B, origen: otro.clave, otroOrigen: true }); A.equal((await mejor(S)).version, '1.2.0');
  w.rutas['/2.json'] = { packages: [entrada('buena-9.0.0')] }; await S.refresca(); A.equal((await mejor(S)).version, '9.0.0'); A.equal((await mejor(S)).actualiza, true);
  const base = S.base; await S.para(); S.parado = true; S = await inicia(['/1.json', '/2.json'], { base });
  A.equal((await mejor(S)).version, '9.0.0'); A.equal((await mejor(S)).instalada, '1.2.0');
});
caso('un repositorio caído conserva su última copia, incluso tras reiniciar', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] };
  let S = await inicia(['/r.json']);
  for (const mala of ['{', '[]', 'null', '{"packages":5}', '<html>', (q, r) => { r.statusCode = 500; r.end(); }, (q, r) => q.socket.destroy(), (q, r) => { r.writeHead(200, { 'Content-Length': 900 }); r.write('{'); setTimeout(() => q.socket.destroy(), 20); }]) {
    w.rutas['/r.json'] = mala; await S.refresca(); A.ok(await mejor(S)); const e = (await S.get('repos')).repos[0].estado; A.equal(e.ok, false, String(mala)); A.equal(e.n, 1); A.ok(e.error);
  }
  const base = S.base, antes = (await S.get('estado')).ultima; A.ok(antes > 0); await S.para(); S.parado = true;
  S = await inicia(['/r.json'], { base }); A.ok(await mejor(S)); A.equal((await S.get('estado')).ultima, antes, 'fallar no cuenta como actualizado');
});
caso('paginación y manifestUrl de punta a punta', async (w, inicia) => {
  const m = entrada('segunda-1.0.0').manifest;
  w.rutas['/r.json'] = { paging: { nextUrl: 'dos/2.json' }, packages: [entrada('buena-1.0.0')] };
  w.rutas['/dos/2.json'] = { paging: { nextUrl: null }, packages: [{ title: 'Por manifiesto', manifestUrl: 'm.json' }] }; w.rutas['/dos/m.json'] = Object.assign({}, m, { ipkUrl: '../segunda-1.0.0.ipk' });
  const S = await inicia(['/r.json']); A.equal((await S.get('catalogo')).apps.length, 2);
  A.equal((await instala(S, { id: 'org.ejemplo.segunda' })).estado, 'hecho');
});
caso('rechaza huella incorrecta, id interno distinto, archivo que no es IPK y descarga cortada', async (w, inicia) => {
  const malo = Buffer.from('<html>esto no es un paquete</html>'), sha = require('crypto').createHash('sha256').update(malo).digest('hex');
  w.rutas['/malo.ipk'] = malo;
  w.rutas['/corto.ipk'] = (q, r) => { r.writeHead(200, { 'Content-Length': 5000 }); r.write('x'.repeat(100)); setTimeout(() => q.socket.destroy(), 20); };
  const e = (id, k) => entrada('buena-1.0.0', {}, Object.assign({ id }, k));
  w.rutas['/r.json'] = { packages: [e('a.huella', { ipkHash: { sha256: '0'.repeat(64) } }), e('a.ajeno', {}), e('a.html', { ipkUrl: '/malo.ipk', ipkHash: { sha256: sha } }), e('a.cortado', { ipkUrl: '/corto.ipk' }), e('a.falta', { ipkUrl: '/noesta.ipk' }), e('a.enorme', { ipkSize: 1e14 })] };
  const S = await inicia(['/r.json']);
  for (const [id, r] of [['a.huella', /huella/], ['a.ajeno', /dice ser «org\.ejemplo\.buena»/], ['a.html', /no es un IPK/], ['a.cortado', /se cortó/], ['a.falta', /404/]]) { const t = await instala(S, { id }); A.equal(t.estado, 'error'); A.match(t.error, r); A.deepEqual(S.temporales(), []); }
  A.match((await S.post('instalar', { id: 'a.enorme' })).d.error, /espacio/);
  A.ok(!S.tele().diario.some(([q]) => q === 'instala'), 'nada de esto debe llegar al instalador');
});
caso('sin huella pide confirmación; root pide su propio aviso e incompatible se rechaza', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0', {}, { ipkHash: undefined }), entrada('segunda-1.0.0', {}, { rootRequired: true }), entrada('tercera-1.0.0', { requirements: { webosRelease: '<11' } }), entrada('buena-1.0.0', {}, { id: 'tv.bazar.app' })] };
  const S = await inicia(['/r.json']);
  for (const x of [undefined, false, 1, 'true']) { const r = await S.post('instalar', { id: B, sinHuella: x }); A.equal(r.codigo, 409); A.equal(r.d.codigo, 'huella'); }
  A.equal((await instala(S, { id: B, sinHuella: true })).estado, 'hecho');
  { const r = await S.post('instalar', { id: 'org.ejemplo.segunda' }); A.equal(r.codigo, 409); A.equal(r.d.codigo, 'root'); } A.match((await S.post('instalar', { id: 'org.ejemplo.tercera' })).d.error, /compatible/);
  A.equal((await S.post('instalar', { id: 'tv.bazar.app' })).codigo, 404); // la de un repositorio ajeno ni se ofrece
  for (const id of ['no.existe', '__proto__', null, 5, {}, ['x']]) A.equal((await S.post('instalar', { id })).codigo, 404);
});
caso('cola en serie, sin duplicados, y todas las pendientes a la vista', async (w, inicia) => {
  const p = ['buena-1.0.0', 'segunda-1.0.0', 'tercera-1.0.0'].map((x) => entrada(x)); w.rutas['/r.json'] = { packages: p };
  const S = await inicia(['/r.json'], { tele: { retraso: 150, instaladas: Array.from({ length: 12 }, (_, i) => ({ id: 'org.vieja.n' + i, version: '1', titulo: 'Vieja ' + i })) } });
  const n = []; for (const x of p) n.push((await S.post('instalar', { id: x.id })).d.tarea);
  for (let i = 0; i < 12; i++) n.push((await S.post('desinstalar', { id: 'org.vieja.n' + i })).d.tarea);
  A.match((await S.post('instalar', { id: B })).d.error, /Ya hay una tarea/);
  const e = await S.get('estado'); A.equal(e.tareas.length, 15); A.ok(e.tareas.filter((t) => t.estado !== 'espera').length <= 1);
  const f = await hasta(async () => { const e = await S.get('estado'); return e.tareas.every((t) => t.fin) && e; }, 'cola vacía'); A.deepEqual(f.tareas.map((t) => [t.n, t.estado]), n.slice(-8).map((x) => [x, 'hecho'])); A.equal(S.tele().instaladas.length, 3);
  let dentro = 0; for (const [q, f] of S.tele().diario) if (q === 'instala' || q === 'quita') { dentro += f === 'inicio' ? 1 : -1; A.ok(dentro <= 1, 'dos órdenes a la vez'); }
  A.deepEqual(S.tele().diario.filter(([q, f]) => q === 'instala' && f === 'fin').map((x) => x[2]), p.map((x) => x.id));
});
caso('cancelar en espera y descargando, aunque el servidor no envíe nada', async (w, inicia) => {
  let cortada = false;
  w.rutas['/lento.ipk'] = (q, r) => { r.writeHead(200, { 'Content-Length': PIEZAS['grande-1.0.0'].tam }); r.write(w.rutas['/grande-1.0.0.ipk'].subarray(0, 500000)); r.on('close', () => { cortada = true; }); };
  w.rutas['/r.json'] = { packages: [entrada('grande-1.0.0', {}, { ipkUrl: '/lento.ipk' }), entrada('buena-1.0.0')] };
  const S = await inicia(['/r.json'], { tele: { retraso: 300 } }), g = (await S.post('instalar', { id: 'org.ejemplo.grande' })).d.tarea, b = (await S.post('instalar', { id: B })).d.tarea;
  await hasta(async () => (await S.tarea(g)).pct > 0, 'progreso'); A.equal((await S.tarea(g)).estado, 'descargando');
  A.equal((await S.post('cancelar', { n: b })).d.ok, true); A.equal((await S.tarea(b)).estado, 'cancelada');
  A.equal((await S.post('cancelar', { n: g })).d.ok, true); const t = await S.fin(g); A.equal(t.estado, 'cancelada'); A.equal(t.error, ''); await hasta(() => cortada, 'cierre de la conexión', 2000);
  const n = (await S.post('instalar', { id: B })).d.tarea; await hasta(async () => (await S.tarea(n)).estado === 'instalando', 'instalando');
  A.equal((await S.post('cancelar', { n })).d.ok, false); A.equal((await S.fin(n)).estado, 'hecho'); A.equal((await S.post('cancelar', { n })).d.ok, false); A.equal((await S.post('cancelar', { n: 999 })).d.ok, false);
});
caso('un fallo de la tele se cuenta y la cola sigue', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] }; const S = await inicia(['/r.json'], { tele: { falla: { instala: 'Sin permiso' } } });
  const t = await instala(S, { id: B }); A.equal(t.estado, 'error'); A.equal(t.error, 'Sin permiso'); S.ponTele({ falla: { lista: 'colgada' } });
  A.equal((await instala(S, { id: B })).estado, 'hecho'); S.ponTele({ falla: {} }); await S.refresca(); A.equal((await mejor(S)).instalada, '1.0.0');
});
caso('token obligatorio y CORS', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [] }; const S = await inicia(['/r.json']), u = `http://127.0.0.1:${S.puerto}/api/`;
  for (const h of [{}, { Authorization: 'Bearer ' }, { Authorization: 'Bearer x' }, { Authorization: S.token.slice(1) }]) for (const [m, r] of [['GET', 'estado'], ['GET', 'catalogo'], ['POST', 'instalar'], ['POST', 'repo'], ['GET', 'inventada']]) A.equal((await fetch(u + r, { method: m, headers: h })).status, 401);
  for (const o of ['null', 'file://']) { const r = await fetch(u + 'estado', { method: 'OPTIONS', headers: { Origin: o, 'Access-Control-Request-Private-Network': 'true' } }); A.equal(r.status, 204); A.equal(r.headers.get('access-control-allow-origin'), o); A.match(r.headers.get('access-control-allow-headers'), /authorization/); A.equal(r.headers.get('access-control-allow-private-network'), 'true'); }
  A.equal((await fetch(u + 'estado', { headers: { Origin: 'null' } })).headers.get('access-control-allow-origin'), 'null', 'el 401 también debe poder leerse');
  A.equal((await S.pide('GET', 'instalar')).codigo, 404); A.equal((await S.pide('GET', 'constructor')).codigo, 404);
});
caso('peticiones deformes: cuerpo grande, JSON roto y rutas imposibles', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [] }; const S = await inicia(['/r.json']), u = `http://127.0.0.1:${S.puerto}/api/`, h = { Authorization: 'Bearer ' + S.token };
  for (const n of [17000, 3e6]) { const r = await fetch(u + 'instalar', { method: 'POST', headers: h, body: 'x'.repeat(n) }); A.equal(r.status, 413); A.match((await r.json()).error, /demasiado grande/); }
  A.equal((await fetch(u + 'instalar', { method: 'POST', headers: h, body: '{' })).status, 400);
  for (const b of ['null', '5', '[]', '"x"', '{"__proto__":{"id":"x"}}']) A.equal((await fetch(u + 'instalar', { method: 'POST', headers: h, body: b })).status, 404);
  const cruda = (t) => new Promise((si) => { const c = net.connect(S.puerto, '127.0.0.1'); let d = ''; c.on('data', (x) => { d += x; }); c.on('close', () => si(d)); c.on('error', () => si(d)); c.write(t); setTimeout(() => c.destroy(), 200); });
  for (const r of ['//', '//[', '/api/%', '*', '/\\', 'http://[']) await cruda(`GET ${r} HTTP/1.1\r\nHost: x\r\n\r\n`);
  await cruda(`POST /api/instalar HTTP/1.1\r\nHost: x\r\nAuthorization: Bearer ${S.token}\r\nContent-Length: 100\r\n\r\n{`);
  await S.get('estado');
});
caso('repositorios propios: añadir, apagar, activar y quitar', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] }; w.rutas['/p.json'] = (q, r) => setTimeout(() => r.end(JSON.stringify({ packages: [entrada('segunda-1.0.0')] })), 60);
  let S = await inicia(['/r.json']); const p = w.url + '/p.json', repo = (accion, url) => S.post('repo', { accion, url }), hay = async () => !!(await mejor(S, 'org.ejemplo.segunda'));
  for (const u of ['http://ejemplo.org/x.json', 'file:///etc/passwd', '', null, {}, 'data:image/png;base64,AAAA', 'https://' + 'a'.repeat(600)]) A.equal((await repo('anadir', u)).codigo, 400);
  A.match((await repo('anadir', w.url + '/nada.json')).d.error, /404/); w.rutas['/mal.json'] = '<html>'; A.match((await repo('anadir', w.url + '/mal.json')).d.error, /JSON/);
  const dos = await Promise.all([repo('anadir', p), repo('anadir', p)]); A.deepEqual(dos.map((x) => x.codigo).sort(), [200, 400]); A.equal(dos.find((x) => x.codigo === 200).d.n, 1); A.ok(await hay());
  A.equal((await repo('apagar', p)).codigo, 200); A.ok(!(await hay()));
  const base = S.base; await S.para(); S.parado = true; S = await inicia(['/r.json'], { base }); A.equal((await S.get('repos')).repos[1].activo, false); A.ok(!(await hay()));
  await repo('activar', p); A.ok(await hay()); await repo('apagar', p); A.equal((await repo('quitar', p)).codigo, 200); A.equal((await S.get('repos')).repos.length, 1);
  await repo('anadir', p); A.equal((await S.get('repos')).repos[1].activo, true, 'al volver a añadirlo no hereda el apagado');
  A.equal((await repo('quitar', w.url + '/r.json')).codigo, 404); A.equal((await repo('apagar', 'https://otro.org')).codigo, 404); A.equal((await repo('explotar', p)).codigo, 400);
  await S.post('refrescar'); await repo('quitar', p); await S.quieto(); A.ok(!(await hay())); A.ok(!Object.keys(JSON.parse(fs.readFileSync(path.join(S.datos, 'catalogo.json')))).includes(p), 'quitarlo a media carga no lo resucita');
});
caso('activar un repositorio a media carga general también lo lee', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] }; w.rutas['/p.json'] = { packages: [entrada('segunda-1.0.0')] }; const p = w.url + '/p.json';
  const S = await inicia(['/r.json', '/p.json'], { archivos: { 'ajustes.json': JSON.stringify({ apagados: [p] }) } }); A.ok(!(await mejor(S, 'org.ejemplo.segunda')));
  w.rutas['/r.json'] = (q, r) => setTimeout(() => r.end(JSON.stringify({ packages: [entrada('buena-1.0.0')] })), 400);
  await S.post('refrescar'); await S.post('repo', { accion: 'activar', url: p }); await hasta(() => mejor(S, 'org.ejemplo.segunda'), 'carga del activado', 3000);
});
caso('ajustes y catálogo dañados no impiden arrancar', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] }; const u = w.url + '/r.json';
  for (const a of ['', '{', 'null', '5', '[]', '{"apagados":5,"propios":{},"seguidos":[],"ultima":"x"}', '{"apagados":[5],"propios":[null,5,{"url":5},{"nombre":"x","url":"http://malo.org"}],"seguidos":null}'])
    for (const c of [a, JSON.stringify({ [u]: 5 }), JSON.stringify({ [u]: [null, 5, {}, { id: 'a.b', origen: null }, { id: 'org.vieja', origen: {}, capturas: 1 }] })]) {
      const S = await inicia(['/r.json'], { archivos: { 'ajustes.json': a, 'catalogo.json': c } }); await S.refresca(); A.ok(await mejor(S)); A.equal((await S.get('repos')).repos.length, 1); await S.para(); S.parado = true;
    }
});
caso('redirecciones: https o la propia máquina en simulación; ningún salto a otro http', async (w, inicia) => {
  w.rutas['/r.json'] = (q, r) => { r.writeHead(302, { Location: '/real.json' }); r.end(); }; w.rutas['/real.json'] = { packages: [entrada('buena-1.0.0', {}, { ipkUrl: '/salta.ipk' })] };
  w.rutas['/salta.ipk'] = (q, r) => { r.writeHead(302, { Location: 'http://ejemplo.org/x.ipk' }); r.end(); }; w.rutas['/bucle.json'] = (q, r) => { r.writeHead(302, { Location: '/bucle.json' }); r.end(); };
  const S = await inicia(['/r.json', '/bucle.json']); A.match((await instala(S, { id: B })).error, /no segura/); A.match((await S.get('repos')).repos[1].estado.error, /redirecciones/); A.ok(w.visitas['/bucle.json'] <= 8);
});
caso('la descripción larga se limpia, se recuerda y se reintenta si falló', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0', { fullDescriptionUrl: '/d.html', description: 'corta' })] }; const S = await inicia(['/r.json']);
  A.equal((await S.get('app?id=' + B)).larga, 'corta'); w.rutas['/d.html'] = '<p>Hola</p><script>x</script>'; A.equal((await S.get('app?id=' + B)).larga, 'Hola'); const v = w.visitas['/d.html']; await S.get('app?id=' + B); A.equal(w.visitas['/d.html'], v);
});
caso('sello: cambia con el catálogo o con lo instalado, y no sin motivo', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] }; const S = await inicia(['/r.json']), a = (await S.get('estado')).sello; await S.get('catalogo'); A.equal((await S.get('estado')).sello, a);
  w.rutas['/r.json'] = (q, r) => setTimeout(() => r.end('{'), 300); S.ponTele({ instaladas: [{ id: 'org.a.mano', version: '1', titulo: 'A mano' }] }); await S.post('refrescar');
  A.ok((await S.get('estado')).sello > a); A.equal((await S.get('catalogo')).sueltas[0].id, 'org.a.mano'); await S.quieto();
});
caso('dos servicios a la vez: el segundo usa otro puerto', async (w, inicia) => { w.rutas['/r.json'] = { packages: [] }; const a = await inicia(['/r.json']), b = await inicia(['/r.json']); A.notEqual(a.puerto, b.puerto); await b.get('estado'); });
caso('arranque sin red con los repositorios reales y sin datos de la tele', async (w, inicia) => {
  const S = await inicia(null, { tele: { falla: { info: 'x', lista: 'y' } } }), e = await S.get('estado'); A.equal(e.ultima, 0); A.deepEqual(e.info, {});
  const r = (await S.get('repos')).repos; A.equal(r.length, require('../../fuente/servicio/repos').length); A.ok(r.every((x) => x.estado.ok === false && x.estado.error === 'No se pudo conectar'), JSON.stringify(r[0]));
  S.ponTele({ falla: {} }); await S.post('refrescar'); await S.quieto(); A.equal((await S.get('estado')).info.sdkVersion, '11.2.0');
});
caso('no acumula descriptores', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0', {}, { ipkHash: { sha256: '0'.repeat(64) } })] }; const S = await inicia(['/r.json']);
  const n = () => fs.readdirSync(`/proc/${S.pid}/fd`).length; for (let i = 0; i < 5; i++) await instala(S, { id: B }); const a = n(); for (let i = 0; i < 25; i++) await instala(S, { id: B }); A.ok(n() <= a + 3, `${a} → ${n()}`);
});

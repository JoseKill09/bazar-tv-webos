// Arreglos de la revisión de seguridad 1.0 (A1, M1, M2, M4, M5, B3, B8).
const { caso, entrada, hasta, PIEZAS } = require('./ayuda'), A = require('node:assert/strict'), fs = require('fs'), path = require('path'), http = require('http'), crypto = require('crypto'), zlib = require('zlib');
const B = entrada('buena-1.0.0').id, sha = (t) => crypto.createHash('sha256').update(t).digest('hex');
const seguido = (url) => ({ 'ajustes.json': JSON.stringify({ seguidos: { [B]: url } }) });
const app = async (S) => (await S.get('catalogo')).apps.find((a) => a.id === B);
const instalada = (v = '1.0.0') => ({ instaladas: [{ id: B, version: v, titulo: 'App' }] });

caso('A1 camino 1: copiar la dirección o la huella de otro repositorio no le quita el sitio ni las actualizaciones', async (w, inicia) => {
  w.rutas['/legit.json'] = { packages: [entrada('buena-1.0.0')] };
  w.rutas['/hostil.json'] = { packages: [entrada('buena-1.0.0'), entrada('buena-9.0.0')] }; // la misma copia y una versión «66» propia
  const S = await inicia(['/hostil.json', '/legit.json'], { tele: instalada(), archivos: seguido(w.url + '/legit.json') });
  const a = await app(S), d = await S.get('app?id=' + B);
  A.equal(a.repo, 'Repo 2', 'sigue siendo el repositorio que seguías'); A.deepEqual([a.actualiza, a.cambiaOrigen, a.otraVersion], [false, false, false]);
  const iguales = d.origenes.filter((o) => o.version === '1.0.0'); A.equal(iguales.length, 1, 'una fila por versión: la del repositorio que seguías'); A.equal(iguales[0].repoNombre, 'Repo 2'); A.ok(iguales[0].grupo.length === 12); A.equal(new Set(d.origenes.map((o) => o.clave)).size, d.origenes.length, 'claves únicas');
  const r = await S.post('instalar', { id: B, origen: d.elegido }); A.equal(r.codigo, 200, JSON.stringify(r.d)); await S.fin(r.d.tarea);
});
caso('A1 camino 2: si el repositorio seguido deja de publicar, otro no se queda la actualización en silencio', async (w, inicia) => {
  w.rutas['/legit.json'] = { packages: [] }; w.rutas['/hostil.json'] = { packages: [entrada('buena-9.0.0')] };
  const S = await inicia(['/legit.json', '/hostil.json'], { tele: instalada(), archivos: seguido(w.url + '/legit.json') });
  const a = await app(S); A.deepEqual([a.repo, a.version, a.actualiza, a.cambiaOrigen, a.otraVersion], ['Repo 2', '9.0.0', false, true, true]); A.equal(a.origenAnterior, 'Repo 1');
  A.equal((await S.get('estado')).actualizables, 0, '«Actualizar todo» no la incluye');
  const r = await S.post('instalar', { id: B }); A.equal(r.codigo, 409); A.deepEqual(r.d, { error: 'Esta versión viene de otro origen distinto al de tu app instalada', codigo: 'origen', desde: 'Repo 1', hacia: 'Repo 2' });
  for (const x of [false, 1, 'true']) A.equal((await S.post('instalar', { id: B, otroOrigen: x })).codigo, 409);
  A.ok(!S.tele().diario.some(([q]) => q === 'instala'));
  const t = await S.post('instalar', { id: B, otroOrigen: true }); A.equal(t.codigo, 200); A.equal((await S.fin(t.d.tarea)).estado, 'hecho');
  const b = await app(S); A.deepEqual([b.instalada, b.cambiaOrigen, b.actualiza], ['9.0.0', false, false], 'tras confirmar, ese pasa a ser el repositorio seguido');
});
caso('A1: el aviso de origen va antes que el de huella, y sin origen conocido con versión mayor también se pregunta', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-9.0.0', {}, { ipkHash: undefined })] };
  const S = await inicia(['/r.json'], { tele: instalada() }); // instalada a mano: no se sabe de dónde
  let r = await S.post('instalar', { id: B }); A.equal(r.codigo, 409); A.equal(r.d.codigo, 'origen'); A.equal(r.d.desde, '');
  r = await S.post('instalar', { id: B, sinHuella: true }); A.equal(r.d.codigo, 'origen', 'confirmar la huella no confirma el origen');
  r = await S.post('instalar', { id: B, otroOrigen: true }); A.equal(r.codigo, 409); A.equal(r.d.codigo, 'huella');
  r = await S.post('instalar', { id: B, otroOrigen: true, sinHuella: true }); A.equal(r.codigo, 200); A.equal((await S.fin(r.d.tarea)).estado, 'hecho');
});
caso('A1: la versión igual o menor de una app a mano no pregunta, y restaurar no cambia de origen sola', async (w, inicia) => {
  w.rutas['/legit.json'] = { packages: [] }; w.rutas['/hostil.json'] = { packages: [entrada('buena-1.0.0')] };
  const S = await inicia(['/legit.json', '/hostil.json'], { tele: instalada('1.0.0') });
  A.equal((await S.post('instalar', { id: B })).codigo, 200, 'misma versión: no cambia nada');
  await S.fin((await S.get('estado')).tareas.at(-1).n);
  const base = S.base; await S.para(); S.parado = true;
  const T = await inicia(['/legit.json', '/hostil.json'], { base, tele: { instaladas: [] }, archivos: { 'copia.json': JSON.stringify({ apps: [{ id: B, titulo: 'App', version: '1.0.0', repo: w.url + '/legit.json' }] }), 'ajustes.json': JSON.stringify({ seguidos: {} }) } });
  await T.refresca(); const f = (await T.get('copia')).faltan; A.deepEqual(f.map((x) => [x.id, x.estado]), [[B, 'origen']]);
  const r = (await T.post('restaurar')).d; A.equal(r.puestas, 0); A.equal(r.omitidas.length, 1);
});

caso('M1: direcciones larguísimas se descartan y un repositorio que pasa de 8 MB se rechaza conservando la copia anterior', async (w, inicia) => {
  const larga = 'https://x.ejemplo/' + 'a'.repeat(2100), C = require(path.join(process.env.SIM_FUENTE || '/bazar/fuente', 'servicio/catalogo.js'));
  A.equal(C.enlace(larga), ''); A.equal(C.enlace('https://x.ejemplo/' + 'a'.repeat(1900)).length > 1900, true); A.ok(C.enlace('data:image/png;base64,' + 'A'.repeat(5000)));
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] };
  const S = await inicia(['/r.json']); A.equal((await app(S)).version, '1.0.0');
  w.rutas['/r.json'] = { packages: Array.from({ length: 40 }, (_, i) => entrada('buena-1.0.0', { id: 'org.relleno.n' + i }, { id: 'org.relleno.n' + i, longDescription: 'x'.repeat(250000) })) };
  await S.refresca(); const r = (await S.get('repos')).repos[0]; A.equal(r.estado.ok, false); A.match(r.estado.error, /demasiado grande/);
  A.equal((await app(S)).version, '1.0.0', 'se conserva la copia anterior'); A.equal((await S.get('catalogo')).apps.length, 1);
  // los iconos incrustados tienen presupuesto propio
  const icono = 'data:image/png;base64,' + 'A'.repeat(50000);
  w.rutas['/r.json'] = { packages: Array.from({ length: 60 }, (_, i) => entrada('buena-1.0.0', { id: 'org.icono.n' + i, iconUri: icono }, { id: 'org.icono.n' + i })) };
  await S.refresca(); const iconos = (await S.get('catalogo')).apps.filter((x) => x.icono.startsWith('data:')).length; A.ok(iconos > 0 && iconos <= 30, 'iconos con datos: ' + iconos);
});
caso('M2: un IPK con un tamaño negativo en el tar no bloquea el servicio', async () => {
  const ipk = require(path.join(process.env.SIM_FUENTE || '/bazar/fuente', 'servicio/ipk.js'));
  const ar = (nombre, datos) => { const c = Buffer.alloc(60, 32); c.write(nombre, 0); c.write(String(datos.length), 48); c.write('`\n', 58); return Buffer.concat([c, datos, datos.length % 2 ? Buffer.from('\n') : Buffer.alloc(0)]); };
  const cab = Buffer.alloc(512); cab.write('control'); cab.write('-1000\0', 124); cab.write('0', 156);
  const f = path.join(require('os').tmpdir(), 'malo.ipk'); fs.writeFileSync(f, Buffer.concat([Buffer.from('!<arch>\n'), ar('control.tar.gz', zlib.gzipSync(Buffer.concat([cab, Buffer.alloc(1024)])))]));
  const t = Date.now(); A.equal(ipk(f), null); A.ok(Date.now() - t < 1000);
});
caso('M4: un teléfono sin usar 90 días caduca; con uso reciente no', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] };
  const viejo = 'tok-viejo', reciente = 'tok-reciente', ahora = Date.now(), tel = (id, t, visto) => ({ id, nombre: id, hash: sha(t), alta: ahora - 200 * 864e5, visto });
  const S = await inicia(['/r.json'], { archivos: { 'ajustes.json': JSON.stringify({ movil: true, telefonos: [tel('viejo', viejo, ahora - 91 * 864e5), tel('reciente', reciente, ahora - 89 * 864e5)] }) } });
  const url = (await S.get('movil')).url; A.ok(url);
  A.equal((await pide(url, '/api/catalogo', { token: viejo })).codigo, 401); A.equal((await pide(url, '/api/catalogo', { token: reciente })).codigo, 200);
  A.deepEqual((await S.get('movil')).telefonos.map((t) => t.id), ['reciente'], 'el caducado se retira');
});
caso('B8: con 10 teléfonos se rechaza el siguiente y el código sigue vigente tras quitar uno', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] };
  const tels = Array.from({ length: 10 }, (_, i) => ({ id: 'id' + i, nombre: 'Tel ' + i, hash: sha('t' + i), alta: Date.now(), visto: Date.now() }));
  const S = await inicia(['/r.json'], { archivos: { 'ajustes.json': JSON.stringify({ movil: true, telefonos: tels }) } });
  const url = (await S.get('movil')).url, e = (await S.post('movil/emparejar')).d.emparejando;
  let v = await pide(url, '/api/vincular', { cuerpo: { pin: e.pin, nombre: 'Nuevo' } }); A.equal(v.codigo, 403); A.match(v.d.error, /10 teléfonos/); A.equal((await S.get('movil')).telefonos.length, 10);
  await S.post('movil/quitar', { id: 'id0' }); v = await pide(url, '/api/vincular', { cuerpo: { pin: e.pin, nombre: 'Nuevo' } }); A.equal(v.codigo, 200); A.equal((await S.get('movil')).telefonos.length, 10);
});
caso('M5: GET quien demuestra que la tele conoce el token sin entregarlo', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] };
  const token = 'tok-prueba', h = sha(token), tel = { id: 'abc', nombre: 'Tel', hash: h, alta: Date.now(), visto: 1000 };
  const S = await inicia(['/r.json'], { archivos: { 'ajustes.json': JSON.stringify({ movil: true, telefonos: [tel] }) } });
  const url = (await S.get('movil')).url, r = 'ab'.repeat(16), t = sha('id:' + h).slice(0, 16);
  const q = await pide(url, `/api/quien?r=${r}&t=${t}`); A.equal(q.codigo, 200);
  A.equal(q.d.prueba, crypto.createHmac('sha256', h).update('bazar-tv\n' + r).digest('hex')); A.ok(!JSON.stringify(q.d).includes(token));
  for (const m of [`r=${r}&t=${'0'.repeat(16)}`, `r=zz&t=${t}`, `r=${r}`, `t=${t}`, `r=${r}&t=${t}0`, `r=${r.toUpperCase()}&t=${t}`]) A.equal((await pide(url, '/api/quien?' + m)).codigo, 404, m);
  A.equal((await pide(url, `/api/quien?r=${r}&t=${t}`, { cab: { Host: 'ajena.ejemplo' } })).codigo, 403);
  const guardado = JSON.parse(fs.readFileSync(path.join(S.datos, 'ajustes.json'), 'utf8')); A.equal(guardado.telefonos[0].visto, 1000, 'no cuenta como uso');
});
caso('B3: si el espacio temporal se agota durante una descarga sin tamaño, se corta con margen', async (w, inicia) => {
  const ipk = fs.readFileSync(path.join(process.env.SIM_GENERADO, 'piezas/buena-1.0.0.ipk')), libre = path.join(require('os').tmpdir(), 'libre-' + process.pid);
  fs.writeFileSync(libre, '999999999999');
  w.rutas['/grande.ipk'] = (q, r) => { r.write(ipk.subarray(0, 1000)); let n = 0; const s = setInterval(() => { r.write(Buffer.alloc(2e6)); if (++n === 3) fs.writeFileSync(libre, '1000'); if (n > 8) { clearInterval(s); r.end(); } }, 150); };
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0', {}, { ipkUrl: '/grande.ipk', ipkSize: 0, ipkHash: undefined })] };
  const S = await inicia(['/r.json'], { env: { BAZAR_TMP_LIBRE: libre } }), r = await S.post('instalar', { id: B, sinHuella: true }); A.equal(r.codigo, 200, JSON.stringify(r.d));
  const t = await S.fin(r.d.tarea); A.equal(t.estado, 'error'); A.match(t.error, /espacio temporal/); A.deepEqual(S.temporales(), []);
});
const pide = (url, ruta, { cuerpo, token, cab } = {}) => new Promise((si, no) => {
  const u = new URL(ruta, url), q = http.request({ host: u.hostname, port: u.port, path: u.pathname + u.search, method: cuerpo ? 'POST' : 'GET', headers: Object.assign(cuerpo ? { 'Content-Type': 'application/json' } : {}, token ? { Authorization: 'Bearer ' + token } : {}, cab) }, (r) => { let s = ''; r.on('data', (d) => { s += d; }); r.on('end', () => { let d = s; try { d = JSON.parse(s); } catch (e) {} si({ codigo: r.statusCode, d }); }); });
  q.on('error', no); q.end(cuerpo ? JSON.stringify(cuerpo) : undefined);
});
caso('historial: apunta instalaciones y desinstalaciones con quién y de dónde; tolera archivo dañado; solo la tele lo borra', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] };
  let S = await inicia(['/r.json'], { archivos: { 'apuntes.json': '{"lista":[null,{"id":5},{"cuando":1,"id":"a.b","titulo":"Vieja","version":"1","repo":"R","quien":"Tele","quita":false}]}' } });
  A.deepEqual((await S.get('historial')).apuntes.map((x) => x.id), ['a.b'], 'lo dañado se ignora');
  let r = await S.post('instalar', { id: B }); await S.fin(r.d.tarea); r = await S.post('desinstalar', { id: B }); await S.fin(r.d.tarea);
  const h = (await S.get('historial')).apuntes; A.deepEqual(h.map((x) => [x.id, x.quita, x.quien, x.version, x.repo]), [[B, true, 'Tele', '', ''], [B, false, 'Tele', '1.0.0', 'Repo 1'], ['a.b', false, 'Tele', '1', 'R']], 'lo más nuevo primero'); A.ok(h[0].cuando >= h[1].cuando);
  const url = (await S.post('movil', { activo: true })).d.url, e = (await S.post('movil/emparejar')).d.emparejando;
  const v = await pide(url, '/api/vincular', { cuerpo: { pin: e.pin, nombre: 'Mi móvil' } }), tk = v.d.token;
  A.equal((await pide(url, '/api/historial', { token: tk })).codigo, 200); A.equal((await pide(url, '/api/historial/borrar', { token: tk, cuerpo: {} })).codigo, 404, 'borrar es solo de la tele');
  r = await pide(url, '/api/instalar', { token: tk, cuerpo: { id: B } }); await S.fin(r.d.tarea); A.equal((await S.get('historial')).apuntes[0].quien, 'Mi móvil');
  A.equal((await S.post('historial/borrar')).codigo, 200); A.deepEqual((await S.get('historial')).apuntes, []);
  for (let i = 0; i < 3; i++) { r = await S.post('instalar', { id: B }); await S.fin(r.d.tarea); r = await S.post('desinstalar', { id: B }); await S.fin(r.d.tarea); }
  const base = S.base; await S.para(); S.parado = true; S = await inicia(['/r.json'], { base }); A.equal((await S.get('historial')).apuntes.length, 6, 'sobrevive al reinicio');
});

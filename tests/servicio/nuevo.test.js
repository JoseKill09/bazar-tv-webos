// Categorías, marcas, versión anterior, novedades desde la visita, sesión de desarrollador y puerta del móvil.
const { caso, entrada, espera, hasta, PIEZAS, crypto } = require('./ayuda'), A = require('node:assert/strict'), fs = require('fs'), path = require('path'), http = require('http');
const test = require('node:test'), RAIZ = process.env.SIM_FUENTE || path.join(__dirname, '../../fuente');
const { clasifica } = require(path.join(RAIZ, 'servicio/categorias'));
const B = entrada('buena-1.0.0').id;
// Llaves de usar y tirar (nunca las reales): una principal, una de reserva y una ajena
const par = () => { const k = crypto.generateKeyPairSync('ec', { namedCurve: 'prime256v1' }); return { priv: k.privateKey, pub: k.publicKey.export({ type: 'spki', format: 'der' }).toString('base64') }; };
const K1 = par(), K2 = par(), AJENA = par();
process.env.BAZAR_LLAVES = JSON.stringify([K1.pub, K2.pub]);
const firmarCanal = (version, sha, canal, k = K1) => crypto.sign('sha256', Buffer.from('tv.bazar.app\n' + version + '\n' + sha + (canal ? '\n' + canal : '')), { key: k.priv, dsaEncoding: 'der' }).toString('base64');
const firmar = (version, sha, k = K1, id = 'tv.bazar.app') => crypto.sign('sha256', Buffer.from(id + '\n' + version + '\n' + sha), { key: k.priv, dsaEncoding: 'der' }).toString('base64');

test('categorías: tu corrección manda, luego la lista, el repositorio y las reglas; con empate, «otras»', () => {
  const f = (o) => Object.assign({ id: 'org.ejemplo.x', titulo: 'X', resumen: '', larga2: '', cat: 'otras' }, o);
  A.equal(clasifica(f({ cat: 'juegos' }), 'sistema', { 'org.ejemplo.x': 'servidor' }).cat, 'sistema');
  A.equal(clasifica(f({ cat: 'juegos' }), null, { 'org.ejemplo.x': 'servidor' }).cat, 'servidor');
  A.equal(clasifica(f({ cat: 'juegos' }), 'inventada').cat, 'juegos');
  A.equal(clasifica(f({ titulo: 'Ajedrez libre' })).cat, 'juegos');
  A.equal(clasifica(f({ cat: 'utilidades', titulo: 'Jellyfin server' })).cat, 'servidor');
  A.equal(clasifica(f({ cat: 'luces' })).cat, 'personalizacion');
  A.equal(clasifica(f({ titulo: 'Chess launcher' })).cat, 'otras');
  A.equal(clasifica(f({ titulo: 'constructor __proto__ toString' })).cat, 'otras');
});

caso('fijar evita la actualización, ocultar se recuerda, y la categoría se corrige a mano', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] };
  const S = await inicia(['/r.json'], { tele: { instaladas: [{ id: B, version: '0.5.0', titulo: 'Vieja' }] }, archivos: { 'ajustes.json': JSON.stringify({ seguidos: { [B]: w.url + '/r.json' } }) } });
  const app = async () => (await S.get('catalogo')).apps.find((a) => a.id === B);
  A.equal((await app()).actualiza, true);
  A.equal((await S.post('marca', { id: B, fijada: true, oculta: true })).codigo, 200);
  A.deepEqual([(await app()).actualiza, (await app()).fijada, (await app()).oculta], [false, true, true]);
  A.equal((await S.get('estado')).actualizables, 0);
  await S.post('marca', { id: B, fijada: false, oculta: false });
  A.equal((await app()).actualiza, true);
  A.equal((await S.post('marca', { id: '../x', oculta: true })).codigo, 404);
  A.equal((await S.post('categoria', { id: B, cat: 'juegos' })).d.cat, 'juegos');
  A.equal((await app()).cat, 'juegos');
  A.equal((await S.post('categoria', { id: B, cat: 'nada' })).codigo, 400);
  A.equal((await S.post('categoria', { id: B, cat: null })).codigo, 200);
});

caso('volver a la versión anterior instala la que se vio y deja la app fijada', async (w, inicia) => {
  w.rutas['/a.json'] = { packages: [entrada('buena-1.0.0')] };
  const S = await inicia(['/a.json']);
  let r = await S.post('instalar', { id: B }); await S.fin(r.d.tarea);
  A.equal((await S.get('app?id=' + B)).anterior, null);
  const nueva = Object.keys(PIEZAS).find((n) => PIEZAS[n].id === B && PIEZAS[n].version !== '1.0.0');
  A.ok(nueva, 'falta una pieza con otra versión');
  w.rutas['/a.json'] = { packages: [entrada(nueva)] }; await S.refresca();
  r = await S.post('instalar', { id: B }); A.equal((await S.fin(r.d.tarea)).estado, 'hecho');
  A.equal((await S.get('app?id=' + B)).anterior.version, '1.0.0');
  r = await S.post('volver', { id: B }); A.equal(r.codigo, 200, JSON.stringify(r.d)); A.equal((await S.fin(r.d.tarea)).estado, 'hecho');
  const a = await S.get('app?id=' + B); A.equal(a.instalada, '1.0.0'); A.equal(a.fijada, true); A.equal(a.actualiza, false);
});

// IPK que pesa poco al bajarlo y mucho al instalarlo, servido por trozos como hace GitHub
function ipkGordo(mb) {
  const zlib = require('zlib'), m = (n, d) => Buffer.concat([Buffer.from(n.padEnd(16) + '0'.padEnd(12) + '0'.padEnd(6) + '0'.padEnd(6) + '100644'.padEnd(8) + String(d.length).padEnd(10) + '`\n'), d, Buffer.alloc(d.length & 1, 10)]);
  return Buffer.concat([Buffer.from('!<arch>\n'), m('debian-binary', Buffer.from('2.0\n')), m('control.tar.gz', zlib.gzipSync(Buffer.alloc(512))), m('data.tar.gz', zlib.gzipSync(Buffer.alloc(mb * 1e6)))]);
}

caso('sin sitio para instalarla no se descarga, aunque el IPK sí quepa', async (w, inicia) => {
  const ipk = ipkGordo(40), pedidos = [];
  w.rutas['/gordo.ipk'] = (q, r) => {
    const m = /bytes=(\d+)-(\d+)/.exec(q.headers.range || ''); pedidos.push(q.headers.range || 'entero');
    if (!m) return r.end(ipk);
    const d = ipk.subarray(Number(m[1]), Number(m[2]) + 1); r.writeHead(206, { 'Content-Length': d.length }); r.end(d);
  };
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0', {}, { ipkUrl: '/gordo.ipk', ipkSize: ipk.length, ipkHash: { sha256: crypto.createHash('sha256').update(ipk).digest('hex') } })] };
  const S = await inicia(['/r.json'], { env: { BAZAR_LIBRE: '20000000' } });
  const r = await S.post('instalar', { id: B }), t = await S.fin(r.d.tarea);
  A.ok((await S.get('app?id=' + B)).noCabe.ocupa >= 40e6);
  A.equal(t.estado, 'error');
  A.match(t.error, /instalada ocupa 40,0 MB y quedan 20,0 MB\. No se ha descargado/);
  A.equal(pedidos.length, 2, 'el tamaño se pregunta una vez'); A.ok(!pedidos.includes('entero'), pedidos.join());
});

caso('«nuevo desde tu última visita»: solo lo que apareció después', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] };
  const S = await inicia(['/r.json']);
  await S.post('visita');
  A.equal((await S.get('catalogo')).apps.filter((a) => a.nueva).length, 0);
  const otra = entrada('buena-1.0.0'); otra.id = otra.manifest.id = 'org.ejemplo.recien';
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0'), otra] }; await espera(5); await S.refresca();
  A.deepEqual((await S.get('catalogo')).apps.filter((a) => a.nueva).map((a) => a.id), ['org.ejemplo.recien']);
});

caso('sesión de desarrollador: se consulta y, al activarla, se renueva sola', async (w, inicia) => {
  const S = await inicia([], { tele: { sesion: '100h:30m' } });
  A.equal((await S.get('sesiontele')).quedan, '100h:30m'); A.equal((await S.get('estado')).sesion.auto, false);
  A.equal(S.tele().diario.filter((x) => x[0] === 'renueva').length, 0, 'apagada no renueva');
  const r = (await S.post('sesiontele', { auto: true })).d;
  A.equal(r.quedan, '999h:59m'); A.equal(r.auto, true);
});

// Petición como la haría el teléfono
const movil = (url, ruta, { metodo, cuerpo, token, cab } = {}) => new Promise((si, no) => {
  const u = new URL(ruta, url), q = http.request({ host: u.hostname, port: u.port, path: u.pathname + u.search, method: metodo || (cuerpo ? 'POST' : 'GET'), headers: Object.assign(cuerpo ? { 'Content-Type': 'application/json' } : {}, token ? { Authorization: 'Bearer ' + token } : {}, cab) }, (r) => {
    let s = ''; r.on('data', (d) => { s += d; }); r.on('end', () => { let d = s; try { d = JSON.parse(s); } catch (e) {} si({ codigo: r.statusCode, d, cab: r.headers }); });
  });
  q.on('error', no); q.end(cuerpo ? (typeof cuerpo === 'string' ? cuerpo : JSON.stringify(cuerpo)) : undefined);
});

caso('móvil: cerrado de serie; emparejar, usar, límites y retirar', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] };
  const S = await inicia(['/r.json']);
  let m = await S.get('movil'); A.equal(m.activo, false); A.equal(m.url, '');
  A.equal((await S.post('movil/emparejar')).codigo, 400);
  m = (await S.post('movil', { activo: true })).d; A.ok(m.url, JSON.stringify(m)); const url = m.url;
  const web = await movil(url, '/'); A.equal(web.codigo, 200); A.match(web.cab['content-security-policy'], /default-src 'none'/);
  for (const r of ['/../service.js', '/service.js', '/%2e%2e/service.js']) A.equal((await movil(url, r)).codigo, 404, r);
  A.equal((await movil(url, '/api/estado')).codigo, 401);
  A.equal((await movil(url, '/api/estado', { token: S.token })).codigo, 401, 'la clave de la tele no vale desde la red');
  A.equal((await movil(url, '/api/sim-sesion')).codigo, 401);
  A.equal((await movil(url, '/', { cab: { Host: 'ajena.ejemplo' } })).codigo, 403);
  A.equal((await movil(url, '/api/vincular', { cuerpo: { pin: '000000' }, cab: { Origin: 'http://ajena.ejemplo' } })).codigo, 403);
  A.equal((await movil(url, '/api/vincular', { cuerpo: 'pin=1', cab: { 'Content-Type': 'text/plain' } })).codigo, 415);
  A.equal((await movil(url, '/api/vincular', { cuerpo: { pin: '000000' } })).codigo, 403, 'sin código abierto');
  let e = (await S.post('movil/emparejar')).d.emparejando; const malo = e.pin === '111111' ? '222222' : '111111';
  for (let i = 0; i < 5; i++) A.equal((await movil(url, '/api/vincular', { cuerpo: { pin: malo } })).codigo, 403);
  A.equal((await movil(url, '/api/vincular', { cuerpo: { pin: e.pin } })).codigo, 403, 'agotados los intentos, ni el bueno');
  e = (await S.post('movil/emparejar')).d.emparejando;
  const v = await movil(url, '/api/vincular', { cuerpo: { codigo: new URL(e.url).hash.slice(3), nombre: 'Mi <móvil>' } });
  A.equal(v.codigo, 200); const token = v.d.token;
  A.equal((await movil(url, '/api/vincular', { cuerpo: { pin: e.pin } })).codigo, 403, 'el código es de un solo uso');
  const guardado = fs.readFileSync(path.join(S.datos, 'ajustes.json'), 'utf8'); A.ok(!guardado.includes(token), 'el token no se guarda en claro');
  A.equal((await S.get('movil')).telefonos[0].nombre, 'Mi móvil');
  A.equal((await movil(url, '/api/catalogo', { token })).d.apps.length, 1);
  for (const r of ['movil', 'sesiontele']) A.equal((await movil(url, '/api/' + r, { token })).codigo, 404, r + ' es solo de la tele');
  A.equal((await movil(url, '/api/visita', { token, cuerpo: {} })).codigo, 404);
  const i = await movil(url, '/api/instalar', { token, cuerpo: { id: B } }); A.equal(i.codigo, 200);
  await S.fin(i.d.tarea); A.equal((await S.tarea(i.d.tarea)).quien, 'Mi móvil');
  await S.post('movil/quitar', { id: (await S.get('movil')).telefonos[0].id });
  A.equal((await movil(url, '/api/catalogo', { token })).codigo, 401);
  await S.post('movil', { activo: false });
  await A.rejects(movil(url, '/'));
});

// Sube un archivo por la puerta del teléfono, como hace la web
const sube = (url, token, nombre, datos, cab = {}) => new Promise((si, no) => {
  const q = http.request(url + 'api/ipk/archivo?nombre=' + encodeURIComponent(nombre), { method: 'POST', headers: Object.assign({ 'Content-Type': 'application/octet-stream', 'Content-Length': datos.length }, token && { Authorization: 'Bearer ' + token }, cab) }, (r) => { let s = ''; r.on('data', (d) => { s += d; }); r.on('end', () => si({ codigo: r.statusCode, d: JSON.parse(s) })); });
  q.on('error', no); q.end(datos);
});
async function empareja(S) {
  const url = (await S.post('movil', { activo: true })).d.url, e = (await S.post('movil/emparejar')).d.emparejando;
  return { url, token: (await movil(url, '/api/vincular', { cuerpo: { pin: e.pin } })).d.token };
}

caso('IPK desde el móvil por archivo: se instala lo que diga el paquete, y lo que no es un IPK se rechaza', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [] };
  const S = await inicia(['/r.json']), { url, token } = await empareja(S), ipk = w.rutas['/buena-1.0.0.ipk'];
  A.equal((await sube(url, '', 'x.ipk', ipk)).codigo, 401);
  A.equal((await sube(url, token, 'x.ipk', ipk, { 'Content-Type': 'text/plain' })).codigo, 415);
  A.equal((await sube(url, token, 'x.ipk', Buffer.from('<html>no</html>'))).d.error, 'El archivo no es un IPK válido');
  const r = await sube(url, token, '../../mi app.ipk', ipk); A.equal(r.codigo, 200, JSON.stringify(r.d)); A.equal(r.d.nombre, 'mi app.ipk');
  const t = await S.fin(r.d.tarea); A.equal(t.estado, 'hecho', t.error); A.equal(t.id, B);
  A.ok(S.tele().diario.some(([q]) => q === 'instala'));
  A.deepEqual(S.temporales(), []);
});

caso('IPK desde el móvil por enlace y desde una publicación de GitHub', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [] };
  const S = await inicia(['/r.json']), { url, token } = await empareja(S);
  const pide = (u) => movil(url, '/api/ipk/enlace', { token, cuerpo: { url: u } });
  A.equal((await pide('ftp://x/a.ipk')).codigo, 400);
  const r = await pide(w.url + '/buena-1.0.0.ipk'); A.equal(r.codigo, 200, JSON.stringify(r.d));
  const t = await S.fin(r.d.tarea); A.equal(t.estado, 'hecho', t.error); A.equal(t.id, B);
  w.rutas['/falta.ipk'] = 'nada'; const m = await pide(w.url + '/falta.ipk'); A.match((await S.fin(m.d.tarea)).error, /no es un IPK/);
});

test('GitHub: del repositorio a sus .ipk, sin salir a internet', async () => {
  const { resuelve } = require(path.join(RAIZ, 'servicio/manual')), pedidas = [];
  const pub = (tag, prerelease, nombres) => ({ tag_name: tag, draft: false, prerelease, assets: nombres.map((n) => ({ name: n, size: 5, browser_download_url: 'https://github.com/o/r/releases/download/' + tag + '/' + n })) });
  const baja = async (u) => { pedidas.push(u); return JSON.stringify([pub('v3', true, ['c.ipk']), pub('v2', false, ['a.ipk', 'b.ipk', 'notas.txt']), pub('v1', false, ['v.ipk'])]); };
  A.deepEqual((await resuelve('https://github.com/o/r', baja, 'https://api')).map((x) => x.nombre), ['a.ipk', 'b.ipk']);
  A.equal(pedidas[0], 'https://api/repos/o/r/releases?per_page=15');
  A.deepEqual(await resuelve('https://github.com/o/r/blob/main/x.ipk', baja, 'https://api'), [{ url: 'https://raw.githubusercontent.com/o/r/main/x.ipk' }]);
  A.deepEqual(await resuelve('https://github.com/o/r/releases/download/v2/a.ipk', baja, 'https://api'), [{ url: 'https://github.com/o/r/releases/download/v2/a.ipk' }]);
  A.deepEqual(await resuelve('https://ejemplo.org/a.ipk', baja, 'https://api'), [{ url: 'https://ejemplo.org/a.ipk' }]);
});

// IPK mínimo de la propia tienda, con su «control»
function ipkTienda() {
  const zlib = require('zlib'), m = (n, d) => Buffer.concat([Buffer.from(n.padEnd(16) + '0'.padEnd(12) + '0'.padEnd(6) + '0'.padEnd(6) + '100644'.padEnd(8) + String(d.length).padEnd(10) + '`\n'), d, Buffer.alloc(d.length % 2)]);
  const texto = Buffer.from('Package: tv.bazar.app\nVersion: 99.0.0\n'), cab = Buffer.alloc(512); cab.write('control'); cab.write(texto.length.toString(8).padStart(11, '0') + '\0', 124); cab[156] = 48;
  // data.tar.gz con el appinfo.json de la app: sin él, ipk.coincide() rechaza el paquete (la ficha tiene que existir y coincidir)
  const ficha = Buffer.from(JSON.stringify({ id: 'tv.bazar.app' })), ch = Buffer.alloc(512); ch.write('usr/palm/applications/tv.bazar.app/appinfo.json'); ch.write(ficha.length.toString(8).padStart(11, '0') + '\0', 124); ch[156] = 48;
  const datos = Buffer.concat([ch, ficha, Buffer.alloc(512 - ficha.length), Buffer.alloc(1024)]);
  return Buffer.concat([Buffer.from('!<arch>\n'), m('debian-binary', Buffer.from('2.0\n')), m('control.tar.gz', zlib.gzipSync(Buffer.concat([cab, texto, Buffer.alloc(512 - texto.length)]))), m('data.tar.gz', zlib.gzipSync(datos))]);
}
caso('la tienda solo se actualiza desde su repositorio, con huella y hacia delante', async (w, inicia) => {
  const ipk = ipkTienda(), sha = crypto.createHash('sha256').update(ipk).digest('hex');
  const yo = (version, extra) => ({ packages: [{ id: 'tv.bazar.app', title: 'Bazar TV', requirements: { webosRelease: '>=4.0' }, manifest: Object.assign({ id: 'tv.bazar.app', version, ipkUrl: '/yo.ipk', ipkSize: ipk.length, rootRequired: false, ipkHash: { sha256: sha }, firma: firmar(version, sha) }, extra) }] });
  w.rutas['/yo.ipk'] = ipk; w.rutas['/ajeno.json'] = yo('99.0.0'); w.rutas['/mio.json'] = yo('99.0.0', { ipkHash: undefined });
  const env = { BAZAR_PROPIO: w.url + '/mio.json' };
  // Otro repositorio no puede ofrecer una versión de la tienda
  const solo = await inicia(['/ajeno.json'], { env });
  A.ok(!(await solo.get('catalogo')).apps.some((a) => a.id === 'tv.bazar.app'));
  A.deepEqual((await solo.post('propia')).d, { hay: false });
  A.equal((await solo.post('instalar', { id: 'tv.bazar.app' })).codigo, 404);
  // El suyo, sin huella: se ve, pero no se instala
  const S = await inicia(['/ajeno.json', '/mio.json'], { env });
  let r = await S.post('instalar', { id: 'tv.bazar.app', sinHuella: true });
  A.equal(r.codigo, 400); A.match(r.d.error, /solo se actualiza/);
});
caso('al abrir se avisa de la versión nueva de la tienda y se instala', async (w, inicia) => {
  const ipk = ipkTienda(), sha = crypto.createHash('sha256').update(ipk).digest('hex');
  const yo = (version) => ({ packages: [{ id: 'tv.bazar.app', title: 'Bazar TV', requirements: { webosRelease: '>=4.0' }, manifest: { id: 'tv.bazar.app', version, ipkUrl: '/yo.ipk', ipkSize: ipk.length, rootRequired: false, ipkHash: { sha256: sha }, firma: firmar(version, sha) } }] });
  w.rutas['/yo.ipk'] = ipk; w.rutas['/mio.json'] = yo('0.0.1');
  const env = { BAZAR_PROPIO: w.url + '/mio.json' }, S = await inicia(['/mio.json'], { env });
  A.equal((await S.post('propia')).d.hay, false);
  let r = await S.post('instalar', { id: 'tv.bazar.app' });
  A.equal(r.codigo, 400); A.match(r.d.error, /Ya tienes/);
  w.rutas['/mio.json'] = yo('99.0.0'); await S.refresca();
  const n = (await S.post('propia')).d;
  A.equal(n.hay, true); A.equal(n.version, '99.0.0');
  A.equal((await S.get('estado')).actualizables, 1);
  r = await S.post('instalar', { id: 'tv.bazar.app' }); A.equal(r.codigo, 200, JSON.stringify(r.d));
  const t = await S.fin(r.d.tarea); A.equal(t.estado, 'hecho', t.error);
});
caso('la actualización de la propia tienda no se anula por root (sin root en la tele)', async (w, inicia) => {
  const ipk = ipkTienda(), sha = crypto.createHash('sha256').update(ipk).digest('hex');
  const yo = (version) => ({ packages: [{ id: 'tv.bazar.app', title: 'Bazar TV', requirements: { webosRelease: '>=4.0' }, manifest: { id: 'tv.bazar.app', version, ipkUrl: '/yo.ipk', ipkSize: ipk.length, rootRequired: true, ipkHash: { sha256: sha }, firma: firmar(version, sha) } }] });
  w.rutas['/yo.ipk'] = ipk; w.rutas['/mio.json'] = yo('99.0.0');
  const S = await inicia(['/mio.json'], { env: { BAZAR_PROPIO: w.url + '/mio.json' } });
  A.equal((await S.get('estado')).conRoot, false);
  const n = (await S.post('propia')).d; A.equal(n.hay, true); A.equal((await S.get('estado')).actualizables, 1);
  const r = await S.post('instalar', { id: 'tv.bazar.app' }); A.equal(r.codigo, 200, JSON.stringify(r.d));
  A.equal((await S.fin(r.d.tarea)).estado, 'hecho');
});
caso('T6 canal: cada tele solo acepta la firma de su canal (ofrecer e instalar), y la moderna de la 1.0 sigue valiendo', async (w, inicia) => {
  const ipk = ipkTienda(), sha = crypto.createHash('sha256').update(ipk).digest('hex');
  const yo = (version, firma) => ({ packages: [{ id: 'tv.bazar.app', title: 'Bazar TV', requirements: { webosRelease: '>=4.0' }, manifest: { id: 'tv.bazar.app', version, ipkUrl: '/yo.ipk', ipkSize: ipk.length, rootRequired: false, ipkHash: { sha256: sha }, firma } }] });
  w.rutas['/yo.ipk'] = ipk;
  const prueba = async (canal, firma, hay, que) => {
    w.rutas['/mio.json'] = yo('99.0.0', firma); const S = await inicia(['/mio.json'], { env: { BAZAR_PROPIO: w.url + '/mio.json', BAZAR_CANAL: canal } });
    A.equal((await S.post('propia')).d.hay, hay, 'ofrece: ' + que); A.equal((await S.get('estado')).actualizables, hay ? 1 : 0, 'actualizables: ' + que);
    const r = await S.post('instalar', { id: 'tv.bazar.app' }); A.equal(r.codigo === 200, hay, 'instala: ' + que + ' ' + JSON.stringify(r.d));
  };
  await prueba('', firmarCanal('99.0.0', sha, ''), true, 'moderno con firma moderna (tres líneas, igual que la 1.0)');
  await prueba('', firmarCanal('99.0.0', sha, 'webos4'), false, 'moderno con firma de webos4');
  await prueba('', firmarCanal('99.0.0', sha, 'webos5'), false, 'moderno con firma de webos5');
  await prueba('webos4', firmarCanal('99.0.0', sha, 'webos4'), true, 'webos4 con su firma');
  await prueba('webos4', firmarCanal('99.0.0', sha, ''), false, 'webos4 con la firma moderna');
  await prueba('webos4', firmarCanal('99.0.0', sha, 'webos5'), false, 'webos4 con la firma de webos5');
  await prueba('webos5', firmarCanal('99.0.0', sha, 'webos5'), true, 'webos5 con su firma');
  await prueba('webos5', firmarCanal('99.0.0', sha, 'webos4'), false, 'webos5 con la firma de webos4');
  const C = require(path.join(RAIZ, 'servicio/catalogo')), R = require(path.join(RAIZ, 'servicio/repos'));
  A.equal(R.CANAL, '', 'el moderno lleva el canal vacío'); A.equal(R.PROPIO, 'https://raw.githubusercontent.com/JoseKill09/bazar-tv-webos/main/docs/r.json');
  A.equal(C.firmaValida(false, 'tv.bazar.app', '1.0.0', sha, firmarCanal('1.0.0', sha, 'webos4'), "webos4;x"), false, 'canal con caracteres raros');
  A.ok(/^const CANAL = '';$/m.test(fs.readFileSync(path.join(RAIZ, 'servicio/repos.js'), 'utf8')), 'repos.js tiene la línea exacta');
});
caso('T6 índice propio: un 404 no es un error ni deja actualización (en otro repositorio sí lo es)', async (w, inicia) => {
  w.rutas['/otro.json'] = { packages: [entrada('buena-1.0.0')] };
  const S = await inicia(['/no-existe.json', '/otro.json'], { env: { BAZAR_PROPIO: w.url + '/no-existe.json' } });
  const r = (await S.get('repos')).repos, p = r.find((x) => x.url === w.url + '/no-existe.json');
  A.deepEqual([p.estado.ok, p.estado.error], [true, undefined], 'sin error que enseñar'); A.equal(p.estado.n, 0);
  A.equal((await S.post('propia')).d.hay, false); A.equal((await S.get('estado')).actualizables, 0);
  const o = r.find((x) => x.url === w.url + '/otro.json'); A.equal(o.estado.ok, true);
  w.rutas['/otro.json'] = (q, rs) => { rs.statusCode = 404; rs.end(); }; await S.refresca(); A.equal((await S.get('repos')).repos.find((x) => x.url === w.url + '/otro.json').estado.ok, false, 'un 404 de otro repositorio sigue siendo un error');
});
caso('firma: la tienda solo se ofrece y se instala con firma válida de alguna llave, y con versión mayor', async (w, inicia) => {
  const ipk = ipkTienda(), sha = crypto.createHash('sha256').update(ipk).digest('hex');
  const yo = (version, firma) => ({ packages: [{ id: 'tv.bazar.app', title: 'Bazar TV', requirements: { webosRelease: '>=4.0' }, manifest: { id: 'tv.bazar.app', version, ipkUrl: '/yo.ipk', ipkSize: ipk.length, rootRequired: false, ipkHash: { sha256: sha }, firma } }] });
  w.rutas['/yo.ipk'] = ipk; const env = { BAZAR_PROPIO: w.url + '/mio.json' };
  const prueba = async (version, firma, hay, que, extra) => {
    w.rutas['/mio.json'] = yo(version, firma); const S = await inicia(['/mio.json'], { env: Object.assign({}, env, extra) });
    A.equal((await S.post('propia')).d.hay, hay, 'ofrece: ' + que); A.equal((await S.get('estado')).actualizables, hay ? 1 : 0, 'actualizables: ' + que);
    const r = await S.post('instalar', { id: 'tv.bazar.app' }); A.equal(r.codigo === 200, hay, 'instala: ' + que + ' ' + JSON.stringify(r.d));
    const f = JSON.stringify(await S.get('app?id=tv.bazar.app').catch(() => ({}))); A.ok(!f.includes('"firma"'), 'la firma no sale por la API'); return S;
  };
  await prueba('99.0.0', firmar('99.0.0', sha, K1), true, 'llave principal');
  await prueba('99.0.0', firmar('99.0.0', sha, K2), true, 'llave de reserva');
  await prueba('99.0.0', firmar('99.0.0', sha, AJENA), false, 'firma de una llave ajena');
  await prueba('99.0.0', firmar('98.0.0', sha, K1), false, 'firma de otra versión');
  await prueba('99.0.0', firmar('99.0.0', 'a'.repeat(64), K1), false, 'firma de otra huella');
  await prueba('99.0.0', undefined, false, 'sin firma');
  await prueba('99.0.0', 'no es base64 ' + 'x'.repeat(300), false, 'firma ilegible o demasiado larga');
  await prueba('99.0.0', firmar('99.0.0', sha, K1), false, 'sin llaves incluidas', { BAZAR_LLAVES: '[]' });
  await prueba('1.0.0', firmar('1.0.0', sha, K1), false, 'versión igual');
  await prueba('0.9.0', firmar('0.9.0', sha, K1), false, 'versión menor');
});
caso('cuenta las descargas de la tienda sumando sus .ipk publicados', async (w, inicia) => {
  w.rutas['/gh/repos/JoseKill09/bazar-tv-webos/releases?per_page=100'] = [{ assets: [{ name: 'a.ipk', download_count: 7 }, { name: 'repo.json', download_count: 900 }] }, { assets: [{ name: 'b.ipk', download_count: 5 }] }];
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] };
  const S = await inicia(['/r.json'], { env: { BAZAR_GITHUB: w.url + '/gh' } });
  A.equal((await S.get('descargas')).n, 12);
});

// Módulos puros del servicio dentro de cada Node, con assert simple.
const A = require('assert'), fs = require('fs'), path = require('path'), os = require('os'), zlib = require('zlib');
const S = path.join(process.env.SIM_FUENTE || path.join(__dirname, '../../../fuente'), 'servicio'), G = path.join(process.env.SIM_GENERADO || '/t/generado', 'piezas');
module.exports = ({ prueba }) => {
  const C = require(path.join(S, 'catalogo')), ipk = require(path.join(S, 'ipk')), N = require(path.join(S, 'novedades')), Emp = require(path.join(S, 'emparejar')), Cat = require(path.join(S, 'categorias')), M = require(path.join(S, 'manual')), D = require(path.join(S, 'disco'));
  const buena = path.join(G, 'buena-1.0.0.ipk'), dir = fs.mkdtempSync(path.join(os.tmpdir(), 'compat-'));
  const R = (n) => ({ nombre: n, url: `https://${n}.ejemplo.org/api/apps.json` });
  prueba('catalogo: compara, compatible y enlace', () => {
    A.strictEqual(C.compara('1.10', '1.9'), 1); A.strictEqual(C.compara('1.0', '1.0.0'), 0); A.strictEqual(C.compara(undefined, '0.0.1'), -1);
    A.strictEqual(C.compatible('>=4.0', '11.2.0'), true); A.strictEqual(C.compatible('<11', '11.2.0'), false); A.strictEqual(C.compatible('>=4', undefined), null);
    for (const u of ['http://x.org/a', 'javascript:alert(1)', 'file:///etc/passwd', 'data:text/html;base64,AA']) A.strictEqual(C.enlace(u), '');
    A.strictEqual(C.enlace('../b.ipk', 'https://x.org/api/a.json'), 'https://x.org/b.ipk'); A.strictEqual(C.enlace('data:image/png;base64,AAAA'), 'data:image/png;base64,AAAA');
  });
  prueba('catalogo: limpia, une y elige', () => {
    const f = (repo, m, p) => C.limpia(p || {}, Object.assign({ id: 'org.ejemplo.a', version: '1.0.0', ipkUrl: `https://${repo.nombre}.ejemplo.org/${m.version}.ipk` }, m), repo, repo.url);
    const [a] = C.une([{ repo: { nivel: 'autor' }, fichas: [f(R('uno'), { version: '1.9.0' }), f(R('uno'), { version: '1.10.0' })] }, { repo: { nivel: 'comunidad' }, fichas: [f(R('dos'), { version: '99.0.0' })] }], '11.2.0');
    A.strictEqual(C.elige(a).version, '1.10.0'); A.strictEqual(a.origenes.length, 3); A.strictEqual(C.texto('ñandú \u0000€  ', 20), 'ñandú €');
  });
  prueba('catalogo: firma válida con ECDSA y llaves públicas DER (crypto de Node 12)', () => {
    const crypto = require('crypto'), { privateKey, publicKey } = crypto.generateKeyPairSync('ec', { namedCurve: 'prime256v1' });
    const texto = Buffer.from('tv.bazar.app\n2.0.0\n' + 'a'.repeat(64), 'utf8'), f = crypto.sign('sha256', texto, { key: privateKey, dsaEncoding: 'der' });
    A.ok(crypto.verify('sha256', texto, { key: crypto.createPublicKey({ key: publicKey.export({ type: 'spki', format: 'der' }), format: 'der', type: 'spki' }), dsaEncoding: 'der' }, f));
    A.strictEqual(typeof C.firmaValida, 'function');
  });
  prueba('ipk: id, coincide y rechazos', async () => {
    A.strictEqual(ipk(buena), 'org.ejemplo.buena'); A.strictEqual(await ipk.coincide(buena, 'org.ejemplo.buena'), true); A.strictEqual(await ipk.coincide(buena, 'org.otra'), false);
    const b = fs.readFileSync(buena), cortado = path.join(dir, 'cortado.ipk'); fs.writeFileSync(cortado, b.subarray(0, b.length - 20));
    A.strictEqual(ipk(cortado) === null || (await ipk.coincide(cortado, 'org.ejemplo.buena')) === false, true);
    const basura = path.join(dir, 'x.ipk'); fs.writeFileSync(basura, Buffer.from('!<arch>\n' + 'x'.repeat(200))); A.strictEqual(ipk(basura), null); A.strictEqual(await ipk.coincide(basura, 'a.b'), false);
  });
  prueba('ipk: gzip dañado o cortado en data.tar.gz no cuelga ni deja descriptores', async () => {
    const fds = () => fs.readdirSync('/proc/self/fd').length, antes = fds(), b = Buffer.from(fs.readFileSync(buena));
    for (let i = 0; i < 30; i++) { const f = path.join(dir, 'g' + i + '.ipk'), c = Buffer.from(b); c[c.length - 30 - (i % 5)] ^= 0xff; fs.writeFileSync(f, c); A.strictEqual(await ipk.coincide(f, 'org.ejemplo.buena'), false, 'copia dañada ' + i); }
    await new Promise((s) => setTimeout(s, 50)); A.ok(fds() <= antes + 1, 'descriptores ' + antes + ' → ' + fds());
  });
  prueba('ipk: salir antes de tiempo del for await (paquete rechazado a mitad) cierra gzip y lectura sin descriptores colgados', async () => {
    const ar = (l) => Buffer.concat([Buffer.from('!<arch>\n'), ...l.flatMap(([n, d]) => [Buffer.from(n.padEnd(16) + '0'.padEnd(12) + '0'.padEnd(6) + '0'.padEnd(6) + '100644'.padEnd(8) + String(d.length).padEnd(10) + '`\n'), d, Buffer.alloc(d.length % 2, 10)])]);
    const ent = (n, t) => { const c = Buffer.alloc(512); c.write(n); c.write(t.length.toString(8).padStart(11, '0') + '\0', 124); c[156] = 48; return Buffer.concat([c, t, Buffer.alloc((512 - (t.length % 512)) % 512)]); };
    const ctrl = zlib.gzipSync(Buffer.concat([ent('control', Buffer.from('Package: org.a.b\n')), Buffer.alloc(1024)]));
    const datos = zlib.gzipSync(Buffer.concat([ent('usr/palm/applications/org.otra/x', Buffer.from('x')), Buffer.alloc(40e6)]));
    const f = path.join(dir, 'mitad.ipk'); fs.writeFileSync(f, ar([['debian-binary', Buffer.from('2.0\n')], ['control.tar.gz', ctrl], ['data.tar.gz', datos]]));
    const fds = () => fs.readdirSync('/proc/self/fd').length, antes = fds(); for (let i = 0; i < 20; i++) A.strictEqual(await ipk.coincide(f, 'org.a.b'), false);
    await new Promise((s) => setTimeout(s, 100)); A.ok(fds() <= antes + 1, 'descriptores ' + antes + ' → ' + fds());
  });
  prueba('ipk (T2): solo rutas de la propia app, sus servicios y su paquete; enlaces que no salen; sin dispositivos', async () => {
    const ar = (l) => Buffer.concat([Buffer.from('!<arch>\n'), ...l.flatMap(([n, d]) => [Buffer.from(n.padEnd(16) + '0'.padEnd(12) + '0'.padEnd(6) + '0'.padEnd(6) + '100644'.padEnd(8) + String(d.length).padEnd(10) + '`\n'), d, Buffer.alloc(d.length % 2, 10)])]);
    const ent = (n, t, tipo, enl) => { t = Buffer.from(t || ''); const c = Buffer.alloc(512); c.write(n); c.write(t.length.toString(8).padStart(11, '0') + '\0', 124); c[156] = (tipo || '0').charCodeAt(0); if (enl) c.write(enl, 157); return Buffer.concat([c, t, Buffer.alloc((512 - (t.length % 512)) % 512)]); };
    const ID = 'org.ejemplo.paq', ficha = JSON.stringify({ id: ID, version: '1.0.0' });
    const ctrl = zlib.gzipSync(Buffer.concat([ent('control', 'Package: ' + ID + '\n'), Buffer.alloc(1024)]));
    const base = () => [ent('./', '', '5'), ent('./usr/', '', '5'), ent('./usr/palm/', '', '5'), ent('./usr/palm/applications/', '', '5'), ent('./usr/palm/applications/' + ID + '/', '', '5'), ent('./usr/palm/applications/' + ID + '/appinfo.json', ficha)];
    let i = 0; const vale = async (extra, que, esperado) => {
      const f = path.join(dir, 'ruta' + (i++) + '.ipk'); fs.writeFileSync(f, ar([['debian-binary', Buffer.from('2.0\n')], ['control.tar.gz', ctrl], ['data.tar.gz', zlib.gzipSync(Buffer.concat([...base(), ...extra, Buffer.alloc(1024)]))]]));
      A.strictEqual(await ipk.coincide(f, ID), esperado, que);
    };
    const AP = './usr/palm/applications/' + ID + '/', SV = './usr/palm/services/', PK = './usr/palm/packages/' + ID + '/';
    await vale([], 'solo la app', true);
    await vale([ent('./usr/palm/services/', '', '5'), ent(SV + ID + '.service/', '', '5'), ent(SV + ID + '.service/s.js', 'x'), ent(SV + ID + '/', '', '5'), ent('./usr/palm/packages/', '', '5'), ent(PK, '', '5'), ent(PK + 'packageinfo.json', '{}')], 'servicios y paquete propios', true);
    await vale([ent(AP + 'lib/', '', '5'), ent(AP + 'lib/libx.so.1.2', 'x'), ent(AP + 'lib/libx.so.1', '', '2', 'libx.so.1.2'), ent(AP + 'lib/libx.so', '', '2', './libx.so.1'), ent(AP + 'bin', '', '2', 'lib/libx.so.1.2'), ent(AP + 'dur', '', '1', AP + 'lib/libx.so.1.2')], 'enlaces relativos y duros dentro de la app', true);
    for (const [r, q] of [['./etc/passwd', 'etc'], ['./media/developer/x', 'media'], ['./usr/bin/x', 'usr/bin'], ['./usr/lib/x', 'usr/lib'], ['./usr/palm/otra/x', 'usr/palm/otra'], ['./usr/palm/x', 'archivo en usr/palm'], ['./usr/palm/applications/x', 'archivo en applications'],
      ['./usr/palm/applications/org.otra/x', 'app ajena'], ['./usr/palm/services/org.otra.service/x', 'servicio ajeno'], ['./usr/palm/services/' + ID + 'x/x', 'servicio con nombre parecido'], ['./usr/palm/packages/org.otra/x', 'paquete ajeno'], ['./usr/palm/packages/' + ID + '.x/x', 'paquete parecido'], ['x', 'raíz del tar'], ['./opt/x', 'opt']])
      await vale([ent(r, 'x')], q, false);
    await vale([ent(AP + 'a', '', '2', '/etc/passwd')], 'enlace absoluto', false);
    await vale([ent(AP + 'a', '', '2', '../../applications/org.otra/x')], 'enlace hacia otra app', false);
    await vale([ent(AP + 'a', '', '2', '../../../../../etc')], 'enlace que sube de más', false);
    await vale([ent(AP + 'a', '', '1', './etc/shadow')], 'enlace duro fuera', false);
    await vale([ent(AP + 'a', '', '1', './usr/palm/applications/org.otra/x')], 'enlace duro a otra app', false);
    await vale([ent(AP + 'a', '', '1', '/etc/shadow')], 'enlace duro absoluto', false);
    await vale([ent(AP + 'a', '', '2', '')], 'enlace sin destino', false);
    for (const t of ['3', '4', '6']) await vale([ent(AP + 'dev', '', t)], 'dispositivo o tubería tipo ' + t, false);
    await vale([ent('./usr/palm/applications/' + ID + 'x/appinfo.json', ficha)], 'segunda app con otro id', false);
  });
  prueba('relevancia (T3): la caché de textos por app no da resultados viejos si el texto cambia, y da lo mismo repetido', () => {
    const Rel = require(path.join(S, '../comun/relevancia.js')), a = { id: 'a', titulo: 'Visor de fotos', autor: 'x', cat: 'otras', resumen: 'imagenes' }, b = { id: 'b', titulo: 'Reproductor', autor: 'y', cat: 'video', resumen: '' };
    const q = (t) => Rel.ordena([a, b], t, false, 1e12).map((x) => x.id).join('');
    A.strictEqual(q('visor'), 'a'); A.strictEqual(q('visor'), 'a'); A.strictEqual(q('imagenes'), 'a'); A.strictEqual(q('reproduktor'), 'b');
    a.titulo = 'Reproductor de fotos'; A.strictEqual(q('visor'), ''); A.strictEqual(q('reproductor'), 'ba'.replace('a', '').length ? 'ba' : 'ba'); // «Reproductor» exacto primero
    a.resumen = 'visor nuevo'; A.strictEqual(q('visor'), 'a');
    A.strictEqual(Rel.norm('Vídeo  ÑANDÚ!'), 'video nandu');
  });
  prueba('novedades: etiquetas, repos, Markdown y cambios', () => {
    A.deepStrictEqual(N.partes('app-v1.2.3-beta.1'), { version: '1.2.3-beta.1', familia: 'app' }); A.strictEqual(N.repoDe('https://github.com/ejemplo/app.git'), 'ejemplo/app'); A.strictEqual(N.repoDe('https://github.com.malo.org/a/b'), null);
    A.strictEqual(N.mdATexto('## Cambios\r\n\r\n- **Uno** con `codigo` y [enlace](https://x.org)'), 'Cambios\n\n• Uno con codigo y enlace');
    const l = N.deCambios('# Cambios\n\n## [1.2.0] - 2026-11-05\n- a\n## v1.1.0\nc', '1.2.0'); A.deepStrictEqual(l.map((x) => x.version), ['1.2.0', '1.1.0']);
  });
  prueba('novedades: cache y consulta con pide simulado', async () => {
    const guardado = []; const nov = N({ api: 'https://api.ejemplo.org', cache: {}, guarda: (d) => guardado.push(d), pide: async () => ({ codigo: 200, cab: () => '', texto: JSON.stringify([{ tag_name: 'v1.0.0', body: 'hola', assets: [] }]) }) });
    const r = await nov('org.e.a', { ipk: 'https://github.com/x/y/releases/download/v1.0.0/a.ipk', version: '1.0.0', cambios: '' }, [], '');
    A.ok(r && typeof r === 'object');
  });
  prueba('emparejar: base64url a mano, PIN y emparejado', () => {
    const l = [], e = new Emp(l, () => {}); const a = e.abre(); A.ok(/^[A-Za-z0-9_-]{16}$/.test(a.codigo), a.codigo); A.ok(/^\d{6}$/.test(a.pin));
    A.ok(/^[A-Za-z0-9_-]{43}$/.test(Emp.aleatorio(32))); const v = e.vincula({ codigo: a.codigo, nombre: 'Móvil de Ñandú <x>' }); A.ok(v.token); A.strictEqual(l[0].nombre, 'Móvil de Ñandú x');
    A.ok(e.busca(v.token)); A.strictEqual(e.busca('otro'), null); const b = e.abre(); A.ok(/Código incorrecto/.test(e.vincula({ pin: b.pin === '000000' ? '111111' : '000000' }).error));
    const t = new Set(); for (let i = 0; i < 200; i++) t.add(Emp.aleatorio(32)); A.strictEqual(t.size, 200);
  });
  prueba('categorias: acentos (normalize NFD sin ICU completo) y reglas', () => {
    A.strictEqual(Cat.clasifica({ id: 'a.b', titulo: 'Reproductor de vídeo y películas', cat: '' }, 'juegos', {}).cat, 'juegos');
    A.strictEqual(Cat.clasifica({ id: 'a.b', cat: 'utility' }, undefined, { 'a.b': Cat.LISTA[0] }).cat, Cat.LISTA[0]); A.ok(Array.isArray(Cat.LISTA));
    A.strictEqual('Canción'.normalize('NFD').replace(/[̀-ͯ]/g, ''), 'Cancion');
  });
  prueba('manual: nombre, ocupaArchivo y resuelve', async () => {
    A.strictEqual(M.nombre('https://x.org/a%20b.ipk?x=1'), 'a b.ipk'); A.ok(M.ocupaArchivo(buena) > 0); A.strictEqual(M.ocupaArchivo(path.join(dir, 'no-existe')), null);
    A.deepStrictEqual(await M.resuelve('https://x.org/a.ipk', async () => { throw new Error('no debe pedirse'); }, ''), [{ url: 'https://x.org/a.ipk' }]);
    const l = await M.resuelve('https://github.com/a/b', async () => JSON.stringify([{ tag_name: 'v1', assets: [{ name: 'a.ipk', browser_download_url: 'https://github.com/a/b/releases/download/v1/a.ipk', size: 5 }] }]), 'https://api.x');
    A.strictEqual(l.length, 1); A.strictEqual(l[0].nombre, 'a.ipk');
  });
  prueba('disco: analiza la salida de df -P -k', () => {
    A.deepStrictEqual(D.analiza('Filesystem     1024-blocks      Used Available Capacity Mounted on\n/dev/sda1          1000000    400000    600000      41% /\n'), { libre: 600000 * 1024, total: 1000000 * 1024 });
    A.deepStrictEqual(D.analiza('Filesystem 1024-blocks Used Available Capacity Mounted on\nmi disco 1 100 10 90 10% /media/mi sitio\n'), { libre: 90 * 1024, total: 100 * 1024 });
    A.strictEqual(D.analiza(''), null); A.strictEqual(D.analiza('df: error\n'), null);
  });
  prueba('disco: libre() sin statfs usa df sin bloquear y da algo; sin df devuelve null', async () => {
    D.fija({ statfs: false, df: ['df'] }); const t0 = Date.now(); const a = D.libre('/tmp'); A.ok(Date.now() - t0 < 50, 'bloqueó'); A.strictEqual(a, null);
    await D.fresco('/tmp', 0); const b = D.libre('/tmp'); A.ok(b && b.libre > 0 && b.total >= b.libre, JSON.stringify(b));
    D.fija({ statfs: false, df: ['/no/existe/df'] }); await D.fresco('/tmp', 0); A.strictEqual(D.libre('/tmp'), null); D.fija({ statfs: true, df: ['df'] });
  });
  prueba('apis de Node 12.21 que usa el servicio', () => {
    A.strictEqual(typeof require('crypto').randomInt, 'function'); A.strictEqual(typeof require('crypto').timingSafeEqual, 'function'); A.strictEqual(typeof Object.values({}).flat, 'function');
    A.strictEqual(zlib.gunzipSync(zlib.gzipSync('hola'), { maxOutputLength: 100 }).toString(), 'hola'); A.throws(() => zlib.gunzipSync(zlib.gzipSync(Buffer.alloc(5000)), { maxOutputLength: 100 }));
    A.strictEqual(typeof fs.mkdtempSync, 'function'); A.strictEqual('a-b'.padStart(5, '·'), '··a-b'); A.strictEqual(String(process.versions.node).split('.')[0] >= 12, true);
  });
};

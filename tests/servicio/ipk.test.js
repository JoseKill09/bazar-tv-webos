const test = require('node:test'), A = require('node:assert/strict'), fs = require('fs'), path = require('path'), os = require('os'), zlib = require('zlib');
const id = require('../../fuente/servicio/ipk'), G = path.join(process.env.SIM_GENERADO, 'piezas'), dir = fs.mkdtempSync(path.join(os.tmpdir(), 'ipk-'));
const tar = (l) => Buffer.concat([...l.flatMap(([n, t]) => { const c = Buffer.alloc(512), d = Buffer.alloc(Math.ceil(t.length / 512) * 512); c.write(n); c.write(t.length.toString(8).padStart(11, '0'), 124); c.write('0', 156); d.write(t); return [c, d]; }), Buffer.alloc(1024)]);
const ar = (l) => Buffer.concat([Buffer.from('!<arch>\n'), ...l.flatMap(([n, d]) => [Buffer.from(n.padEnd(16) + '0'.padEnd(12) + '0'.padEnd(6) + '0'.padEnd(6) + '100644'.padEnd(8) + String(d.length).padEnd(10) + '`\n'), d, Buffer.alloc(d.length % 2, 10)])]);
let n = 0; const lee = (b) => { const f = path.join(dir, String(n++)); fs.writeFileSync(f, b); return id(f); };
const con = (l) => ar([['debian-binary', Buffer.from('2.0\n')], ['control.tar.gz/', zlib.gzipSync(tar(l))]]);
test('lee el id de un IPK creado con empaquetar_ipk.py', () => A.equal(id(path.join(G, 'buena-1.0.0.ipk')), 'org.ejemplo.buena'));
test('no se deja engañar por un «Package:» de otro archivo', () => {
  A.equal(lee(con([['./postinst', '\nPackage: org.ejemplo.falsa\n'], ['./control', 'Version: 1\nPackage: org.ejemplo.real\n']])), 'org.ejemplo.real');
  A.equal(lee(con([['./postinst', '\nPackage: org.ejemplo.falsa\n']])), null);
  A.equal(lee(con([['./control', 'Package: a.b\n'], ['control', 'Package: c.d\n']])), null);
  A.equal(lee(con([['./control', 'Package: a.b\nPackage: c.d\n']])), null);
});
test('archivos que no son IPK', () => {
  const bueno = fs.readFileSync(path.join(G, 'buena-1.0.0.ipk'));
  for (const b of [Buffer.alloc(0), Buffer.from('<html>'), Buffer.from('!<arch>\n'), Buffer.from('!<arch>\n' + 'x'.repeat(200)), bueno.subarray(0, 150), ar([['control.tar.gz', Buffer.from('no es gzip')]]), ar([['control.tar.gz', zlib.gzipSync(Buffer.alloc(8e6))]])]) A.equal(lee(b), null);
});
test('no deja descriptores abiertos', () => { const a = fs.readdirSync('/proc/self/fd').length; for (let i = 0; i < 50; i++) { lee(Buffer.from('nada')); lee(Buffer.from('!<arch>\n' + 'x'.repeat(200))); } A.equal(fs.readdirSync('/proc/self/fd').length, a); });

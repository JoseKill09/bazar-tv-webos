// Con Node moderno: dos llaves ECDSA P-256 y firmas de ejemplo (formato de herramientas/firmar.py: DER, SHA-256) → claves.json. Uso: node firma-claves.js <salida.json>
const c = require('crypto'), fs = require('fs'), nueva = () => c.generateKeyPairSync('ec', { namedCurve: 'prime256v1' });
const { privateKey, publicKey } = nueva(), otra = nueva(), sha = c.createHash('sha256').update('paquete de prueba').digest('hex');
const firma = (texto, k = privateKey) => c.sign('sha256', Buffer.from(texto), { key: k, dsaEncoding: 'der' }).toString('base64'), base = `tv.bazar.app\n1.2.0\n${sha}`;
const buena = firma(base + '\nwebos4'), b = Buffer.from(buena, 'base64'); b[b.length - 3] ^= 1;
fs.writeFileSync(process.argv[2], JSON.stringify({ publica: publicKey.export({ type: 'spki', format: 'der' }).toString('base64'), sha, webos4: buena, webos4alterada: b.toString('base64'),
  moderna: firma(base), webos5: firma(base + '\nwebos5'), otraLlave: firma(base + '\nwebos4', otra.privateKey) }));

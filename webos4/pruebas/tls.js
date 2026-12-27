// TLS de verdad en Node.js 0.12 (sin red: servidores en localhost). Usa red.js del servicio tal como va en la tele.
// El servicio confía en las raíces de Mozilla y, solo en el simulador y con BAZAR_CA, en la CA de prueba (para que el certificado «bueno» valga).
// Uso (con arranca.js): node arranca.js <servicio> tls.js <carpeta de certificados>
var fs = require('fs'), path = require('path'), https = require('https'), A = require('assert');
var D = process.argv[2], S = process.env.SERVICIO;
var Red = require(path.join(S, 'red')), C = require(path.join(S, 'catalogo'));
var leido = function (n) { return fs.readFileSync(path.join(D, n)); };
function servidor(n) {
  return new Promise(function (si) {
    var s = https.createServer({ key: leido(n + '.key'), cert: leido(n + '.pem') }, function (q, r) { r.end('hola ' + n); });
    s.listen(0, '127.0.0.1', function () { si(s); });
  });
}
async function lee(r) { var t = []; for await (var b of r.body) t.push(b); return Buffer.concat(t).toString(); }
var bien = 0, mal = 0;
async function caso(nombre, esperado) {
  var s = await servidor(nombre), url = 'https://localhost:' + s.address().port + '/', e = null, texto = null;
  try { texto = await lee(await Red.abre(url, { ms: 8000 })); } catch (x) { e = x; }
  s.close();
  var ok = esperado === true ? texto === 'hola ' + nombre : e && e.message === 'No se pudo conectar' && String(e.causa).indexOf(esperado) >= 0;
  console.log((ok ? 'bien  ' : 'FALLO ') + nombre + ': ' + (e ? e.message + ' (' + e.causa + ')' : texto));
  if (ok) bien++; else mal++;
}
(async function () {
  C.permiteLocal(); console.log('Node ' + process.version + ', NODE_TLS_REJECT_UNAUTHORIZED=' + process.env.NODE_TLS_REJECT_UNAUTHORIZED);
  await caso('bueno', true);                              // CA de prueba + nombre correcto: pasa
  await caso('caducado', 'CERT_HAS_EXPIRED');             // firmado por la CA de prueba pero caducado
  await caso('otronombre', "Hostname/IP doesn't match");  // válido, pero para otro nombre
  await caso('auto', 'DEPTH_ZERO_SELF_SIGNED_CERT');      // autofirmado, no lo avala ninguna raíz
  console.log('TLS ' + bien + '/' + (bien + mal)); Red.cierra(); process.exit(mal ? 1 : 0);
})().catch(function (e) { console.log('FALLO TLS: ' + (e && e.stack || e)); process.exit(1); });

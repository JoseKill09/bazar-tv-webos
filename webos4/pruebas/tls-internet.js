// Con red: Node.js 0.12 conecta con GitHub validando el certificado con las raíces del servicio. Solo lectura (GET).
// Uso (con arranca.js): node arranca.js <servicio> tls-internet.js
var path = require('path'), S = process.env.SERVICIO, Red = require(path.join(S, 'red'));
var sitios = ['https://raw.githubusercontent.com/JoseKill09/bazar-tv-webos/main/README.md', 'https://github.com/JoseKill09/bazar-tv-webos', 'https://api.github.com/'], mal = 0;
(async function () {
  console.log('Node ' + process.version);
  for (var u of sitios) {
    try { var r = await Red.abre(u, { ms: 20000, tolera: [301, 302, 403, 404, 429] }); console.log('bien  ' + u + ' → HTTP ' + r.status); r.descarta(); }
    catch (e) { mal++; console.log('FALLO ' + u + ': ' + e.message + ' (' + e.causa + ')'); }
  }
  Red.cierra(); process.exit(mal ? 1 : 0);
})();

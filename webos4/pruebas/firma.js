// La firma ECDSA de la propia tienda se valida de verdad en Node.js 0.12: buena, alterada y de otro canal.
// Uso (con arranca.js): node arranca.js <servicio> firma.js <claves.json>   (claves.json lo hace firma-claves.js con Node moderno)
var fs = require('fs'), path = require('path'), A = require('assert'), K = JSON.parse(fs.readFileSync(process.argv[2], 'utf8'));
var S = process.env.SERVICIO, C = require(path.join(S, 'catalogo'));
process.env.BAZAR_LLAVES = JSON.stringify([K.publica]);
var YO = 'tv.bazar.app', V = '1.2.0', SHA = K.sha, bien = 0, mal = 0;
function es(nombre, v, esperado) { var ok = v === esperado; console.log((ok ? 'bien  ' : 'FALLO ') + nombre + ' → ' + v + ' (esperado ' + esperado + ')'); if (ok) bien++; else mal++; }
console.log('Node ' + process.version);
es('firma de webos4, comprobada en webos4', C.firmaValida(true, YO, V, SHA, K.webos4, 'webos4'), true);
es('firma de webos4, con la huella cambiada', C.firmaValida(true, YO, V, SHA.replace(/^./, SHA[0] === 'a' ? 'b' : 'a'), K.webos4, 'webos4'), false);
es('firma de webos4, con otra versión', C.firmaValida(true, YO, '1.2.1', SHA, K.webos4, 'webos4'), false);
es('firma alterada (un byte)', C.firmaValida(true, YO, V, SHA, K.webos4alterada, 'webos4'), false);
es('firma del canal moderno, comprobada en webos4', C.firmaValida(true, YO, V, SHA, K.moderna, 'webos4'), false);
es('firma de webos5, comprobada en webos4', C.firmaValida(true, YO, V, SHA, K.webos5, 'webos4'), false);
es('firma de webos4, comprobada en el canal moderno', C.firmaValida(true, YO, V, SHA, K.webos4, ''), false);
es('firma hecha con otra llave', C.firmaValida(true, YO, V, SHA, K.otraLlave, 'webos4'), false);
es('el moderno sigue valiendo en su canal', C.firmaValida(true, YO, V, SHA, K.moderna, ''), true);
var R = require(path.join(S, 'repos'));
es('canal grabado en esta versión', R.CANAL, 'webos4');
es('dirección propia', R.PROPIO, 'https://raw.githubusercontent.com/' + R.TIENDA + '/main/docs/r-webos4.json');
console.log('FIRMA ' + bien + '/' + (bien + mal)); process.exit(mal ? 1 : 0);

// Entrada de las pruebas en Node.js 0.12 (ya convertidas con Babel): carga lo mismo que carga el servicio antes que nada y después el guion.
// Uso: node arranca.js <carpeta del servicio convertido> <guion.js> [argumentos]
'use strict';
var path = require('path'), assert = require('assert'), servicio = path.resolve(process.argv[2]), guion = path.resolve(process.argv[3]);
require(path.join(servicio, 'lanzador')); require(path.join(servicio, 'compat'));
// 0.12 no trae assert.deepStrictEqual (las pruebas de red.js lo usan para listas de texto): basta la comparación profunda normal
if (!assert.deepStrictEqual) assert.deepStrictEqual = assert.deepEqual;
if (!assert.match) assert.match = function (s, re, m) { assert.ok(re.test(s), m || (String(s) + ' no cumple ' + re)); }; // Node 13.6+
process.argv.splice(1, 3, guion); // el guion ve: node guion.js [argumentos]
require(guion);

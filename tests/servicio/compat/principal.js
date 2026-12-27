// Pruebas dentro de cada Node (12.21, 16.20, 20.12, 22): módulos que los tests cargan en proceso y red.js. Uso: node principal.js
const R = require('./corredor'); require('./modulos')(R); require('./red')(R); R.fin();

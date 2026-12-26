// Lanza programas de la tele desde un proceso pequeño. Escrito en ES5: lo ejecuta Node.js 0.12 sin convertir.
// Para lanzar un programa, Linux duplica antes el proceso que lo pide. Con el catálogo cargado el servicio ocupa mucho y la tele
// puede negarse («spawn ENOMEM»). Este ayudante arranca al principio, cuando todo ocupa poco, y lanza los programas en su lugar.
'use strict';
var cp = require('child_process'), EventEmitter = require('events').EventEmitter;

if (require.main === module && process.send) ayudante(); else servicio();

function ayudante() {
  var hijos = {};
  function di(m) { try { process.send(m); } catch (e) { process.exit(0); } }
  function lanza(m, intento) {
    var h, dicho = false;
    function falla(e) {
      if (dicho) return; dicho = true;
      if (e.code === 'ENOMEM' && intento < 3 && hijos[m.n]) return void setTimeout(function () { if (hijos[m.n]) lanza(m, intento + 1); }, 700);
      delete hijos[m.n]; di({ n: m.n, que: 'error', codigo: e.code || '', texto: e.message });
    }
    hijos[m.n] = hijos[m.n] || {};
    try { h = cp.spawn(m.programa, m.args, { stdio: ['ignore', 'pipe', 'ignore'] }); } catch (e) { return falla(e); }
    hijos[m.n] = h; h.stdout.setEncoding('utf8');
    h.on('error', falla);
    h.stdout.on('data', function (d) { di({ n: m.n, que: 'datos', texto: d }); });
    h.on('close', function (codigo) { if (dicho) return; dicho = true; delete hijos[m.n]; di({ n: m.n, que: 'fin', codigo: codigo }); });
  }
  process.on('message', function (m) {
    if (m.que === 'lanza') return lanza(m, 1);
    var h = hijos[m.n]; if (!h) return;
    if (h.kill) h.kill(); else { delete hijos[m.n]; di({ n: m.n, que: 'fin', codigo: null }); } // estaba esperando para reintentar
  });
  process.on('disconnect', function () { Object.keys(hijos).forEach(function (n) { if (hijos[n].kill) hijos[n].kill(); }); process.exit(0); });
}

function servicio() {
  var activos = {}, cuenta = 0, proceso = null;
  function cae() {
    var l = activos; proceso = null; activos = {};
    Object.keys(l).forEach(function (n) { l[n]._fin(null); }); // no se sabe cómo acabaron: no se repiten
  }
  try {
    proceso = cp.spawn(process.execPath, [__filename], { stdio: ['ignore', 'ignore', 'ignore', 'ipc'] });
    proceso.on('error', cae); proceso.on('exit', cae); proceso.on('disconnect', cae);
    proceso.on('message', function (m) {
      var h = activos[m.n]; if (!h) return;
      if (m.que === 'datos') return void h.stdout.emit('data', m.texto);
      delete activos[m.n];
      if (m.que === 'fin') return h._fin(m.codigo);
      var e = new Error(m.texto); e.code = m.codigo; h.emit('error', e);
    });
  } catch (e) { console.error('lanzador', e.message); proceso = null; }

  // Un proceso con lo justo que usa tele.js
  function spawn(programa, args) {
    var h, n = ++cuenta;
    if (!proceso || !proceso.connected) { // sin ayudante, directamente
      try { return cp.spawn(programa, args); } catch (e) { h = nuevo(); process.nextTick(function () { h.emit('error', e); }); return h; }
    }
    h = nuevo(); h.pid = n; activos[n] = h;
    h.kill = function () { if (activos[n] && proceso) try { proceso.send({ que: 'mata', n: n }); } catch (e) { /* ya no está */ } };
    try { proceso.send({ que: 'lanza', n: n, programa: programa, args: args }); } catch (e) { delete activos[n]; process.nextTick(function () { h.emit('error', e); }); }
    return h;
  }
  function nuevo() {
    var h = new EventEmitter(); h.stdout = new EventEmitter(); h.stderr = new EventEmitter(); h.stdin = new EventEmitter();
    h.stdout.setEncoding = h.stderr.resume = h.kill = function () {};
    h._fin = function (codigo) { h.emit('close', codigo); };
    return h;
  }
  function execFile(programa, args, op, listo) {
    var h = spawn(programa, args), out = '', hecho = false;
    function acaba(e) { if (hecho) return; hecho = true; clearTimeout(t); listo(e, out); }
    var t = setTimeout(function () { h.kill(); acaba(new Error('Tardó demasiado')); }, op.timeout);
    h.stdout.setEncoding('utf8'); h.stderr.resume();
    h.stdout.on('data', function (d) { out += d; if (out.length > op.maxBuffer) { h.kill(); acaba(new Error('Respuesta demasiado larga')); } });
    h.on('error', acaba);
    h.on('close', function (codigo) { var e = null; if (codigo !== 0) { e = new Error('Terminó con el código ' + codigo); e.code = codigo; } acaba(e); });
    return h;
  }
  exports.spawn = spawn; exports.execFile = execFile; exports.hayAyudante = function () { return !!proceso && proceso.connected; };
}

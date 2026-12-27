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
    try { h = cp.spawn(m.programa, m.args, m.env ? { stdio: ['ignore', 'pipe', 'ignore'], env: m.env } : { stdio: ['ignore', 'pipe', 'ignore'] }); } catch (e) { return falla(e); }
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
  var activos = {}, cuenta = 0, proceso = null, reinicios = 0, MAX = 5;
  // El ayudante puede morir (memoria, una señal). Se vuelve a lanzar, con espera creciente y como mucho MAX veces seguidas; si aguantó más de 10 min, se empieza de cero.
  // Mientras no hay ayudante, o al agotar los intentos, los programas se lanzan directamente (puede dar «spawn ENOMEM», pero sigue funcionando).
  function arranca() {
    var p, desde = Date.now();
    function cae() {
      if (proceso !== p) return; // error, exit y disconnect llegan los tres: solo cuenta el primero
      var l = activos; proceso = null; activos = {};
      Object.keys(l).forEach(function (n) { l[n]._fin(null); }); // no se sabe cómo acabaron: no se repiten
      if (Date.now() - desde > 600000) reinicios = 0;
      if (reinicios < MAX) { var t = setTimeout(arranca, 300 * ++reinicios); t.unref(); }
    }
    try {
      p = cp.spawn(process.execPath, [__filename], { stdio: ['ignore', 'ignore', 'ignore', 'ipc'] });
    } catch (e) { console.error('lanzador', e.message); p = null; }
    if (!p) { proceso = null; if (reinicios < MAX) { var t0 = setTimeout(arranca, 300 * ++reinicios); t0.unref(); } return; }
    proceso = p;
    p.on('error', cae); p.on('exit', cae); p.on('disconnect', cae);
    p.on('message', function (m) {
      var h = activos[m.n]; if (!h) return;
      if (m.que === 'datos') return void h.stdout.emit('data', m.texto);
      delete activos[m.n];
      if (m.que === 'fin') return h._fin(m.codigo);
      var e = new Error(m.texto); e.code = m.codigo; h.emit('error', e);
    });
    try { p.unref(); if (p.channel && p.channel.unref) p.channel.unref(); } catch (e) { /* 0.12 no lo permite: da igual, el servicio siempre tiene un servidor abierto */ } // sin esto, quien use tele.js suelto no termina nunca
  }
  arranca();

  // Un proceso con lo justo que usa tele.js y disco.js
  function spawn(programa, args, op) {
    var h, n = ++cuenta, p = proceso;
    if (!p || !p.connected) { // sin ayudante, directamente
      try { return cp.spawn(programa, args, op && op.env ? { env: op.env } : undefined); } catch (e) { h = nuevo(); process.nextTick(function () { h.emit('error', e); }); return h; }
    }
    h = nuevo(); h.pid = n; activos[n] = h;
    h.kill = function () { if (activos[n] && proceso) try { proceso.send({ que: 'mata', n: n }); } catch (e) { /* ya no está */ } };
    try { p.send({ que: 'lanza', n: n, programa: programa, args: args, env: op && op.env }); } catch (e) { delete activos[n]; process.nextTick(function () { h.emit('error', e); }); }
    return h;
  }
  function nuevo() {
    var h = new EventEmitter(); h.stdout = new EventEmitter(); h.stderr = new EventEmitter(); h.stdin = new EventEmitter();
    h.stdout.setEncoding = h.stderr.resume = h.kill = function () {};
    h._fin = function (codigo) { h.emit('close', codigo); };
    return h;
  }
  // execFile(programa, args, { timeout, maxBuffer, env }, (error, salida) => …). Sin timeout ni maxBuffer: 15 s y 8 MB
  function execFile(programa, args, op, listo) {
    op = op || {}; var h = spawn(programa, args, op), out = '', hecho = false, tope = op.maxBuffer || 8e6;
    function acaba(e) { if (hecho) return; hecho = true; clearTimeout(t); listo(e, out); }
    var t = setTimeout(function () { h.kill(); acaba(new Error('Tardó demasiado')); }, op.timeout || 15000);
    h.stdout.setEncoding('utf8'); h.stderr.resume();
    h.stdout.on('data', function (d) { out += d; if (out.length > tope) { h.kill(); acaba(new Error('Respuesta demasiado larga')); } });
    h.on('error', acaba);
    h.on('close', function (codigo) { var e = null; if (codigo !== 0) { e = new Error('Terminó con el código ' + codigo); e.code = codigo; } acaba(e); });
    return h;
  }
  exports.spawn = spawn; exports.execFile = execFile; exports.hayAyudante = function () { return !!proceso && proceso.connected; };
  exports.pidAyudante = function () { return proceso ? proceso.pid : 0; }; exports.reinicios = function () { return reinicios; };
}

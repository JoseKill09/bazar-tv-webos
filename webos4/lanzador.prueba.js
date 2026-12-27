// Comprueba en Node.js 0.12: se pueden lanzar programas aunque el servicio ya no pueda duplicarse («spawn ENOMEM»), se pasa «env»,
// y si el ayudante muere se vuelve a lanzar (con límite). Lo usa pruebas.sh.
'use strict';
var assert = require('assert'), L = require('./compat/lanzador');
var op = { timeout: 5000, maxBuffer: 1e6 }, Proceso = process.binding('process_wrap').Process, original = Proceso.prototype.spawn;
setTimeout(function () { console.error('lanzador: no terminó'); process.exit(1); }, 40000).unref();
assert(L.hayAyudante());
function espera(f, que, siguiente) { var n = 0; (function mira() { if (f()) return siguiente(); if (++n > 200) { console.error('lanzador: no llegó ' + que); process.exit(1); } setTimeout(mira, 50); })(); }
function ahoraConENOMEM(siguiente) {
  Proceso.prototype.spawn = function () { var e = new Error('spawn ENOMEM'); e.code = 'ENOMEM'; throw e; }; // como cuando Linux no puede duplicar este proceso
  siguiente();
}
function lanzando() {
  L.execFile('sh', ['-c', 'printf "%s" "$1"', 'x', 'ñ€ "comillas"'], op, function (e, out) {
    assert.ifError(e); assert.equal(out, 'ñ€ "comillas"');
    L.execFile('sh', ['-c', 'printf "%s" "$BAZAR_PRUEBA"'], { timeout: 5000, maxBuffer: 1e6, env: { BAZAR_PRUEBA: 'con entorno', PATH: process.env.PATH } }, function (e, out) {
      assert.ifError(e); assert.equal(out, 'con entorno');
      L.execFile('/no/existe', [], op, function (e) {
        assert.equal(e.code, 'ENOENT');
        L.execFile('sh', ['-c', 'exit 3'], op, function (e) {
          assert.equal(e.code, 3);
          L.execFile('sleep', ['30'], { timeout: 200, maxBuffer: 1e6 }, function (e) {
            assert(/demasiado/.test(e.message));
            var h = L.spawn('sh', ['-c', 'echo uno; exec sleep 30']), visto = '';
            h.stdout.on('data', function (d) { visto += d; h.kill(); });
            h.on('close', function () { assert.equal(visto, 'uno\n'); Proceso.prototype.spawn = original; console.log('lanzador: lanza con ENOMEM, entorno, errores, plazo y cancelación'); muere(); });
          });
        });
      });
    });
  });
}
// El ayudante muere (memoria, una señal): se vuelve a lanzar y lo posterior vuelve a pasar por él
function muere() {
  var pid = L.pidAyudante(); assert(pid > 0); process.kill(pid, 'SIGKILL');
  espera(function () { return L.hayAyudante() && L.pidAyudante() !== pid; }, 'ayudante nuevo', function () {
    assert.equal(L.reinicios(), 1);
    ahoraConENOMEM(function () {
      L.execFile('sh', ['-c', 'printf nuevo'], op, function (e, out) {
        assert.ifError(e); assert.equal(out, 'nuevo'); Proceso.prototype.spawn = original; console.log('lanzador: tras morir el ayudante, se relanza y vuelve a lanzar por él'); limite(1);
      });
    });
  });
}
// Mata el ayudante una y otra vez: tras el límite no se relanza y los programas se lanzan directamente
function limite(n) {
  var pid = L.pidAyudante(); if (n > 12) { console.error('lanzador: sin límite'); process.exit(1); }
  process.kill(pid, 'SIGKILL');
  espera(function () { return !L.hayAyudante() || L.pidAyudante() !== pid; }, 'ayudante nuevo o ninguno', function () {
    if (L.hayAyudante()) return limite(n + 1);
    setTimeout(function () { if (L.hayAyudante()) return limite(n + 1); sin(); }, 2500); // la espera más larga antes de relanzar es de 1,5 s
  });
}
function sin() {
  espera(function () { return !L.hayAyudante(); }, 'sin ayudante', function () {
    assert(L.reinicios() <= 5, 'reinicios ' + L.reinicios());
    L.execFile('sh', ['-c', 'printf directo'], op, function (e, out) { assert.ifError(e); assert.equal(out, 'directo'); console.log('lanzador: bien (límite de relanzamientos y lanzamiento directo)'); process.exit(0); });
  });
}
ahoraConENOMEM(lanzando);

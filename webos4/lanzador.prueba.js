// Comprueba en Node.js 0.12 que se pueden lanzar programas aunque el servicio ya no pueda duplicarse («spawn ENOMEM»). Lo usa pruebas.sh.
'use strict';
var assert = require('assert'), L = require('./compat/lanzador');
var op = { timeout: 5000, maxBuffer: 1e6 }, Proceso = process.binding('process_wrap').Process, original = Proceso.prototype.spawn;
setTimeout(function () { console.error('lanzador: no terminó'); process.exit(1); }, 20000).unref();
assert(L.hayAyudante());
Proceso.prototype.spawn = function () { var e = new Error('spawn ENOMEM'); e.code = 'ENOMEM'; throw e; }; // como cuando Linux no puede duplicar este proceso
L.execFile('sh', ['-c', 'printf "%s" "$1"', 'x', 'ñ€ "comillas"'], op, function (e, out) {
  assert.ifError(e); assert.equal(out, 'ñ€ "comillas"');
  L.execFile('/no/existe', [], op, function (e) {
    assert.equal(e.code, 'ENOENT');
    L.execFile('sh', ['-c', 'exit 3'], op, function (e) {
      assert.equal(e.code, 3);
      L.execFile('sleep', ['30'], { timeout: 200, maxBuffer: 1e6 }, function (e) {
        assert(/demasiado/.test(e.message));
        var h = L.spawn('sh', ['-c', 'echo uno; exec sleep 30']), visto = '';
        h.stdout.on('data', function (d) { visto += d; h.kill(); });
        h.on('close', function () { assert.equal(visto, 'uno\n'); Proceso.prototype.spawn = original; console.log('lanzador: bien'); process.exit(0); });
      });
    });
  });
});

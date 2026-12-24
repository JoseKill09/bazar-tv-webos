// Lee el nombre real del paquete dentro del IPK (ar > control.tar.gz > control)
const fs = require('fs'), zlib = require('zlib');
// Solo vale el campo del archivo «control»: otro archivo del tar podría contener un «Package:» falso
function nombreEnTar(t) {
  let id = null;
  for (let p = 0; p + 512 <= t.length && t[p];) {
    const nombre = t.toString('latin1', p, p + 100).split('\0')[0].replace(/^\.?\//, ''), n = parseInt(t.toString('latin1', p + 124, p + 136), 8) || 0, tipo = t[p + 156];
    if (nombre === 'control' && (tipo === 48 || tipo === 0)) {
      if (id) return null; // dos «control»: ambiguo, se rechaza
      const l = t.toString('latin1', p + 512, p + 512 + n).split(/\r?\n/).filter((x) => /^Package:/i.test(x));
      if (l.length !== 1) return null;
      id = l[0].slice(8).trim();
    }
    p += 512 + Math.ceil(n / 512) * 512;
  }
  return id;
}
module.exports = function idDelIpk(ruta) {
  const fd = fs.openSync(ruta, 'r');
  try {
    const tam = fs.fstatSync(fd).size, cab = Buffer.alloc(60);
    fs.readSync(fd, cab, 0, 8, 0);
    if (cab.toString('latin1', 0, 8) !== '!<arch>\n') return null;
    for (let pos = 8; pos + 60 <= tam;) {
      fs.readSync(fd, cab, 0, 60, pos);
      const nombre = cab.toString('latin1', 0, 16).trim().replace(/\/$/, ''), n = parseInt(cab.toString('latin1', 48, 58), 10);
      if (!(n >= 0)) return null;
      if (nombre === 'control.tar.gz') {
        if (n > 1e6) return null;
        const b = Buffer.alloc(n); fs.readSync(fd, b, 0, n, pos + 60);
        return nombreEnTar(zlib.gunzipSync(b, { maxOutputLength: 5e6 }));
      }
      pos += 60 + n + (n % 2);
    }
    return null;
  } catch (e) { return null; } finally { fs.closeSync(fd); }
};

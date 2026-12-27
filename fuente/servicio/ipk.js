// Lee el nombre real del paquete dentro del IPK (ar > control.tar.gz > control)
const fs = require('fs'), zlib = require('zlib'), stream = require('stream');
// Solo vale el campo del archivo «control»: otro archivo del tar podría contener un «Package:» falso
function nombreEnTar(t) {
  let id = null;
  for (let p = 0; p + 512 <= t.length && t[p];) {
    const nombre = t.toString('latin1', p, p + 100).split('\0')[0].replace(/^\.?\//, ''), n = parseInt(t.toString('latin1', p + 124, p + 136), 8) || 0, tipo = t[p + 156];
    if (n < 0) return null; // un tamaño negativo haría girar el bucle para siempre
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

// El sistema instala en la carpeta que trae el paquete, no en la que dice «control»: las dos tienen que ser la misma app.
// Sin esto, un paquete podría decir que es una app y pisar otra. Se lee data.tar.gz al vuelo, sin escribir nada.
const TOPE_DATOS = 2e9, TOPE_TEXTO = 2e5;
function sitioDeDatos(ruta) {
  const fd = fs.openSync(ruta, 'r');
  try {
    const tam = fs.fstatSync(fd).size, cab = Buffer.alloc(60); let datos = null, controles = 0;
    for (let pos = 8; pos + 60 <= tam;) {
      fs.readSync(fd, cab, 0, 60, pos);
      const nombre = cab.toString('latin1', 0, 16).trim().replace(/\/$/, ''), n = parseInt(cab.toString('latin1', 48, 58), 10);
      if (!(n >= 0) || pos + 60 + n > tam) return null;
      if (nombre.startsWith('control.tar')) controles++;
      if (nombre.startsWith('data.tar')) { if (datos || nombre !== 'data.tar.gz' || !n) return null; datos = { start: pos + 60, end: pos + 59 + n }; }
      pos += 60 + n + (n % 2);
    }
    return controles === 1 ? datos : null;
  } finally { fs.closeSync(fd); }
}
async function coincide(ruta, id) {
  let pasa = false;
  try {
    const sitio = sitioDeDatos(ruta); if (!sitio) return false;
    const gz = zlib.createGunzip(), enlaces = new Set(); stream.pipeline(fs.createReadStream(ruta, sitio), gz, () => {});
    let modo = 'cab', falta = 512, junto = [], total = 0, n = 0, largo = null, destino = null, ficha = false;
    const texto = (b) => b.toString('utf8').split('\0')[0];
    // Cada función devuelve false si el paquete no vale
    const cabecera = (c) => {
      if (!c.some((x) => x)) return true; // bloque vacío: el final o relleno
      if (c[124] & 128) return false;
      n = parseInt(c.toString('latin1', 124, 136), 8) || 0; if (n < 0) return false;
      const tipo = String.fromCharCode(c[156] || 48), bloques = Math.ceil(n / 512) * 512;
      if (tipo === 'g') return false; // cambiaría el nombre de todo lo que sigue
      if (tipo === 'L' || tipo === 'K' || tipo === 'x') { if (!n || n > TOPE_TEXTO) return false; modo = tipo; falta = bloques; return true; }
      const pre = c.toString('latin1', 257, 262) === 'ustar' && c[263] === 48 ? texto(c.subarray(345, 500)) : '';
      const nombre = largo !== null ? largo : (pre ? pre + '/' : '') + texto(c.subarray(0, 100)); largo = null;
      const p = nombre.split('/').filter((x) => x && x !== '.'); if (p.includes('..')) return false;
      const enlace = destino !== null ? destino : texto(c.subarray(157, 257)); destino = null;
      if (tipo === '3' || tipo === '4' || tipo === '6') return false; // ni dispositivos ni tuberías
      // Solo rutas de la propia app (usr/palm/applications/<id>), de sus servicios (usr/palm/services/<id>[.x]) y de su ficha de paquete (usr/palm/packages/<id>); lo de arriba, solo como carpetas
      if (p.length) {
        if (p[0] !== 'usr' || (p.length > 1 && p[1] !== 'palm') || (p.length > 2 && !['applications', 'services', 'packages'].includes(p[2]))) return false;
        if (p.length > 3 && !(p[3] === id || (p[2] === 'services' && p[3].startsWith(id + '.')))) return false;
        if (p.length < 4 && tipo !== '5') return false;
        if (tipo === '1' || tipo === '2') { // el destino de un enlace no puede salir de la carpeta de su dueño
          const q = tipo === '1' ? [] : p.slice(0, -1); if (p.length < 4 || !enlace || enlace.startsWith('/')) return false;
          for (const x of enlace.split('/')) { if (x === '..') q.pop(); else if (x && x !== '.') q.push(x); }
          if (q.length < 4 || q.slice(0, 4).join('/') !== p.slice(0, 4).join('/')) return false;
        }
      }
      for (let i = 1; i < p.length; i++) if (enlaces.has(p.slice(0, i).join('/'))) return false; // nada puede escribirse a través de un enlace
      if (tipo === '2') enlaces.add(p.join('/'));
      if (p[0] === 'usr' && p[1] === 'palm' && p.length > 3) {
        if (p[2] === 'applications' && p.length === 5 && p[4] === 'appinfo.json') { if ((tipo !== '0' && tipo !== '7') || !n || n > TOPE_TEXTO) return false; modo = 'ficha'; falta = bloques; return true; }
      }
      if (bloques && tipo !== '1' && tipo !== '2' && tipo !== '5') { modo = 'salta'; falta = bloques; }
      return true;
    };
    const contenido = (b) => {
      if (modo === 'L') largo = texto(b);
      else if (modo === 'K') destino = texto(b);
      else if (modo === 'x') { // registros «largo clave=valor\n»
        for (let i = 0; i < b.length;) {
          const e = b.indexOf(32, i), l = parseInt(b.toString('latin1', i, e), 10); if (e < 0 || !(l > e - i + 1) || i + l > b.length) return false;
          const r = b.toString('utf8', e + 1, i + l - 1); if (r.startsWith('path=')) largo = r.slice(5); if (r.startsWith('linkpath=')) destino = r.slice(9); if (r.startsWith('size=')) return false;
          i += l;
        }
      } else if (modo === 'ficha') { const a = JSON.parse(b.toString('utf8').replace(/^\uFEFF/, '')); if (!a || a.id !== id) return false; ficha = true; }
      return true;
    };
    for await (const b of gz) {
      total += b.length; if (total > TOPE_DATOS) return false;
      for (let i = 0; i < b.length;) {
        const k = Math.min(falta, b.length - i);
        if (modo !== 'salta') junto.push(b.subarray(i, i + k));
        i += k; falta -= k; if (falta) continue;
        const todo = Buffer.concat(junto), era = modo; junto = []; falta = 512;
        if (era === 'cab') { if (!cabecera(todo)) return false; } else { if (era !== 'salta' && !contenido(todo.subarray(0, n))) return false; modo = 'cab'; }
      }
    }
    pasa = ficha && modo === 'cab' && !junto.length;
  } catch (e) { return false; }
  return pasa;
}
module.exports.coincide = coincide;

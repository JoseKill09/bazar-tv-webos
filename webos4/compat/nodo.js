// Lo que usa el servicio y no existe en Node.js 0.12 (webOS 4.x). Se carga antes que nada. Escrito en ES5.
'use strict';
var fs = require('fs'), path = require('path'), http = require('http'), https = require('https'), tls = require('tls'), zlib = require('zlib');
var crypto = require('crypto'), stream = require('stream');
var nada = function () {};
function pon(o, n, f) { if (!o[n]) Object.defineProperty(o, n, { value: f, writable: true, configurable: true, enumerable: false }); }
function conNombre(e, n) { Object.defineProperty(e, 'name', { value: n, configurable: true, writable: true }); return e; }

// ---------- Buffer
var B = global.Buffer, txtB = B.prototype.toString, ALIAS = { latin1: 'binary' };
B.prototype.toString = function (enc, a, b) { return txtB.call(this, ALIAS[enc] || enc, a, b); };
B.from = function (v, enc) { if (typeof v === 'number') throw new TypeError('Buffer.from'); return typeof v === 'string' ? new B(v, ALIAS[enc] || enc || 'utf8') : new B(v); };
B.alloc = function (n) { var b = new B(n); b.fill(0); return b; };
B.allocUnsafe = function (n) { return new B(n); };
pon(B.prototype, 'subarray', function (a, b) { return this.slice(a, b); });
pon(B.prototype, 'some', Array.prototype.some);
pon(B.prototype, 'indexOf', function (v, i) { for (i = i || 0; i < this.length; i++) if (this[i] === v) return i; return -1; });

// ---------- Archivos
var mkdir = fs.mkdirSync, escribe = fs.writeSync, escribeTodo = fs.writeFileSync;
fs.mkdirSync = function (p, op) {
  if (!op || typeof op !== 'object') return mkdir.call(fs, p, op);
  var modo = op.mode === undefined ? 511 : op.mode;
  if (!op.recursive) return mkdir.call(fs, p, modo);
  try { mkdir.call(fs, p, modo); } catch (e) {
    if (e.code === 'ENOENT' && path.dirname(p) !== p) { fs.mkdirSync(path.dirname(p), op); return mkdir.call(fs, p, modo); }
    var es = false; try { es = fs.statSync(p).isDirectory(); } catch (x) { /* no está */ } if (!es) throw e;
  }
};
fs.mkdtempSync = fs.mkdtempSync || function (pre) {
  for (var i = 0; ; i++) { var p = pre + crypto.randomBytes(5).toString('hex').slice(0, 6); try { mkdir.call(fs, p, 448); return p; } catch (e) { if (e.code !== 'EEXIST' || i > 20) throw e; } }
};
fs.rmSync = fs.rmSync || function (p, op) {
  op = op || {}; var s; try { s = fs.lstatSync(p); } catch (e) { if (op.force && e.code === 'ENOENT') return; throw e; }
  if (!s.isDirectory()) return fs.unlinkSync(p);
  if (op.recursive) fs.readdirSync(p).forEach(function (f) { fs.rmSync(path.join(p, f), op); });
  fs.rmdirSync(p);
};
fs.writeSync = function (fd, b, a, n, pos) { if (B.isBuffer(b) && a === undefined) return b.length ? escribe.call(fs, fd, b, 0, b.length, null) : 0; return escribe.apply(fs, arguments); };
fs.writeFileSync = function (f, d, op) {
  if (typeof f !== 'number') return escribeTodo.call(fs, f, d, op);
  var b = B.isBuffer(d) ? d : new B(String(d), 'utf8'), n = 0; while (n < b.length) n += escribe.call(fs, f, b, n, b.length - n, null);
};
if (!('ctimeMs' in fs.Stats.prototype)) Object.defineProperty(fs.Stats.prototype, 'ctimeMs', { get: function () { return +this.ctime; } });

// ---------- Cifrado
[crypto.Hash, crypto.Hmac].forEach(function (K) { var u = K.prototype.update; K.prototype.update = function (d, enc) { return u.call(this, d, typeof d === 'string' ? enc || 'utf8' : enc); }; }); // en 0.12 el texto se tomaba como «binary»
crypto.timingSafeEqual = crypto.timingSafeEqual || function (a, b) { if (a.length !== b.length) throw new RangeError('Input buffers must have the same length'); var d = 0; for (var i = 0; i < a.length; i++) d |= a[i] ^ b[i]; return d === 0; };
crypto.randomInt = crypto.randomInt || function (a, b) { var n = b - a, tope = 4294967296 - 4294967296 % n, x; do x = crypto.randomBytes(4).readUInt32BE(0); while (x >= tope); return a + x % n; };
crypto.createPublicKey = crypto.createPublicKey || function (o) { return '-----BEGIN PUBLIC KEY-----\n' + o.key.toString('base64').replace(/(.{64})/g, '$1\n') + '\n-----END PUBLIC KEY-----\n'; };
crypto.verify = crypto.verify || function (alg, d, k, f) { var v = crypto.createVerify(alg); v.update(d); return v.verify(k.key || k, f); };

// ---------- gunzipSync con tope de salida (un paquete hostil no puede llenar la memoria)
var gunzip = zlib.gunzipSync;
zlib.gunzipSync = function (b, op) {
  var tope = op && op.maxOutputLength; if (!tope) return gunzip.call(zlib, b, op);
  var z = new zlib.Gunzip(), partes = [], n = 0, T = 4096;
  z.on('error', nada);
  for (var i = 0; i < b.length; i += T) { var s = z._processChunk(b.slice(i, i + T), i + T >= b.length ? zlib.Z_FINISH : zlib.Z_NO_FLUSH); n += s.length; if (n > tope) throw new RangeError('demasiado grande'); partes.push(s); }
  return B.concat(partes);
};

// ---------- Un gzip cortado es un error (0.12 lo da por bueno y entrega lo que alcanzó a descomprimir)
// El final de un gzip dice cuántos bytes salen al descomprimir (módulo 2^32): si no coincide con lo que salió, faltaba el final.
var creaGunzip = zlib.createGunzip;
zlib.createGunzip = function (o) {
  var z = creaGunzip.call(zlib, o), cola = new B(0), salida = 0, transforma = z._transform, vacia = z._flush, mete = z.push;
  z._transform = function (c, e, cb) {
    if (c && c.length) { cola = c.length >= 8 ? c.slice(c.length - 8) : B.concat([cola, c]); if (cola.length > 8) cola = cola.slice(cola.length - 8); }
    return transforma.call(this, c, e, cb);
  };
  z.push = function (c) { if (c && c.length) salida += c.length; return mete.apply(this, arguments); };
  z._flush = function (cb) {
    var s = this; vacia.call(this, function (e) {
      if (!e && !s._hadError && (cola.length < 8 || salida % 4294967296 !== cola.readUInt32LE(4))) { e = new Error('unexpected end of file'); e.errno = -5; e.code = 'Z_BUF_ERROR'; }
      cb(e);
    });
  };
  return z;
};

// ---------- «for await» sobre flujos
function iterador(s, vigila) {
  var fin = !!(s._readableState && s._readableState.endEmitted), fallo = null, espera = null;
  function avisa() { if (espera) { var e = espera; espera = null; e(); } }
  function cae(e) { if (!fallo && !fin) fallo = e || new Error('terminated'); avisa(); }
  var corte = function () { if (!s.complete) cae(new TypeError('terminated')); };
  s.on('readable', avisa); s.on('error', cae); s.on('end', function () { if (s instanceof http.IncomingMessage && !s.complete) return corte(); fin = true; avisa(); });
  if (s instanceof http.IncomingMessage) { s.on('aborted', corte); s.on('close', corte); }
  if (vigila) vigila(cae);
  function suelta() {
    if (fin) return; var f = s._fuente || s;
    if (s instanceof http.IncomingMessage && s.method) s.resume(); // petición recibida: hay que poder contestarla
    else if (f.destroy) f.destroy();
  }
  return {
    next: function () {
      return new Promise(function (si, no) {
        (function mira() {
          if (fallo) return no(fallo);
          var b = s.read(); if (b !== null) return si({ value: b, done: false });
          if (fin) return si({ value: undefined, done: true });
          espera = mira;
        })();
      });
    },
    'return': function (v) { suelta(); return Promise.resolve({ value: v, done: true }); }
  };
}
pon(stream.Readable.prototype, Symbol.asyncIterator, function () { return iterador(this); });
stream.pipeline = stream.pipeline || function (a, b, fin) { b._fuente = a; a.on('error', function (e) { b.emit('error', e); }); b.on('error', function (e) { a.destroy && a.destroy(); fin(e); }); b.on('end', function () { fin(); }); return a.pipe(b); };

// ---------- Conexiones seguras: certificados raíz de hoy (los de 0.12 son de 2015). TODA conexión TLS que no pida su propio ca/key/cert/pfx usa
// este único contexto: el servicio solo hace de cliente, así que son todas. Nunca se desactiva la comprobación del certificado ni la del nombre.
var contexto = null, creaContexto = tls.createSecureContext;
function seguro() {
  if (!contexto) { var ca = require('./raices.json'); if (process.env.BAZAR_CA && process.env.BAZAR_SIMULADO === '1') ca = ca.concat(fs.readFileSync(process.env.BAZAR_CA, 'utf8').split(/(?=-----BEGIN)/).filter(function (c) { return /BEGIN/.test(c); })); contexto = creaContexto.call(tls, { ca: ca }); }
  return contexto;
}
tls.createSecureContext = function (op, c) { return op && (op.ca || op.key || op.cert || op.pfx) ? creaContexto.call(tls, op, c) : seguro(); };

// ---------- http y https tal como los usa red.js (Node 12 en adelante)
// 1. request(url, opciones, cb): en 0.12 solo existe request(opciones, cb). La URL puede ser texto o un objeto URL.
function dirige(a, b, c) {
  if (typeof a === 'string' || (a && typeof a.href === 'string' && typeof a.hostname === 'string' && typeof a.pathname === 'string')) {
    var u = typeof a === 'string' ? new URL(a) : a, o = {}, k, h = u.hostname.replace(/^\[|\]$/g, '');
    if (typeof b === 'function') { c = b; b = null; }
    o.protocol = u.protocol; o.hostname = h; o.host = h; o.port = u.port || undefined; o.path = (u.pathname || '/') + (u.search || '');
    if (u.username || u.password) o.auth = decodeURIComponent(u.username) + ':' + decodeURIComponent(u.password);
    for (k in b || {}) o[k] = b[k];
    return [o, c];
  }
  return [a, typeof b === 'function' ? b : c];
}
function envuelve(m, esHttps) {
  var pide = m.request;
  m.request = function (a, b, c) {
    var x = dirige(a, b, c), o = x[0], q;
    if (esHttps) { // la comprobación del certificado y del nombre no se puede apagar desde fuera (ni con NODE_TLS_REJECT_UNAUTHORIZED=0)
      var k, copia = {}; for (k in o) copia[k] = o[k]; o = copia; o.rejectUnauthorized = true; o.checkServerIdentity = tls.checkServerIdentity;
      if (!o.servername && !/^[\d.]+$|:/.test(o.hostname || o.host || '')) o.servername = o.hostname || o.host;
    }
    q = pide.call(m, o, x[1]);
    // 2. req.reusedSocket (Node 13+): se sabe si la conexión ya había servido a otra petición. Una conexión en reposo que se corta no puede tirar el servicio
    if (q.reusedSocket === undefined) { q.reusedSocket = false; q.on('socket', function (s) { q.reusedSocket = !!s._bazarVisto; if (!s._bazarVisto) { s._bazarVisto = true; s.on('error', nada); } }); } // https.request llama a http.request: se marca una sola vez
    return q;
  };
  m.get = function (a, b, c) { var q = m.request(a, b, c); q.end(); return q; };
}
envuelve(http, false); envuelve(https, true);
// 3. req.destroy() (en 0.12 solo abort()) y destroy() de zlib. Cerrar un flujo de zlib de 0.12 con una escritura en marcha aborta TODO el proceso
// («close is pending»): destroy() solo lo suelta (sin entrada ni errores sin atender) y lo libera el recolector de basura.
pon(http.ClientRequest.prototype, 'destroy', function () { this.abort(); });
pon(zlib.Gunzip.prototype, 'destroy', function () { this.on('error', nada); if (this.unpipe) this.unpipe(); });
// 4. «aborted» solo sale con el mensaje incompleto (en 0.12 sale también si ya llegó entero pero aún no se había leído)
var emiteMensaje = http.IncomingMessage.prototype.emit;
http.IncomingMessage.prototype.emit = function (ev) { if (ev === 'aborted' && this.complete) return false; return emiteMensaje.apply(this, arguments); };
// 5. Opción «lookup» (traducir el nombre a una dirección): net.connect de 0.12 no la admite y tls.connect no la pasa. Se aplica durante la llamada,
// que en 0.12 resuelve el nombre sin esperar. La función recibe lo mismo que dns.lookup y la dirección que dé es la que se usa para conectar.
function conLookup(Ag) {
  var crea = Ag.prototype.createConnection;
  Ag.prototype.createConnection = function (op) {
    var l = op && op.lookup; if (typeof l !== 'function') return crea.apply(this, arguments);
    var dns = require('dns'), antes = dns.lookup, uno = function (h, o, cb) { dns.lookup = antes; if (typeof o === 'function') { cb = o; o = {}; } return l(h, o, cb); };
    dns.lookup = uno;
    try { return crea.apply(this, arguments); } finally { if (dns.lookup === uno) dns.lookup = antes; }
  };
}
conLookup(http.Agent); conLookup(https.Agent);

// ---------- Carpeta de datos: la primera en la que se pueda escribir
exports.carpetaDatos = function () {
  var l = ['/media/internal/.bazar-tv', path.join(__dirname, '.datos'), '/tmp/.bazar-tv-datos'];
  for (var i = 0; i < l.length; i++) try { fs.mkdirSync(l[i], { recursive: true, mode: 448 }); var f = path.join(l[i], '.prueba'); fs.writeFileSync(f, ''); fs.unlinkSync(f); return l[i]; } catch (e) { console.error('datos', l[i], e.code); }
  return l[0];
};

// Lo que usa el servicio y no existe en Node.js 0.12 (webOS 4.x). Se carga antes que nada. Escrito en ES5.
'use strict';
var fs = require('fs'), path = require('path'), http = require('http'), https = require('https'), tls = require('tls'), zlib = require('zlib');
var crypto = require('crypto'), cp = require('child_process'), stream = require('stream'), events = require('events');
var nada = function () {};
function pon(o, n, f) { if (!o[n]) Object.defineProperty(o, n, { value: f, writable: true, configurable: true, enumerable: false }); }
function conNombre(e, n) { Object.defineProperty(e, 'name', { value: n, configurable: true, writable: true }); return e; }

// ---------- Buffer
var B = global.Buffer, txtB = B.prototype.toString, ALIAS = { latin1: 'binary' };
B.prototype.toString = function (enc, a, b) {
  if (enc === 'base64url') return txtB.call(this, 'base64', a, b).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
  return txtB.call(this, ALIAS[enc] || enc, a, b);
};
B.from = function (v, enc) { if (typeof v === 'number') throw new TypeError('Buffer.from'); return typeof v === 'string' ? new B(enc === 'base64url' ? v.replace(/-/g, '+').replace(/_/g, '/') : v, enc === 'base64url' ? 'base64' : ALIAS[enc] || enc || 'utf8') : new B(v); };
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
// Espacio libre: lo dice «df». Se recuerda un momento, porque se pregunta en cada consulta de la interfaz. Lo ya sabido lo renueva el lanzador
var libres = {}, lanzador = require('./lanzador');
function leeDf(s) { var m = /(\d+)\s+(\d+)\s+(\d+)\s+\d+%/.exec(s); return m ? { blocks: +m[1], bavail: +m[3], bsize: 1024 } : null; }
fs.statfsSync = fs.statfsSync || function (p) {
  var r = libres[p];
  if (r && r.s && lanzador.hayAyudante()) {
    if (Math.abs(Date.now() - r.t) > 3000 && !r.pide) {
      r.pide = true;
      lanzador.execFile('df', ['-k', p], { timeout: 4000, maxBuffer: 1e5 }, function (e, out) { r.pide = false; r.t = Date.now(); r.s = (!e && leeDf(out)) || r.s; });
    }
    return r.s;
  }
  if (!r || Math.abs(Date.now() - r.t) > (r.s ? 3000 : 60000)) {
    r = libres[p] = { t: Date.now(), s: null };
    try { r.s = leeDf(cp.execFileSync('df', ['-k', p], { timeout: 4000, stdio: ['ignore', 'pipe', 'ignore'] }).toString()); } catch (e) { /* sin df: no se sabe */ }
  }
  if (!r.s) throw new Error('statfs'); return r.s;
};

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

// ---------- AbortController y AbortSignal
function Senal() { this.aborted = false; this.reason = undefined; this._l = []; }
Senal.prototype.addEventListener = function (t, f) { this._l.push(f); };
Senal.prototype.removeEventListener = function (t, f) { this._l = this._l.filter(function (x) { return x !== f; }); };
Senal.prototype._corta = function (r) { if (this.aborted) return; this.aborted = true; this.reason = r || conNombre(new Error('This operation was aborted'), 'AbortError'); var l = this._l; this._l = []; l.forEach(function (f) { f({ type: 'abort' }); }); };
Senal.timeout = function (ms) { var s = new Senal(); setTimeout(function () { s._corta(conNombre(new Error('The operation was aborted due to timeout'), 'TimeoutError')); }, ms).unref(); return s; };
Senal.any = function (l) { var s = new Senal(); l.forEach(function (x) { if (x.aborted) s._corta(x.reason); else x.addEventListener('abort', function () { s._corta(x.reason); }); }); return s; };
global.AbortSignal = Senal;
global.AbortController = function () { this.signal = new Senal(); };
global.AbortController.prototype.abort = function (r) { this.signal._corta(r); };

// ---------- Conexiones seguras: certificados raíz de hoy (los de 0.12 son de 2015) y un solo contexto para todas
var contexto = null, creaContexto = tls.createSecureContext;
function seguro() {
  if (!contexto) { var ca = require('./raices.json'); if (process.env.BAZAR_CA && process.env.BAZAR_SIMULADO === '1') ca = ca.concat(fs.readFileSync(process.env.BAZAR_CA, 'utf8').split(/(?=-----BEGIN)/).filter(function (c) { return /BEGIN/.test(c); })); contexto = creaContexto.call(tls, { ca: ca }); }
  return contexto;
}
tls.createSecureContext = function (op, c) { return op && op.contextoBazar ? seguro() : creaContexto.call(tls, op, c); };

// ---------- fetch (solo lo que usa la tienda: GET, redirecciones a mano, cancelación y cuerpo por trozos)
var agentes = { 'http:': new http.Agent({ keepAlive: true, maxFreeSockets: 8 }), 'https:': new https.Agent({ keepAlive: true, maxFreeSockets: 8 }) };
function cabeceras(h) { return { get: function (n) { var v = h[String(n).toLowerCase()]; return v === undefined ? null : Array.isArray(v) ? v.join(', ') : v; } }; }
function respuesta(res, senal, suelta) {
  var enc = String(res.headers['content-encoding'] || '').toLowerCase(), s = res, cae = nada;
  if (/^(x-)?gzip$|^deflate$/.test(enc) && res.statusCode !== 304 && res.statusCode !== 204) {
    s = zlib.createUnzip(); s._fuente = res; res.pipe(s);
    var corte = function () { if (!res.complete) s.emit('error', new TypeError('terminated')); }; res.on('aborted', corte); res.on('error', corte); s.on('error', nada);
  }
  res.on('error', nada); res.on('end', suelta);
  if (senal) senal.addEventListener('abort', function () { cae(senal.reason); });
  var cuerpo = { cancel: function () { suelta(); if (Number(res.headers['content-length']) < 65536 && s === res) res.resume(); else res.destroy(); return Promise.resolve(); } };
  cuerpo[Symbol.asyncIterator] = function () { return iterador(s, function (f) { cae = f; if (senal && senal.aborted) f(senal.reason); }); };
  return { status: res.statusCode, ok: res.statusCode >= 200 && res.statusCode < 300, headers: cabeceras(res.headers), body: cuerpo };
}
function pide(url, op, repetida) {
  return new Promise(function (si, no) {
    var u = new URL(url), senal = op.signal, h = { Accept: '*/*' }, k, hecho = false, usada = false;
    if (senal && senal.aborted) return no(senal.reason);
    for (k in op.headers || {}) h[k] = op.headers[k];
    if (!h['Accept-Encoding']) h['Accept-Encoding'] = h.Range ? 'identity' : 'gzip, deflate';
    var o = { hostname: u.hostname, host: u.hostname, port: u.port || (u.protocol === 'https:' ? 443 : 80), path: u.pathname + u.search, method: 'GET', headers: h, agent: repetida ? false : agentes[u.protocol] };
    if (u.protocol === 'https:') { o.servername = u.hostname; o.contextoBazar = true; }
    var q = (u.protocol === 'https:' ? https : http).request(o);
    var corta = function () { q.abort(); if (!hecho) { hecho = true; no(senal.reason); } }, suelta = function () { if (senal) senal.removeEventListener('abort', corta); };
    if (senal) senal.addEventListener('abort', corta);
    q.on('socket', function (s) { usada = !!s._bazar; if (!usada) { s._bazar = true; s.on('error', nada); } }); // una conexión en reposo que se corta no puede tirar el servicio
    q.on('response', function (res) { if (hecho) return res.destroy(); hecho = true; si(respuesta(res, senal, suelta)); });
    q.on('error', function (e) {
      if (hecho) return; hecho = true; suelta();
      if (usada && !repetida) return pide(url, op, true).then(si, no); // el servidor cerró la conexión que se iba a reutilizar
      var x = new TypeError('fetch failed'); x.cause = e; if (/CERT|SSL|certificate/i.test((e.code || '') + e.message)) console.error('TLS', u.hostname, e.code || e.message); no(x);
    });
    q.end();
  });
}
global.fetch = function (url, op) { return pide(url, op || {}, false); };

// ---------- Servidor: cerrar también las conexiones abiertas
var creaServidor = http.createServer;
http.createServer = function (f) {
  var s = creaServidor.call(http, f), l = [];
  s.on('connection', function (c) { l.push(c); c.on('close', function () { l.splice(l.indexOf(c), 1); }); });
  if (!s.closeAllConnections) s.closeAllConnections = function () { l.slice().forEach(function (c) { c.destroy(); }); };
  return s;
};

// ---------- Carpeta de datos: la primera en la que se pueda escribir
exports.carpetaDatos = function () {
  var l = ['/media/internal/.bazar-tv', path.join(__dirname, '.datos'), '/tmp/.bazar-tv-datos'];
  for (var i = 0; i < l.length; i++) try { fs.mkdirSync(l[i], { recursive: true, mode: 448 }); var f = path.join(l[i], '.prueba'); fs.writeFileSync(f, ''); fs.unlinkSync(f); return l[i]; } catch (e) { console.error('datos', l[i], e.code); }
  return l[0];
};

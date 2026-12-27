// Red del servicio con http/https de Node, igual en Node 12.21, 16 y 20 (sin fetch ni AbortController, que no existen en las viejas).
// Una sola función, abre(): sigue las redirecciones a mano (cada salto validado), un plazo que cubre cabeceras Y cuerpo, y cancelación en cualquier momento.
// Devuelve algo con la misma forma que usaba el resto: status, ok, headers.get(n), body (for await) y descarta().
// Un cuerpo cortado antes de tiempo es un error («corte»), nunca un archivo dado por bueno. Los certificados los valida Node; aquí no se toca.
const http = require('http'), https = require('https'), zlib = require('zlib'), dns = require('dns');
const C = require('./catalogo');

const error = (nombre, mensaje, extra) => Object.assign(new Error(mensaje), { name: nombre }, extra);
const vencido = () => error('TimeoutError', 'The operation was aborted due to timeout');
const abortado = () => error('AbortError', 'This operation was aborted');
const cortado = () => error('Error', 'La conexión se cortó', { corte: true });
const ilegible = () => error('Error', 'La respuesta no se pudo leer');
const sinUso = () => {};

// Cancelación mínima (AbortController no existe en Node 12): corte.aborted, corte.abort() y corte.alAbortar(fn) (devuelve cómo quitar el aviso)
function corte() {
  const avisos = [];
  const c = {
    aborted: false,
    abort() { if (c.aborted) return; c.aborted = true; for (const f of avisos.splice(0)) try { f(); } catch (e) { /* un aviso roto no impide los demás */ } },
    alAbortar(f) { if (c.aborted) { f(); return sinUso; } avisos.push(f); return () => { const i = avisos.indexOf(f); if (i >= 0) avisos.splice(i, 1); }; }
  };
  return c;
}

// Con conexiones reutilizables (sin ellas, cada manifiesto del catálogo costaría otro saludo TLS en una tele lenta). Los sockets libres no mantienen vivo el proceso.
const AGENTES = { 'http:': new http.Agent({ keepAlive: true, maxSockets: 32, maxFreeSockets: 8 }), 'https:': new https.Agent({ keepAlive: true, maxSockets: 32, maxFreeSockets: 8 }) };
let vivas = 0; // peticiones sin terminar (para las pruebas: tienen que quedar a 0)

// Resolución propia: la dirección que se valida es la misma a la que se conecta (sin hueco para un cambio de DNS entre comprobar y conectar).
// Valen las dos formas de respuesta de Node (una dirección, o todas con opts.all en Node 20+). Los nombres que dan una IP privada se rechazan.
const PROHIBIDA = 'Esta dirección no está permitida (red privada)';
const prohibida = () => error('Error', PROHIBIDA, { prohibida: true });
function resuelve(host, opts, cb) {
  if (typeof opts === 'function') { cb = opts; opts = {}; }
  dns.lookup(host, opts, (e, dir, fam) => {
    if (e) return cb(e);
    const lista = Array.isArray(dir) ? dir.map((x) => x.address) : [dir];
    if (lista.some((x) => C.privada(x) && !C.hostLocal(x))) return cb(Object.assign(prohibida(), { code: 'EPRIVADA' }));
    cb(null, dir, fam);
  });
}

// Una sola petición. Si una conexión reutilizada falla antes de recibir nada (el servidor la había cerrado), se repite una vez con una nueva.
function salto(u, cab, ctl, repetida) {
  return new Promise((si, no) => {
    const req = (u.protocol === 'https:' ? https : http).request(u, { method: 'GET', headers: cab, agent: AGENTES[u.protocol], lookup: resuelve });
    ctl.req = req;
    req.on('error', (e) => {
      if (ctl.cerrado) return;
      if (req.reusedSocket && !repetida && !ctl.res) return si(salto(u, cab, ctl, true));
      no(e && e.code === 'EPRIVADA' ? prohibida() : Object.assign(new Error('No se pudo conectar'), { causa: e && (e.code || e.message) }));
    });
    req.on('response', (res) => { ctl.res = res; res.on('error', sinUso); si(res); });
    req.end();
  });
}

// El cuerpo de una redirección se tira leyéndolo, no cortando: así la conexión vuelve al grupo. Cortarla costaba 170 saludos TLS de más
// con GitHub y el doble de tiempo al leer el catálogo (medido en la tele). Si es grande o lento, se corta.
function vacia(res) {
  let n = 0; const reloj = setTimeout(() => res.destroy(), 3000); reloj.unref();
  res.on('data', (b) => { n += b.length; if (n > 65536) res.destroy(); });
  for (const e of ['end', 'close', 'aborted']) res.on(e, () => clearTimeout(reloj));
}

// El cuerpo, como cola propia alimentada por «data»: así no dependemos de cómo cada versión de Node itera un IncomingMessage
function cuerpo(res, ctl, sin) {
  const cola = []; let espera = null, fin = false, recibidos = 0;
  const largo = /^\d+$/.test(String(res.headers['content-length'] || '')) ? Number(res.headers['content-length']) : -1;
  const despierta = () => { if (espera) { const f = espera; espera = null; f(); } };
  ctl.despierta = despierta;
  const cod = String(res.headers['content-encoding'] || '').toLowerCase().trim();
  let fuente = res;
  if (!sin && (cod === 'gzip' || cod === 'x-gzip')) {
    const gz = zlib.createGunzip(); ctl.gz = gz;
    gz.on('error', (e) => ctl.termina(e && (e.code === 'Z_BUF_ERROR' || /unexpected end/i.test(e.message)) ? cortado() : ilegible()));
    res.pipe(gz); fuente = gz;
  } else if (!sin && cod && cod !== 'identity') { ctl.termina(ilegible()); return { [Symbol.asyncIterator]: () => iterador() }; }
  const recibe = fuente === res;
  fuente.on('data', (b) => { if (recibe) recibidos += b.length; cola.push(b); fuente.pause(); despierta(); });
  fuente.on('end', () => { if (recibe && largo >= 0 && recibidos !== largo) return ctl.termina(cortado()); fin = true; ctl.acaba(); despierta(); });
  // «aborted» solo sale con el mensaje incompleto; «close» puede llegar con todo recibido pero aún sin leer (por eso se mira complete)
  res.on('aborted', () => ctl.termina(cortado()));
  res.on('close', () => { if (!res.complete) ctl.termina(cortado()); });
  res.on('error', () => ctl.termina(cortado()));
  if (sin) { res.resume(); fin = true; ctl.acaba(); }
  function iterador() {
    return {
      async next() {
        for (;;) {
          if (cola.length) return { value: cola.shift(), done: false };
          if (ctl.error) throw ctl.error;
          if (fin) return { value: undefined, done: true };
          if (ctl.cerrado) throw abortado();
          fuente.resume();
          await new Promise((si) => { espera = si; });
        }
      },
      async return() { ctl.descarta(); return { value: undefined, done: true }; }
    };
  }
  return { [Symbol.asyncIterator]: iterador };
}

function respuestaData(url) {
  const m = /^data:([^,]*),([\s\S]*)$/i.exec(url);
  if (!m || url.length > 200000) throw new Error('Dirección no válida');
  let datos; try { datos = /;base64$/i.test(m[1]) ? Buffer.from(m[2], 'base64') : Buffer.from(decodeURIComponent(m[2])); } catch (e) { throw new Error('Dirección no válida'); }
  const tipo = m[1].replace(/;base64$/i, '') || 'text/plain'; let leido = false;
  return { status: 200, ok: true, url, headers: { get: (n) => (String(n).toLowerCase() === 'content-type' ? tipo : null) }, descarta() { leido = true; },
    body: { [Symbol.asyncIterator]: () => ({ next: async () => (leido ? { value: undefined, done: true } : (leido = true, { value: datos, done: false })), return: async () => { leido = true; return { value: undefined, done: true }; } }) } };
}

// op: ms (plazo total), corte, cabeceras, tolera (códigos no OK que también se devuelven), identidad (sin compresión: IPK), agente (User-Agent)
async function abre(url, op = {}) {
  if (/^data:/i.test(url)) return respuestaData(url);
  const cabeceras = op.cabeceras || {}, tolera = op.tolera || [], conRango = Object.keys(cabeceras).some((k) => k.toLowerCase() === 'range');
  const base = { 'User-Agent': op.agente || 'BazarTV', Accept: '*/*', 'Accept-Encoding': op.identidad || conRango ? 'identity' : 'gzip' };
  const ctl = { cerrado: false, terminado: false, error: null, req: null, res: null, gz: null, drena: null, reloj: null, sacaCorte: null, despierta: null }; let cae;
  const caida = new Promise((_, no) => { cae = no; }); caida.catch(sinUso);
  vivas++;
  const limpia = () => { if (ctl.terminado) return; ctl.terminado = true; vivas--; clearTimeout(ctl.reloj); if (ctl.sacaCorte) ctl.sacaCorte(); };
  // Terminar con error (o, con e === null, descartar): se destruyen los sockets y nada se queda vivo
  ctl.termina = (e) => {
    if (ctl.cerrado) return; ctl.cerrado = true; ctl.error = e; limpia();
    for (const x of [ctl.gz, ctl.res, ctl.req, ctl.drena]) if (x) try { x.destroy(); } catch (z) { /* ya cerrado */ }
    cae(e || abortado()); if (ctl.despierta) ctl.despierta();
  };
  ctl.acaba = () => { limpia(); }; // cuerpo entero recibido: nada que destruir (la conexión vuelve al grupo)
  ctl.descarta = () => { if (!ctl.cerrado && !ctl.terminado) ctl.termina(null); };
  ctl.reloj = setTimeout(() => ctl.termina(vencido()), op.ms || 25000); ctl.reloj.unref();
  if (op.corte) ctl.sacaCorte = op.corte.alAbortar(() => ctl.termina(abortado()));
  try {
    for (let n = 0; n < 8; n++) { // las redirecciones se siguen a mano para que ningún salto pase por http
      if (ctl.error) throw ctl.error;
      let u; try { u = new URL(url); } catch (e) { throw new Error('Dirección no válida'); }
      if (u.protocol === 'https:' && C.privada(u.hostname) && !C.hostLocal(u.hostname)) throw prohibida(); // IP escrita en la dirección: lookup no se llama con ellas
      if (!C.enlace(url)) throw new Error(n ? 'Redirección a una conexión no segura' : 'La dirección tiene que empezar por https://');
      ctl.res = null;
      const p = salto(u, Object.assign({}, base, cabeceras), ctl); p.catch(sinUso);
      const res = await Promise.race([p, caida]), estado = res.statusCode, ok = estado >= 200 && estado < 300;
      if (ok || tolera.includes(estado)) {
        const sin = estado === 204 || estado === 304 || res.headers['content-length'] === '0';
        const body = cuerpo(res, ctl, sin);
        return { status: estado, ok, url, descarta: ctl.descarta, body, headers: { get: (h) => { const v = res.headers[String(h).toLowerCase()]; return v === undefined ? null : Array.isArray(v) ? v.join(', ') : String(v); } } };
      }
      const sitio = res.headers.location, sigue = [301, 302, 303, 307, 308].includes(estado) && !!sitio; ctl.res = null;
      ctl.req = null; vacia(res); // también con un 404: su conexión se aprovecha para lo siguiente
      if (!sigue) throw new Error('HTTP ' + estado);
      ctl.drena = res; // si se cancela o vence el plazo, esta conexión se cierra con lo demás
      try { const d = new URL(sitio, url); if (d.protocol === 'https:' && C.privada(d.hostname) && !C.hostLocal(d.hostname)) throw prohibida(); } catch (e) { if (e.prohibida) throw e; } // la redirección a una IP privada se dice con su motivo
      url = C.enlace(sitio, url);
      if (!url || url.startsWith('data:')) throw new Error('Redirección a una conexión no segura');
    }
    throw new Error('Demasiadas redirecciones');
  } catch (e) { const f = ctl.error || e; ctl.termina(f); throw f; }
}

module.exports = { abre, corte, resuelve, vivas: () => vivas, cierra: () => { for (const a of Object.values(AGENTES)) a.destroy(); } };

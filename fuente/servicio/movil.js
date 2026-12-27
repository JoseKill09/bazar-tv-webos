// Puerta de la red de casa para el teléfono. Cerrada salvo que la actives en la tele.
// Solo sirve la web del móvil y una parte de la API, siempre con un teléfono emparejado.
const http = require('http'), fs = require('fs'), path = require('path'), os = require('os');
const WEB = { '/': ['index.html', 'text/html; charset=utf-8'], '/movil.js': ['movil.js', 'text/javascript; charset=utf-8'], '/idiomas.js': ['idiomas.js', 'text/javascript; charset=utf-8'], '/relevancia.js': ['relevancia.js', 'text/javascript; charset=utf-8'], '/movil.css': ['movil.css', 'text/css; charset=utf-8'], '/icono.png': ['icono.png', 'image/png'], '/manifest.json': ['manifest.json', 'application/manifest+json'] };
const DEL_TELEFONO = new Set(['GET estado', 'GET catalogo', 'GET app', 'GET novedades', 'GET repos', 'GET copia', 'GET historial', 'POST instalar', 'POST desinstalar', 'POST abrir', 'POST cancelar', 'POST refrescar', 'POST repo', 'POST restaurar', 'POST olvidar', 'POST marca', 'POST volver', 'POST categoria', 'POST ipk/enlace']);
const CSP = "default-src 'none'; script-src 'self'; style-src 'self'; font-src 'self'; img-src 'self' https: data:; connect-src 'self'; manifest-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'";
const propias = () => Object.values(os.networkInterfaces()).flat().filter((i) => i && i.family === 'IPv4' && !i.internal);
// La dirección de casa (no la de puentes internos)
function direccion() {
  const l = propias().map((i) => i.address);
  return l.find((a) => /^192\.168\./.test(a)) || l.find((a) => /^10\./.test(a)) || l.find((a) => /^172\.(1[6-9]|2\d|3[01])\./.test(a)) || '';
}
module.exports = function crea({ api, cuerpo, recibeIpk, pareja, carpeta, puertoBase, escuchaEn, direccionFija }) {
  let servidor = null, puerto = 0; const conexiones = new Set();
  async function atiende(q, r) {
    r.setHeader('X-Content-Type-Options', 'nosniff'); r.setHeader('Referrer-Policy', 'no-referrer'); r.setHeader('Content-Security-Policy', CSP);
    const manda = (c, o) => { if (r.headersSent || r.destroyed) return; r.statusCode = c; r.setHeader('Content-Type', 'application/json; charset=utf-8'); r.setHeader('Cache-Control', 'no-store'); if (c === 413) r.setHeader('Connection', 'close'); r.end(JSON.stringify(o)); };
    try {
      const anfitrion = q.headers.host || '', permitidos = [direccionFija || '', ...propias().map((i) => i.address)].filter(Boolean).map((a) => a + ':' + puerto);
      if (!permitidos.includes(anfitrion)) return manda(403, { error: 'Dirección no permitida' }); // contra páginas ajenas que se hagan pasar por la tele
      let u; try { u = new URL('http://x' + q.url); } catch (e) { return manda(400, { error: 'Petición ilegible' }); }
      if (!u.pathname.startsWith('/api/')) {
        const w = Object.prototype.hasOwnProperty.call(WEB, u.pathname) ? WEB[u.pathname] : null;
        let b; try { if (q.method !== 'GET' || !w) throw 0; const f = path.join(carpeta, w[0]); b = fs.readFileSync(/^(idiomas|relevancia)\.js$/.test(w[0]) && !fs.existsSync(f) ? path.join(carpeta, '../../comun', w[0]) : f); } catch (e) { r.statusCode = 404; return r.end('No encontrado'); }
        r.setHeader('Content-Type', w[1]); r.setHeader('Cache-Control', 'no-cache'); return r.end(b);
      }
      const clave = q.method + ' ' + u.pathname.slice(5), origen = q.headers.origin;
      if (origen && origen !== 'http://' + anfitrion) return manda(403, { error: 'Origen no permitido' });
      // El único envío que no es JSON: el archivo IPK. Todo lo demás tiene que llegar enseguida
      const archivo = clave === 'POST ipk/archivo';
      if (!archivo) { const plazo = setTimeout(() => q.destroy(), 20000); plazo.unref(); q.on('end', () => clearTimeout(plazo)); r.on('close', () => clearTimeout(plazo)); }
      if (q.method === 'POST' && !archivo && !/^application\/json\b/.test(q.headers['content-type'] || '')) return manda(415, { error: 'Petición ilegible' });
      if (clave === 'GET quien') { const p = pareja.quien(u.searchParams.get('r'), u.searchParams.get('t')); return p ? manda(200, { prueba: p }) : manda(404, { error: 'No existe' }); }
      if (clave === 'POST vincular') { const v = pareja.vincula(await cuerpo(q)); return manda(v.token ? 200 : 403, v); }
      const quien = pareja.busca((q.headers.authorization || '').replace(/^Bearer /, ''));
      if (!quien) return manda(401, { error: 'Este teléfono no está conectado' });
      if (archivo) {
        if (!/^application\/octet-stream\b/.test(q.headers['content-type'] || '')) return manda(415, { error: 'Petición ilegible' });
        return manda(200, await recibeIpk(q, u.searchParams.get('nombre'), quien.nombre));
      }
      if (!DEL_TELEFONO.has(clave)) return manda(404, { error: 'No existe' });
      manda(200, await api[clave](q.method === 'POST' ? await cuerpo(q) : Object.fromEntries(u.searchParams), { nombre: quien.nombre }));
    } catch (e) { if (!e.publico) console.error(q.url, e); if (!q.complete) r.setHeader('Connection', 'close'); manda(e.publico && e.codigo ? e.codigo : 500, e.publico ? Object.assign({ error: e.message }, e.motivo ? { codigo: e.motivo } : {}) : { error: 'Error interno' }); }
  }
  return {
    abre: () => (servidor ? Promise.resolve(puerto) : new Promise((si, no) => {
      const prueba = (p) => {
        const s = http.createServer(atiende);
        s.headersTimeout = 10000; s.requestTimeout = 15 * 60000; s.maxConnections = 40;
        s.on('connection', (k) => { conexiones.add(k); k.on('close', () => conexiones.delete(k)); });
        s.on('error', (e) => (e.code === 'EADDRINUSE' && p < puertoBase + 9 ? prueba(p + 1) : no(e)));
        s.listen(p, escuchaEn, () => { servidor = s; puerto = s.address().port; si(puerto); });
      };
      prueba(puertoBase);
    })),
    cierra() { if (servidor) { servidor.close(); for (const k of conexiones) k.destroy(); conexiones.clear(); /* closeAllConnections() no existe antes de Node 18.2: sin esto, una conexión abierta seguiría sirviendo con la puerta «cerrada» */ servidor = null; puerto = 0; } },
    url: () => { const d = direccionFija || direccion(); return servidor && d ? 'http://' + d + ':' + puerto + '/' : ''; }
  };
};

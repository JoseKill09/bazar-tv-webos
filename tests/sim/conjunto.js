// Dentro del contenedor: repositorios (127.0.0.1:9000), interfaz (:8080) y servicio (:8787). Lo lanza lanzar.py.
const http = require('http'), fs = require('fs'), path = require('path');
const GEN = process.env.SIM_GENERADO, RAIZ = process.env.SIM_FUENTE, KBS = Number(process.env.SIM_KBS) || 400;
const TIPOS = { '.html': 'text/html; charset=utf-8', '.css': 'text/css; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.json': 'application/json', '.png': 'image/png', '.svg': 'image/svg+xml', '.ttf': 'font/ttf' };
function sirve(carpetas, frena) {
  return async (q, r) => {
    const ruta = path.posix.normalize(decodeURIComponent(q.url.split('?')[0])).replace(/\/$/, '/index.html');
    if (ruta === '/github/repos/ejemplo/radio/releases') { r.writeHead(403, { 'x-ratelimit-remaining': '0', 'x-ratelimit-reset': String(Math.floor(Date.now() / 1000) + 60) }); return r.end(); } // prueba del aviso de límite
    const f = carpetas.map((c) => path.join(c, ruta)).find((x) => fs.existsSync(x) && fs.statSync(x).isFile());
    if (!f) { r.statusCode = 404; return r.end('No está'); }
    const b = fs.readFileSync(f); r.setHeader('Content-Type', TIPOS[path.extname(f)] || 'application/octet-stream'); r.setHeader('Content-Length', b.length); r.setHeader('Cache-Control', 'no-store');
    if (!frena || !f.endsWith('.ipk')) return r.end(b);
    for (let i = 0; i < b.length && !r.destroyed; i += KBS * 100) { r.write(b.subarray(i, i + KBS * 100)); await new Promise((si) => setTimeout(si, 100)); }
    r.end();
  };
}
http.createServer(sirve([GEN], true)).listen(9000, '127.0.0.1', () => {
  http.createServer(sirve([path.join(RAIZ, 'tele'), path.join(RAIZ, 'comun')])).listen(8080, '0.0.0.0', () => {
    if (!process.env.SIM_INTERNET) process.env.BAZAR_GITHUB = 'http://127.0.0.1:9000/github';
    if (!process.env.SIM_INTERNET) process.env.BAZAR_REPOS = JSON.stringify([
      { nivel: 'oficial', nombre: 'Repositorio principal', url: 'http://127.0.0.1:9000/principal.json' }, { nivel: 'comunidad', nombre: 'Recopilación de la comunidad', url: 'http://127.0.0.1:9000/comunidad.json' }, { nivel: 'autor', nombre: 'Repositorio caído', url: 'http://127.0.0.1:9000/no-existe.json' }]);
    Object.assign(process.env, { BAZAR_SIMULADO: '1', BAZAR_TELE: path.join(__dirname, 'tele.js'), BAZAR_DATOS: process.env.BAZAR_DATOS || '/tmp/datos' });
    require(path.join(RAIZ, 'servicio/service.js'));
  });
});

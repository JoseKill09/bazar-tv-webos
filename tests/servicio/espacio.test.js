// Espacio libre y limpieza de temporales sin fs.statfsSync ni fs.rmSync (Node 12 y 16): camino de df, sin df y carpetas viejas.
const A = require('node:assert/strict'), fs = require('fs'), path = require('path'), os = require('os');
const { entrada, caso, hasta } = require('./ayuda');
const B = 'org.ejemplo.buena', SIN_STATFS = { BAZAR_SIN_STATFS: '1' };
const instala = async (S) => { const r = await S.post('instalar', { id: B }); A.equal(r.codigo, 200, JSON.stringify(r.d)); return S.fin(r.d.tarea); };

caso('espacio: con df (sin statfs) el servicio sabe cuánto queda, sin bloquear', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] };
  const S = await inicia(['/r.json'], { env: SIN_STATFS });
  const e = await hasta(async () => (await S.get('estado')).espacio, 'lectura de df', 6000); A.ok(e.libre > 0 && e.total >= e.libre, JSON.stringify(e));
  A.equal((await instala(S)).estado, 'hecho');
});
caso('espacio: sin df no se sabe, y no se bloquea ninguna instalación', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] };
  const S = await inicia(['/r.json'], { env: Object.assign({ BAZAR_DF: '/no/existe/df' }, SIN_STATFS) });
  A.equal((await S.get('estado')).espacio, null); A.equal((await instala(S)).estado, 'hecho'); A.equal((await S.get('estado')).espacio, null);
});
caso('temporales viejos de un servicio anterior se retiran al arrancar (sin fs.rmSync en Node 12)', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] };
  const base = fs.mkdtempSync(path.join(os.tmpdir(), 'prueba-')), viejo = path.join(base, 'tmp/bazar-tv-viejo'); fs.mkdirSync(path.join(viejo, 'a/b'), { recursive: true }); fs.writeFileSync(path.join(viejo, 'a/b/x.ipk'), 'x'); fs.symlinkSync('/etc', path.join(viejo, 'enlace'));
  const S = await inicia(['/r.json'], { base }); A.ok(!fs.existsSync(viejo), 'la carpeta vieja sigue ahí'); A.ok(fs.existsSync('/etc/hostname') || fs.existsSync('/etc'), 'no se debe seguir el enlace');
  A.equal((await instala(S)).estado, 'hecho'); A.deepEqual(S.temporales(), []);
});

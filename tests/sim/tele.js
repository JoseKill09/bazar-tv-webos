// Tele simulada: misma interfaz que fuente/servicio/tele.js, sin tocar ninguna tele.
// Con BAZAR_SIM_ESTADO=<archivo.json> el estado vive en disco y los tests pueden leerlo y cambiarlo:
// { instaladas:[{id,version,titulo}], raiz:true|false (por defecto false), retraso:ms, falla:{instala|quita|lista|abre|info: "texto"}, info:{…}, diario:[…] }
const fs = require('fs'), zlib = require('zlib');
const RUTA = process.env.BAZAR_SIM_ESTADO;
const INICIAL = {
  retraso: 900, falla: {}, diario: [], info: { modelName: 'SIMULADA-55', firmwareVersion: '43.10.20', sdkVersion: '11.2.0' },
  instaladas: [{ id: 'tv.bazar.app', version: '1.0.0', titulo: 'Bazar TV' }, { id: 'org.ejemplo.reloj', version: '1.0.0', titulo: 'Reloj de mesa' }, { id: 'org.ejemplo.notas', version: '2.0.1', titulo: 'Notas rápidas' }, { id: 'org.local.propia', version: '0.3.0', titulo: 'App instalada a mano' }]
};
let memoria = INICIAL;
const lee = () => (RUTA ? Object.assign({}, INICIAL, { retraso: 0, instaladas: [] }, JSON.parse(fs.readFileSync(RUTA, 'utf8'))) : memoria);
const guarda = (e) => { if (RUTA) { fs.writeFileSync(RUTA + '.tmp', JSON.stringify(e)); fs.renameSync(RUTA + '.tmp', RUTA); } else memoria = e; };
async function orden(que, dato, fn) {
  let e = lee(); e.diario.push([que, 'inicio', dato]); guarda(e);
  if (que === 'instala' || que === 'quita') await new Promise((si) => setTimeout(si, e.retraso));
  e = lee(); const mal = e.falla[que];
  let r; if (!mal) r = fn(e);
  e.diario.push([que, mal ? 'error' : 'fin', dato]); guarda(e);
  if (mal) throw new Error(mal);
  return r;
}
// Lee un campo del «control» de un IPK creado con herramientas/empaquetar_ipk.py
function version(ruta) {
  const b = fs.readFileSync(ruta);
  for (let p = 8; p + 60 <= b.length;) {
    const n = parseInt(b.toString('latin1', p + 48, p + 58), 10);
    if (b.toString('latin1', p, p + 16).trim() === 'control.tar.gz') return /\nVersion: (\S+)/.exec(zlib.gunzipSync(b.subarray(p + 60, p + 60 + n)).toString('latin1'))[1];
    p += 60 + n + (n % 2);
  }
  throw new Error('IPK ilegible');
}
module.exports = {
  sesion: () => orden('sesion', '', (e) => e.sesion || '120h:00m'),
  renueva: () => orden('renueva', '', (e) => { e.sesion = '999h:59m'; }),
  lista: () => orden('lista', '', (e) => e.instaladas),
  abre: (id) => orden('abre', id, () => ({ returnValue: true })),
  instala: (id, ruta) => orden('instala', id, (e) => { const v = version(ruta), titulo = (e.instaladas.find((x) => x.id === id) || {}).titulo || id; e.instaladas = e.instaladas.filter((x) => x.id !== id).concat({ id, version: v, titulo }); }),
  quita: (id) => orden('quita', id, (e) => { e.instaladas = e.instaladas.filter((x) => x.id !== id); }),
  // Sin diario: se consulta a menudo y no debe ensuciar lo que miran los tests. falla.raiz simula que Homebrew Channel no contesta.
  raiz: async () => { const e = lee(); if (e.falla.raiz) throw new Error(e.falla.raiz); return e.raiz === true; },
  info: () => orden('info', '', (e) => e.info)
};

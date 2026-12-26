// Convierte una copia del servicio para webOS 4.x (Node.js 0.12, ES5). Uso: node convierte.js <carpeta servicio>
const fs = require('fs'), path = require('path'), tls = require('tls'), { X509Certificate } = require('crypto');
const babel = require('@babel/core'), esbuild = require('esbuild');
const serv = process.argv[2], aqui = __dirname;
const lee = (f) => fs.readFileSync(f, 'utf8');
function cambia(f, l) { let t = lee(f); for (const [a, b] of l) { if (t.split(a).length !== 2) throw new Error(`${path.basename(f)}: «${a.slice(0, 60)}» debe aparecer una sola vez`); t = t.replace(a, () => b); } fs.writeFileSync(f, t); }
function traduce(f, targets) {
  const r = babel.transformSync(lee(f), { filename: f, babelrc: false, configFile: false, sourceType: 'script', compact: false, presets: [[require.resolve('@babel/preset-env'), { targets, modules: false }]] });
  fs.writeFileSync(f, r.code + '\n');
}
const junta = (entrada, salida, extra) => esbuild.buildSync(Object.assign({ entryPoints: [path.join(aqui, 'compat', entrada)], outfile: salida, bundle: true, minify: true, target: 'es5', legalComments: 'none', logLevel: 'error', banner: { js: '/* Incluye core-js (MIT, github.com/zloirock/core-js) */' } }, extra));

// ---------- Servicio
cambia(path.join(serv, 'service.js'), [
  ["'/media/internal/.bazar-tv', TMP", "require('./compat').carpetaDatos(), TMP"],
  // La versión oficial no funciona en webOS 4: esta compilación no debe sustituirse a sí misma por ella
  ['const firmaOk = (o) => !!o && C.firmaValida(SIM, YO, o.version, o.sha, o.firma);', 'const firmaOk = (o) => !!process.env.BAZAR_PRUEBA_FIRMA && SIM && !!o && C.firmaValida(SIM, YO, o.version, o.sha, o.firma);'],
  ["'Esta versión de Bazar TV no trae una firma válida: no se instala'", "process.env.BAZAR_PRUEBA_FIRMA ? 'Esta versión de Bazar TV no trae una firma válida: no se instala' : 'Esta es la versión para webOS 4: la oficial no funciona en tu tele'"]
]);
// Si la jaula de la tele no deja usar luna-send-pub, las órdenes van por el bus directamente
cambia(path.join(serv, 'tele.js'), [
  ["if (e) return no(new Error('La tele no responde'));", "if (e && sinLuna(e)) return porBus(uri, params, false, (r) => (r.returnValue === false ? no(new Error(r.errorText || 'La tele rechazó la orden')) : si(r)), no, 15000);\n    if (e) return no(new Error('La tele no responde'));"],
  ["h.on('error', () => acaba(new Error('No se pudo hablar con la tele')));", "h.on('error', (e) => (sinLuna(e) ? porBus(uri, params, true, (r) => { mira(JSON.stringify(r)); return listo; }, acaba, limite) : acaba(new Error('No se pudo hablar con la tele'))));"],
  ["h.on('close', () => {", "h.on('close', () => { if (!h.pid) return;"],
  ['let bus = null;', `let bus = null;
const sinLuna = (e) => e.code === 'ENOENT' || e.code === 'EACCES' || e.code === 126 || e.code === 127;
function porBus(uri, params, sigue, da, no, plazo) {
  let p; try { p = conexion()[sigue ? 'subscribe' : 'call'](uri, JSON.stringify(params || {})); } catch (e) { return no(new Error('No se pudo hablar con la tele')); }
  const t = setTimeout(() => { try { p.cancel(); } catch (e) {} no(new Error('La tele no responde')); }, plazo);
  p.on('response', (m) => { let r; try { r = JSON.parse(m.payload()); } catch (e) { return; } if (da(r) || !sigue) { clearTimeout(t); try { p.cancel(); } catch (e) {} } });
}`]
]);
for (const f of fs.readdirSync(serv).filter((x) => x.endsWith('.js'))) traduce(path.join(serv, f), { node: '0.12' });
fs.writeFileSync(path.join(serv, 'service.js'), "require('./compat');\n" + lee(path.join(serv, 'service.js')));
junta('entrada-nodo.js', path.join(serv, 'compat.js'), { platform: 'node', format: 'cjs', external: ['./raices.json'] });
// Certificados raíz: los de Mozilla que trae Node.js, más dos raíces antiguas con las que aún firman cruzado algunas cadenas (OpenSSL 1.0.1 no sabe buscar el camino corto)
const viejas = JSON.parse(lee(path.join(aqui, 'raices-cruzadas.json'))), ahora = Date.now();
const raices = [...new Set(tls.rootCertificates.concat(viejas).map((c) => c.trim()))].filter((c) => Date.parse(new X509Certificate(c).validTo) > ahora);
fs.writeFileSync(path.join(serv, 'raices.json'), JSON.stringify(raices));

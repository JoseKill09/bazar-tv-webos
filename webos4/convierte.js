// Convierte una copia de la app y del servicio para webOS 4.x. Uso: node convierte.js <carpeta app> <carpeta servicio>
// Interfaz → Chromium 53. Servicio → Node.js 0.12 (ES5).
const fs = require('fs'), path = require('path'), tls = require('tls'), { X509Certificate } = require('crypto');
const babel = require('@babel/core'), esbuild = require('esbuild'), postcss = require('postcss');
const [app, serv] = process.argv.slice(2), aqui = __dirname;
const lee = (f) => fs.readFileSync(f, 'utf8');
function cambia(f, l) { let t = lee(f); for (const [a, b] of l) { if (t.split(a).length !== 2) throw new Error(`${path.basename(f)}: «${a.slice(0, 60)}» debe aparecer una sola vez`); t = t.replace(a, () => b); } fs.writeFileSync(f, t); }
function traduce(f, targets) {
  const r = babel.transformSync(lee(f), { filename: f, babelrc: false, configFile: false, sourceType: 'script', compact: false, presets: [[require.resolve('@babel/preset-env'), { targets, modules: false }]] });
  fs.writeFileSync(f, r.code + '\n');
}
const junta = (entrada, salida, extra) => esbuild.buildSync(Object.assign({ entryPoints: [path.join(aqui, 'compat', entrada)], outfile: salida, bundle: true, minify: true, target: 'es5', legalComments: 'none', logLevel: 'error', banner: { js: '/* Incluye core-js (MIT, github.com/zloirock/core-js) */' } }, extra));

// ---------- Servicio
cambia(path.join(serv, 'service.js'), [
  ['async function renueva() {\n  await tele.renueva();', 'async function renueva(aMano) {\n  await tele.renueva(aMano);'],
  ['if (b.renovar === true) try { await renueva(); }', 'if (b.renovar === true) try { await renueva(true); }'],
  ["'/media/internal/.bazar-tv', TMP", "require('./compat').carpetaDatos(), TMP"]
]);
// Solo para las pruebas (construir.py --carpetas): en el simulador, BAZAR_CANAL puede ser también el canal moderno (''), como en las pruebas del servicio
if (process.env.BAZAR_PARA_PRUEBAS) cambia(path.join(serv, 'service.js'), [["const CANAL = (SIM && process.env.BAZAR_CANAL) || require('./repos').CANAL;", "const CANAL = SIM && process.env.BAZAR_CANAL !== undefined ? process.env.BAZAR_CANAL : require('./repos').CANAL;"]]);
// El canal va grabado: de esta línea salen la dirección propia (r-webos4.json) y el canal de la firma. Solo se actualiza con lo firmado para este canal
cambia(path.join(serv, 'repos.js'), [["const CANAL = '';", "const CANAL = 'webos4';"]]);
// Todo lo que lance programas pasa por el lanzador (con el servicio ya cargado, la tele dice «spawn ENOMEM»)
cambia(path.join(serv, 'disco.js'), [["cp = require('child_process');", "cp = require('./lanzador');"]]);
// Si la jaula de la tele no deja usar luna-send-pub, las órdenes van por el bus directamente
cambia(path.join(serv, 'tele.js'), [
  ["const cp = require('child_process'), LUNA", "const cp = require('./lanzador'), LUNA"],
  ["if (e) return no(new Error(noHay(e) ? SIN_HERRAMIENTA : 'La tele no responde'));", `if (e && sinLuna(e)) return porBus(uri, params, false, (r) => (r.returnValue === false ? no(new Error(r.errorText || 'La tele rechazó la orden')) : si(r)), no, 15000, noHay(e) ? SIN_HERRAMIENTA : 'No se pudo hablar con la tele');
    if (e) return no(new Error('La tele no responde'));`],
  ["h.on('error', (e) => acaba(new Error(noHay(e) ? SIN_HERRAMIENTA : 'No se pudo hablar con la tele')));", "h.on('error', (e) => (sinLuna(e) ? porBus(uri, params, true, (r) => { mira(JSON.stringify(r)); return listo; }, acaba, limite, noHay(e) ? SIN_HERRAMIENTA : 'No se pudo hablar con la tele') : acaba(new Error('No se pudo hablar con la tele'))));"],
  ["h.on('close', () => {", "h.on('close', () => { if (!h.pid) return;"],
  // webOS 4 deniega estas dos órdenes a la conexión anónima: se prueban las otras dos vías públicas y, si se pidió a mano, se abre la app de LG
  ["sesion: async () => String((await pideBus('devSessionTimeStatus'))", "sesion: async () => String((await pideSesion('devSessionTimeStatus'))"],
  ["renueva: async () => { const r = await pideBus('resetSession');", `renueva: async (aMano) => {
    let r; try { r = await pideSesion('resetSession'); } catch (e) {
      if (!aMano || !denegado(e)) throw e;
      await una(AM + 'launch', { id: 'com.palmdts.devmode', params: { extend: true } });
      throw new Error('Tu tele solo deja renovar desde la app Developer Mode de LG, que se acaba de abrir. Comprueba ahí el tiempo que queda.');
    }`],
  ['module.exports = {', `const denegado = (e) => /denied|not permitted|permission/i.test(e.message);
async function pideSesion(metodo) {
  try { return await pideBus(metodo); } catch (e) {
    if (!denegado(e)) throw e;
    try { return await una(DEV + metodo, {}); } catch (x) { /* tampoco por la herramienta pública */ }
    const antes = bus;
    try { bus = new (require('palmbus').Handle)('', true); return await pideBus(metodo); } catch (x) { throw e; } finally { bus = antes; }
  }
}
module.exports = {`],
  ['let bus = null;', `let bus = null;
const sinLuna = (e) => noHay(e) || e.code === 126 || e.code === 127 || e.code === 'ENOMEM';
function porBus(uri, params, sigue, da, no, plazo, sin) {
  let p; try { p = conexion()[sigue ? 'subscribe' : 'call'](uri, JSON.stringify(params || {})); } catch (e) { return no(new Error(sin)); }
  const t = setTimeout(() => { try { p.cancel(); } catch (e) {} no(new Error('La tele no responde')); }, plazo);
  p.on('response', (m) => { let r; try { r = JSON.parse(m.payload()); } catch (e) { return; } if (da(r) || !sigue) { clearTimeout(t); try { p.cancel(); } catch (e) {} } });
}`]
]);
// Líneas que otras herramientas leen en el IPK (herramientas/firmar.py: «const INCRUSTADAS = …;» de catalogo.js, y el canal de repos.js).
// Babel las reescribiría (const → var): se apartan antes y se ponen idénticas después.
const GUARDADAS = [['catalogo.js', /^const INCRUSTADAS = .*;( \/\*prueba\*\/)?$/m], ['repos.js', /^const CANAL = '[^']*';$/m]], guardadas = {};
for (const [f, re] of GUARDADAS) {
  const p = path.join(serv, f), t = lee(p), m = re.exec(t);
  if (!m || t.split(m[0]).length !== 2) throw new Error(`${f}: la línea ${re} debe aparecer una sola vez`);
  guardadas[f] = m[0]; fs.writeFileSync(p, t.replace(m[0], () => `var GUARDADA = 0;`));
}
for (const f of fs.readdirSync(serv).filter((x) => x.endsWith('.js'))) traduce(path.join(serv, f), { node: '0.12' });
for (const f of Object.keys(guardadas)) {
  const p = path.join(serv, f), t = lee(p), n = t.split('var GUARDADA = 0;').length - 1;
  if (n !== 1) throw new Error(`${f}: se perdió la línea guardada`);
  fs.writeFileSync(p, t.replace('var GUARDADA = 0;', () => guardadas[f]));
}
// El lanzador va antes que nada: tiene que arrancar mientras el servicio ocupa poco
fs.copyFileSync(path.join(aqui, 'compat/lanzador.js'), path.join(serv, 'lanzador.js'));
fs.writeFileSync(path.join(serv, 'service.js'), "require('./lanzador');\nrequire('./compat');\n" + lee(path.join(serv, 'service.js')));
// Ningún otro archivo lanza programas por su cuenta
for (const f of fs.readdirSync(serv).filter((x) => x.endsWith('.js') && x !== 'lanzador.js')) if (/require\(['"]child_process['"]\)/.test(lee(path.join(serv, f)))) throw new Error(`${f}: lanza programas sin pasar por el lanzador`);
junta('entrada-nodo.js', path.join(serv, 'compat.js'), { platform: 'node', format: 'cjs', external: ['./raices.json', './lanzador'] });
// Certificados raíz: los de Mozilla que trae Node.js, más dos raíces antiguas con las que aún firman cruzado algunas cadenas (OpenSSL 1.0.1 no sabe buscar el camino corto)
const viejas = JSON.parse(lee(path.join(aqui, 'raices-cruzadas.json'))), ahora = Date.now();
const raices = [...new Set(tls.rootCertificates.concat(viejas).map((c) => c.trim()))].filter((c) => Date.parse(new X509Certificate(c).validTo) > ahora);
fs.writeFileSync(path.join(serv, 'raices.json'), JSON.stringify(raices));
// Licencia MIT de core-js (va dentro de compat.js, en el servicio y en la interfaz)
const licencia = path.join(path.dirname(require.resolve('core-js/package.json')), 'LICENSE');
for (const d of [serv, app]) fs.copyFileSync(licencia, path.join(d, 'core-js-LICENSE.txt'));

// ---------- Interfaz
for (const f of fs.readdirSync(app).filter((x) => x.endsWith('.js'))) traduce(path.join(app, f), { chrome: '53' });
junta('entrada-tele.js', path.join(app, 'compat.js'), { format: 'iife' });
cambia(path.join(app, 'index.html'), [['<script src="letra.js"></script>', '<script src="compat.js"></script>\n<script src="letra.js"></script>'], ["font-src 'self' file:", "font-src 'self' file: data:"]]);

const color = (v) => v
  .replace(/#([0-9a-f]{8}|[0-9a-f]{4})\b/gi, (_, h) => { if (h.length === 4) h = [...h].map((c) => c + c).join(''); const n = [0, 2, 4, 6].map((i) => parseInt(h.slice(i, i + 2), 16)); return `rgba(${n[0]}, ${n[1]}, ${n[2]}, ${+(n[3] / 255).toFixed(3)})`; })
  .replace(/hsl\((var\([^()]*\)|[\d.]+) ([\d.]+%) ([\d.]+%)\)/g, 'hsl($1, $2, $3)');
// Todas las hojas de estilo de la app pasan por lo mismo (tele.css y las que haya junto a ella)
const A_MANO = /^\.(rejilla|filas|tu-tele|cols|acciones|eleccion)$/;
function convierteCss(nombre) {
  const css = postcss.parse(lee(path.join(app, nombre)));
  // «@supports not (aspect-ratio)» pone un relleno para hacer cuadrados los iconos con una rejilla; aquí las alturas van a mano (webos4.css) y el relleno los desplazaría
  css.walkAtRules('supports', (r) => { if (/not\s*\(\s*aspect-ratio/.test(r.params)) r.remove(); });
  css.walkDecls((d) => {
    const pon = (p, v) => d.cloneBefore({ prop: p, value: v }), v = d.value = color(d.value);
    if (d.prop === 'inset') { const l = v.split(' '); ['top', 'right', 'bottom', 'left'].forEach((p, i) => pon(p, l[i] || l[i - 2] || l[0])); d.remove(); }
    else if (d.prop === 'overflow' && v.includes(' ')) { const [x, y] = v.split(' '); pon('overflow-x', x); pon('overflow-y', y); d.remove(); }
    else if (d.prop === 'overflow-wrap') { d.prop = 'word-wrap'; d.value = 'break-word'; }
    else if (d.prop === 'font-weight' || d.prop === 'font') d.value = v.replace(/^650\b/, '700').replace(/^550\b/, '500');
    else if (d.prop === 'align-self' && v === 'end') d.value = 'flex-end';
    else if (d.prop === 'place-items') { d.parent.walkDecls('display', (x) => { x.value = 'flex'; }); pon('align-items', v.startsWith('start') ? 'flex-start' : 'center'); pon('justify-content', 'center'); d.remove(); }
    else if (['overscroll-behavior', 'aspect-ratio', 'scrollbar-width'].includes(d.prop)) d.remove();
  });
  // «gap» entre hermanos → margen. Las rejillas y las filas que saltan de línea van a mano en webos4.css
  css.walkRules((r) => {
    r.selectors = r.selectors.map((s) => s.replace(/:focus-within/g, '.foco-dentro').replace('.dialogo:has(.ancha)', '.dialogo.con-ancha'));
    r.walkDecls('display', (d) => { if (d.value === 'grid') d.value = 'flex'; }); r.walkDecls(/^grid-/, (d) => { d.remove(); });
    let g = null; r.walkDecls('gap', (d) => { g = d.value; d.remove(); }); if (!g || r.selectors.some((s) => A_MANO.test(s))) return;
    let col = false; r.walkDecls('flex-direction', (d) => { col = d.value === 'column'; }); if (r.selector === '#p-ajustes .der') col = true;
    r.after(postcss.rule({ selectors: r.selectors.map((s) => s + ' > * + *'), nodes: [postcss.decl({ prop: col ? 'margin-top' : 'margin-left', value: g })] }));
  });
  return css.toString();
}
const hojas = fs.readdirSync(app).filter((x) => x.endsWith('.css')), estilos = {};
for (const h of hojas) estilos[h] = convierteCss(h);
estilos['tele.css'] += '\n' + lee(path.join(aqui, 'webos4.css'));
for (const h of hojas) for (const mal of [/[;{\s]gap:/, /inset:/, /display: ?(inline-)?grid/, /:has\(/, /focus-within/, /#[0-9a-f]{8}\b/i]) if (mal.test(estilos[h].replace(/\/\*[\s\S]*?\*\//g, ''))) throw new Error(`Queda CSS que webOS 4 no entiende en ${h}: ${mal}`);
const texto = estilos['tele.css'];
for (const h of hojas) if (h !== 'tele.css') fs.writeFileSync(path.join(app, h), estilos[h]);
// Chromium 53 rechaza la tipografía entera si algún glifo lleva la marca «overlap simple» (bit 6 de su primer punto): se quita, el dibujo no cambia
function sinSolape(b) {
  const tablas = {}; for (let i = 0; i < b.readUInt16BE(4); i++) { const p = 12 + i * 16; tablas[b.toString('latin1', p, p + 4)] = { p, ini: b.readUInt32BE(p + 8), n: b.readUInt32BE(p + 12) }; }
  const { glyf, loca, head, maxp } = tablas, largo = b.readUInt16BE(head.ini + 50) === 1, sitio = (i) => (largo ? b.readUInt32BE(loca.ini + i * 4) : b.readUInt16BE(loca.ini + i * 2) * 2);
  for (let i = 0; i < b.readUInt16BE(maxp.ini + 4); i++) {
    const a = glyf.ini + sitio(i); if (sitio(i) === sitio(i + 1)) continue;
    const c = b.readInt16BE(a); if (c <= 0) continue;
    const f = a + 10 + c * 2, m = f + 2 + b.readUInt16BE(f); b[m] &= ~0x40;
  }
  let s = 0; for (let i = 0; i < glyf.n; i += 4) s = (s + b.readUInt32BE(glyf.ini + i)) >>> 0; b.writeUInt32BE(s, glyf.p + 4); return b;
}
// La tipografía va dentro del CSS: desde file:// este Chromium puede negarse a leerla como archivo aparte
const fuente = path.join(app, 'Exo2.ttf'), conFuente = texto.replace("url('Exo2.ttf')", () => `url(data:font/ttf;base64,${sinSolape(fs.readFileSync(fuente)).toString('base64')})`);
if (conFuente === texto) throw new Error('No se encontró la tipografía en tele.css');
fs.unlinkSync(fuente); fs.writeFileSync(path.join(app, 'tele.css'), conFuente);

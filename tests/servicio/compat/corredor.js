// Corredor mínimo, sin node:test (no existe en Node 12): ejecuta una a una y cuenta. Se lanza dentro de cada versión de Node.
const lista = [], errores = [];
// Cualquier promesa sin capturar o excepción suelta durante las pruebas es un fallo
process.on('unhandledRejection', (e) => errores.push('promesa sin capturar: ' + (e && e.message || e)));
process.on('uncaughtException', (e) => errores.push('excepción suelta: ' + (e && e.message || e)));
const prueba = (nombre, fn) => lista.push([nombre, fn]);
async function fin() {
  let bien = 0; console.log('Node ' + process.version);
  for (const [n, f] of lista) {
    const antes = errores.length; let t;
    try { await Promise.race([f(), new Promise((_, no) => { t = setTimeout(() => no(new Error('no terminó en 25 s')), 25000); })]); await new Promise((s) => setTimeout(s, 30)); if (errores.length > antes) throw new Error(errores.slice(antes).join('; ')); bien++; }
    catch (e) { console.log('FALLO ' + n + ': ' + String(e && e.message || e).split('\n')[0].slice(0, 300)); } finally { clearTimeout(t); }
  }
  console.log(`COMPAT ${bien}/${lista.length}`); process.exit(bien === lista.length ? 0 : 1);
}
module.exports = { prueba, fin };

// Se ejecuta con el node de la versión que se prueba: usa tele.js tal cual va en el IPK y cuenta qué pasa. Uso: node tele-nodo.js lista|instala
const T = require('/tmp/servicio/tele.js'), IPK = process.argv[3];
(async () => {
  try { if (process.argv[2] === 'lista') await T.lista(); else await T.instala('org.x', IPK); console.log(JSON.stringify({ ok: true })); }
  catch (e) { console.log(JSON.stringify({ ok: false, error: e.message })); }
  process.exit(0);
})();

// Acceso a webOS. La llamada directa a /dev/install está denegada a las apps en modo
// desarrollador; la herramienta pública luna-send-pub sí la tiene permitida (probado en webOS SDK 11.2).
const cp = require('child_process'), LUNA = '/usr/bin/luna-send-pub';
// Sin la herramienta (ENOENT) o sin permiso para ejecutarla (EACCES/EPERM) esa tele no deja instalar desde la tienda
const SIN_HERRAMIENTA = 'Esta tele no permite instalar apps desde Bazar TV', noHay = (e) => !!e && (e.code === 'ENOENT' || e.code === 'EACCES' || e.code === 'EPERM');
const AM = 'luna://com.webos.applicationManager/', AI = 'luna://com.webos.appInstallService/dev/';
function una(uri, params) {
  return new Promise((si, no) => cp.execFile(LUNA, ['-n', '1', uri, JSON.stringify(params || {})], { timeout: 15000, maxBuffer: 8e6 }, (e, out) => {
    if (e) return no(new Error(noHay(e) ? SIN_HERRAMIENTA : 'La tele no responde'));
    let r; try { r = JSON.parse(out); } catch (x) { return no(new Error('Respuesta ilegible de la tele')); }
    if (!r || typeof r !== 'object') return no(new Error('Respuesta ilegible de la tele'));
    r.returnValue === false ? no(new Error(r.errorText || 'La tele rechazó la orden')) : si(r);
  }));
}
function sigue(uri, params, fin, limite) {
  return new Promise((si, no) => {
    const h = cp.spawn(LUNA, ['-i', uri, JSON.stringify(params)]); let buf = '', listo = false;
    const acaba = (e) => { if (listo) return; listo = true; clearTimeout(t); try { h.kill(); } catch (x) {} e ? no(e) : si(); };
    const t = setTimeout(() => acaba(new Error('La tele no confirmó el final a tiempo')), limite);
    const mira = (s) => { let p; try { p = JSON.parse(s); } catch (e) { return; } if (!p || typeof p !== 'object') return; const x = p.details || {};
      if (p.returnValue === false) acaba(new Error(p.errorText || 'Orden rechazada'));
      else if (typeof x.state === 'string' && (x.state === fin || /^SUCCESS/i.test(x.state))) acaba(); // «SUCCESS…» es lo que admite ares-cli; «not installed» no cuenta
      else if (x.errorCode || /fail/i.test(x.state || '')) acaba(new Error(x.reason || ('Error ' + (x.errorCode || x.state)))); };
    h.stdout.setEncoding('utf8'); h.stderr.resume(); h.stdin.on('error', () => {});
    h.stdout.on('data', (d) => { buf += d; const l = buf.split('\n'); buf = l.pop(); l.forEach(mira); });
    h.on('error', (e) => acaba(new Error(noHay(e) ? SIN_HERRAMIENTA : 'No se pudo hablar con la tele')));
    h.on('close', () => { mira(buf); acaba(new Error('La tele cortó la operación')); });
  });
}
// Sesión de modo desarrollador: se le pide a la propia tele, sin leer ningún token.
// Con la identidad del servicio la tele lo deniega; con una conexión anónima del bus lo admite
// (es como lo hacen las apps de la comunidad). Solo se usa para estas dos órdenes.
const DEV = 'luna://com.palmdts.devmode.service/';
let bus = null;
function conexion() {
  if (bus) return bus;
  const palmbus = require('palmbus');
  try { bus = new palmbus.Handle('', false); } catch (e) { bus = new palmbus.Handle(''); }
  return bus;
}
const pideBus = (metodo) => new Promise((si, no) => {
  let pedido; try { pedido = conexion().call(DEV + metodo, '{}'); } catch (e) { return no(new Error('No disponible en esta tele')); }
  const t = setTimeout(() => no(new Error('La tele no contesta')), 40000);
  const falla = (texto) => { clearTimeout(t); no(new Error(texto)); };
  pedido.on('response', (m) => { let r; try { r = JSON.parse(m.payload()); } catch (e) { return falla('Respuesta ilegible de la tele'); } if (r.returnValue === false) return falla(r.errorText || 'La tele rechazó la orden'); clearTimeout(t); si(r); });
  pedido.on('error', () => falla('La tele rechazó la orden'));
});
module.exports = {
  sesion: async () => String((await pideBus('devSessionTimeStatus')).remainSession || ''),
  renueva: async () => { const r = await pideBus('resetSession'); if (r.statusCode && r.statusCode !== 'recreated') throw new Error('No se pudo renovar (comprueba la conexión a internet)'); },
  lista: async () => (await una(AM + 'dev/listApps')).apps.map((a) => ({ id: a.id, version: a.version, titulo: a.title })),
  abre: (id) => una(AM + 'launch', { id }),
  instala: (id, ruta) => sigue(AI + 'install', { id, ipkUrl: ruta, subscribe: true }, 'installed', 240000),
  quita: (id) => sigue(AI + 'remove', { id, subscribe: true }, 'removed', 60000),
  // Root de la tele: lo dice Homebrew Channel (root: true). Sin su servicio, sin permiso o con error, no hay root.
  raiz: async () => { try { return (await una('luna://org.webosbrew.hbchannel.service/getConfiguration', {})).root === true; } catch (e) { return false; } },
  info: () => una('luna://com.webos.service.tv.systemproperty/getSystemInfo', { keys: ['modelName', 'firmwareVersion', 'sdkVersion'] })
};

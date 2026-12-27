#!/usr/local/bin/node
// Imitación de /usr/bin/luna-send-pub: parte las líneas largas por cualquier byte y mete ruido.
const fs = require('fs'), [modo, ...r] = process.argv.slice(2), uri = modo === '-n' ? r[1] : r[0], p = JSON.parse(modo === '-n' ? r[2] : r[1]), F = '/tmp/luna.json';
const e = fs.existsSync(F) ? JSON.parse(fs.readFileSync(F)) : { apps: [], caso: '' }, guarda = () => fs.writeFileSync(F, JSON.stringify(e));
const trozos = async (t, n) => { const b = Buffer.from(t); for (let i = 0; i < b.length; i += n) { process.stdout.write(b.subarray(i, i + n)); await new Promise((s) => setTimeout(s, 2)); } };
(async () => {
  if (e.caso === 'sale1') process.exit(1); // la herramienta existe pero falla (código de salida 1)
  if (uri.endsWith('listApps')) return trozos(JSON.stringify({ returnValue: true, apps: e.apps.concat({ id: 'org.larga', version: '1.0.0', title: 'ñandú ' + '€'.repeat(3000) }) }) + '\n', 1001);
  if (uri.endsWith('getSystemInfo')) return trozos('{"returnValue":true,"modelName":"M","firmwareVersion":"1","sdkVersion":"11.2.0"}\n', 7);
  if (uri === 'luna://org.webosbrew.hbchannel.service/getConfiguration') { // Homebrew Channel: solo según el caso
    if (e.caso === 'raiz') return trozos('{"returnValue":true,"root":true,"telnetDisabled":false}\n', 9);
    if (e.caso === 'sinraiz') return trozos('{"returnValue":true,"root":false}\n', 9);
    if (e.caso === 'raizmal') return trozos('{"returnValue":false,"errorText":"Denied method call"}\n', 9);
    if (e.caso === 'raizbasura') return trozos('no es json\n', 9);
    return trozos('{"returnValue":false,"errorText":"Service does not exist: org.webosbrew.hbchannel.service"}\n', 9);
  }
  if (uri.endsWith('launch')) return trozos('{"returnValue":true}\n', 50);
  const quita = uri.endsWith('remove'), n = (o, x = '\n') => trozos(JSON.stringify(o) + x, 13);
  process.stderr.write('aviso '.repeat(30000)); await trozos('null\n5\n[]\nbasura\n', 5);
  if (e.caso === 'rechaza') return n({ returnValue: false, errorText: 'Denied method call' });
  await n({ returnValue: true, subscribed: true }); if (e.caso === 'corta') return;
  await n({ details: { state: 'installing', packageId: p.id, texto: 'instalación €' } });
  if (e.caso === 'falla') return n({ details: { state: 'install failed', errorCode: -5, reason: 'FAILED_IPKG_INSTALL' } });
  if (!quita && !fs.existsSync(p.ipkUrl)) return n({ details: { errorCode: -1, reason: 'no existe' } });
  e.apps = e.apps.filter((a) => a.id !== p.id).concat(quita ? [] : { id: p.id, version: '1.0.0', title: p.id }); guarda();
  const final = { exito: 'SUCCESS', exitominus: 'success: installed', noinst: 'not installed', parcial: 'installed!' }[e.caso] || (quita ? 'removed' : 'installed');
  await n({ details: { state: final } }, e.caso === 'sinsalto' ? '' : '\n');
  if (e.caso !== 'sinsalto' && e.caso !== 'noinst' && e.caso !== 'parcial') setTimeout(() => {}, 60000); // -i no termina solo (salvo los casos que no deben darse por buenos) // -i no termina solo
})();

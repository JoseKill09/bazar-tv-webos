// Uso: node cdp.mjs <salida.png|-> <expresión JS | tecla:N,N,...>  (túnel al depurador de la tele en 127.0.0.1:9998)
import fs from 'node:fs';
const [,, png, ...ordenes] = process.argv;
const t = (await (await fetch('http://127.0.0.1:9998/json')).json()).find((x) => /tv\.bazar\.app/.test(x.url));
if (!t) { console.log('la app no está abierta'); process.exit(1); }
const w = new WebSocket(t.webSocketDebuggerUrl.replace(/ws:\/\/[^/]+/, 'ws://127.0.0.1:9998')); let n = 0; const p = new Map();
w.onmessage = (m) => { const d = JSON.parse(m.data); if (p.has(d.id)) p.get(d.id)(d); else if (d.method === 'Runtime.exceptionThrown') console.log('EXCEPCIÓN', JSON.stringify(d.params.exceptionDetails).slice(0, 400)); };
await new Promise((r) => { w.onopen = r; });
const cdp = (method, params = {}) => new Promise((r) => { p.set(++n, r); w.send(JSON.stringify({ id: n, method, params })); });
await cdp('Runtime.enable');
for (const o of ordenes) {
  if (o.startsWith('tecla:')) for (const k of o.slice(6).split(',')) { const c = +k, key = { 13: 'Enter', 37: 'ArrowLeft', 38: 'ArrowUp', 39: 'ArrowRight', 40: 'ArrowDown', 27: 'Escape' }[c] || ''; for (const type of ['rawKeyDown', 'keyUp']) await cdp('Input.dispatchKeyEvent', { type, windowsVirtualKeyCode: c, key, code: key }); await new Promise((r) => setTimeout(r, 350)); }
  else { const r = await cdp('Runtime.evaluate', { expression: o, awaitPromise: true, returnByValue: true }); console.log(JSON.stringify(r.result?.result?.value ?? r.result?.exceptionDetails ?? r).slice(0, 20000)); }
}
if (png !== '-') { const r = await cdp('Page.captureScreenshot', { format: 'png' }); if (r.result?.data) { fs.writeFileSync(png, Buffer.from(r.result.data, 'base64')); console.log('captura', png); } else console.log('sin captura', JSON.stringify(r).slice(0, 200)); }
w.close();

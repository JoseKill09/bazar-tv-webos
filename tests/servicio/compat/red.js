// red.js dentro de cada Node: servidor local con comportamientos concretos (todo http en 127.0.0.1; las redirecciones a http ajeno se comprueban igual).
const A = require('assert'), http = require('http'), zlib = require('zlib'), path = require('path');
const S = path.join(process.env.SIM_FUENTE || path.join(__dirname, '../../../fuente'), 'servicio');
const espera = (ms) => new Promise((s) => setTimeout(s, ms));
module.exports = ({ prueba }) => {
  const C = require(path.join(S, 'catalogo')), Red = require(path.join(S, 'red'));
  const lee = async (r, tope) => { const t = []; let n = 0; for await (const b of r.body) { n += b.length; if (tope && n > tope) throw new Error('demasiado grande'); t.push(b); } return Buffer.concat(t); };
  const rechaza = async (p, f) => { let e; try { await p; } catch (x) { e = x; } A.ok(e, 'tenía que fallar'); f(e); return e; };
  const hasta = async (f, que, ms = 2000) => { for (let i = 0; i < ms / 20; i++) { if (f()) return; await espera(20); } throw new Error('no llegó: ' + que); };
  async function servidor(manejador) {
    const socks = new Set(), visto = { n: 0, cab: [], cerradas: 0, conexiones: 0 };
    const s = http.createServer((q, r) => { visto.n++; visto.cab.push(q.headers); manejador(q, r, visto); });
    s.on('connection', (k) => { visto.conexiones++; socks.add(k); k.on('close', () => { socks.delete(k); visto.cerradas++; }); });
    await new Promise((si) => s.listen(0, '127.0.0.1', si));
    return { url: 'http://127.0.0.1:' + s.address().port, visto, socks, cierra: async () => { for (const k of socks) k.destroy(); await new Promise((si) => s.close(si)); } };
  }
  const con = (m, f) => async () => { const w = await servidor(m); try { await f(w); await hasta(() => Red.vivas() === 0, 'sin peticiones vivas (' + Red.vivas() + ')'); } finally { await w.cierra(); } };

  prueba('red: http fuera del modo simulado se rechaza (primera dirección)', async () => {
    await rechaza(Red.abre('http://127.0.0.1:9/x'), (e) => A.ok(/https/.test(e.message), e.message)); A.strictEqual(Red.vivas(), 0);
    await rechaza(Red.abre('no es una url'), (e) => A.ok(/Dirección no válida/.test(e.message))); A.strictEqual(Red.vivas(), 0);
    C.permiteLocal(); // a partir de aquí, como el simulador: http solo hacia 127.0.0.1
  });
  prueba('red: texto simple, cabeceras, User-Agent y status', con((q, r) => { r.setHeader('ETag', '"abc"'); r.end('hola ñandú'); }, async (w) => {
    const r = await Red.abre(w.url + '/a', { agente: 'BazarTV/1.0.0', cabeceras: { 'If-None-Match': '"x"' } });
    A.strictEqual(r.status, 200); A.strictEqual(r.ok, true); A.strictEqual(r.headers.get('ETag'), '"abc"'); A.strictEqual(r.headers.get('no-hay'), null); A.strictEqual((await lee(r)).toString(), 'hola ñandú');
    A.strictEqual(w.visto.cab[0]['user-agent'], 'BazarTV/1.0.0'); A.strictEqual(w.visto.cab[0]['if-none-match'], '"x"'); A.strictEqual(w.visto.cab[0]['accept-encoding'], 'gzip');
  }));
  prueba('red: redirecciones a mano (relativa, absoluta) y cabeceras en cada salto', con((q, r) => {
    if (q.url === '/a') { r.statusCode = 302; r.setHeader('Location', '/b'); return r.end('mueve'); }
    if (q.url === '/b') { r.statusCode = 301; r.setHeader('Location', 'http://127.0.0.1:' + q.socket.localPort + '/c'); return r.end(); }
    r.end('final ' + q.headers.range);
  }, async (w) => { const r = await Red.abre(w.url + '/a', { cabeceras: { Range: 'bytes=0-9' } }); A.strictEqual((await lee(r)).toString(), 'final bytes=0-9'); A.strictEqual(w.visto.n, 3); A.strictEqual(w.visto.cab[2]['accept-encoding'], 'identity'); }));
  prueba('red: redirección a http ajeno o a data: rechazada; bucle y exceso de saltos', con((q, r) => {
    if (q.url === '/http') { r.statusCode = 302; r.setHeader('Location', 'http://ejemplo.org/x'); return r.end(); }
    if (q.url === '/data') { r.statusCode = 302; r.setHeader('Location', 'data:image/png;base64,AAAA'); return r.end(); }
    if (q.url === '/sin') { r.statusCode = 302; return r.end(); }
    r.statusCode = 302; r.setHeader('Location', '/bucle'); r.end();
  }, async (w) => {
    await rechaza(Red.abre(w.url + '/http'), (e) => A.strictEqual(e.message, 'Redirección a una conexión no segura'));
    await rechaza(Red.abre(w.url + '/data'), (e) => A.strictEqual(e.message, 'Redirección a una conexión no segura'));
    await rechaza(Red.abre(w.url + '/sin'), (e) => A.strictEqual(e.message, 'HTTP 302'));
    await rechaza(Red.abre(w.url + '/bucle'), (e) => A.strictEqual(e.message, 'Demasiadas redirecciones')); A.strictEqual(w.visto.n, 11);
  }));
  prueba('red: errores HTTP y 304 tolerado', con((q, r) => { r.statusCode = q.url === '/304' ? 304 : 404; r.end(q.url === '/304' ? undefined : 'no'); }, async (w) => {
    await rechaza(Red.abre(w.url + '/x'), (e) => A.strictEqual(e.message, 'HTTP 404')); await rechaza(Red.abre(w.url + '/304'), (e) => A.strictEqual(e.message, 'HTTP 304'));
    const r = await Red.abre(w.url + '/304', { tolera: [304, 404] }); A.strictEqual(r.status, 304); A.strictEqual(r.ok, false); A.strictEqual((await lee(r)).length, 0);
    const n = await Red.abre(w.url + '/x', { tolera: [404] }); A.strictEqual(n.status, 404); n.descarta();
  }));
  prueba('red: no se puede conectar', async () => {
    const s = http.createServer(); await new Promise((si) => s.listen(0, '127.0.0.1', si)); const p = s.address().port; await new Promise((si) => s.close(si));
    await rechaza(Red.abre('http://127.0.0.1:' + p + '/'), (e) => { A.strictEqual(e.message, 'No se pudo conectar'); A.notStrictEqual(e.name, 'TimeoutError'); }); await hasta(() => Red.vivas() === 0, 'vivas');
  });
  prueba('red: plazo vencido esperando cabeceras', con(() => { /* nunca contesta */ }, async (w) => {
    const t0 = Date.now(); await rechaza(Red.abre(w.url + '/', { ms: 300 }), (e) => A.strictEqual(e.name, 'TimeoutError')); const d = Date.now() - t0; A.ok(d >= 250 && d < 1500, 'tardó ' + d);
    await hasta(() => w.socks.size === 0, 'socket cerrado en el servidor');
  }));
  prueba('red: plazo vencido a mitad del cuerpo (cuenta el cuerpo, no solo las cabeceras)', con((q, r) => { r.setHeader('Content-Length', '100000'); r.write('a'.repeat(1000)); }, async (w) => {
    const r = await Red.abre(w.url + '/', { ms: 400 }); const t0 = Date.now();
    await rechaza(lee(r), (e) => A.strictEqual(e.name, 'TimeoutError')); A.ok(Date.now() - t0 < 1500); await hasta(() => w.socks.size === 0, 'socket cerrado');
  }));
  prueba('red: cancelar antes, durante las cabeceras y a mitad del cuerpo', async () => {
    const w = await servidor((q, r) => { if (q.url === '/lento') return; r.setHeader('Content-Length', '100000'); r.write('a'.repeat(1000)); });
    try {
      const c0 = Red.corte(); c0.abort(); await rechaza(Red.abre(w.url + '/', { corte: c0 }), (e) => A.strictEqual(e.name, 'AbortError')); A.strictEqual(w.visto.n, 0, 'ni siquiera conecta');
      const c1 = Red.corte(); setTimeout(() => c1.abort(), 100); await rechaza(Red.abre(w.url + '/lento', { corte: c1 }), (e) => A.strictEqual(e.name, 'AbortError'));
      const c2 = Red.corte(), r = await Red.abre(w.url + '/', { corte: c2 }); const it = r.body[Symbol.asyncIterator](); const p = await it.next(); A.ok(p.value.length > 0);
      c2.abort(); await rechaza(it.next(), (e) => A.strictEqual(e.name, 'AbortError')); c2.abort(); // abortar dos veces no hace nada
      await hasta(() => Red.vivas() === 0 && w.socks.size === 0, 'todo cerrado');
    } finally { await w.cierra(); }
  });
  prueba('red: abortar DESPUÉS de leer entero no provoca errores tardíos (como el abort() final de la descarga)', con((q, r) => r.end('x'.repeat(5000)), async (w) => {
    const c = Red.corte(), r = await Red.abre(w.url + '/', { corte: c }); A.strictEqual((await lee(r)).length, 5000); c.abort(); c.abort(); await espera(100);
  }));
  prueba('red: descartar un cuerpo (break del for await o descarta()) cierra el socket', con((q, r) => { r.setHeader('Content-Length', '1000000'); r.write(Buffer.alloc(100000)); }, async (w) => {
    let r = await Red.abre(w.url + '/'); for await (const b of r.body) { A.ok(b.length > 0); break; } await hasta(() => w.socks.size === 0, 'cerrado tras break');
    r = await Red.abre(w.url + '/'); r.descarta(); r.descarta(); await hasta(() => w.socks.size === 0, 'cerrado tras descarta');
  }));
  prueba('red: cuerpo cortado a mitad con content-length es un error de corte, no un archivo bueno', con((q, r) => { r.setHeader('Content-Length', '5000'); r.write('a'.repeat(1200)); setTimeout(() => q.socket.destroy(), 80); }, async (w) => {
    const r = await Red.abre(w.url + '/'); await rechaza(lee(r), (e) => { A.strictEqual(e.corte, true); A.strictEqual(e.message, 'La conexión se cortó'); });
  }));
  prueba('red: cuerpo cortado sin content-length (chunked, sin chunk final)', con((q, r) => { r.write('a'.repeat(1200)); setTimeout(() => q.socket.destroy(), 80); }, async (w) => {
    const r = await Red.abre(w.url + '/'); await rechaza(lee(r), (e) => A.strictEqual(e.corte, true));
  }));
  prueba('red: corte limpio del servidor antes de enviar nada del cuerpo, y respuesta vacía válida', con((q, r) => { if (q.url === '/vacio') return r.end(); r.setHeader('Content-Length', '10'); r.flushHeaders(); setTimeout(() => q.socket.end(), 50); }, async (w) => {
    const r = await Red.abre(w.url + '/'); await rechaza(lee(r), (e) => A.strictEqual(e.corte, true));
    A.strictEqual((await lee(await Red.abre(w.url + '/vacio'))).length, 0);
  }));
  prueba('red: gzip pedido y descomprimido; el tope cuenta bytes ya descomprimidos', con((q, r) => {
    const g = zlib.gzipSync(Buffer.alloc(q.url === '/bomba' ? 30e6 : 2000, 'z')); r.setHeader('Content-Encoding', 'gzip'); r.setHeader('Content-Length', String(g.length)); r.end(g);
  }, async (w) => {
    A.strictEqual((await lee(await Red.abre(w.url + '/ok'))).length, 2000);
    const r = await Red.abre(w.url + '/bomba'); await rechaza(lee(r, 1e6), (e) => A.strictEqual(e.message, 'demasiado grande')); await hasta(() => Red.vivas() === 0, 'sin vivas tras el tope');
    const r2 = await Red.abre(w.url + '/bomba'); A.strictEqual((await lee(r2)).length, 30e6, 'sin tope se lee entero');
  }));
  prueba('red: gzip truncado con marco HTTP completo, y gzip roto', con((q, r) => {
    const g = zlib.gzipSync(Buffer.from('a'.repeat(100000) + Math.random())); const b = q.url === '/roto' ? Buffer.concat([Buffer.from('no gzip, basura'), g]) : g.subarray(0, g.length - 40);
    r.setHeader('Content-Encoding', 'gzip'); r.setHeader('Content-Length', String(b.length)); r.end(b);
  }, async (w) => {
    await rechaza(lee(await Red.abre(w.url + '/corto')), (e) => A.strictEqual(e.corte, true)); await rechaza(lee(await Red.abre(w.url + '/roto')), (e) => A.ok(!e.corte && /no se pudo leer/.test(e.message), e.message));
  }));
  prueba('red: codificación desconocida es error; identidad pedida para IPK', con((q, r) => { if (q.url === '/br') { r.setHeader('Content-Encoding', 'br'); return r.end('x'); } r.end(q.headers['accept-encoding']); }, async (w) => {
    await rechaza(lee(await Red.abre(w.url + '/br')), (e) => A.ok(/no se pudo leer/.test(e.message)));
    A.strictEqual((await lee(await Red.abre(w.url + '/ipk', { identidad: true }))).toString(), 'identity');
  }));
  prueba('red: Range → 206 con el trozo pedido, y servidor que ignora Range (200)', con((q, r) => {
    const t = Buffer.from('0123456789abcdefghij'); if (q.url === '/sin-rango') return r.end(t); const m = /bytes=(\d+)-(\d+)/.exec(q.headers.range);
    r.statusCode = 206; r.setHeader('Content-Range', `bytes ${m[1]}-${m[2]}/20`); r.end(t.subarray(Number(m[1]), Number(m[2]) + 1));
  }, async (w) => {
    const r = await Red.abre(w.url + '/ipk', { cabeceras: { Range: 'bytes=16-19' } }); A.strictEqual(r.status, 206); A.strictEqual(r.headers.get('content-range'), 'bytes 16-19/20'); A.strictEqual((await lee(r)).toString(), 'ghij');
    A.strictEqual(w.visto.cab[0]['accept-encoding'], 'identity'); const s = await Red.abre(w.url + '/sin-rango', { cabeceras: { Range: 'bytes=0-3' } }); A.strictEqual(s.status, 200); s.descarta();
  }));
  prueba('red: data: se decodifica con tope y no se acepta como redirección', async () => {
    A.strictEqual((await lee(await Red.abre('data:text/plain;base64,aG9sYQ=='))).toString(), 'hola'); A.strictEqual((await lee(await Red.abre('data:,a%20b'))).toString(), 'a b');
    await rechaza(Red.abre('data:text/plain;base64,' + 'A'.repeat(300000)), (e) => A.ok(/no válida/.test(e.message))); await rechaza(Red.abre('data:sin coma'), (e) => A.ok(/no válida/.test(e.message)));
    const r = await Red.abre('data:,xyz'); r.descarta(); A.strictEqual(Red.vivas(), 0);
  });
  prueba('red: conexiones reutilizadas; una cerrada por el servidor no rompe la petición siguiente', con((q, r, v) => { r.end('n' + v.n); if (v.n === 1) setImmediate(() => q.socket.destroy()); }, async (w) => {
    A.strictEqual((await lee(await Red.abre(w.url + '/'))).toString(), 'n1'); A.strictEqual((await lee(await Red.abre(w.url + '/'))).toString(), 'n2'); A.strictEqual((await lee(await Red.abre(w.url + '/'))).toString(), 'n3');
  }));
  prueba('red: concurrencia (30 a la vez) sin fugas', con((q, r) => { setTimeout(() => r.end(q.url), 5 + Math.random() * 30); }, async (w) => {
    const l = await Promise.all(Array.from({ length: 30 }, async (_, i) => (await lee(await Red.abre(w.url + '/' + i))).toString())); A.deepStrictEqual(l, Array.from({ length: 30 }, (_, i) => '/' + i));
  }));
  // --- Redirecciones y reutilización de conexiones (el cuerpo de una redirección se vacía para poder reutilizar el socket)
  prueba('red: 20 peticiones seguidas que redirigen al mismo servidor reutilizan la conexión', con((q, r) => { if (q.url === '/r') { r.statusCode = 302; r.setHeader('Location', '/d'); return r.end('mueve'); } r.end('ok'); }, async (w) => {
    for (let i = 0; i < 20; i++) A.strictEqual((await lee(await Red.abre(w.url + '/r'))).toString(), 'ok');
    A.strictEqual(w.visto.n, 40); A.ok(w.visto.conexiones <= 2, 'conexiones: ' + w.visto.conexiones);
  }));
  prueba('red: redirección con cuerpo de más de 64 kB: acaba bien y esa conexión se cierra', con((q, r) => { if (q.url === '/r') { r.statusCode = 302; r.setHeader('Location', '/d'); return r.end(Buffer.alloc(300000, 'x')); } r.end('ok'); }, async (w) => {
    A.strictEqual((await lee(await Red.abre(w.url + '/r'))).toString(), 'ok'); await hasta(() => w.visto.cerradas >= 1, 'cierre de la conexión de la redirección'); A.ok(w.visto.conexiones >= 2);
  }));
  prueba('red: redirección cuyo cuerpo no termina nunca: acaba bien sin esperar y el socket se cierra a los ~3 s', con((q, r) => {
    if (q.url === '/r') { r.statusCode = 302; r.setHeader('Location', '/d'); r.setHeader('Content-Length', '1000000'); return r.write('x'); } r.end('ok');
  }, async (w) => {
    const t0 = Date.now(); A.strictEqual((await lee(await Red.abre(w.url + '/r'))).toString(), 'ok'); A.ok(Date.now() - t0 < 1000, 'esperó ' + (Date.now() - t0));
    await espera(1500); A.ok(w.visto.cerradas < 1 || w.visto.conexiones > 1, 'sigue abierto antes de los 3 s'); 
    await hasta(() => w.visto.cerradas >= 1, 'socket de la redirección cerrado', 5000); A.ok(Date.now() - t0 < 4500 && Date.now() - t0 >= 2800, 'cerró a los ' + (Date.now() - t0) + ' ms (esperado ~3000)');
  }));
  prueba('red: cancelar justo después de una redirección no deja sockets ni temporizadores vivos', async () => {
    const w = await servidor((q, r) => { if (q.url === '/r') { r.statusCode = 302; r.setHeader('Location', '/lento'); r.setHeader('Content-Length', '1000000'); return r.write('x'); } /* /lento: nunca contesta */ });
    try {
      const c = Red.corte(), p = Red.abre(w.url + '/r', { corte: c }); await hasta(() => w.visto.n >= 2, 'segundo salto'); c.abort(); await rechaza(p, (e) => A.strictEqual(e.name, 'AbortError'));
      A.strictEqual(Red.vivas(), 0); await hasta(() => w.socks.size === 0 || [...w.socks].every((k) => k.destroyed), 'sockets cerrados (incluido el de la redirección)', 600);
    } finally { await w.cierra(); }
  });
  prueba('red: vencer el plazo justo después de una redirección no deja sockets ni temporizadores vivos', async () => {
    const w = await servidor((q, r) => { if (q.url === '/r') { r.statusCode = 302; r.setHeader('Location', '/lento'); r.setHeader('Content-Length', '1000000'); return r.write('x'); } });
    try {
      await rechaza(Red.abre(w.url + '/r', { ms: 300 }), (e) => A.strictEqual(e.name, 'TimeoutError')); A.strictEqual(Red.vivas(), 0);
      const t0 = Date.now(); await hasta(() => [...w.socks].every((k) => k.destroyed), 'sockets cerrados', 600); A.ok(Date.now() - t0 < 600, 'el socket de la redirección tardó ' + (Date.now() - t0) + ' ms en cerrarse tras el fallo');
    } finally { await w.cierra(); }
  });
  prueba('red: redirección y error HTTP al final (404, 500, 304 sin tolerar); la conexión se aprovecha', con((q, r) => {
    if (q.url.startsWith('/r')) { r.statusCode = 302; r.setHeader('Location', '/' + q.url.slice(2)); return r.end('mueve'); }
    r.statusCode = Number(q.url.slice(1)); r.end('error'); }, async (w) => {
    for (const c of ['404', '500', '304']) await rechaza(Red.abre(w.url + '/r' + c), (e) => A.strictEqual(e.message, 'HTTP ' + c));
    A.strictEqual(w.visto.n, 6); A.strictEqual(Red.vivas(), 0);
  }));
  prueba('red: reutilización de conexiones tras 404 (error), 304 tolerado y 404 tolerado con descarta()', con((q, r) => { r.statusCode = q.url === '/304' ? 304 : 404; r.end(q.url === '/304' ? undefined : 'no encontrado'); }, async (w) => {
    for (let i = 0; i < 10; i++) await rechaza(Red.abre(w.url + '/x'), (e) => A.strictEqual(e.message, 'HTTP 404')); const a = w.visto.conexiones;
    for (let i = 0; i < 10; i++) await lee(await Red.abre(w.url + '/304', { tolera: [304] })); const b = w.visto.conexiones - a;
    for (let i = 0; i < 10; i++) (await Red.abre(w.url + '/x', { tolera: [404] })).descarta(); const c = w.visto.conexiones - a - b;
    A.ok(a <= 2, '404 como error: ' + a + ' conexiones para 10 peticiones'); A.ok(b <= 2, '304 tolerado: ' + b + ' conexiones para 10'); A.ok(c <= 10, '404 tolerado y descartado: ' + c + ' conexiones para 10 (descarta() cierra a propósito)');
  }));
  // T1 (1.1): destinos privados
  prueba('privada(): IPv4 e IPv6 no públicas, incluidas las formas disfrazadas', async () => {
    for (const h of ['127.0.0.1', '127.9.9.9', '0.0.0.0', '10.1.2.3', '172.16.0.1', '172.31.255.255', '192.168.1.50', '169.254.169.254', '100.64.0.1', '100.127.255.255', '192.0.0.1', '198.18.0.1', '224.0.0.1', '255.255.255.255', '240.0.0.1',
      '::', '::1', '[::1]', '0:0:0:0:0:0:0:1', 'fc00::1', 'fd12:3456::1', 'fe80::1', 'fe80::1%eth0', 'febf::1', 'fec0::1', 'ff02::1', '::ffff:127.0.0.1', '::ffff:7f00:1', '::ffff:192.168.1.1', '::ffff:a00:1', '::127.0.0.1', '64:ff9b::7f00:1', '64:ff9b::10.0.0.1', '64:ff9b:1::1', '2002:7f00:1::', '2002:c0a8:101::1', '2001:0:1:2::3', '2001:db8::1', 'no::es::ip:1', '1:2:3:4:5:6:7:8:9'])
      A.strictEqual(C.privada(h), true, h);
    for (const h of ['8.8.8.8', '1.1.1.1', '100.63.255.255', '100.128.0.1', '172.15.0.1', '172.32.0.1', '169.253.0.1', '192.167.1.1', '192.169.0.1', '198.17.0.1', '198.20.0.1', '223.255.255.255', 'ejemplo.org', 'github.com', '2606:4700:4700::1111', '2a00:1450:4001::1', '::ffff:8.8.8.8', '64:ff9b::808:808', '2002:808:808::1', '2001:4860:4860::8888'])
      A.strictEqual(C.privada(h), false, h);
    // las formas raras de escribir una IPv4 las normaliza URL antes de llegar aquí
    for (const h of ['http://2130706433/', 'http://0x7f.1/', 'http://017700000001/', 'http://127.1/', 'http://[::ffff:127.0.0.1]/']) A.strictEqual(C.privada(new URL(h).hostname), true, h);
  });
  prueba('red: IP privada escrita en la dirección, con usuario o en una redirección: rechazada sin conectar', con((q, r) => {
    if (q.url === '/priv') { r.statusCode = 302; r.setHeader('Location', 'https://192.168.1.1/x'); return r.end(); }
    if (q.url === '/meta') { r.statusCode = 301; r.setHeader('Location', 'https://169.254.169.254/latest'); return r.end(); }
    if (q.url === '/v6') { r.statusCode = 307; r.setHeader('Location', 'https://[::ffff:10.0.0.1]/'); return r.end(); }
    r.end('ok');
  }, async (w) => {
    for (const u of ['https://192.168.1.1/x', 'https://10.0.0.1:8443/', 'https://[::1]/', 'https://[fd00::1]/', 'https://169.254.169.254/', 'https://2852039166/', 'https://100.64.1.1/', 'https://[::ffff:7f00:1]/'])
      await rechaza(Red.abre(u), (e) => A.strictEqual(e.message, 'Esta dirección no está permitida (red privada)', u + ' → ' + e.message));
    await rechaza(Red.abre('https://usuario:clave@example.org/'), (e) => A.match(e.message, /https/));
    for (const r of ['/priv', '/meta', '/v6']) await rechaza(Red.abre(w.url + r), (e) => A.strictEqual(e.message, 'Esta dirección no está permitida (red privada)', r));
    A.strictEqual(w.visto.n, 3, 'solo se pidieron las tres redirecciones; nada llegó a la IP privada');
    A.strictEqual(C.enlace('https://192.168.1.1/a'), ''); A.strictEqual(C.enlace('https://[::1]/a'), ''); A.strictEqual(C.enlace('https://u:p@example.org/a'), ''); A.strictEqual(C.enlace('https://ejemplo.org/a'), 'https://ejemplo.org/a');
    A.strictEqual(C.enlace('/b', 'https://10.0.0.5/a'), '', 'una base privada tampoco vale');
    A.ok(C.enlace(w.url + '/x'), 'el simulador sigue pudiendo usar 127.0.0.1'); A.strictEqual(C.enlace('http://127.0.0.2/x'), ''); A.strictEqual(C.enlace('http://localhost/x'), '');
  }));
  prueba('red: la resolución propia rechaza lo privado y deja pasar lo público (una dirección y all:true)', async () => {
    const dame = (h, o) => new Promise((si) => Red.resuelve(h, o, (e, d, f) => si({ e, d, f })));
    for (const h of ['10.1.1.1', '192.168.0.9', '::1', 'fe80::2', '169.254.1.1']) {
      let r = await dame(h, {}); A.ok(r.e && r.e.code === 'EPRIVADA' && r.e.prohibida, h);
      r = await dame(h, { all: true }); A.ok(r.e && r.e.code === 'EPRIVADA', h + ' (all)');
    }
    let r = await dame('8.8.8.8', {}); A.ifError(r.e); A.strictEqual(r.d, '8.8.8.8');
    r = await dame('8.8.8.8', { all: true }); A.ifError(r.e); A.deepStrictEqual(r.d.map((x) => x.address), ['8.8.8.8']);
    r = await dame('127.0.0.1', {}); A.ifError(r.e, 'en modo simulado 127.0.0.1 vale'); A.strictEqual(r.d, '127.0.0.1');
    r = await dame('127.0.0.2', {}); A.ok(r.e && r.e.code === 'EPRIVADA', '127.0.0.2 no');
    r = await new Promise((si) => Red.resuelve('8.8.8.8', (e, d) => si({ e, d }))); A.ifError(r.e); // firma sin opciones
  });
  prueba('red: sin temporizadores ni conexiones vivas al terminar', async () => { Red.cierra(); await espera(50); A.strictEqual(Red.vivas(), 0); });
};

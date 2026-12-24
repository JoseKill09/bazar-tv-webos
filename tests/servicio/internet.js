// Prueba de SOLO LECTURA con Internet: lee los repositorios de repos.js con el servicio simulado y valida IPK reales sin instalarlos.
// Lanzar con: python3 tests/servicio/internet.py
const cp = require('child_process'), fs = require('fs'), crypto = require('crypto'), path = require('path');
const F = process.env.SIM_FUENTE, C = require(path.join(F, 'servicio/catalogo.js')), idDelIpk = require(path.join(F, 'servicio/ipk.js')), N = Number(process.env.IPKS || 5);
(async () => {
  fs.mkdirSync('/tmp/datos'); const t0 = Date.now(), h = cp.spawn('node', [path.join(F, 'servicio/service.js')], { env: Object.assign({}, process.env, { BAZAR_SIMULADO: '1', BAZAR_TELE: path.join(__dirname, '../sim/tele.js'), BAZAR_DATOS: '/tmp/datos' }), stdio: ['ignore', 'pipe', 'inherit'] });
  await new Promise((si) => h.stdout.once('data', si)); const t1 = Date.now(), api = 'http://127.0.0.1:8787/api/', token = (await (await fetch(api + 'sim-sesion')).json()).token, H = { headers: { Authorization: 'Bearer ' + token } };
  const get = async (r) => { const i = Date.now(), t = await (await fetch(api + r, H)).text(); return { d: JSON.parse(t), bytes: Buffer.byteLength(t), ms: Date.now() - i }; };
  while ((await get('estado')).d.cargando) await new Promise((s) => setTimeout(s, 100));
  console.log(`Arranque ${t1 - t0} ms; carga completa ${Date.now() - t1} ms; memoria ${/VmRSS:\s*(.*)/.exec(fs.readFileSync(`/proc/${h.pid}/status`))[1]}`);
  const repos = (await get('repos')).d.repos; for (const r of repos) console.log(`  ${r.estado.ok ? 'ok ' : 'MAL'} ${String(r.estado.n).padStart(4)}  ${r.nombre}${r.estado.error ? ' — ' + r.estado.error : ''}`);
  const cat = await get('catalogo'), a = cat.d.apps, cuenta = (f) => a.filter(f).length;
  console.log(`Repos ${repos.length}, fallan ${repos.filter((r) => !r.estado.ok).length}. Apps ${a.length}; catálogo ${(cat.bytes / 1024).toFixed(0)} KB en ${cat.ms} ms; en disco ${(fs.statSync('/tmp/datos/catalogo.json').size / 1024).toFixed(0)} KB`);
  console.log(`root ${cuenta((x) => x.root)}, incompatibles ${cuenta((x) => x.compatible === false)}, compat. desconocida ${cuenta((x) => x.compatible === null)}, sin icono ${cuenta((x) => !x.icono)}, icono incrustado ${cuenta((x) => x.icono.startsWith('data:'))}, sin tamaño ${cuenta((x) => !x.tam)}, sin captura ${cuenta((x) => !x.captura)}`);
  const cats = {}; a.forEach((x) => { cats[x.cat] = (cats[x.cat] || 0) + 1; }); console.log('categorías', JSON.stringify(cats));
  const disco = JSON.parse(fs.readFileSync('/tmp/datos/catalogo.json')), une = C.une(repos.filter((r) => disco[r.url]).map((r) => ({ repo: r, fichas: disco[r.url] })), '11.2.0'), varios = une.filter((x) => new Set(x.origenes.map((o) => o.repo)).size > 1);
  console.log(`Orígenes ${une.reduce((s, x) => s + x.origenes.length, 0)}, sin huella ${une.reduce((s, x) => s + x.origenes.filter((o) => !o.sha).length, 0)}. IDs con varios repositorios: ${varios.length}`);
  for (const x of varios) { const e = C.elige(x), mas = x.origenes.filter((o) => o.repo !== e.repo && C.compara(o.version, e.version) > 0); console.log(`  ${x.id}: elegido ${e.repoNombre} ${e.version}; ${x.origenes.length} orígenes${mas.length ? '; más nuevo en ' + mas.map((o) => o.repoNombre + ' ' + o.version).join(', ') : ''}`); }
  const por = {}; a.forEach((x) => { por[x.nivel] = (por[x.nivel] || 0) + 1; }); console.log('apps por nivel', JSON.stringify(por));
  const baja = une.filter((x) => { const e = C.elige(x), p = x.origenes[0]; return e.repo !== p.repo; }); console.log('Primera opción no utilizable y se ofrece otra: ' + (baja.map((x) => `${x.id} (${x.origenes[0].repoNombre} root=${x.origenes[0].root} compat=${x.origenes[0].compatible} → ${C.elige(x).repoNombre}, ${C.elige(x).nivel})`).join('; ') || 'ninguna'));
  // Novedades reales de 8 apps de repositorios distintos, repartidas por el catálogo
  const rv = new Set(), ocho = a.filter((x) => x.nivel !== 'comunidad' && !rv.has(x.repo) && rv.add(x.repo)).filter((x, i, l) => i % Math.max(1, Math.floor(l.length / 8)) === 0).slice(0, 8);
  for (const x of ocho) { const n = await get('novedades?id=' + encodeURIComponent(x.id)); console.log(`  NOVEDADES ${x.id} ${x.version} [${x.repo}] ${n.ms} ms ${n.d.fuente || '-'}: ${n.d.versiones.map((v) => v.version).join(' ')} ${n.d.aviso || ''}\n      ${JSON.stringify((n.d.versiones[0] || { texto: '' }).texto.slice(0, 160))}`); }
  console.log('CATÁLOGO id | título | repositorio | nivel | origen'); for (const x of une) { const e = C.elige(x); console.log(`  ${x.id} | ${x.titulo} | ${e.repoNombre} | ${e.nivel} | ${e.root ? 'root ' : ''}${e.fuente || e.ipk}`); }
  h.kill();
  // Un IPK pequeño por repositorio distinto
  const vistos = new Set(), lista = []; for (const o of une.flatMap((x) => x.origenes.map((o) => Object.assign({ id: x.id }, o))).filter((o) => o.sha && o.tam > 0 && o.tam < 6e6).sort((x, y) => x.tam - y.tam)) if (!vistos.has(o.repo)) { vistos.add(o.repo); lista.push(o); }
  let bien = 0; for (const o of lista.slice(0, N)) {
    try {
      let u = o.ipk, r; for (let i = 0; i < 8; i++) { r = await fetch(u, { redirect: 'manual', signal: AbortSignal.timeout(60000) }); if (r.status < 300 || r.status > 399) break; u = C.enlace(r.headers.get('location'), u); if (!u) throw new Error('redirección insegura'); }
      if (!r.ok) throw new Error('HTTP ' + r.status); const b = Buffer.from(await r.arrayBuffer()); fs.writeFileSync('/tmp/x.ipk', b); const sha = crypto.createHash('sha256').update(b).digest('hex') === o.sha, id = idDelIpk('/tmp/x.ipk'); if (sha && id === o.id) bien++;
      console.log(`  IPK ${sha ? 'huella ok' : 'HUELLA MAL'}; id ${id === o.id ? 'ok' : `DISTINTO (${id})`}; ${b.length} B (anunciado ${o.tam}) — ${o.id} ${o.version} [${o.repoNombre}]`);
    } catch (e) { console.log(`  IPK FALLO ${e.message} — ${o.id} [${o.repoNombre}]`); }
  }
  console.log(`IPK correctos ${bien} de ${Math.min(N, lista.length)}`);
})();

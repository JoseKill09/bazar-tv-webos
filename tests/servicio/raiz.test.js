// Apps que piden root: se pueden instalar, con aviso, cuando la tele no lo tiene.
const { caso, entrada, hasta } = require('./ayuda'), A = require('node:assert/strict'), fs = require('fs'), path = require('path');
const B = entrada('buena-1.0.0').id, RAIZ = { rootRequired: true }, SIN_HUELLA = { ipkHash: undefined };
const conRoot = (S, v) => hasta(async () => (await S.get('estado')).conRoot === v, 'conRoot=' + v);
const espera = async (S, r) => { A.equal(r.codigo, 200, JSON.stringify(r.d)); return S.fin(r.d.tarea); };

caso('sin root (por defecto): estado.conRoot es false y el aviso es 409 con codigo «root», exacto', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0', {}, RAIZ)] };
  const S = await inicia(['/r.json']); A.strictEqual((await S.get('estado')).conRoot, false);
  A.equal((await S.get('catalogo')).apps.find((a) => a.id === B).root, true);
  const r = await S.post('instalar', { id: B });
  A.equal(r.codigo, 409); A.deepEqual(r.d, { error: 'Esta app pide root y tu tele no lo tiene: podría no funcionar', codigo: 'root' });
  for (const x of [false, 1, 'true', null]) A.equal((await S.post('instalar', { id: B, conRoot: x })).codigo, 409, 'solo conRoot:true confirma');
  A.ok(!S.tele().diario.some(([q]) => q === 'instala'), 'sin confirmar no se instala nada');
  A.equal((await espera(S, await S.post('instalar', { id: B, conRoot: true }))).estado, 'hecho');
  A.equal((await S.get('catalogo')).apps.find((a) => a.id === B).instalada, '1.0.0');
});
caso('los dos avisos se encadenan: primero root y luego huella, con su codigo cada uno', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0', {}, Object.assign({}, RAIZ, SIN_HUELLA))] };
  const S = await inicia(['/r.json']);
  let r = await S.post('instalar', { id: B }); A.equal(r.codigo, 409); A.equal(r.d.codigo, 'root');
  r = await S.post('instalar', { id: B, conRoot: true }); A.equal(r.codigo, 409); A.deepEqual(r.d, { error: 'Falta confirmar: esta app no trae huella de verificación', codigo: 'huella' });
  r = await S.post('instalar', { id: B, sinHuella: true }); A.equal(r.codigo, 409); A.equal(r.d.codigo, 'root', 'confirmar la huella no confirma el root');
  A.equal((await espera(S, await S.post('instalar', { id: B, conRoot: true, sinHuella: true }))).estado, 'hecho');
  A.equal(S.tele().diario.filter(([q, e]) => q === 'instala' && e === 'fin').length, 1);
});
caso('con root no hay aviso: instala directo y estado.conRoot es true; si la consulta falla, vuelve a false', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0', {}, RAIZ)] };
  const S = await inicia(['/r.json'], { tele: { raiz: true } }); await conRoot(S, true);
  A.equal((await espera(S, await S.post('instalar', { id: B }))).estado, 'hecho');
  S.ponTele({ falla: { raiz: 'sin respuesta' } }); await S.post('refrescar'); await conRoot(S, false);
  S.ponTele({ falla: {}, raiz: true }); await S.post('refrescar'); await conRoot(S, true);
});
caso('una app que no pide root no necesita confirmación aunque la tele no tenga root', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] };
  const S = await inicia(['/r.json']); A.equal((await espera(S, await S.post('instalar', { id: B }))).estado, 'hecho');
});
const SIN_DATO = { rootRequired: undefined };
caso('T5: root «no indicado»: al instalar sin root en la tele se avisa (409 «root», indicado:false), con conRoot se instala, y con root en la tele o root:false no hay aviso', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0', {}, SIN_DATO)] };
  const S = await inicia(['/r.json']); A.equal((await S.get('catalogo')).apps.find((a) => a.id === B).root, false, 'la API solo dice true cuando lo pide seguro');
  const r = await S.post('instalar', { id: B }); A.equal(r.codigo, 409);
  A.deepEqual(r.d, { error: 'Esta app no indica si necesita root y tu tele no lo tiene: podría no funcionar', codigo: 'root', indicado: false });
  A.equal((await S.post('instalar', { id: B, conRoot: 'true' })).codigo, 409, 'solo conRoot:true confirma');
  A.equal((await espera(S, await S.post('instalar', { id: B, conRoot: true }))).estado, 'hecho');
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0', {}, SIN_DATO)] };
  const T = await inicia(['/r.json'], { tele: { raiz: true } }); await conRoot(T, true); A.equal((await espera(T, await T.post('instalar', { id: B }))).estado, 'hecho', 'con root en la tele no se avisa');
});
caso('T5: al actualizar solo se avisa si la versión nueva EMPIEZA a pedir root; lo ya avisado no vuelve a preguntar', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] };
  const S = await inicia(['/r.json']); await espera(S, await S.post('instalar', { id: B })); await S.refresca();
  w.rutas['/r.json'] = { packages: [entrada('buena-1.2.0', {}, RAIZ)] }; await S.refresca();
  const a = (await S.get('catalogo')).apps.find((x) => x.id === B); A.equal(a.root, true); A.equal(a.actualiza, true, 'hay actualización pese al root');
  const r = await S.post('instalar', { id: B }); A.equal(r.codigo, 409);
  A.deepEqual(r.d, { error: 'Esta versión empieza a pedir root y tu tele no lo tiene: podría no funcionar', codigo: 'root', indicado: true, actualiza: true });
  A.equal((await S.get('catalogo')).apps.find((x) => x.id === B).instalada, '1.0.0', 'sin confirmar no se toca nada');
  A.equal((await espera(S, await S.post('instalar', { id: B, conRoot: true }))).estado, 'hecho');
  A.equal((await S.get('catalogo')).apps.find((x) => x.id === B).instalada, '1.2.0');
  // ya pedía root: la siguiente actualización no pregunta otra vez
  w.rutas['/r.json'] = { packages: [entrada('buena-9.0.0', {}, RAIZ)] }; await S.refresca();
  A.equal((await espera(S, await S.post('instalar', { id: B }))).estado, 'hecho', 'root → root: sin aviso');
});
caso('T5: de «sin root» a «no indicado» al actualizar no avisa, y si no se sabe qué decía la versión puesta tampoco', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] };
  const S = await inicia(['/r.json']); await espera(S, await S.post('instalar', { id: B })); await S.refresca();
  w.rutas['/r.json'] = { packages: [entrada('buena-1.2.0', {}, SIN_DATO)] }; await S.refresca();
  A.equal((await espera(S, await S.post('instalar', { id: B }))).estado, 'hecho');
  // app puesta a mano (la tele la tiene y el catálogo no sabe de ella): se desconoce lo anterior
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0', {}, RAIZ)] };
  const U = await inicia(['/r.json'], { tele: { instaladas: [{ id: B, version: '0.5.0', titulo: 'App' }] } });
  const x = (await U.get('catalogo')).apps.find((q) => q.id === B); A.ok(x);
  A.equal((await espera(U, await U.post('instalar', { id: B, otroOrigen: true }))).estado, 'hecho', 'sin dato de la anterior no se pregunta de más');
});
caso('la copia restaura también las apps que piden root, marcadas', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0', {}, RAIZ)] };
  let S = await inicia(['/r.json']); await espera(S, await S.post('instalar', { id: B, conRoot: true }));
  const base = S.base; await S.para(); S.parado = true; S.ponTele({ instaladas: [] });
  S = await inicia(['/r.json'], { base }); await S.refresca();
  A.deepEqual((await S.get('copia')).faltan.map(({ id, estado, root }) => ({ id, estado, root })), [{ id: B, estado: 'lista', root: true }]);
  const r = (await S.post('restaurar')).d; A.equal(r.puestas, 1); A.equal(r.omitidas.length, 0); await S.fin((await S.get('estado')).tareas.at(-1).n);
  A.equal((await S.get('estado')).faltan, 0);
  // con root la nota desaparece
  S.ponTele({ instaladas: [], raiz: true }); await S.post('refrescar'); await conRoot(S, true);
  A.equal((await S.get('copia')).faltan[0].root, false);
});
caso('elige sigue prefiriendo el origen sin root, y un origen solo con root se sigue ofreciendo desde su repositorio', async (w, inicia) => {
  w.rutas['/1.json'] = { packages: [entrada('buena-1.0.0'), entrada('buena-1.2.0', {}, RAIZ)] };
  const S = await inicia(['/1.json']), d = await S.get('app?id=' + B);
  A.equal(d.origenes.length, 2); A.equal(d.origenes.find((o) => o.clave === d.elegido).version, '1.0.0', 'la versión sin root gana a la más alta con root');
  w.rutas['/1.json'] = { packages: [entrada('buena-1.2.0', {}, RAIZ)] }; await S.refresca();
  A.equal((await espera(S, await S.post('instalar', { id: B, conRoot: true }))).estado, 'hecho');
  w.rutas['/1.json'] = { packages: [entrada('buena-9.0.0', {}, RAIZ)] }; await S.refresca();
  const a = (await S.get('catalogo')).apps.find((x) => x.id === B); A.deepEqual([a.version, a.actualiza, a.cambiaOrigen], ['9.0.0', true, false], 'seguir en el mismo repositorio aunque ahora pida root no es un cambio de origen');
});
caso('refrescar: el servicio cuenta las apps nuevas, avisa si ningún repositorio respondió y no toca «nueva» de las visitas', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] };
  const S = await inicia(['/r.json']), n0 = (await S.get('estado')).refresco; A.equal(n0.ok, true); A.equal(n0.nuevas, 0, 'la primera carga no cuenta como novedad');
  await S.post('visita'); const nueva = async (id) => (await S.get('catalogo')).apps.find((a) => a.id === id).nueva;
  // sin cambios en el repositorio
  await S.post('refrescar'); let r = await hasta(async () => { const e = await S.get('estado'); return !e.cargando && e.refresco.n > n0.n && e.refresco; }, 'refresco 1'); A.deepEqual({ nuevas: r.nuevas, ok: r.ok }, { nuevas: 0, ok: true });
  // aparece una app: se cuenta una vez y sigue siendo «nueva desde tu última visita»
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0'), entrada('segunda-1.0.0')] };
  await S.post('refrescar'); r = await hasta(async () => { const e = await S.get('estado'); return !e.cargando && e.refresco.n > r.n && e.refresco; }, 'refresco 2'); A.deepEqual({ nuevas: r.nuevas, ok: r.ok }, { nuevas: 1, ok: true });
  A.equal(await nueva('org.ejemplo.segunda'), true); A.equal(await nueva(B), false);
  await S.post('refrescar'); r = await hasta(async () => { const e = await S.get('estado'); return !e.cargando && e.refresco.n > r.n && e.refresco; }, 'refresco 3'); A.equal(r.nuevas, 0); A.equal(await nueva('org.ejemplo.segunda'), true, 'refrescar de nuevo no la desmarca');
  // ningún repositorio responde: ok=false y el catálogo anterior se conserva
  const antes = (await S.get('catalogo')).apps.length; w.rutas['/r.json'] = (q, r2) => { r2.statusCode = 500; r2.end(); };
  await S.post('refrescar'); r = await hasta(async () => { const e = await S.get('estado'); return !e.cargando && e.refresco.n > r.n && e.refresco; }, 'refresco 4'); A.deepEqual({ nuevas: r.nuevas, ok: r.ok }, { nuevas: 0, ok: false });
  A.equal((await S.get('catalogo')).apps.length, antes, 'se conserva el catálogo anterior');
});

// Copia de las apps: tiene que sobrevivir a que la tele las borre todas.
const { caso, entrada } = require('./ayuda'), A = require('node:assert/strict'), fs = require('fs'), path = require('path');
const B = entrada('buena-1.0.0').id;
const lista = async (S) => (await S.get('copia')).faltan;
const instala = async (S) => { const r = await S.post('instalar', { id: B }); A.equal(r.codigo, 200, JSON.stringify(r.d)); A.equal((await S.fin(r.d.tarea)).estado, 'hecho'); };
caso('la copia sobrevive al borrado de la tele, restaura y solo olvida lo que se quita desde Bazar TV', async (w, inicia) => {
  w.rutas['/r.json'] = { packages: [entrada('buena-1.0.0')] };
  let S = await inicia(['/r.json']); await instala(S);
  A.equal((await S.get('estado')).copiadas, 1); A.equal((await S.get('estado')).faltan, 0);
  const base = S.base; await S.para(); S.parado = true;
  S.ponTele({ instaladas: [] }); // la tele lo borra todo
  S = await inicia(['/r.json'], { base }); await S.refresca();
  A.equal((await S.get('estado')).faltan, 1); A.equal((await lista(S))[0].estado, 'lista');
  A.equal((await S.post('restaurar')).d.puestas, 1); await S.fin((await S.get('estado')).tareas.at(-1).n);
  A.equal((await S.get('estado')).faltan, 0);
  const q = await S.post('desinstalar', { id: B }); await S.fin(q.d.tarea);
  const e = await S.get('estado'); A.equal(e.copiadas, 0); A.equal(e.faltan, 0);
  A.deepEqual(JSON.parse(fs.readFileSync(path.join(S.datos, 'copia.json'))).apps, []);
});
caso('lo que no se puede restaurar se explica y se puede olvidar; los repositorios exportados no llevan claves', async (w, inicia) => {
  const S = await inicia([], { archivos: { 'copia.json': JSON.stringify({ apps: [{ id: 'org.no.existe', titulo: 'Fantasma' }, null, 7] }), 'ajustes.json': JSON.stringify({ propios: [{ nombre: 'uno', url: 'https://a.ejemplo/apps.json' }, { nombre: 'clave', url: 'https://a.ejemplo/apps.json?k=1' }] }) } });
  A.deepEqual((await lista(S)).map((x) => x.estado), ['sincatalogo']);
  const r = (await S.post('restaurar')).d; A.equal(r.puestas, 0); A.equal(r.omitidas.length, 1);
  A.deepEqual(JSON.parse(fs.readFileSync(path.join(S.datos, 'repos-exportados.json'))).map((x) => x.nombre), ['uno']);
  const van = await lista(S); await S.post('olvidar', { ids: [van[0].id, 'no.existe'] }); A.equal((await lista(S)).length, van.length - 1, 'se puede olvidar solo una');
  await S.post('olvidar', { ids: [] }); A.equal((await lista(S)).length, van.length - 1, 'una lista vacía no olvida nada');
  await S.post('olvidar', {}); A.equal((await lista(S)).length, 0); A.equal((await S.get('estado')).copiadas, 0);
});

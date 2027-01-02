#!/usr/bin/env node
'use strict';
// La cifra de apps del README: las mismas que enseña la tienda en la tele, contadas con su propio código (fuente/servicio).
// Uso: node indice/contar.js <carpeta de la rama index>   ->   {"n": 1210, "fallos": 0}
// Solo lee. Lo que traen los catálogos es texto ajeno: lo valida catalogo.js, igual que en la tele.
const fs = require('fs'), path = require('path');
const FUENTE = [process.env.INDICE_FUENTE, path.join(__dirname, '../fuente/servicio'), path.join(__dirname, '../../fuente/servicio')].find((d) => d && fs.existsSync(path.join(d, 'catalogo.js')));
const C = require(path.join(FUENTE, 'catalogo.js')), REPOS = require(path.join(FUENTE, 'repos.js'));

async function baja(url, tope, ms) {
  const corte = AbortSignal.timeout(ms || 25000);
  for (let salto = 0; salto < 8; salto++) {
    const r = await fetch(url, { redirect: 'manual', signal: corte });
    if (r.status >= 300 && r.status < 400) { url = C.enlace(r.headers.get('location'), url); if (!url) throw new Error('redirección no admitida'); continue; }
    if (!r.ok) throw new Error('HTTP ' + r.status);
    const t = []; let n = 0;
    for await (const b of r.body) { n += b.length; if (n > tope) throw new Error('respuesta demasiado grande'); t.push(Buffer.from(b)); }
    return Buffer.concat(t).toString('utf8').replace(/^﻿/, '');
  }
  throw new Error('demasiadas redirecciones');
}

async function cuenta(carpeta, lee = baja, repos = REPOS) {
  const local = (n) => { try { return fs.readFileSync(path.join(carpeta, n), 'utf8'); } catch (e) { return ''; } };
  const indice = REPOS.find((r) => r.url.endsWith('/index/apps.json')), propio = local('apps.json');
  let fallos = 0;
  const leidos = await C.limita(repos, 6, async (repo) => {
    const trae = indice && repo.url === indice.url && propio ? async (u, t, ms) => (u === repo.url ? propio : lee(u, t, ms)) : lee; // el índice recién hecho, no el publicado
    try { return { repo, fichas: await C.leeRepo(repo, trae) }; } catch (e) {
      if (!(repo.url === REPOS.PROPIO && /^HTTP (404|410)$/.test(e.message))) { fallos++; console.error('AVISO: sin contar', repo.nombre, e.message); }
      return null;
    }
  });
  // Los mismos dos filtros que la tele: la tienda solo sale de su repositorio y las apps para adultos no vienen de serie
  const suya = (f) => f.id.toLowerCase() === 'tv.bazar.app' || f.id.toLowerCase().startsWith('tv.bazar.app.');
  const pasa = (r, f) => (r.url === REPOS.PROPIO || !suya(f)) && (r.nivel === 'propio' || !C.esAdulta(f));
  const datos = C.validaDatos(local('datos.json')) || null;
  const apps = C.une(leidos.filter(Boolean).map((x) => ({ repo: x.repo, fichas: x.fichas.filter((f) => pasa(x.repo, f)) })), '', datos);
  return { n: apps.filter((a) => !a.rota).length, fallos };
}
module.exports = { cuenta };
if (require.main === module) cuenta(process.argv[2]).then((r) => { process.stdout.write(JSON.stringify(r) + '\n'); process.exit(0); }, (e) => { console.error(e); process.exit(1); });

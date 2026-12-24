// Qué trae cada versión: publicaciones de GitHub o, si no hay, el archivo de cambios que indique el repositorio.
const C = require('./catalogo');
const FRESCO = 6 * 3600e3, MAX_VERSIONES = 20, MAX_COPIAS = 60, AGENTE = { Accept: 'application/vnd.github+json', 'X-GitHub-Api-Version': '2022-11-28' };

// ---------- Texto
// Todas las repeticiones están acotadas para que un texto hostil no bloquee el servicio
function mdATexto(md, max) {
  let t = String(md || '').slice(0, 20000).replace(/\r/g, '');
  t = t.split('<!--').map((x, i) => { if (!i) return x; const k = x.indexOf('-->'); return k < 0 ? '' : x.slice(k + 3); }).join('');
  t = t.split('\n').filter((l) => !/^\s{0,20}(```|~~~|\[!\w{1,20}\]|\|?[\s:|-]{0,200}-{3}[\s:|-]{0,200}$|[*_=-]{3,200}\s{0,20}$|\**Full Changelog\**\s?:)/i.test(l)).map((l) => l
    .replace(/^\s{0,20}(?:>\s?){1,5}/, '').replace(/^\s{0,20}#{1,6}\s{1,20}/, '').replace(/^(\s{0,20})[*+-]\s{1,20}(?:\[[ x]\]\s)?/i, '$1• ')
    .replace(/^\s{0,20}\|/, '').replace(/\|\s{0,20}$/, '').replace(/\s\|\s/g, ' · ')).join('\n');
  t = t.replace(/!\[[^\[\]\n]{0,300}\]\([^()\n]{0,1000}\)/g, '').replace(/\[([^\[\]\n]{0,300})\]\([^()\n]{0,1000}\)/g, '$1')
    .replace(/https:\/\/github\.com\/[\w.-]{1,40}\/[\w.-]{1,100}\/(?:pull|issues)\/(\d{1,9})/g, '#$1')
    .replace(/\*\*|~~|`/g, '').replace(/(^|[\s(])__(?=\S)([^_\n]{1,300})__/g, '$1$2').replace(/(^|[\s(])[*_](?=\S)([^*_\n]{1,300})[*_](?=$|[\s.,:;!?)])/gm, '$1$2').replace(/\\([\\*_#`~\[\]()>.!-])/g, '$1');
  t = C.sinHtml(t); max = max || 1800;
  return t.length > max ? t.slice(0, max - 1).replace(/\s+\S{0,40}$/, '') + '…' : t;
}

// ---------- Versiones y a qué app pertenecen
// «v1.2.3» → {version:'1.2.3', familia:''}; «reloj-v1.2.3-beta.1» → {version:'1.2.3-beta.1', familia:'reloj'}
function partes(etiqueta) {
  const e = String(etiqueta || '').slice(0, 120), m = /^(.*?)(\d{1,9}(?:\.\d{1,9}){1,5})(.*)$/.exec(e) || /^(.*?)(\d{1,12})()$/.exec(e);
  if (!m) return { version: '', familia: e.toLowerCase() };
  const cola = /^[-+._]?(?:alpha|beta|rc|pre|preview|dev|hotfix|patch|build|nightly|[a-z]?\d)[\w.+-]*$/i.test(m[3]) ? m[3] : '';
  const ante = m[1].toLowerCase().replace(/(^|[^a-z])v$/, '$1').replace(/[^a-z0-9]+$/, '').replace(/^(release|version|ver|rel|stable|build|r)$/, '');
  return { version: m[2] + cola, familia: cola || !m[3] ? ante : ante + '|' + m[3].toLowerCase().replace(/^[^a-z0-9]+/, '') };
}
const archivo = (u) => { try { return decodeURIComponent(new URL(u).pathname.split('/').pop()).toLowerCase(); } catch (e) { return ''; } };
const sinVersion = (n) => n.replace(/\.ipk$/, '').replace(/[-_. ]?v?\d{1,9}(?:\.\d{1,9}){1,5}(?:[-_.]?(?:alpha|beta|rc|dev)[.\d]{0,9})?/g, '').replace(/[-_.](?:all|arm|noarch|webos)$/, '').replace(/[^a-z0-9]+$/, '');
const llevaId = (n, id) => { const i = n.indexOf(id.toLowerCase()), f = n.slice(i + id.length); return i >= 0 && !/[a-z0-9.]/.test(n[i - 1] || '') && (f === '' || f === '.ipk' || !/^[a-z0-9.]/.test(f)); };
function repoDe(u) {
  let x; try { x = new URL(u); } catch (e) { return null; }
  if (!/^(www\.)?github\.com$/.test(x.hostname) || x.protocol !== 'https:') return null;
  const [d, r0] = x.pathname.split('/').slice(1), r = (r0 || '').replace(/\.git$/i, '');
  return /^[a-z\d][a-z\d-]{0,38}$/i.test(d || '') && /^[\w.-]{1,100}$/.test(r) && !/^\.+$/.test(r) ? d + '/' + r : null;
}
const etiquetaDe = (u) => { const m = /^https:\/\/(?:www\.)?github\.com\/[^/]+\/[^/]+\/releases\/download\/([^/]+)\//.exec(u || ''); try { return m ? decodeURIComponent(m[1]) : ''; } catch (e) { return ''; } };

// Publicaciones de un repositorio → solo las de esta app, aunque publique varias
function deLaApp(pubs, id, o, vecinas) {
  const mio = archivo(o.ipk), mia = sinVersion(mio), actual = etiquetaDe(o.ipk);
  const es = (n) => llevaId(n, id) || (!!mia && sinVersion(n) === mia), deOtra = (n) => vecinas.some((v) => llevaId(n, v.id) || (v.familia && sinVersion(n) === v.familia));
  const igual = pubs.find((p) => p.etiqueta === actual) || pubs.find((p) => p.ipks.some(es)) || pubs.find((p) => C.compara(partes(p.etiqueta).version, o.version) === 0 && partes(p.etiqueta).version);
  const familia = igual && partes(igual.etiqueta).version ? partes(igual.etiqueta).familia : '', sal = new Map();
  for (const p of pubs) {
    const e = partes(p.etiqueta), propio = p.ipks.find(es);
    if (!propio && ((p.ipks.length && p.ipks.every(deOtra)) || (e.version && e.familia !== familia) || (!e.version && p.etiqueta !== actual))) continue;
    // Un lote con varias apps lleva la versión de cada una en el nombre de su archivo
    let version = e.version; const enArchivo = propio && partes(propio.replace(/\.ipk$/, '').replace(/[-_.](all|arm|noarch|webos)$/, '')).version;
    if (p.etiqueta === actual) version = o.version; else if (enArchivo && enArchivo.includes('.') && !(version.includes('.') && propio.includes(version))) version = enArchivo;
    if (!version) version = partes(p.nombre).version; if (!version) continue;
    if (!sal.has(version)) sal.set(version, { version, previa: p.previa, fecha: p.fecha, texto: (p.previa ? 'Versión preliminar.' + (p.texto ? '\n' : '') : '') + p.texto });
  }
  return [...sal.values()];
}
// Archivo de cambios: se parte por los títulos que contienen un número de versión
function deCambios(t, disponible) {
  if (/^\s*(<!doctype|<html|<h\d|<p\b|<div|<ul)/i.test(t)) t = C.sinHtml(t);
  const sal = []; let v = null;
  for (const l of t.slice(0, 200000).split('\n')) {
    const m = /^\s{0,3}(?:#{1,4}\s{1,5}|\*\*|(?=\[?v?\d{1,9}\.\d{1,9}(?:\.\d{1,9})?\]?\s{0,5}(?:$|[-–—:(])))(?:versi[oó]n\s|release\s)?\[?v?(\d{1,9}(?:\.\d{1,9}){1,5}(?:-[\w.]{1,30})?)\]?(.{0,120})$/i.exec(l);
    if (m) { if (sal.length >= MAX_VERSIONES) break; const f = /\d{4}-\d{2}-\d{2}/.exec(m[2]); v = { version: m[1], fecha: (f && Date.parse(f[0])) || 0, l: [] }; sal.push(v); } else if (v) v.l.push(l);
  }
  if (sal.length) return sal.map(({ l, ...x }) => Object.assign(x, { texto: mdATexto(l.join('\n')) }));
  const uno = mdATexto(t); return uno ? [{ version: disponible, fecha: 0, texto: uno }] : [];
}

// ---------- Consulta con copia en disco
const hace = (ms) => { const h = Math.round(ms / 3600e3); return h < 1 ? 'hace menos de una hora' : h < 48 ? `hace ${h} h` : `hace ${Math.round(h / 24)} días`; };
const cadena = (v, n) => (typeof v === 'string' ? v.slice(0, n) : '');
module.exports = function crea({ api, pide, guarda, cache }) {
  const copias = new Map(Object.entries(cache).filter(([, c]) => c && typeof c.cuando === 'number' && Array.isArray(c.datos) && c.datos.every((p) => p && typeof p.texto === 'string' && (p.version || (typeof p.etiqueta === 'string' && typeof p.nombre === 'string' && Array.isArray(p.ipks) && p.ipks.every((x) => typeof x === 'string'))))));
  const enCurso = new Map(); let pausa = 0; // GitHub sin clave: 60 consultas por hora
  function anota(k, c) { copias.delete(k); copias.set(k, c); while (copias.size > MAX_COPIAS) copias.delete(copias.keys().next().value); guarda(Object.fromEntries(copias)); }
  // → {datos, aviso}; una sola petición a la vez por clave
  function trae(k, url, lee, vieja, github) {
    const c = copias.get(k), edad = c ? Math.abs(Date.now() - c.cuando) : Infinity;
    if (c && edad < (vieja ? 30 * 60e3 : FRESCO)) return Promise.resolve({ datos: c.datos });
    if (enCurso.has(k)) return enCurso.get(k);
    const conCopia = (aviso) => (c ? { datos: c.datos, aviso: `${aviso} Se muestra la copia de ${hace(edad)}.` } : { datos: [], aviso });
    const LIMITE = 'GitHub ha limitado las consultas durante un rato.';
    const p = (async () => {
      if (github && Date.now() < pausa) return conCopia(LIMITE);
      try {
        const r = await pide(url, Object.assign({}, github ? AGENTE : {}, c && c.etag ? { 'If-None-Match': c.etag } : {}));
        if (r.codigo === 304 && c) { anota(k, Object.assign({}, c, { cuando: Date.now() })); return { datos: c.datos }; }
        if (r.codigo === 403 || r.codigo === 429) {
          const s = Number(r.cab('retry-after')) || (r.cab('x-ratelimit-remaining') === '0' ? Number(r.cab('x-ratelimit-reset')) - Date.now() / 1000 : 0);
          if (github) pausa = Date.now() + Math.min(3600, Math.max(60, s || 0)) * 1000;
          return conCopia(github ? LIMITE : 'No se han podido consultar las novedades.');
        }
        const datos = r.codigo === 200 ? lee(r.texto) : []; anota(k, { cuando: Date.now(), etag: cadena(r.cab('etag'), 200), datos }); return { datos };
      } catch (e) { return conCopia('No se han podido consultar las novedades.'); }
    })();
    enCurso.set(k, p); p.finally(() => enCurso.delete(k)); return p;
  }
  const publicaciones = (t) => { const l = JSON.parse(t); if (!Array.isArray(l)) throw new Error('formato'); return l.filter((r) => r && r.draft !== true && typeof r.tag_name === 'string').slice(0, 30).map((r) => ({ etiqueta: cadena(r.tag_name, 120), nombre: C.texto(r.name, 120), previa: r.prerelease === true, fecha: Date.parse(r.published_at) || 0, texto: mdATexto(cadena(r.body, 20000)), ipks: (Array.isArray(r.assets) ? r.assets : []).map((a) => cadena(a && a.name, 200).toLowerCase()).filter((n) => n.endsWith('.ipk')).slice(0, 40) })); };

  return async function novedades(id, o, vecinas, instalada) {
    const acaba = (l, fuente, aviso) => Object.assign({ versiones: l.sort((a, b) => C.compara(b.version, a.version) || b.fecha - a.fecha).slice(0, MAX_VERSIONES).map((v) => ({ version: C.texto(v.version, 40), fecha: v.fecha, texto: v.texto, nueva: !!instalada && C.compara(v.version, instalada) > 0 })), fuente }, aviso ? { aviso } : {});
    let aviso = '';
    try {
      const deIpk = etiquetaDe(o.ipk) ? repoDe(o.ipk) : null, candidatos = [...new Set([deIpk, repoDe(o.fuente), repoDe(o.cambios), repoDe(o.ipk)].filter(Boolean))].slice(0, 2); let mudas = null;
      for (const g of candidatos) {
        const k = 'gh:' + g.toLowerCase(), c = copias.get(k), falta = !!c && c.datos.length > 0 && !deLaApp(c.datos, id, o, []).some((v) => C.compara(v.version, o.version) >= 0);
        const r = await trae(k, `${api}/repos/${g}/releases?per_page=30`, publicaciones, falta, true); aviso = r.aviso || aviso;
        const otras = vecinas.filter((v) => (repoDe(v.ipk) || '').toLowerCase() === g.toLowerCase()).map((v) => ({ id: v.id, familia: sinVersion(archivo(v.ipk)) })).filter((v) => v.familia !== sinVersion(archivo(o.ipk)));
        const l = deLaApp(r.datos, id, o, otras).filter((v) => !(v.previa && C.compara(v.version, o.version) > 0)); if (l.some((v) => v.texto)) return acaba(l, 'github', r.aviso); if (l.length && !mudas) mudas = l;
      }
      if (o.cambios) {
        const m = /^https:\/\/github\.com\/([^/]+\/[^/]+)\/(?:blob|raw)\/(.+)$/.exec(o.cambios), url = m ? `https://raw.githubusercontent.com/${m[1]}/${m[2]}` : o.cambios;
        if (m || !repoDe(url)) { const r = await trae('cl:' + url, url, (t) => deCambios(t, o.version), false, false); aviso = r.aviso || aviso; if (r.datos.length) return acaba(r.datos.slice(), 'changelog', r.aviso); }
      }
      if (mudas) return acaba(mudas, 'github', aviso || 'El autor no ha escrito notas para estas versiones.');
    } catch (e) { console.error('novedades', id, e.message); aviso = 'No se han podido consultar las novedades.'; }
    return acaba([], '', aviso || 'El autor no ha publicado las novedades de esta app.');
  };
};
Object.assign(module.exports, { mdATexto, partes, repoDe, deLaApp, deCambios });

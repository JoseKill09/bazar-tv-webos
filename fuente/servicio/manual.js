// Instalar un IPK suelto (enlace o archivo enviado desde el móvil): de la dirección al archivo, y lo que ocupará.
const fs = require('fs');

// Una dirección de GitHub que no es el IPK en sí (el repositorio o una publicación) se traduce a sus archivos .ipk
async function resuelve(url, baja, api) {
  const u = new URL(url), p = u.pathname.split('/').filter(Boolean);
  if (!/^(www\.)?github\.com$/.test(u.hostname) || (p[2] === 'releases' && p.includes('download'))) return [{ url }];
  if (p[2] === 'blob' || p[2] === 'raw') return [{ url: `https://raw.githubusercontent.com/${p[0]}/${p[1]}/${p.slice(3).join('/')}` }];
  if (p.length < 2 || (p[2] && p[2] !== 'releases')) return [{ url }];
  const repo = `${api}/repos/${encodeURIComponent(p[0])}/${encodeURIComponent(p[1].replace(/\.git$/, ''))}/releases`;
  const etiqueta = p[2] === 'releases' && p[3] === 'tag' && p[4] ? decodeURIComponent(p.slice(4).join('/')) : '';
  const d = JSON.parse(await baja(etiqueta ? `${repo}/tags/${encodeURIComponent(etiqueta)}` : `${repo}?per_page=15`, 3e6, 15000));
  // Sin etiqueta: la publicación estable más reciente que traiga algún .ipk; si solo hay preliminares, la primera
  const lista = (Array.isArray(d) ? d : [d]).filter((x) => x && !x.draft && Array.isArray(x.assets));
  const con = (x) => x.assets.filter((a) => a && /\.ipk$/i.test(a.name || '') && typeof a.browser_download_url === 'string');
  const una = lista.find((x) => !x.prerelease && con(x).length) || lista.find((x) => con(x).length);
  return una ? con(una).slice(0, 8).map((a) => ({ url: a.browser_download_url, nombre: String(a.name), tam: Number(a.size) || 0, version: String(una.tag_name || '') })) : [];
}

// Lo que ocupará un IPK que ya está en disco: el final de data.tar.gz dice su tamaño sin comprimir
function ocupaArchivo(ruta) {
  let fd;
  try {
    fd = fs.openSync(ruta, 'r');
    const tam = fs.fstatSync(fd).size, c = Buffer.alloc(60);
    for (let i = 8; i + 60 <= tam;) {
      fs.readSync(fd, c, 0, 60, i);
      const nombre = c.toString('latin1', 0, 16).trim().replace(/\/$/, ''), n = parseInt(c.toString('latin1', 48, 58), 10);
      if (!(n >= 0)) return null;
      if (nombre === 'data.tar.gz') { const u = Buffer.alloc(4); return fs.readSync(fd, u, 0, 4, i + 60 + n - 4) === 4 ? u.readUInt32LE(0) : null; }
      i += 60 + n + (n & 1);
    }
  } catch (e) { /* no se puede saber */ } finally { if (fd !== undefined) fs.closeSync(fd); }
  return null;
}

// El nombre que se enseña mientras no se sepa qué app es
function nombre(v) {
  let s = String(v || '');
  try { s = decodeURIComponent(s); } catch (e) {}
  return s.split(/[?#]/)[0].split(/[\\/]/).pop().replace(/[\u0000-\u001f<>]/g, '').slice(0, 80) || 'archivo.ipk';
}

module.exports = { resuelve, ocupaArchivo, nombre };

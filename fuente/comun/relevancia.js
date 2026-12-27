// Buscador por relevancia (punto 36). ES5 sin módulos: lo cargan la tele y la web del móvil (Chromium 53) con <script>
// (queda como `Relevancia`) y el servicio con require. Gemela de nucleo/Relevancia.kt: si cambia uno, cambia el otro.
// ordena(apps, busca, conRoot, ahora) -> copia ordenada. Busca vacía = «Populares»; con texto, solo las que coinciden.
(function (global) {
  var DIA = 86400000, DOS_ANOS = 730 * DIA;
  // minúsculas, sin tildes y solo letras/dígitos separados por un espacio
  function norm(s) {
    s = String(s == null ? '' : s).toLowerCase();
    if (s.normalize) s = s.normalize('NFD');
    return s.replace(/[̀-ͯ]/g, '').replace(/[^a-z0-9ß-ɏЀ-ӿͰ-Ͽ]+/g, ' ').replace(/^ | $/g, '');
  }
  function palabras(s) { return s ? s.split(' ') : []; }
  // una errata: una letra de más, de menos, distinta, o dos seguidas cambiadas
  function unaErrata(a, b) {
    var i = 0, n = a.length, m = b.length;
    if (Math.abs(n - m) > 1) return false;
    while (i < n && i < m && a.charAt(i) === b.charAt(i)) i++;
    if (i === n && i === m) return true;
    if (n === m) {
      if (a.slice(i + 1) === b.slice(i + 1)) return true;
      return a.charAt(i) === b.charAt(i + 1) && a.charAt(i + 1) === b.charAt(i) && a.slice(i + 2) === b.slice(i + 2);
    }
    return n > m ? a.slice(i + 1) === b.slice(i) : a.slice(i) === b.slice(i + 1);
  }
  // ¿el trozo escrito encaja con el principio de alguna palabra? (con una errata si tiene 5+ letras)
  function encaja(t, lista) {
    for (var i = 0; i < lista.length; i++) {
      var w = lista[i];
      if (w.indexOf(t) === 0) return true;
      if (t.length >= 5 && (unaErrata(t, w) || unaErrata(t, w.slice(0, t.length)))) return true;
    }
    return false;
  }
  function todos(ts, lista) { for (var i = 0; i < ts.length; i++) if (!encaja(ts[i], lista)) return false; return true; }
  // Texto normalizado y palabras de cada app, guardados para no repetirlo en cada pulsación (norm cuesta caro en una tele con 700 apps).
  // Se reconstruye solo si cambia alguno de los textos. Sin WeakMap (no debería faltar) se calcula siempre, con el mismo resultado.
  var CACHE = typeof WeakMap === 'function' ? new WeakMap() : null;
  function datos(a) {
    var c = CACHE && CACHE.get(a);
    if (c && c.ti === a.titulo && c.au === a.autor && c.ca === a.cat && c.re === a.resumen) return c;
    var n = norm(a.titulo), pn = palabras(n), pa = palabras(norm(a.autor)).concat(palabras(norm(a.cat)));
    c = { ti: a.titulo, au: a.autor, ca: a.cat, re: a.resumen, n: n, pn: pn, pa: pa, pr: null };
    if (CACHE) CACHE.set(a, c);
    return c;
  }
  // 0 nombre exacto, 1 empieza por, 2 palabra del nombre, 3 autor o categoría, 4 descripción; -1 no coincide
  function grupo(a, q, ts) {
    var d = datos(a), n = d.n;
    if (n === q) return 0;
    if (n.indexOf(q) === 0) return 1;
    if (todos(ts, d.pn)) return 2;
    if (todos(ts, d.pa)) return 3;
    if (!d.pr) d.pr = palabras(norm(a.resumen)); // la descripción es lo más largo: solo se normaliza si hace falta
    if (todos(ts, d.pn.concat(d.pa, d.pr))) return 4;
    return -1;
  }
  function log(v, tope) { return Math.min(1, Math.log(1 + v) / Math.log(1 + tope)); }
  function puntos(a, ahora) {
    var d = a.descargas30 > 0 ? a.descargas30 : a.descargas, nd = d > 0 ? log(d, 1e6) : 0.5, ne = a.estrellas > 0 ? log(a.estrellas, 1e4) : 0.5, na = 0.5;
    if (a.archivada) na = 0;
    else if (a.actividad > 0) na = ahora - a.actividad > DOS_ANOS ? 0 : Math.max(0, 1 - (ahora - a.actividad) / DOS_ANOS);
    return Math.round((0.5 * nd + 0.25 * ne + 0.25 * na) * 1e9);
  }
  function ordena(apps, busca, conRoot, ahora) {
    var q = norm(busca), ts = palabras(q), sal = [];
    for (var i = 0; i < apps.length; i++) {
      var a = apps[i], g = q ? grupo(a, q, ts) : 0;
      if (g < 0) continue;
      sal.push({ a: a, g: g, mala: a.compatible === false || (a.root === true && !conRoot) ? 1 : 0, p: puntos(a, ahora), c: a.nivel === 'comunidad' ? 1 : 0, t: datos(a).n });
    }
    sal.sort(function (x, y) {
      if (x.g !== y.g) return x.g - y.g;
      if (x.mala !== y.mala) return x.mala - y.mala;
      if (x.p !== y.p) return y.p - x.p;
      if (x.c !== y.c) return x.c - y.c;
      if (x.t !== y.t) return x.t < y.t ? -1 : 1;
      return x.a.id < y.a.id ? -1 : x.a.id > y.a.id ? 1 : 0;
    });
    return sal.map(function (e) { return e.a; });
  }
  var R = { ordena: ordena, norm: norm };
  if (typeof module !== 'undefined' && module.exports) module.exports = R; else global.Relevancia = R;
})(typeof window !== 'undefined' ? window : this);

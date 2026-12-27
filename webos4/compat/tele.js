// Lo que usa la interfaz y no existe en Chromium 53 (webOS 4.x). Se carga antes que nada.
'use strict';
var E = Element.prototype, D = DocumentFragment.prototype;
function pon(o, n, f) { if (!o[n]) Object.defineProperty(o, n, { value: f, writable: true, configurable: true }); }
function junta(l) { var f = document.createDocumentFragment(); for (var i = 0; i < l.length; i++) f.appendChild(l[i] instanceof Node ? l[i] : document.createTextNode(String(l[i]))); return f; }
[E, D].forEach(function (P) {
  pon(P, 'append', function () { this.appendChild(junta(arguments)); });
  pon(P, 'prepend', function () { this.insertBefore(junta(arguments), this.firstChild); });
  pon(P, 'replaceChildren', function () { while (this.firstChild) this.removeChild(this.firstChild); this.appendChild(junta(arguments)); });
});
pon(E, 'replaceWith', function () { if (this.parentNode) this.parentNode.replaceChild(junta(arguments), this); });

// ---------- Desplazamiento con opciones, suave o al instante, y su aviso «scrollend»
var enMarcha = new Map();
function para(e) { var a = enMarcha.get(e); if (a) { cancelAnimationFrame(a.id); enMarcha.delete(e); } }
function acabado(e) { e.dispatchEvent(new Event('scrollend')); }
function lleva(e, x, y, suave) {
  para(e);
  var mx = e.scrollWidth - e.clientWidth, my = e.scrollHeight - e.clientHeight; x = Math.max(0, Math.min(mx, x)); y = Math.max(0, Math.min(my, y));
  var x0 = e.scrollLeft, y0 = e.scrollTop;
  if (!suave || (Math.abs(x - x0) < 1 && Math.abs(y - y0) < 1)) { e.scrollLeft = x; e.scrollTop = y; return void setTimeout(acabado, 0, e); }
  var t0 = null, ms = Math.min(420, 180 + Math.max(Math.abs(x - x0), Math.abs(y - y0)) / 5), a = {};
  (function paso(t) {
    if (t !== undefined) { if (t0 === null) t0 = t; var p = Math.min(1, (t - t0) / ms), k = 1 - Math.pow(1 - p, 3); e.scrollLeft = Math.round(x0 + (x - x0) * k); e.scrollTop = Math.round(y0 + (y - y0) * k); if (p >= 1) { enMarcha.delete(e); return acabado(e); } }
    a.id = requestAnimationFrame(paso); enMarcha.set(e, a);
  })();
}
E.scrollTo = function (o, y) { if (typeof o !== 'object') o = { left: o, top: y }; lleva(this, o.left === undefined ? this.scrollLeft : o.left, o.top === undefined ? this.scrollTop : o.top, o.behavior === 'smooth'); };
E.scrollBy = function (o, y) { // la posición es entera: lo que falta para el píxel se guarda para la siguiente
  if (typeof o !== 'object') o = { left: o, top: y }; var r = this._resto || (this._resto = { x: 0, y: 0 }), x = (o.left || 0) + r.x, v = (o.top || 0) + r.y, ex = Math.trunc(x), ey = Math.trunc(v);
  r.x = x - ex; r.y = v - ey; lleva(this, this.scrollLeft + ex, this.scrollTop + ey, o.behavior === 'smooth');
};
document.addEventListener('wheel', function () { enMarcha.forEach(function (a, e) { para(e); }); }, { passive: true, capture: true });

// ---------- focus({ preventScroll }): se deja todo como estaba
var enfoca = HTMLElement.prototype.focus;
HTMLElement.prototype.focus = function (op) {
  if (!op || !op.preventScroll) return enfoca.call(this);
  var l = []; for (var e = this.parentElement; e; e = e.parentElement) l.push([e, e.scrollLeft, e.scrollTop]);
  enfoca.call(this);
  l.forEach(function (x) { if (x[0].scrollLeft !== x[1]) x[0].scrollLeft = x[1]; if (x[0].scrollTop !== x[2]) x[0].scrollTop = x[2]; });
};

// ---------- AbortController y AbortSignal (Chromium 66): base.js corta con ellos las peticiones y la lectura de su cuerpo.
// Chromium 53 no puede cancelar la petición en curso; sí deja de esperarla: fetch y la lectura del cuerpo fallan con AbortError al cortar.
function corte() { return new DOMException('The user aborted a request.', 'AbortError'); }
if (!window.AbortController) {
  var Senal = function () { this.aborted = false; this._l = []; };
  Senal.prototype.addEventListener = function (t, f) { if (t === 'abort') this._l.push(f); };
  Senal.prototype.removeEventListener = function (t, f) { this._l = this._l.filter(function (x) { return x !== f; }); };
  window.AbortSignal = Senal;
  window.AbortController = function () { this.signal = new Senal(); };
  window.AbortController.prototype.abort = function () { var s = this.signal, l = s._l; if (s.aborted) return; s.aborted = true; s._l = []; l.forEach(function (f) { f({ type: 'abort' }); }); };
  var pide = window.fetch;
  window.fetch = function (u, o) {
    var s = o && o.signal; if (!s) return pide.apply(window, arguments);
    o = Object.assign({}, o); delete o.signal;
    if (s.aborted) return Promise.reject(corte());
    return new Promise(function (si, no) {
      var f = function () { no(corte()); }; s.addEventListener('abort', f);
      pide.call(window, u, o).then(function (r) {
        s.removeEventListener('abort', f);
        ['json', 'text', 'blob', 'arrayBuffer'].forEach(function (m) {
          var leer = r[m]; r[m] = function () {
            var p = leer.call(r); return new Promise(function (si2, no2) {
              if (s.aborted) return no2(corte());
              var g = function () { no2(corte()); }; s.addEventListener('abort', g);
              p.then(function (v) { s.removeEventListener('abort', g); si2(v); }, function (e) { s.removeEventListener('abort', g); no2(e); });
            });
          };
        });
        si(r);
      }, function (e) { s.removeEventListener('abort', f); no(e); });
    });
  };
}

// ---------- Node.isConnected (Chromium 54)
if (!('isConnected' in Node.prototype)) Object.defineProperty(Node.prototype, 'isConnected', { configurable: true, get: function () { return document.documentElement.contains(this); } });

// ---------- Selectores que faltan: «:focus-within» en los campos y «:has(.ancha)» en los diálogos
function dentro() { var a = document.activeElement, c = a && a.closest && a.closest('.campo'), l = document.querySelectorAll('.foco-dentro'); for (var i = 0; i < l.length; i++) if (l[i] !== c) l[i].classList.remove('foco-dentro'); if (c) c.classList.add('foco-dentro'); }
document.addEventListener('focusin', dentro); document.addEventListener('focusout', function () { setTimeout(dentro, 0); });
document.addEventListener('DOMContentLoaded', function () {
  new MutationObserver(function (l) { l.forEach(function (m) { for (var e = m.target; e && e.id !== 'capas'; e = e.parentElement) if (e.classList.contains('dialogo')) e.classList.toggle('con-ancha', !!e.querySelector('.ancha')); }); }).observe(document.getElementById('capas'), { childList: true, subtree: true });
});

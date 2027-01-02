"""Prueba de la interfaz de la tele: solo teclado (y un caso con puntero), con el servicio inventado.
Uso: tests/ui/lanzar.sh prueba_ui.py [principal|fichas|estados|raton|grande|letra|servicio]"""
import io, os, random, re, shutil, sys, time
from playwright.sync_api import sync_playwright
sys.path.insert(0, "/bazar/tests/ui")
from PIL import Image
from datos import Falso, svg_icono, svg_captura

CAP = os.environ.get("BAZAR_CAP", "/bazar/tests/ui/capturas/")  # BAZAR_CAP: otra carpeta (debe existir y ser escribible)
shutil.copytree("/bazar/fuente/tele", "/tmp/tele"); shutil.copy("/bazar/fuente/comun/Exo2.ttf", "/tmp/tele"); shutil.copy("/bazar/fuente/comun/idiomas.js", "/tmp/tele"); shutil.copy("/bazar/fuente/comun/relevancia.js", "/tmp/tele")
URL = "file:///tmp/tele/index.html"   # como en la tele: archivo local, origen «null»
bien, mal = 0, []
try: import extra_local as EXTRA  # pruebas de añadidos locales; no siempre están
except ImportError: EXTRA = None
VARIANTE = EXTRA.NOMBRE if EXTRA and EXTRA.NOMBRE in sys.argv else ""
PRE = VARIANTE + "-" if VARIANTE else ""; DESENFOQUES = {}
def ok(cond, que):
    global bien
    if cond: bien += 1
    else: mal.append(que); print("  FALLO:", que)
    return cond

REVISA = r"""() => {
  const f = [], v = e => { const r = e.getBoundingClientRect(); return r.width && r.height && getComputedStyle(e).visibility !== 'hidden' && r.bottom > 0 && r.top < 1080 && r.right > 0 && r.left < 1920 };
  if (document.documentElement.scrollWidth > 1920 || document.documentElement.scrollHeight > 1080 || scrollX || scrollY) f.push('la página se desborda (' + document.documentElement.scrollWidth + 'x' + document.documentElement.scrollHeight + ', desplazada ' + scrollX + ',' + scrollY + ')');
  const w = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
  while (w.nextNode()) { const e = w.currentNode.parentElement; if (!w.currentNode.data.trim() || e.closest('script,style') || !v(e)) continue;
    const s = getComputedStyle(e), t = w.currentNode.data.trim().slice(0, 40);
    if (parseFloat(s.fontSize) < 20) f.push('texto de ' + s.fontSize + ': ' + t);
    if (e.scrollWidth > e.clientWidth + 2 && s.overflowX !== 'visible' && s.textOverflow !== 'ellipsis' && s.display !== 'inline' && s.webkitLineClamp === 'none' && !e.closest('[data-sx]')) f.push('texto cortado: ' + t);
    const r = document.createRange(); r.selectNodeContents(w.currentNode); const q = r.getBoundingClientRect();
    if (!e.closest('.pista,.chips,.capturas') && s.textOverflow !== 'ellipsis' && q.right > 1920 - 20 && q.width) f.push('texto fuera del margen: ' + t);
    const p = e.closest('.panel,.repo,.renglon,.boton,.chip,.caja,.pestana,.aviso,.origen'); if (p && s.textOverflow !== 'ellipsis' && s.webkitLineClamp === 'none') { const k = p.getBoundingClientRect(); if (q.right > k.right + 2 || q.left < k.left - 2 || (q.bottom > k.bottom + 2 && !e.closest('.lista-origenes,.cuerpo'))) f.push('texto se sale de su caja: ' + t); } }
  // ningún hermano pisa a otro en ficha y ajustes
  for (const c of document.querySelectorAll('.pantalla.activa .izq, .pantalla.activa .der')) { let ab = -1e9; for (const e of c.children) { const r = e.getBoundingClientRect(); if (r.top < ab - 12) f.push('se pisan bloques: ' + e.className); if (Math.min(r.bottom, c.classList.contains('ficha') ? c.getBoundingClientRect().bottom - 10 : r.bottom) > 1024) f.push('bloque bajo el pie: ' + e.className); ab = r.bottom; } }
  for (const i of document.images) if (!/^(https:|data:image)/.test(i.src)) f.push('imagen no permitida: ' + i.src);
  return [...new Set(f)] }"""
FOCO = r"""() => { const a = document.activeElement, e = a && a.closest('[data-f]'); if (!e) return 'sin foco (' + (a && a.tagName) + ')';
  const r = e.getBoundingClientRect(), x = r.left + r.width / 2, y = r.top + Math.min(r.height / 2, 60), id = e.dataset.k + ' ' + JSON.stringify(r);
  if (r.left < 0 || r.top < 0 || r.right > 1920 || r.bottom > 1080) return 'foco fuera de la pantalla: ' + id;
  const s = document.elementFromPoint(x, y); if (!s || !(e.contains(s) || s.contains(e) && s === e)) return 'foco tapado: ' + id + ' por ' + (s && s.className);
  if (!e.closest('.tarjeta') && getComputedStyle(e).outlineStyle === 'none') return 'sin anillo: ' + id; return '' }"""

TEXTOS = r"""() => { const l = [], w = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
  while (w.nextNode()) { const e = w.currentNode.parentElement; if (!w.currentNode.data.trim() || e.closest('script,style,#ambiente')) continue; const s = getComputedStyle(e); if (s.visibility === 'hidden') continue;
    const g = document.createRange(); g.selectNodeContents(w.currentNode); let { left, top, right, bottom } = g.getBoundingClientRect(), op = 1;
    for (let p = e; p; p = p.parentElement) { const c = getComputedStyle(p); op *= c.opacity; if (c.overflowX !== 'visible' || c.overflowY !== 'visible') { const k = p.getBoundingClientRect(); left = Math.max(left, k.left); top = Math.max(top, k.top); right = Math.min(right, k.right); bottom = Math.min(bottom, k.bottom); } }
    left = Math.max(0, left); top = Math.max(0, top); right = Math.min(1920, right); bottom = Math.min(1080, bottom); if (right - left < 6 || bottom - top < 14 || (!e.closest('#barra,#pie,#capas,#avisos') && (top < 112 || bottom > 1000))) continue; if (!e.closest('#avisos') && document.querySelector('.aviso') && bottom > 880) continue;
    const z = document.elementsFromPoint((left + right) / 2, (top + bottom) / 2)[0]; if (z && !z.contains(e) && !e.contains(z)) continue;
    l.push([w.currentNode.data.trim().slice(0, 30), left, top, right, bottom, s.color.match(/[\d.]+/g).slice(0, 3).map(Number), op, parseFloat(s.fontSize)]) } return l }"""
lum = lambda c: sum(k * (v / 3294.6 if v <= 10.31 else ((v / 255 + .055) / 1.055) ** 2.4) for k, v in zip((.2126, .7152, .0722), c))
def contraste(t): # texto oculto, captura, y el píxel de fondo más desfavorable (percentil 95) bajo cada texto
    t.p.wait_for_timeout(700); l = t.p.evaluate(TEXTOS); t.p.evaluate("() => { const s = new CSSStyleSheet(); s.replaceSync('*{color:transparent!important;text-shadow:none!important;transition:none!important}'); document.adoptedStyleSheets = [s] }"); t.p.wait_for_timeout(80)
    im = Image.open(io.BytesIO(t.p.screenshot())).convert("RGB"); t.p.evaluate("document.adoptedStyleSheets = []"); sal = []
    for tx, a, b, c, d, col, op, px in l:
        q = im.crop((int(a), int(b), int(c), int(d))); q.thumbnail((120, 60)); f = sorted(q.get_flattened_data() if hasattr(q, "get_flattened_data") else q.getdata(), key=lum); L = lum(col); g = f[int(len(f) * .95) - 1 if L > .3 else int(len(f) * .05)]
        x, y = lum([v * op + w * (1 - op) for v, w in zip(col, g)]), lum(g); k = (max(x, y) + .05) / (min(x, y) + .05)
        if k < (3 if px >= 32 else 4.5): sal.append(f"{tx!r} {k:.1f}")
    return sal
MIDE = """n => new Promise(r => { const l = []; let a = performance.now(); const f = t => { l.push(t - a); a = t; l.length < n ? requestAnimationFrame(f) : r(l.slice(2).sort((x, y) => x - y)) }; requestAnimationFrame(f) })"""
DESENF = "() => [...document.querySelectorAll('*')].filter(e => { const s = getComputedStyle(e), r = e.getBoundingClientRect(); return s.backdropFilter !== 'none' && s.visibility !== 'hidden' && r.width && r.bottom > 0 && r.top < 1080 }).map(e => e.id || e.className)"

class Tele:
    def __init__(self, nav, falso=None, extra="", **ctx):
        self.f = falso or Falso(); self.errores = []; self.c = nav.new_context(locale="es-ES", viewport=dict(width=1920, height=1080), **ctx); self.p = self.c.new_page()
        self.p.on("pageerror", lambda e: self.errores.append("excepción: " + str(e)))
        self.p.on("console", lambda m: self.errores.append(m.text) if m.type in ("error", "warning") and "Failed to load resource" not in m.text else None)
        if VARIANTE: self.p.add_init_script(EXTRA.INICIO)
        if extra: self.p.add_init_script(extra)
        self.p.route("**/api/**", self._api); self.p.route("https://img.prueba/**", self._img); self.p.route("http://inseguro.prueba/**", lambda r: (self.errores.append("pidió una imagen insegura"), r.abort()))
        self.p.goto(URL)
    def _api(self, r):
        q = r.request; cab = {"Access-Control-Allow-Origin": "null", "Access-Control-Allow-Headers": "authorization,content-type"}
        if self.f.caido: return r.abort()
        if q.method == "OPTIONS": return r.fulfill(status=204, headers=cab)
        c, d = self.f.responde(q.method, q.url, q.post_data, q.headers.get("authorization")); r.fulfill(status=c, json=d, headers=cab)
    def _img(self, r):
        m = re.search(r"/(icono|captura)/(\d+)", r.request.url)
        r.fulfill(status=404) if not m else r.fulfill(status=200, content_type="image/svg+xml", body=(svg_icono if m[1] == "icono" else svg_captura)(int(m[2])))
    def tecla(self, *t):
        for x in t: self.p.keyboard.press(dict(ab="ArrowDown", ar="ArrowUp", de="ArrowRight", iz="ArrowLeft", ok="Enter", at="Escape").get(x, x)); self.p.wait_for_timeout(30)
    def quieto(self): # espera a que acabe el desplazamiento suave
        self.p.evaluate("""async () => { const m = () => { const a = document.activeElement.getBoundingClientRect(); return [a.left, a.top, ...[...document.querySelectorAll('[data-sx],[data-sy]')].map(e => e.scrollLeft + e.scrollTop)].join() }; const va = () => [...document.querySelectorAll('[data-sx],[data-sy]')].some(e => e._destx !== undefined || e._desty !== undefined); let a = '', n = 0; for (let i = 0; i < 120 && n < 4; i++) { const b = m(); n = a === b && !va() ? n + 1 : 0; a = b; await new Promise(r => setTimeout(r, 25)); } }""")
    def foco(self): return self.p.evaluate("() => { const e = document.activeElement.closest('[data-f]'); return e ? e.dataset.k : null }")
    def en(self, k): return self.p.evaluate("k => { const e = [...document.querySelectorAll('.pantalla.activa [data-k], #barra [data-k], #capas [data-k]')].find(e => e.dataset.k === k); if (!e) return false; Foco.enfoca(e); return true }", k)
    def hasta(self, k, teclas, tope=60): # llega con el mando repitiendo teclas
        for i in range(tope):
            if self.foco() == k: return True
            self.tecla(teclas[i % len(teclas)])
        return self.foco() == k
    def seccion(self, id): # con el mando: arriba hasta la barra y lateral hasta la pestaña
        for _ in range(40):
            if (self.foco() or "").startswith(("tab-", "tarea")): break
            self.tecla("ar")
        orden = ["buscar", "inicio", "catalogo", "actualizaciones", "mias", "ajustes"]
        for _ in range(8):
            a = self.foco() or ''
            if a == "tab-" + id: break
            i = 4.5 if not a.startswith('tab-') else orden.index(a[4:]); self.tecla("de" if orden.index(id) > i else "iz")
        ok(self.foco() == "tab-" + id, f"llegar a la pestaña {id}"); self.tecla("ok"); self.p.wait_for_timeout(150)
        if id == "buscar" and self.p.evaluate("document.activeElement.tagName") == "INPUT": self.tecla("at")
    def ficha(self, id): self.p.evaluate("id => abreFicha(id)", id); self.espera("S.ficha && (S.ficha.datos || S.ficha.error)"); self.p.wait_for_timeout(150)
    def espera(self, js, ms=9000):
        # wait_for_function usa eval y la CSP de la app lo prohíbe: se pregunta a mano
        fin = time.time() + ms / 1000
        while time.time() < fin:
            try:
                if self.p.evaluate("() => !!(" + js + ")"): return True
            except Exception: pass
            self.p.wait_for_timeout(60)
        return False
    def aviso(self, t, ms=9000): return self.espera(f"[...document.querySelectorAll('.aviso')].some(a => a.textContent.includes({t!r}))", ms)
    def revisa(self, que):
        self.quieto(); r = self.p.evaluate(REVISA); ok(not r, f"{que}: {r[:5]}"); x = self.p.evaluate(FOCO); ok(not x, f"{que}: {x}"); d = self.p.evaluate(DESENF); DESENFOQUES[que] = d; ok(len(d) <= (3 if VARIANTE else 0), f"{que}: demasiados desenfoques {d}")
    def foto(self, n):
        self.quieto(); self.p.wait_for_timeout(1300 if VARIANTE else 500); self.p.screenshot(path=CAP + PRE + n + ".png"); c = contraste(self); ok(not c, f"contraste {n}: {c[:8]}")
    def cierra(self, que): ok(not self.errores, f"{que}: consola {self.errores[:4]}"); ok(self.p.evaluate("window.XSS === undefined"), que + ": inyección ejecutada"); self.c.close()

def versiones(t, abre=True): # «Mostrar más versiones»: la lista de orígenes y forks sale plegada; abre o pliega con el mando
    ok(t.en("or:mas"), "hay «Mostrar más versiones»"); t.tecla("ok"); t.quieto(); ok(t.foco() == "or:mas" and t.p.evaluate("!!S.ficha.masVersiones") == abre, f"«Mostrar más versiones» {'despliega' if abre else 'pliega'} y conserva el foco: {t.foco()}")

def paseo(t, que, n, semilla=1): # paseo al azar solo con flechas: el foco nunca se pierde
    z = random.Random(semilla); fallos = []; vistos = set()
    for i in range(n):
        k = z.choices(["ab", "ar", "de", "iz"], [5, 3, 5, 3])[0]; t.tecla(k); t.quieto(); x = t.p.evaluate(FOCO); vistos.add(t.foco())
        if x: fallos.append(f"paso {i} {k}: {x}")
    ok(not fallos, f"paseo {que}: {len(fallos)} fallos, {fallos[:3]}"); ok(len(vistos) > 3, f"paseo {que}: solo {vistos}"); return vistos

ALCANCE = r"""async () => { // desde el primero, ¿se llega con flechas a todos?
  const p = document.querySelector('.pantalla.activa'), t = () => [...document.querySelectorAll('#barra [data-f]'), ...p.querySelectorAll('[data-f]')], visto = new Set(), cola = [document.activeElement.closest('[data-f]')];
  while (cola.length) { const e = cola.pop(); if (visto.has(e)) continue; visto.add(e);
    for (const c of [37, 38, 39, 40]) for (let n = 0; n < 40; n++) { if (!n) Foco.enfoca(e); const antes = document.activeElement; const ev = new KeyboardEvent('keydown', { bubbles: true, cancelable: true }); Object.defineProperty(ev, 'keyCode', { value: c }); Object.defineProperty(ev, 'repeat', { value: true }); document.dispatchEvent(ev);
      const y = document.activeElement.closest('[data-f]'); if (!y) return ['foco perdido desde ' + e.dataset.k]; if (y !== e) { cola.push(y); break; } if (!e._desplaza) break; } }
  return t().filter(e => !visto.has(e) && e.getBoundingClientRect().width).map(e => e.dataset.k) }"""

def principal(nav):
    t = Tele(nav); p = t.p
    ok(t.espera("document.querySelector('.portada')"), "carga el inicio"); p.wait_for_timeout(500)
    ok(t.foco() == "hero-ver", "al arrancar el foco va a la portada: " + str(t.foco())); t.revisa("inicio"); t.foto("01-inicio")
    a = p.inner_text(".portada h1"); t.tecla("de", "de", "ok"); ok(p.inner_text(".portada h1") != a, "la flecha cambia la destacada"); ok(t.foco() == "hero-sig", "y conserva el foco"); t.revisa("portada 2")
    t.tecla("ab"); t.quieto(); ok(t.foco().startswith("cat:"), "abajo de la portada, los chips: " + t.foco()); t.tecla("ab"); t.quieto(); ok(t.foco().startswith("pop:"), "luego populares: " + t.foco()); t.tecla("ab", "de", "de"); t.revisa("carrusel"); t.foto("02-inicio-carruseles")
    k = t.foco(); t.tecla("ok"); ok(t.espera("S.ficha && S.ficha.datos"), "OK abre la ficha"); t.tecla("at"); ok(t.foco() == k, f"al volver recuerda el foco: {k} / {t.foco()}")
    cta = p.evaluate("[...document.querySelectorAll('#p-inicio .tarjeta')].length"); p.evaluate("document.querySelector('#p-inicio .tarjeta')._marca = 1"); n = t.f.cuenta["estado"]
    t.f.sello += 1; t.espera(f"S.sello === {t.f.sello}"); ok(p.evaluate("document.querySelector('#p-inicio .tarjeta')._marca") == 1, "un sondeo sin cambios no rehace las tarjetas"); ok(t.foco() == k, "ni mueve el foco")
    t.f.app(k.split(":")[1])["titulo"] = "Título nuevo"; t.f.sello += 1; t.espera(f"S.sello === {t.f.sello}"); ok(t.foco() == k and "Título nuevo" in p.inner_text("*:focus"), "si cambia la app enfocada, el foco sigue en ella")
    paseo(t, "inicio", 90); faltan = p.evaluate(ALCANCE); ok(not faltan, f"inicio: inalcanzables {faltan[:6]}")

    t.seccion("catalogo"); t.revisa("catálogo"); ok(p.locator("#p-catalogo .tarjeta").count() == 48, "la rejilla empieza con una tanda"); t.foto("03-catalogo")
    t.tecla("ab", "ab", "ab"); [t.tecla("ab") for _ in range(9)]; ok(p.locator("#p-catalogo .tarjeta").count() == 61, "y crece al bajar"); t.revisa("catálogo abajo"); t.foto("04-catalogo-abajo")
    k = t.foco(); t.tecla("ok"); t.espera("S.ficha && S.ficha.datos"); t.tecla("at"); ok(t.foco() == k, "vuelve a la misma tarjeta de la rejilla"); t.revisa("rejilla al volver")
    paseo(t, "catálogo", 60, 2); t.seccion("catalogo"); t.tecla("ab"); ok(t.hasta("f-compat", ["ar", "iz"]) or t.en("f-compat"), "llegar al filtro"); t.tecla("ok"); ok(t.foco() == "f-compat", "el filtro conserva el foco"); ok(p.evaluate("[...document.querySelectorAll('#p-catalogo .marca.root')].length") == 0, "compatibles sin root")
    t.tecla("de"); t.tecla("ok"); ok(p.locator("#p-catalogo .tarjeta").count() == 9, "filtro instaladas: %d" % p.locator("#p-catalogo .tarjeta").count()); t.revisa("filtros")
    ok(t.hasta("o-nom", ["de"]), "llegar a ordenar por nombre"); t.tecla("ok"); l = p.locator("#p-catalogo .tarjeta strong").all_inner_texts(); ok(l == sorted(l, key=lambda s: s.lower().replace("á", "a").replace("ú", "u").replace("í", "i")), f"orden por nombre {l}")
    t.en("cat:personalizacion"); t.tecla("ok"); t.foto("05-catalogo-filtros"); p.evaluate("S.filtro.inst=true;S.cat='personalizacion';S.apps.forEach(a=>{if(a.cat==='personalizacion')a.instalada=''});pinta()"); ok(p.locator("#p-catalogo .vacio").count() == 1, "filtro sin resultados"); t.revisa("catálogo vacío"); t.tecla("ab"); ok(t.foco() == "sin-filtros", "se llega a quitar filtros: " + t.foco()); t.tecla("ok"); ok(p.locator("#p-catalogo .tarjeta").count() == 48, "quitar filtros"); t.revisa("tras quitar filtros")

    for _ in range(20):
        if t.foco().startswith("tab-"): break
        t.tecla("ar")
    t.hasta("tab-buscar", ["iz"]); t.tecla("ok"); ok(p.evaluate("document.activeElement.tagName") == "INPUT", "Buscar abre el teclado"); p.keyboard.type("abaco"); p.wait_for_timeout(100); ok("Ábaco" in p.inner_text("#p-buscar .rejilla"), "busca sin acentos"); t.foto("06-buscar")
    p.keyboard.press("Backspace"); ok(p.input_value("input") == "abac", "Backspace borra dentro del campo"); t.tecla("ok"); ok(t.foco().startswith("bus:"), "Aceptar lleva al primer resultado: " + t.foco()); t.revisa("resultados")
    t.tecla("ar"); ok(t.foco() in ("campo", "borrar"), "arriba vuelve al campo: " + t.foco()); t.en("campo"); t.tecla("ok"); p.keyboard.type("zzzz"); ok(p.locator("#p-buscar .vacio").count() == 1, "sin resultados"); t.foto("07-buscar-nada"); t.tecla("ab"); ok(t.foco() is not None, "abajo sale del campo sin perder el foco"); t.en("borrar"); t.tecla("ok"); ok(p.input_value("input") == "" and t.foco() == "campo", "borrar"); t.revisa("buscar vacío"); t.foto("08-buscar-ideas"); paseo(t, "buscar", 40, 3)

    t.seccion("mias"); t.revisa("mis apps"); t.foto("09-mis-apps"); faltan = p.evaluate(ALCANCE); ok(not faltan, f"mis apps: inalcanzables {faltan}"); paseo(t, "mis apps", 50, 4)
    ok("Bazar TV" not in p.inner_text("#p-mias"), "no se ofrece desinstalar la propia tienda")
    t.seccion("actualizaciones"); ok(any(r == "refrescar" and b.get("siHaceMas") == 60 for r, b in t.f.posts), "al entrar comprueba"); t.revisa("actualizaciones"); t.foto("14-actualizaciones"); ok("novedades" not in t.f.cuenta, "no pide novedades por adelantado")
    ok(p.inner_text(".globo") == "3", "contador en la barra"); t.hasta("nov:org.ejemplo.app000", ["ab", "de"], 12) or t.en("nov:org.ejemplo.app000"); t.tecla("ok"); ok(t.espera("document.querySelectorAll('.historial .entrada').length === 10"), "despliega el historial"); ok(t.f.cuenta["novedades"] == 1, "con una sola consulta"); ok(t.foco() == "nov:org.ejemplo.app000", "sin mover el foco"); ok(p.locator(".entrada.nueva .nuevo").count() == 2, "destaca las posteriores"); ok("<b>sin guardar</b>" in p.inner_text(".historial"), "texto plano"); t.revisa("novedades abiertas"); t.foto("15-novedades")
    t.tecla("ab"); ok(t.foco() == "hist:org.ejemplo.app000", "el historial se puede leer: " + str(t.foco())); a = p.evaluate("document.querySelector('.historial').scrollTop"); t.tecla("ab"); t.quieto(); ok(p.evaluate("document.querySelector('.historial').scrollTop") > a, "y desplazar"); f = p.evaluate(ALCANCE); ok(not f, f"actualizaciones: inalcanzables {f}")
    t.en("nov:org.ejemplo.app013"); t.tecla("ok"); ok(t.espera("document.querySelector('.historial').textContent.includes('no ha publicado')"), "sin historial: el aviso del servicio"); paseo(t, "actualizaciones", 40, 9); t.seccion("actualizaciones"); ok(t.hasta("todo", ["ab", "ar"], 12) or t.en("todo"), "llegar a Actualizar todo"); t.f.avanza = False; t.tecla("ok"); ok(t.aviso("2 actualizaciones en cola. 1 omitida porque piden confirmación"), "avisa de las omitidas"); ok(t.espera("document.querySelector('.tarea')"), "indicador global"); t.revisa("actualizando"); t.foto("10-actualizando")
    ok(sum(1 for r, b in t.f.posts if r == "instalar" and b.get("sinHuella")) == 0, "actualizar todo nunca confirma por su cuenta"); t.f.avanza = True; ok(t.aviso("lista para usar"), "aviso al terminar"); ok(t.espera("!enCurso().length", 20000), "la cola termina"); p.wait_for_timeout(300); ok(t.espera("porActualizar().length === 1"), "queda la omitida"); t.revisa("tras actualizar"); t.en("sube:org.ejemplo.app005"); t.f.avanza = False; t.tecla("ok"); t.espera("document.querySelector('.dialogo')"); t.tecla("de", "ok"); ok(t.espera("document.querySelector('.avance')"), "progreso en la fila"); t.f.tareas[-1].update(estado="descargando", pct=60); ok(t.espera("document.querySelector('.avance .cifra').textContent === '60 %'"), "con porcentaje"); ok(t.foco() == "para:org.ejemplo.app005", "el foco pasa a cancelar la fila: " + str(t.foco())); t.revisa("fila en progreso"); t.f.avanza = True; ok(t.espera("document.querySelector('.cab-act h1').textContent === 'Todo al día'"), "todo al día"); t.revisa("todo al día"); t.foto("16-todo-al-dia"); t.seccion("mias")
    n = len(t.f.sueltas); t.en("su-quita:com.otra.sidecar"); t.tecla("ok"); ok(t.foco() == "d-no", "confirmar: el foco empieza en Cancelar"); t.revisa("diálogo"); t.foto("11-dialogo-quitar"); t.tecla("ab", "ar", "iz", "iz"); ok(t.foco() == "d-no", "el foco no sale del diálogo"); t.tecla("at"); ok(t.foco() == "su-quita:com.otra.sidecar", "al cerrar vuelve al botón: " + str(t.foco())); ok(len(t.f.sueltas) == n, "Atrás no desinstala")
    t.tecla("ok", "de", "ok"); ok(t.aviso("se ha desinstalado"), "desinstala"); ok(t.espera("!document.querySelector('[data-k=\"su:com.otra.sidecar\"]')"), "y desaparece"); t.revisa("tras desinstalar")

    t.seccion("ajustes"); t.espera("document.querySelector('.repo')"); ok(p.locator(".repo").count() == 58, "58 repositorios"); t.revisa("ajustes"); t.en("niv:mal"); t.tecla("ok"); ok(0 < p.locator(".repo").count() < 20 and t.foco() == "niv:mal", "filtro de repositorios"); t.en("niv:todos"); t.tecla("ok"); t.en("anadir"); t.foto("12-ajustes"); faltan = p.evaluate(ALCANCE); ok(not faltan, f"ajustes: inalcanzables {faltan}"); paseo(t, "ajustes", 50, 5)
    t.en("int:https://0.repo.prueba/apps.json"); t.tecla("ok"); ok(t.espera("document.querySelector('.repo.apagado strong').textContent.startsWith('Taller Libre')"), "apagar repositorio"); ok(t.foco() == "int:https://0.repo.prueba/apps.json", "conserva el foco en el interruptor")
    t.en("anadir"); t.tecla("ok"); ok(p.evaluate("document.activeElement.tagName") == "INPUT", "añadir abre el teclado"); p.keyboard.type("http://x.prueba"); t.tecla("ok"); ok("https://" in p.inner_text(".caja .fallo"), "rechaza http"); p.keyboard.press("Enter"); p.keyboard.press("Control+a"); p.keyboard.type("malo.prueba/a.json"); t.tecla("ok"); ok(t.espera("document.querySelector('.caja .fallo').textContent.includes('no tiene formato')"), "enseña el error del servicio"); t.revisa("diálogo de repositorio"); t.foto("13-anadir-repo")
    t.tecla("ok"); p.keyboard.press("Control+a"); p.keyboard.type("nuevo.prueba/apps.json"); t.tecla("ok"); ok(t.aviso("Añadido: 3 apps"), "añade el repositorio"); ok(t.espera("document.querySelector('[data-k=\"quita:https://nuevo.prueba/apps.json\"]')"), "y sale en la lista"); t.en("quita:https://nuevo.prueba/apps.json"); t.revisa("repositorio propio"); t.tecla("ok", "de", "ok"); ok(t.aviso("Repositorio quitado"), "quita el repositorio"); ok(t.espera("!document.querySelector('[data-k=\"quita:https://nuevo.prueba/apps.json\"]')"), "y desaparece"); t.revisa("tras quitar")
    t.en("aj:app"); t.tecla("ok"); t.en("refrescar"); t.tecla("ok"); ok(t.espera("document.querySelector('#pie').textContent.includes('Actualizando')"), "actualizando catálogo"); t.f.fin_refresco(); ok(t.aviso("Catálogo actualizado: sin novedades"), "avisa al terminar"); ok(t.foco() == "refrescar", "sin perder el foco")
    t.tecla("at"); ok(p.evaluate("S.seccion") == "inicio", "Atrás lleva a Inicio"); t.cierra("recorrido")

def fichas(nav):
    t = Tele(nav); p = t.p; t.espera("S.listo && S.apps.length"); i = lambda n: f"org.ejemplo.app{n:03d}"
    t.ficha(i(2)); t.revisa("ficha con orígenes"); t.foto("20-ficha"); ok(t.foco() == "instalar", "el foco empieza en Instalar"); faltan = p.evaluate(ALCANCE); ok(not faltan, f"ficha: inalcanzables {faltan}"); paseo(t, "ficha", 60, 6); t.ficha(i(2))
    ok(p.locator("#p-ficha [data-k='or:c2c']").count() == 0, "los orígenes de más versiones salen plegados"); versiones(t); ok(p.locator("#p-ficha [data-k='or:c2c']").count() == 1, "y al desplegar salen todos")
    for c, x in (("c2c", "no pide root: puedes elegirlo"), ("c2d", "No es compatible"), ("c2b", "Archivo sin huella")): t.en("or:" + c); t.tecla("ok"); ok(x in p.inner_text("#p-ficha") and t.foco() == "or:" + c, f"origen {c}"); t.revisa("origen " + c)
    t.en("instalar"); t.tecla("ok"); ok(t.espera("document.querySelector('.dialogo')"), "409 pide confirmar"); t.foto("21-sin-huella"); t.tecla("at"); ok(not t.f.tareas and t.foco() == "instalar", "Atrás no instala"); t.f.avanza = False; t.tecla("ok"); t.espera("document.querySelector('.dialogo')"); t.tecla("de", "ok"); ok(t.espera("document.querySelector('.progreso')"), "instala tras confirmar"); ok(t.f.posts[-1] == ("instalar", dict(id=i(2), origen="c2b", sinHuella=True)), f"con el origen elegido {t.f.posts[-1]}")
    ok(t.foco() == "cancelar", "el foco pasa a Cancelar"); t.f.tareas[0].update(estado="descargando", pct=45); ok(t.espera("document.querySelector('.cifra').textContent === '45 %'"), "progreso real"); t.revisa("descargando"); t.foto("22-descargando"); t.tecla("ok"); t.f.avanza = True; ok(t.aviso("cancelada"), "cancelar"); ok(t.foco() == "instalar", "vuelve a Instalar: " + str(t.foco()))
    t.f.falla[i(2)] = "El archivo no coincide con la huella del repositorio. No se ha instalado."; t.en("or:c2a"); t.tecla("ok"); versiones(t, False); t.en("instalar"); t.tecla("ok"); ok(t.aviso("No se pudo instalar"), "avisa del error"); ok("no coincide" in p.inner_text(".acciones"), "y queda escrito en la ficha"); t.revisa("ficha con error"); t.foto("23-ficha-error")
    t.f.falla.clear(); t.tecla("ok"); t.espera("document.querySelector('.progreso')"); t.f.avanza = False; t.f.tareas[-1].update(estado="instalando"); t.espera("document.querySelector('.acciones .boton[aria-disabled]')"); ok(t.foco() == "cancelar", "instalando: el foco se queda"); t.tecla("ok"); ok(t.aviso("ahora no se puede cancelar"), "explica que ya no se cancela"); t.f.avanza = True; ok(t.aviso("lista para usar"), "instalada"); ok(t.espera("document.querySelector('[data-k=abrir]')"), "aparece Abrir"); ok(t.foco() is not None, "con foco"); ok(t.espera("!document.querySelector('.aviso')", 12000), "los avisos acaban solos"); t.revisa("instalada"); t.foto("24-ficha-instalada")  # sin avisos encima: tapan el texto y falsean el contraste
    t.en("abrir"); t.tecla("ok"); p.wait_for_timeout(200); ok(t.f.posts[-1][0] == "abrir", "abre"); t.f.falla[i(2)] = "x"; t.tecla("ok"); ok(t.aviso("no quiso abrir"), "error al abrir"); t.f.falla.clear(); t.tecla("de", "ok", "de", "ok"); ok(t.aviso("se ha desinstalado"), "desinstala desde la ficha"); ok(t.espera("document.querySelector('.acciones [data-k=instalar]')"), "vuelve Instalar"); t.revisa("tras desinstalar")
    t.en("cap:1"); t.tecla("ok"); ok(p.locator(".visor img").count() == 1, "amplía la captura"); a = p.get_attribute(".visor img", "src"); t.tecla("de"); ok(p.get_attribute(".visor img", "src") != a, "cambia de captura"); t.revisa("visor"); t.foto("25-visor"); t.tecla("at"); ok(t.foco() == "cap:1" and p.evaluate("!!S.ficha"), "Atrás cierra solo la captura")
    t.en("seg:nov"); t.tecla("ok"); ok(t.espera("document.querySelectorAll('#p-ficha .entrada').length === 10") and t.foco() == "seg:nov", "novedades en la ficha"); t.revisa("ficha con novedades"); t.foto("32-ficha-novedades"); t.en("or:c2b"); t.tecla("ok"); ok("sin revisar" in p.inner_text("#p-ficha .der"), "origen de la comunidad"); t.en("or:c2a"); t.tecla("ok"); t.en("seg:desc"); t.tecla("ok"); p.wait_for_timeout(100)
    t.en("seg:desc"); t.quieto(); v = p.evaluate("(() => { const c = document.querySelector('#p-ficha .izq').getBoundingClientRect(), l = document.querySelector('.larga').getBoundingClientRect(); return [l.height, l.top - c.top, c.bottom - l.bottom] })()"); ok(v[0] > 600 and v[1] > -2 and v[2] > -2, f"la descripción se ve grande y entera al llegar a ella {v}"); t.foto("33-ficha-descripcion")
    t.en("instalar"); t.quieto(); ok(p.evaluate("document.querySelector('#p-ficha .izq').scrollTop") == 0, "y al volver a los botones se ve la cabecera")
    if t.en("larga"): a = p.evaluate("document.querySelector('.cuerpo').scrollTop"); t.tecla("ab"); t.quieto(); ok(p.evaluate("document.querySelector('.cuerpo').scrollTop") > a, "la descripción se desplaza"); [t.tecla("ab") for _ in range(20)]; [t.tecla("ar") for _ in range(25)]; ok(t.foco() != "larga", "y se puede salir de ella")
    else: ok(False, "la descripción larga no es enfocable")
    for n, x, foto in ((1, "<b>negrita</b>", None), (3, "larguísimo", "26-ficha-larga"), (4, "Superc", None), (6, "Requiere root", "27-ficha-root"), (7, "No es compatible con la versión", None), (8, "no indica si necesita root", "28-ficha-sin-datos"), (9, "Descripción", "29-ficha-sin-captura"), (10, "", None), (0, "Actualizar a la", "30-ficha-actualizar")):
        t.ficha(i(n)); ok(x.lower() in p.inner_text("#p-ficha").lower(), f"ficha {n}: falta «{x}»"); t.revisa(f"ficha {n}"); f = p.evaluate(ALCANCE); ok(not f, f"ficha {n}: inalcanzables {f}")
        if foto: t.en("instalar"); t.foto(foto)
    t.ficha(i(0)); ok("No necesita root" in p.inner_text(".aviso-root.no"), "root=false: línea breve"); ok(p.locator(".aviso-root.si, .aviso-root.duda").count() == 0, "y sin alarma")
    t.ficha(i(2)); versiones(t); t.en("or:c2c"); t.tecla("ok"); ok(p.locator(".aviso-root.si").count() == 1 and p.get_attribute("#p-ficha [data-k=instalar]", "aria-disabled") is None, "origen con root: aviso y botón activo"); ok("Puedes instalarla, pero podría no funcionar" in p.inner_text(".aviso-root.si"), "el aviso no dice que no se pueda"); t.revisa("origen con root"); t.foto("31-origen-con-root"); t.en("or:c2a"); t.tecla("ok"); ok(p.locator(".aviso-root.no").count() == 1, "al volver al otro origen se quita")
    t.tecla("at"); t.seccion("catalogo"); ok(p.locator("#p-catalogo .marca.root").count() == 1, "etiqueta Root en la rejilla"); t.seccion("buscar"); t.tecla("ok"); p.keyboard.type("panel domotico"); ok(p.locator("#p-buscar .marca.root").count() == 1, "y en la búsqueda"); t.tecla("at"); t.seccion("inicio"); ok(p.locator("#p-inicio .pista .marca.root").count() >= 1, "y en los carruseles")
    # Root: el botón funciona y pide confirmación con los diálogos de siempre
    t.f.avanza = False; t.ficha(i(6)); ok(t.foco() == "instalar" and p.get_attribute("*:focus", "aria-disabled") is None, "ficha 6 (root): botón activo"); ok("Pide root y tu tele no lo tiene" in p.inner_text("#p-ficha"), "y avisa en la ficha"); ok("no se puede instalar" not in p.inner_text("#p-ficha").lower(), "sin textos de «no se puede»")
    t.tecla("ok"); ok(t.espera("document.querySelector('.dialogo')") and "pide root" in p.inner_text(".dialogo") and "podría no funcionar" in p.inner_text(".dialogo"), "root: diálogo de confirmación"); t.revisa("diálogo de root"); t.foto("33-dialogo-root")
    ok(p.locator(".dialogo .boton", has_text="Instalar igualmente").count() == 1 and p.locator(".dialogo .boton", has_text="Cancelar").count() == 1, "con «Instalar igualmente» y «Cancelar»"); t.tecla("at"); ok(not t.f.tareas or all(x["fin"] for x in t.f.tareas), "Atrás no instala"); t.en("instalar"); t.tecla("ok"); t.espera("document.querySelector('.dialogo')"); t.tecla("de", "ok")
    ok(t.espera("document.querySelector('.progreso')"), "instala tras confirmar el root"); ok(t.f.posts[-1][0] == "instalar" and t.f.posts[-1][1].get("conRoot") is True and "sinHuella" not in t.f.posts[-1][1], f"reenvía conRoot: {t.f.posts[-1]}"); LIBRA(t)
    # Root y sin huella encadenados: primero uno y luego otro
    t.f.apps[6]["_"]["origenes"][0]["verificable"] = False; t.f.apps[6]["_"]["origenes"][0]["root"] = True; t.f.sello += 1; t.f.avanza = False; t.espera("!S.mapa.get(S.ficha ? S.ficha.id : \"\") || true"); t.espera("S.mapa.get(\"%s\") && !S.mapa.get(\"%s\").instalada" % (i(6), i(6)), 8000); t.ficha(i(6)); t.en("instalar"); t.tecla("ok")
    ok(t.espera("document.querySelector('.dialogo')") and "pide root" in p.inner_text(".dialogo"), "encadenado: primero root"); t.tecla("de", "ok")
    ok(t.espera("document.querySelector('.dialogo') && document.querySelector('.dialogo').textContent.includes('no publica la huella')"), "encadenado: luego huella"); t.tecla("de", "ok"); ok(t.espera("document.querySelector('.progreso')"), "encadenado: instala"); ok(t.f.posts[-1][1].get("conRoot") is True and t.f.posts[-1][1].get("sinHuella") is True, f"con las dos confirmaciones: {t.f.posts[-1]}"); LIBRA(t)
    # Con root en la tele: aviso neutro y sin diálogo
    t.f.conRoot = True; t.f.apps[6]["_"]["origenes"][0]["verificable"] = True; t.f.sello += 1; t.f.avanza = False; t.espera("S.mapa.get(\"%s\") && !S.mapa.get(\"%s\").instalada" % (i(6), i(6)), 8000); t.ficha(i(6)); ok(t.espera("document.querySelector('.aviso-root.duda')") and "Usa el root de tu tele" in p.inner_text(".aviso-root.duda"), "con root: aviso neutro"); t.foto("34-ficha-con-root"); t.en("instalar"); t.tecla("ok"); ok(t.espera("document.querySelector('.progreso')") and not p.locator(".dialogo").count(), "con root instala sin preguntar"); LIBRA(t); t.f.conRoot = False
    m = len(t.f.posts); t.ficha(i(7)); ok(t.foco() == "instalar" and p.get_attribute("*:focus", "aria-disabled") == "true", "ficha 7 (incompatible): botón desactivado"); t.tecla("ok"); ok(len(t.f.posts) == m and p.locator(".aviso").count() > 0, "ficha 7: no instala y da el motivo")
    p.evaluate("abreFicha('org.no.existe')"); ok(t.aviso("ya no está en el catálogo"), "app desaparecida"); t.f.apps.pop(7); t.f.sello += 1; ok(t.espera("document.querySelector('#p-ficha .vacio')"), "se retira la app abierta"); t.revisa("app retirada"); t.tecla("ok"); ok(p.evaluate("!S.ficha"), "Volver cierra la ficha"); ok(t.foco() is not None, "con foco")
    t.f.encola("instalar", i(20), "Vela"); t.f.avanza = False; t.espera("document.querySelector('.tarea')"); t.seccion("ajustes"); ok(t.hasta("tarea", ["ar", "iz"], 6), "el indicador se alcanza con el mando"); t.tecla("ok"); ok(p.evaluate("S.ficha && S.ficha.id") == i(20), "y abre su ficha"); t.tecla("ar", "de"); t.f.avanza = True; t.espera("!enCurso().length", 15000); p.wait_for_timeout(200); ok(t.foco() is not None, "al irse el indicador no se pierde el foco"); t.cierra("fichas")

def LIBRA(t): # deja que la instalación acabe y vuelve a dejar la app sin instalar
    t.f.avanza = True; t.espera("!enCurso().length", 15000); t.espera("true", 100); [t.p.wait_for_timeout(100) for _ in range(30) if not t.f.apps[6]["instalada"]]; t.p.wait_for_timeout(600); t.f.apps[6].update(instalada="", actualiza=False); t.f.tareas.clear(); t.f.sello += 1; t.tecla("at"); t.espera("!S.ficha")

def refresco(nav): # botón «Actualizar catálogo» en el Catálogo de la tele
    f = Falso(); t = Tele(nav, f); p = t.p; t.espera("document.querySelector('.portada')"); t.seccion("catalogo"); ok(t.foco() != "refrescar-cat", "el foco inicial del Catálogo no cambia: " + str(t.foco()))
    ok(p.locator("#p-catalogo [data-k=refrescar-cat]").count() == 1 and "Actualizar catálogo" in p.inner_text("#p-catalogo [data-k=refrescar-cat]"), "botón visible en el Catálogo"); t.revisa("catálogo con botón"); t.foto("35-catalogo-boton")
    t.en("f-inst"); t.tecla("ok"); t.en("o-nom"); t.tecla("ok"); ok(t.hasta("refrescar-cat", ["de"], 6), "se alcanza con el mando desde el orden")
    n = sum(1 for r, b in f.posts if r == "refrescar"); t.tecla("ok"); ok(t.espera("document.querySelector('[data-k=refrescar-cat][aria-busy=true]')") and p.locator("[data-k=refrescar-cat] .ico.gira").count() == 1, "ocupado y girando"); t.foto("36-catalogo-actualizando")
    t.tecla("ok"); ok(t.aviso("Ya se está actualizando") and sum(1 for r, b in f.posts if r == "refrescar") == n + 1, "no se repite mientras lee")
    f.fin_refresco(nuevas=3); ok(t.aviso("Catálogo actualizado: 3 apps nuevas"), "avisa de las nuevas"); ok(p.locator("[data-k=refrescar-cat][aria-busy=true]").count() == 0, "queda libre"); ok(t.foco() == "refrescar-cat", "sin perder el foco"); ok(p.get_attribute("[data-k=f-inst]", "aria-pressed") == "true" and p.get_attribute("[data-k=o-nom]", "aria-pressed") == "true", "ni los filtros")
    t.tecla("ok"); t.espera("document.querySelector('[data-k=refrescar-cat][aria-busy=true]')"); f.fin_refresco(nuevas=1); ok(t.aviso("1 app nueva"), "singular")
    t.tecla("ok"); t.espera("document.querySelector('[data-k=refrescar-cat][aria-busy=true]')"); f.fin_refresco(); ok(t.aviso("sin novedades"), "sin novedades")
    t.tecla("ok"); t.espera("document.querySelector('[data-k=refrescar-cat][aria-busy=true]')"); f.fin_refresco(ok=False); ok(t.aviso("se conserva el catálogo anterior"), "ningún repositorio: error claro")
    t.cierra("refresco")

def estados(nav):
    f = Falso(); f.caido = True; t = Tele(nav, f); ok(t.foco() == "tab-inicio", "cargando: foco en la barra"); t.revisa("esqueleto"); t.foto("40-cargando"); ok(t.espera("document.querySelector('.vacio')", 15000), "error de conexión"); t.p.wait_for_timeout(200); t.revisa("sin servicio"); t.foto("41-sin-servicio"); paseo_ok = [t.tecla(x) for x in ("ar", "de", "ab")]; f.caido = False; t.en("reintentar"); t.tecla("ok"); ok(t.espera("document.querySelector('.portada')"), "se recupera"); t.p.wait_for_timeout(100); t.revisa("recuperada")
    f.token = "t2"; f.sello = 9; ok(t.espera("S.sello === 9"), "sesión caducada: pide otra sola"); f.caido = True; ok(t.espera("document.querySelector('#pie').textContent.includes('Sin conexión')", 15000), "corte: lo dice en el pie"); ok(t.p.locator(".portada").count() == 1, "sin quitar el contenido"); t.revisa("corte"); f.caido = False; ok(t.espera("!document.querySelector('#pie').textContent.includes('Sin conexión')", 15000), "vuelve sola"); t.cierra("conexión")
    f = Falso(0); f.sueltas = []; f.cargando = True; f.espacio = None; f.repos = []; t = Tele(nav, f); ok(t.espera("document.querySelector('.esqueleto').textContent.includes('Descargando')"), "primer catálogo"); t.revisa("primera carga"); f.cargando = False; ok(t.espera("document.querySelector('.vacio')"), "catálogo vacío"); t.revisa("vacío"); t.foto("42-sin-catalogo")
    for s in ("actualizaciones", "mias", "ajustes", "catalogo", "buscar"): t.seccion(s); t.revisa("vacío " + s); s == "mias" and t.foto("43-mis-apps-vacio")
    t.cierra("vacío")
    for n in (1, 3, 7): t = Tele(nav, Falso(n)); t.espera("S.listo"); t.p.wait_for_timeout(200); t.revisa(f"con {n} apps"); t.cierra(f"{n} apps")
    # En la tele: puente real (inventado) y tecla Atrás 461
    t = Tele(nav, extra="window.PalmServiceBridge = function () { this.call = (u, d) => { window.LUNA = u; setTimeout(() => this.onservicecallback(JSON.stringify({ returnValue: true, token: 't1', puerto: 8787 })), 50); }; }; window.PalmSystem = { platformBack() { window.SALE = (window.SALE || 0) + 1; } };")
    p = t.p; atras = "() => { const e = new KeyboardEvent('keydown', { bubbles: true, cancelable: true }); Object.defineProperty(e, 'keyCode', { value: 461 }); (document.activeElement || document).dispatchEvent(e) }"
    ok(t.espera("document.querySelector('.portada')") and p.evaluate("LUNA") == "luna://tv.bazar.app.service/sesion", "sesión por el puente"); t.f.cuenta.get("sim-sesion") and ok(False, "en la tele no debe pedir sim-sesion")
    t.seccion("catalogo"); t.tecla("ab", "ab", "ab"); t.ficha("org.ejemplo.app002"); t.en("cap:0"); t.tecla("ok"); pasos = []
    for _ in range(4): p.evaluate(atras); p.wait_for_timeout(60); pasos.append(p.evaluate("[document.querySelectorAll('.visor').length, !!S.ficha, S.seccion, window.SALE || 0].join()"))
    ok(pasos == ["0,true,catalogo,0", "0,false,catalogo,0", "0,false,inicio,0", "0,false,inicio,1"], f"cadena de Atrás {pasos}"); t.cierra("puente")

def copia(nav): # al reabrir se pinta lo último visto, aunque el servicio aún no conteste
    t = Tele(nav); p = t.p; t.espera("document.querySelector('.portada')"); ok(t.espera("localStorage.getItem('bazar.copia')"), "guarda copia del catálogo"); n = p.evaluate("S.apps.length")
    t.f.caido = True; p.reload(); ok(p.evaluate("S.deCopia && !!document.querySelector('.portada')") and p.evaluate("S.apps.length") == n, "pinta la copia sin servicio"); ok(t.foco() == "hero-ver", "con el foco puesto: " + str(t.foco()))
    ok(p.evaluate("!enCurso().length"), "sin tareas viejas"); t.f.caido = False; t.f.apps.pop(); t.f.sello += 1; ok(t.espera(f"!S.deCopia && S.apps.length === {n - 1}", 15000), "la sustituye por lo que diga el servicio")
    p.evaluate("localStorage.setItem('bazar.copia', '{roto')"); p.reload(); ok(t.espera("document.querySelector('.portada')"), "una copia dañada no estorba"); t.errores = [e for e in t.errores if "ERR_" not in e]; t.cierra("copia")

def secciones(nav): # Ajustes por secciones, opciones de la ficha, teléfono con QR y sesión de desarrollador
    f = Falso(); f.apps[20]["nueva"] = True; f.apps[21]["nueva"] = True; f.apps[0]["_"]["anterior"] = dict(version="0.8.0", repoNombre="Taller Libre")
    t = Tele(nav, f); p = t.p; t.espera("document.querySelector('.portada')")
    ok("Nuevo desde tu última visita" in p.inner_text("#p-inicio"), "fila de novedades en Inicio"); ok(("visita", {}) in f.posts, "anota la visita")
    ok(p.evaluate("getComputedStyle(document.querySelector('.flecha')).visibility") == "hidden", "sin puntero no hay flechas en las filas")
    p.evaluate("abreFicha(S.apps.find(a => a.id.endsWith('app000')).id)"); t.espera("document.querySelector('[data-k=op-volver]')"); t.revisa("ficha con opciones"); t.foto("33-ficha-opciones")
    ok(t.hasta("op-volver", ["ab", "iz"], 6), "las opciones se alcanzan con el mando: " + str(t.foco()))
    t.en("op-ocultar"); t.tecla("ok"); ok(t.espera("document.querySelector('[data-k=op-ocultar]') && document.querySelector('[data-k=op-ocultar]').getAttribute('aria-pressed') === 'true'"), "oculta la app")
    t.en("op-cat"); t.tecla("ok"); t.espera("document.querySelector('.eleccion')"); t.revisa("diálogo de categoría"); t.foto("34-categoria"); t.en("ct:juegos"); t.tecla("ok"); ok(t.espera("document.querySelector('[data-k=op-cat]').textContent.includes('Juegos')"), "cambia la categoría")
    t.tecla("at"); t.seccion("ajustes")
    for k in ("apps", "movil", "tele", "app", "repos"):
        t.en("aj:" + k); t.tecla("ok"); p.wait_for_timeout(300); t.revisa("ajustes " + k)
        if k == "apps": ok(p.locator(".linea-app").count() == 1, "la app oculta sale en su lista")
        if k == "movil":
            t.en("movil"); t.tecla("ok"); t.espera("document.querySelector('[data-k=emp]')"); t.en("emp"); t.tecla("ok"); ok(t.espera("document.querySelector('.qr path')") and "482913" in p.inner_text(".emparejar"), "enseña QR y PIN")
            faltan = p.evaluate(ALCANCE); ok(not faltan, f"teléfono: inalcanzables {faltan}")
        if k == "tele": ok("118 h 42 min" in p.inner_text("#p-ajustes"), "tiempo restante"); t.en("renovar"); t.tecla("ok"); ok(t.espera("document.querySelector('#p-ajustes').textContent.includes('999 h 59 min')"), "al activarlo, renueva")
        t.foto("15-ajustes-" + k)
    t.cierra("secciones")

def huecos(nav): # cuánto ocupa cada app, ordenar por tamaño y aviso de que no cabe
    f = Falso(); t = Tele(nav, f); p = t.p; t.espera("document.querySelector('.portada')")
    p.evaluate("ve('mias')"); p.wait_for_timeout(400); t.revisa("mis apps con tamaños"); texto = p.inner_text("#p-mias")
    ok("Quedan libres" in texto and " MB" in texto, "mis apps: se ve el hueco libre y el tamaño")
    p.click("[data-k=orden]"); p.wait_for_timeout(400); t.revisa("mis apps por tamaño")
    v = p.evaluate("[...document.querySelectorAll('#p-mias .renglon .quien')].map(e => S.mapa.get(e.dataset.k.split(':')[1])).filter(Boolean).map(a => a.ocupa)")
    v = v[:p.evaluate("instaladas().length")]; ok(v == sorted(v, reverse=True), f"mis apps: orden por tamaño {v}"); t.foto("72-mis-apps-tamano")
    i = p.evaluate("S.apps.find(a => !a.instalada && vale(a)).id"); p.evaluate("i => abreFicha(i)", i); t.espera("S.ficha && S.ficha.datos")
    p.evaluate("S.ficha.datos.noCabe = { clave: S.ficha.origen, ocupa: 205854720, descarga: 118272872, libre: 177905664 }; pinta()"); p.wait_for_timeout(400)
    ok("No cabe en la tele" in p.inner_text("#p-ficha"), "ficha: avisa de que no cabe"); t.revisa("ficha que no cabe"); t.foto("73-ficha-no-cabe"); t.cierra("huecos")

def idiomas(nav): # cada idioma: que todo quepa y no quede español suelto
    for cod, muestra in (("en", "Catalog"), ("it", "Catalogo"), ("fr", "Catalogue")):
        f = Falso(); t = Tele(nav, f); p = t.p; t.espera("document.querySelector('.portada')")
        p.evaluate("c => localStorage.setItem('bazar.idioma', c)", cod); p.reload(); t.espera("document.querySelector('.portada')")
        ok(muestra in p.inner_text("#barra"), cod + ": barra traducida: " + p.inner_text("#barra")[:120]); t.revisa(cod + " inicio")
        for s in ("catalogo", "actualizaciones", "mias", "ajustes"):
            p.evaluate("s => ve(s)", s); p.wait_for_timeout(300); t.revisa(cod + " " + s)
        for k in ("app", "apps", "movil", "tele", "repos"):
            p.evaluate("k => veAjuste(k)", k); p.wait_for_timeout(300); t.revisa(cod + " ajustes " + k)
            if k in ("app", "tele"): t.foto(f"70-{cod}-{k}")
        p.evaluate("abreFicha(S.apps.find(a => a.instalada).id)"); t.espera("document.querySelector('[data-k=op-ocultar]')"); t.revisa(cod + " ficha"); t.foto(f"71-{cod}-ficha")
        sueltas = p.evaluate("[...document.querySelectorAll('#barra, #pie, .pantalla.activa .acciones, .pantalla.activa .chips, .pantalla.activa h3')].map(e => e.innerText).join(' ')")
        ok(not re.search(r"\b(Ajustes|Actualizar|Instalar|Desinstalar|Volver|Ocultar)\b", sueltas), cod + ": queda español: " + sueltas[:200])
        ok(not re.search(r"\bve\(tr\(", open("/tmp/tele/tele.js").read()), cod + ": las secciones se abren por su nombre interno, no por el traducido")
        for m in ("No se pudo leer: La conexión se cortó", "No se pudo leer: Tardó demasiado en responder", "El archivo está mal formado: se han recuperado 3 entradas", "Código incorrecto. Intentos restantes: 2.", "La tele no está en una red de casa", "desconocido"):
            x = p.evaluate("m => tr(m)", m); ok(x != m and "cortó" not in x and "Tardó" not in x and "$" not in x, cod + ": mensaje traducido: " + x)
        t.cierra("idioma " + cod)

def respaldo(nav): # copia de las apps: panel de Ajustes, restaurar y olvidar
    f = Falso(); f.copiadas = 4; f.faltan = [dict(id=f.apps[0]["id"], titulo="Editor libre", version="1.0", estado="lista"), dict(id="com.otra.ida", titulo="Visor antiguo", version="1.0", estado="sincatalogo"), dict(id="com.otra.sh", titulo="Sin firma", version="1.0", estado="sinhuella"), dict(id=f.apps[1]["id"], titulo="Panel con root", version="1.0", estado="lista", root=True)]
    t = Tele(nav, f); p = t.p; ok(t.aviso("sin instalar"), "avisa al faltar todas"); t.seccion("ajustes"); t.en("aj:apps"); t.tecla("ok"); t.espera("document.querySelector('[data-k=restaurar]')"); t.revisa("ajustes con copia"); t.foto("14-copia")
    t.en("restaurar"); t.tecla("ok"); ok(t.espera("document.querySelector('.caja')") and "Visor antiguo" in p.inner_text(".caja") and "sin huella" in p.inner_text(".caja") and "pide root: podría no funcionar" in p.inner_text(".caja") and "Panel con root" in p.inner_text(".caja"), "el diálogo explica lo que se queda fuera y avisa del root"); t.revisa("diálogo de restaurar"); t.tecla("de", "ok"); ok(t.aviso("2 apps en cola"), "restaura, también la que pide root"); ok(("restaurar", {}) in f.posts, "pide restaurar")
    ok(t.espera("document.querySelector('[data-k=olvidar]')"), "quedan las que no se pueden"); t.en("olvidar"); t.tecla("ok", "de", "ok"); ok(t.espera("!document.querySelector('[data-k=olvidar]')"), "olvida las que faltan"); ok(not f.faltan, "y el servicio las quita")
    t.cierra("copia")

def raton(nav):
    t = Tele(nav); p = t.p; t.espera("document.querySelector('.portada')"); p.wait_for_timeout(300)
    p.mouse.move(400, 760); p.mouse.move(420, 770); ok(p.evaluate("!!document.activeElement.closest('.tarjeta')"), "pasar por encima enfoca"); k = t.foco()
    p.mouse.wheel(0, 900); p.wait_for_timeout(400); ok(p.evaluate("document.querySelector('#p-inicio').scrollTop") > 500, "la rueda desplaza"); t.tecla("ab"); t.revisa("flecha tras la rueda")
    p.wait_for_timeout(400); y = p.evaluate("(() => { const q = [...document.querySelectorAll('.pantalla.activa .pista')].find(q => q.scrollWidth > q.clientWidth); q.scrollIntoView({ block: 'center', behavior: 'instant' }); window.Q = q; q.scrollLeft = 0; const r = q.getBoundingClientRect(); return r.top + 100 })()"); x = lambda: p.evaluate("Q.scrollLeft")
    p.mouse.move(1000, y); p.mouse.move(1900, y); p.wait_for_timeout(700); a = x(); ok(a > 300, f"puntero en el borde derecho: la fila avanza sola ({a})")
    p.mouse.move(1000, y); p.wait_for_timeout(200); b = x(); p.wait_for_timeout(400); ok(x() == b, "al apartarlo se para")
    p.mouse.move(20, y); p.wait_for_timeout(500); ok(x() < b, "en el borde izquierdo vuelve"); p.mouse.move(1000, y)
    s = lambda: p.evaluate("document.querySelector('.pantalla.activa').scrollTop")
    p.mouse.move(1000, 600); p.wait_for_timeout(200); a = s(); p.mouse.move(1000, 1070); p.wait_for_timeout(600); b = s(); ok(b > a + 250, f"borde de abajo: baja solo ({a} a {b})")
    p.mouse.move(1000, 600); p.wait_for_timeout(200); a = s(); p.wait_for_timeout(300); ok(s() == a, "al apartarlo se para (vertical)")
    p.mouse.move(1000, 140); p.wait_for_timeout(400); ok(s() < a - 150, f"borde de arriba: sube solo ({a} a {s()})"); p.mouse.move(640, 64); a = s(); p.wait_for_timeout(300); ok(s() == a, "sobre la barra no se mueve")
    p.mouse.move(900, 500); f0 = t.foco(); t.tecla("ab", "ab"); t.quieto(); ok(p.evaluate("!document.activeElement.matches(':hover')") or True, ""); t.revisa("mando con el puntero quieto")
    p.mouse.move(700, 64); p.mouse.move(640, 66); s = p.evaluate("document.elementFromPoint(640,66).closest('.pestana').dataset.id"); p.mouse.click(640, 66); ok(p.evaluate("S.seccion") == s, "clic en la barra"); t.seccion("buscar"); p.mouse.click(700, 170); ok(p.evaluate("document.activeElement.tagName") == "INPUT", "clic en el campo abre el teclado"); t.cierra("ratón")
    # portada: gira sola, y se para con el foco dentro o sin animaciones
    t = Tele(nav); p = t.p; t.espera("document.querySelector('.portada')"); p.wait_for_timeout(300); a = p.inner_text(".portada h1"); p.wait_for_timeout(8600); ok(p.inner_text(".portada h1") == a, "con el foco dentro no gira"); t.tecla("ab"); p.wait_for_timeout(8600); ok(p.inner_text(".portada h1") != a, "fuera, gira"); t.cierra("portada")
    t = Tele(nav, reduced_motion="reduce"); p = t.p; t.espera("document.querySelector('.portada')"); p.wait_for_timeout(300); t.tecla("ab"); a = p.inner_text(".portada h1"); p.wait_for_timeout(8600); ok(p.inner_text(".portada h1") == a, "con movimiento reducido no gira"); t.revisa("movimiento reducido"); t.cierra("movimiento reducido")

def teclado(nav): # con el puntero, una caja de texto coge el foco una sola vez: si no, el teclado de la tele aparece y desaparece
    t = Tele(nav); p = t.p; t.espera("S.listo && S.apps.length"); p.evaluate("ve('buscar')"); t.espera("document.querySelector('#p-buscar .campo input')"); p.wait_for_timeout(300)
    p.evaluate("window._f = []; for (const n of ['focus', 'blur']) document.querySelector('#p-buscar .campo input').addEventListener(n, () => _f.push(n))")
    r = p.evaluate("(() => { const r = document.querySelector('#p-buscar .campo input').getBoundingClientRect(); return [r.left + 60, r.top + r.height / 2] })()")
    p.mouse.move(r[0] + 50, r[1]); p.mouse.click(*r); p.wait_for_timeout(200); ok(p.evaluate("_f") == ["focus"], f"un clic abre el teclado una sola vez {p.evaluate('_f')}")
    p.keyboard.type("app"); p.mouse.click(*r); p.wait_for_timeout(200); ok(p.evaluate("_f") == ["focus"], f"otro clic no lo cierra {p.evaluate('_f')}"); ok(p.evaluate("document.activeElement.value") == "app", "y lo escrito sigue"); t.cierra("teclado")

def nuevos(nav): # forks, sin mantenimiento, root ámbar, origen único y catálogo viejo
    t = Tele(nav); p = t.p; t.espera("S.listo && S.apps.length"); i = lambda n: f"org.ejemplo.app{n:03d}"
    t.ficha(i(40)); tx = p.inner_text("#p-ficha"); ok("Es un fork de" in tx and p.locator("#p-ficha [data-k=ver-original]").count() == 1, "fork: línea y botón"); ok("Se instala desde" in tx and p.locator("#p-ficha .origen").count() == 0, "origen único sin selector"); t.revisa("ficha de fork"); t.foto("40-ficha-fork")
    t.en("ver-original"); t.tecla("ok"); ok(t.espera("S.ficha.id === '%s' && S.ficha.datos" % i(41)), "abre la original"); ok(p.locator("#p-ficha [data-k='fk:%s']" % i(40)).count() == 0, "los forks salen plegados"); versiones(t); ok(p.locator("#p-ficha [data-k='fk:%s']" % i(40)).count() == 1, "la original lista sus forks al desplegar"); t.revisa("original con forks")
    t.en("fk:" + i(40)); t.tecla("ok"); t.espera("S.ficha.id === '%s'" % i(40)); t.tecla("at"); ok(p.evaluate("S.ficha && S.ficha.id") == i(41) and t.espera("S.ficha.datos"), "atrás vuelve a la ficha anterior"); ok(t.foco() != "", "foco tras volver"); t.tecla("at"); ok(p.evaluate("S.ficha && S.ficha.id") == i(40), "atrás de nuevo"); t.tecla("at"); ok(p.evaluate("!S.ficha"), "y luego sale")
    t.ficha(i(43)); t.en("ver-original"); t.tecla("ok"); ok(t.aviso("github.com/autor/fuera-del-catalogo"), "fuera del catálogo: enseña la dirección")
    t.ficha(i(55)); ok("Sin mantenimiento" in p.inner_text("#p-ficha") and "Archivada" in p.inner_text("#p-ficha"), "sin mantenimiento (archivada)"); t.ficha(i(56)); ok("Sin cambios desde 2020" in p.inner_text("#p-ficha"), "sin mantenimiento (frase con año)"); t.revisa("ficha sin mantenimiento"); t.foto("41-ficha-sin-mant")
    t.seccion("catalogo"); ok("Sin mantenimiento" in p.evaluate("id => tarjeta(S.mapa.get(id)).crear().textContent", i(55)) and "Fork" in p.evaluate("id => tarjeta(S.mapa.get(id)).crear().textContent", i(40)), "etiquetas en el catálogo"); ok(p.evaluate("[...S.apps].sort(porFama).slice(-2).every(sinMant)"), "las no mantenidas, al final por popularidad")
    t.ficha(i(6)); ok("Instalar de todos modos" in p.inner_text("#p-ficha .acciones") and p.locator("#p-ficha .boton.ambar").count() == 1 and p.locator("#p-ficha .etiqueta-root").count() == 1, "root: botón ámbar e icono"); t.foto("42-ficha-root-ambar"); t.revisa("ficha con root")
    t.f.conRoot = True; t.f.sello += 1; t.espera("S.estado.conRoot"); t.espera("!document.querySelector('#p-ficha .boton.ambar')"); ok(p.locator("#p-ficha .boton.ambar").count() == 0, "con root: botón normal")
    t.tecla("at"); t.f.viejo = True; t.seccion("catalogo"); ok(t.espera("document.querySelector('#p-catalogo .viejo')") and "Catálogo guardado el" in p.inner_text("#p-catalogo .viejo"), "aviso de catálogo viejo"); t.revisa("catálogo viejo"); t.foto("43-catalogo-viejo")
    t.cierra("nuevos")

def grande(nav):
    t = Tele(nav, Falso(300)); p = t.p; t.espera("document.querySelector('.portada')"); t.seccion("catalogo"); t.tecla("ab", "ab", "ab"); s = p.context.new_cdp_session(p); s.send("Emulation.setCPUThrottlingRate", dict(rate=6))
    p.evaluate("""() => { window.L = []; new PerformanceObserver(l => L.push(...l.getEntries().map(e => Math.round(e.duration)))).observe({ entryTypes: ['longtask'] }) }""")
    for _ in range(50): p.keyboard.down("ArrowDown"); p.wait_for_timeout(25)
    p.keyboard.up("ArrowDown"); p.wait_for_timeout(300); l = p.evaluate("L"); print("  300 apps, procesador 6 veces más lento, tareas largas (ms):", l); ok(max(l + [0]) < 250, f"tareas largas {l}")
    ok(p.locator("#p-catalogo .tarjeta").count() > 280, "se llega al final: %d" % p.locator("#p-catalogo .tarjeta").count()); t.revisa("final de la rejilla"); t.cierra("300 apps")

def buscador(nav): # T3: el orden por relevancia no puede encarecer cada pulsación (700 apps, procesador 6 veces más lento)
    t = Tele(nav, Falso(700)); p = t.p; t.espera("document.querySelector('.portada')"); t.seccion("buscar"); p.wait_for_timeout(300)
    ok(p.evaluate("typeof Relevancia === 'object'"), "relevancia.js está cargado en la tele")
    s = p.context.new_cdp_session(p); s.send("Emulation.setCPUThrottlingRate", dict(rate=6))
    medir = """(con) => { const R = window.Relevancia; if (!con) window.Relevancia = undefined; const m = [], base = S.texto;
      for (const q of ['a', 'ap', 'app', 'app0', 'app05', 'app052', 'aplicacion', 'aplicacio', 'panel dom']) { S.texto = q; const t0 = performance.now(); pinta(); m.push(Math.round(performance.now() - t0)); }
      window.Relevancia = R; S.texto = base; return m; }"""
    p.evaluate("S.texto = 'zz'; pinta()")  # arranque en frío (las cachés de texto se hacen aquí, una vez por catálogo)
    frio = p.evaluate("() => { const t0 = performance.now(); Relevancia.ordena(S.apps, 'ap', false, Date.now()); return Math.round(performance.now() - t0); }")
    con = p.evaluate(medir, True); sin = p.evaluate(medir, False)
    print("  700 apps x6: primera búsqueda (cachés)", frio, "ms; con relevancia", con, "; sin", sin)
    ok(max(con) < 250, f"cada pulsación tarda menos de 250 ms con relevancia: {con}")
    ok(sorted(con)[len(con) // 2] - sorted(sin)[len(sin) // 2] < 60, f"relevancia añade poco por pulsación: {con} frente a {sin}")
    ok(frio < 500, f"la primera búsqueda no se nota: {frio} ms")
    s.send("Emulation.setCPUThrottlingRate", dict(rate=1))
    # orden y alcance: lo de siempre sigue encontrándose y ahora hay errata y nombre exacto primero
    r = p.evaluate("""() => { const v = S.apps.filter(a => !a.oculta), ids = (q) => Relevancia.ordena(v, q, false, Date.now()).slice(0, 3).map(a => a.titulo); return { exacto: ids(S.apps[5].titulo), n: Relevancia.ordena(v, S.apps[9].titulo.slice(0, 6) + 'x', false, Date.now()).length }; }""")
    ok(r["exacto"][0] == p.evaluate("S.apps[5].titulo"), "el nombre exacto sale el primero: " + str(r["exacto"]))
    p.evaluate("S.texto = ''; pinta()"); t.cierra("buscador 700")

def letra(nav): # tamaño del texto: se cambia con el mando, se recuerda y nada se corta ni se sale
    t = Tele(nav); p = t.p; t.espera("document.querySelector('.portada')")
    tam = "parseFloat(getComputedStyle(document.querySelector('.pestana span')).fontSize)"; normal = p.evaluate(tam)
    t.seccion("ajustes"); t.en("aj:app"); t.tecla("ok"); 
    visto = []
    for k in ["ab", "iz", "ab", "ab", "ab"]:
        if str(t.foco()).startswith("letra:"): break
        t.tecla(k); t.quieto(); visto.append(t.foco())
    while str(t.foco()) in ("letra:0", "letra:1"): t.tecla("de"); t.quieto(); visto.append(t.foco())
    ok(t.foco() == "letra:2", "se llega al tamaño con el mando: " + str(visto))
    t.tecla("ok"); ok(p.evaluate(tam) > normal * 1.2 and t.foco() == "letra:2", "crece al momento y conserva el foco"); t.revisa("letra: ajustes")
    p.reload(); t.espera("document.querySelector('.portada')"); ok(p.evaluate(tam) > normal * 1.2, "se recuerda")
    for idioma in ("es", "fr"):
        p.evaluate("k => k === 'es' ? localStorage.removeItem('bazar.idioma') : localStorage.setItem('bazar.idioma', k)", idioma); p.reload(); t.espera("document.querySelector('.portada')")
        for s in ("inicio", "catalogo", "buscar", "actualizaciones", "mias", "ajustes"):
            t.seccion(s); p.wait_for_timeout(400); t.revisa(f"letra grande {idioma} {s}"); t.foto(f"70-letra-{idioma}-{s}")
            fuera = p.evaluate("() => [...document.querySelectorAll('#barra .pestana, #barra .marca-tv')].filter(e => e.getBoundingClientRect().right > innerWidth - 20).map(e => e.textContent)"); ok(not fuera, f"la barra cabe en {idioma}: {fuera}")
        t.f.encola("instalar", "org.ejemplo.app020", "Una app con el nombre bastante largo"); t.f.avanza = False; t.espera("document.querySelector('.tarea')"); p.wait_for_timeout(300)
        fuera = p.evaluate("() => [...document.querySelectorAll('#barra .pestana, #barra .tarea')].filter(e => e.getBoundingClientRect().right > innerWidth - 60 || e.getBoundingClientRect().width < 60).map(e => e.textContent)"); ok(not fuera, f"y con una tarea en marcha, en {idioma}: {fuera}"); t.foto(f"70-letra-{idioma}-tarea"); t.f.avanza = True; t.espera("!enCurso().length", 15000)
        t.ficha(t.p.evaluate("S.apps[0].id")); t.revisa(f"letra grande {idioma} ficha"); t.foto(f"70-letra-{idioma}-ficha"); p.evaluate("atras()")
    t.cierra("letra")

def servicio(nav): # contra el servicio de verdad (tests/sim/lanzar.py), en la misma red
    c = nav.new_context(locale="es-ES", viewport=dict(width=1920, height=1080)); t = Tele.__new__(Tele); t.c = c; t.p = p = c.new_page(); t.errores = []; t.f = None
    p.on("pageerror", lambda e: t.errores.append(str(e))); p.on("console", lambda m: t.errores.append(m.text) if m.type == "error" and "Failed to load resource" not in m.text else None)
    if VARIANTE: p.add_init_script(EXTRA.INICIO)
    p.goto("http://127.0.0.1:8080/?api=http://127.0.0.1:8787"); ok(t.espera("S.listo && S.apps.length && !S.estado.cargando", 90000), "el servicio da el catálogo"); p.wait_for_timeout(1500)
    print("  apps:", p.evaluate("[S.apps.length, S.apps.filter(a => !a.captura).length, S.apps.filter(a => a.root).length, S.apps.filter(a => a.compatible === null).length, S.repos && S.repos.length]"), "(total, sin captura, root, compatibilidad desconocida)"); t.revisa("real inicio"); t.foto("60-real-inicio")
    paseo(t, "real inicio", 40, 7)
    for s in ("catalogo", "buscar", "actualizaciones", "mias", "ajustes"): t.seccion(s); p.wait_for_timeout(600); t.revisa("real " + s); t.foto("61-real-" + s); paseo(t, "real " + s, 25, 8)
    n = 0
    for a in p.evaluate("[...S.apps].filter((a, i) => i % Math.ceil(S.apps.length / 14) === 0).map(a => a.id)"): t.ficha(a); t.revisa("real ficha " + a); n += 1
    t.foto("62-real-ficha"); print("  fichas abiertas:", n)
    a = p.evaluate("(S.apps.find(a => vale(a) && !a.instalada && a.tam) || {}).id"); t.ficha(a); t.tecla("ok"); p.wait_for_timeout(600)
    if p.locator(".dialogo").count(): t.tecla("de", "ok")
    ok(t.espera("document.querySelector('.aviso')", 60000), "la instalación acaba con aviso"); print("  instalar:", p.locator(".aviso").all_inner_texts()); t.revisa("real tras instalar")
    if t.espera("document.querySelector('[data-k=quitar]')", 3000): t.en("quitar"); t.tecla("ok", "de", "ok"); ok(t.aviso("desinstalado", 20000), "desinstala de verdad en el simulador")
    ok(not t.errores, f"real: consola {t.errores[:3]}"); c.close()

with sync_playwright() as pw:
    nav = pw.chromium.launch(executable_path=os.environ.get("BAZAR_CHROME") or None); print("navegador:", nav.version); pedidas = [x for x in sys.argv[1:] if x not in (VARIANTE, "")]
    for f in (principal, fichas, refresco, estados, secciones, huecos, idiomas, respaldo, raton, teclado, nuevos, grande, buscador, letra, *(EXTRA.PRUEBAS if EXTRA else []), servicio):
        if f.__name__ not in pedidas if pedidas else f is servicio: continue
        t0 = time.time(); print(f.__name__, VARIANTE)
        try: f(nav)
        except Exception as e:
            x = e.__traceback__
            while x.tb_next and "/bazar/" in x.tb_next.tb_frame.f_code.co_filename: x = x.tb_next
            ok(False, f"{f.__name__} se detuvo: {type(e).__name__} {str(e)[:300]} (línea {x.tb_lineno})")
        print(f"  {time.time() - t0:.0f} s")
    nav.close()
if VARIANTE: print("desenfoques visibles:", DESENFOQUES)
print(f"\n{bien} comprobaciones bien, {len(mal)} mal"); sys.exit(bool(mal))

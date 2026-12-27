"""La web del móvil contra el servicio inventado de datos.py (sin sim): forks, sin mantenimiento, root, catálogo viejo.
Uso: tests/ui/lanzar.sh prueba_movil_falso.py"""
import json, mimetypes, sys
from playwright.sync_api import sync_playwright
sys.path.insert(0, "/bazar/tests/ui")
from datos import Falso
CAP = "/bazar/tests/ui/capturas/"; bien, mal = 0, []
def ok(c, que):
    global bien
    if c: bien += 1
    else: mal.append(que); print("  FALLO:", que)
f = Falso(); i = lambda n: f"org.ejemplo.app{n:03d}"
def ruta(r):
    q = r.request; u = q.url.split("?")[0]
    if "/api/" in q.url:
        c, d = f.responde(q.method, q.url, q.post_data, q.headers.get("authorization")); return r.fulfill(status=c, json=d)
    n = u.split("/")[-1] or "index.html"; ar = "/bazar/fuente/comun/" + n if n in ("idiomas.js", "relevancia.js") else "/bazar/fuente/servicio/web/" + n
    try: r.fulfill(status=200, body=open(ar, "rb").read(), content_type=mimetypes.guess_type(n)[0] or "text/html")
    except OSError: r.fulfill(status=404)
with sync_playwright() as pw:
    nav = pw.chromium.launch(); c = nav.new_context(locale="es-ES", viewport=dict(width=412, height=915), is_mobile=True, has_touch=True); p = c.new_page(); err = []
    p.on("pageerror", lambda e: err.append(str(e))); p.route("http://movil.prueba/**", ruta); p.route("https://img.prueba/**", lambda r: r.fulfill(status=404))
    p.add_init_script("localStorage.setItem('bazar.telefono', 't1')"); p.goto("http://movil.prueba/"); p.wait_for_selector(".fila")
    esp = lambda js, ms=5000: p.wait_for_function(js, timeout=ms)
    p.evaluate("id => abre(id)", i(40)); esp("S.ficha && S.ficha.datos"); p.wait_for_timeout(400); tx = p.inner_text("#hoja")
    ok("Es un fork de" in tx and "Ver la original" in tx and "Se instala desde" in tx, "fork: línea, botón y origen único"); ok(p.locator("#hoja input[type=radio]").count() == 0, "sin selector con un origen"); p.screenshot(path=CAP + "m40-ficha-fork.png")
    p.click("#hoja button:has-text('Ver la original')"); esp("S.ficha.id === '%s' && S.ficha.datos" % i(41)); ok("Forks (2)" in p.inner_text("#hoja"), "la original lista sus forks")
    p.click("#hoja button.enlace >> nth=0"); esp("S.ficha.id === '%s'" % i(40)); p.go_back(); esp("S.ficha && S.ficha.id === '%s'" % i(41)); ok(True, "atrás vuelve a la ficha anterior"); p.go_back(); p.go_back() if p.evaluate("!!S.ficha") else None; p.wait_for_timeout(400); ok(p.evaluate("!S.ficha"), "y después cierra")
    p.evaluate("id => abre(id)", i(43)); esp("S.ficha && S.ficha.datos")
    with p.expect_popup() as pop: p.click("#hoja button:has-text('Ver la original')")
    ok("github.com/autor/fuera-del-catalogo" in pop.value.url, "fuera del catálogo: abre matrizUrl"); pop.value.close()
    p.evaluate("id => abre(id)", i(56)); esp("S.ficha && S.ficha.datos"); ok("Sin cambios desde 2020" in p.inner_text("#hoja"), "sin mantenimiento en la ficha"); p.screenshot(path=CAP + "m41-ficha-sin-mant.png")
    p.evaluate("id => abre(id)", i(6)); esp("S.ficha && S.ficha.datos"); p.wait_for_timeout(300); ok(p.locator("#hoja button.ambar-b:has-text('Instalar de todos modos')").count() == 1, "root: botón ámbar"); p.screenshot(path=CAP + "m42-ficha-root.png")
    p.evaluate("history.back()"); p.wait_for_timeout(400)
    ok(p.evaluate("S.apps.filter(a => a.root).length") >= 1, "hay apps con root"); f.viejo = True; f.sello += 1; esp("S.estado.catalogoViejo", 12000); p.wait_for_timeout(300); ok("Catálogo guardado el" in p.inner_text("#vista"), "aviso de catálogo viejo"); p.screenshot(path=CAP + "m43-catalogo-viejo.png")
    ok(p.evaluate("[...S.apps].filter(sinMant).length") == 2, "dos sin mantenimiento"); ok(not err, f"errores {err[:3]}"); nav.close()
print(f"\n{bien} bien, {len(mal)} mal"); sys.exit(bool(mal))

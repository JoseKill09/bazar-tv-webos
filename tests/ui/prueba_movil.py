"""La app del móvil contra el servicio simulado, y el QR leído por un decodificador ajeno.
Uso: python3 tests/sim/lanzar.py --fondo ; RED="--network container:bazar-tv-sim" tests/ui/lanzar.sh prueba_movil.py"""
import io, json, subprocess, sys, tarfile, time, urllib.request
from playwright.sync_api import sync_playwright
try: import zxingcpp
except ImportError:
    subprocess.check_call(["pip", "install", "-q", "--target", "/deps", "zxing-cpp"]); import zxingcpp
from PIL import Image
CAP = "/bazar/tests/ui/capturas/"
bien, mal = 0, []
def ok(c, que):
    global bien
    if c: bien += 1
    else: mal.append(que); print("  FALLO:", que)
API = "http://127.0.0.1:8787/api/"
def tele(ruta, datos=None):
    q = urllib.request.Request(API + ruta, data=None if datos is None else json.dumps(datos).encode(), headers={"Authorization": "Bearer " + TOKEN})
    return json.load(urllib.request.urlopen(q, timeout=30))
TOKEN = json.load(urllib.request.urlopen(API + "sim-sesion", timeout=30))["token"]
for _ in range(100):
    if not tele("estado")["cargando"]: break
    time.sleep(0.3)
m = tele("movil", {"activo": True}); url = m["url"]; ok(url.startswith("http://127.0.0.1:"), "abre la puerta: " + str(m))

with sync_playwright() as pw:
    nav = pw.chromium.launch()
    # QR
    p = nav.new_page(viewport=dict(width=600, height=600)); p.set_content("<canvas id=c></canvas>"); p.add_script_tag(path="/bazar/fuente/tele/qr.js")
    for texto in ["a", "http://192.168.1.50:8788/#v=AbCdEfGh12345678", "http://192.168.100.200:8797/#v=" + "x_-9" * 4, "ñandú " * 6, "z" * 14, "z" * 15, "z" * 60, "z" * 100, "z" * 106]:
        p.evaluate("t => { const m = QR(t), n = m.length, c = document.querySelector('#c'), s = 8; c.width = c.height = (n + 8) * s; const g = c.getContext('2d'); g.fillStyle = '#fff'; g.fillRect(0, 0, c.width, c.height); g.fillStyle = '#000'; m.forEach((f, y) => f.forEach((v, x) => { if (v) g.fillRect((x + 4) * s, (y + 4) * s, s, s) })) }", texto)
        p.locator("#c").screenshot(path="/tmp/qr.png"); r = zxingcpp.read_barcodes(Image.open("/tmp/qr.png"))
        ok(len(r) == 1 and r[0].text == texto, f"QR de {len(texto)} letras: {[x.text[:30] for x in r]}")
    p.close()

    def movil(ancho, alto):
        c = nav.new_context(locale="es-ES", viewport=dict(width=ancho, height=alto), device_scale_factor=1, is_mobile=True, has_touch=True); p = c.new_page(); errores = []
        p.on("pageerror", lambda e: errores.append(str(e))); p.on("console", lambda x: errores.append(x.text) if x.type == "error" and "Failed to load resource" not in x.text else None)
        return c, p, errores
    DESBORDE = "() => [...document.querySelectorAll('body *')].filter(e => { const r = e.getBoundingClientRect(); return r.width && (r.right > innerWidth + 1 || r.left < -1) && !e.closest('.chips,.capturas') }).map(e => e.tagName + '.' + e.className).slice(0, 4)"
    def revisa(p, que):
        d = p.evaluate(DESBORDE); ok(not d, f"{que}: se sale de la pantalla {d}")
    c, p, errores = movil(412, 915)
    p.goto(url); p.wait_for_selector(".entrar"); revisa(p, "entrada"); p.screenshot(path=CAP + "m1-entrar.png")
    e = tele("movil/emparejar", {})["emparejando"]
    p.fill(".pin", "000000" if e["pin"] != "000000" else "111111"); p.click("button:text-is('Conectar')"); p.wait_for_selector(".entrar .rojo"); ok("restantes" in p.inner_text(".entrar"), "PIN malo")
    p.goto(e["url"]); p.wait_for_selector(".fila"); ok("#v=" not in p.url, "el código no queda en la dirección"); revisa(p, "catálogo"); p.screenshot(path=CAP + "m2-catalogo.png")
    n = p.locator(".fila").count(); ok(n > 10, f"catálogo con apps: {n}")
    p.fill("input[type=search]", "reloj"); ok(1 <= p.locator(".fila").count() < 5, "busca"); p.fill("input[type=search]", "")
    p.click(".chips button:has-text('Juegos')"); ok(0 < p.locator(".fila").count() < n, "filtra por categoría"); p.click(".chips button:has-text('Todas')")
    p.fill("input[type=search]", "damas"); p.click(".fila .que"); p.wait_for_selector("#hoja .botones"); p.wait_for_timeout(350); revisa(p, "ficha"); p.screenshot(path=CAP + "m3-ficha.png")
    # La barra de la tarea solo avanza, y nunca se cuela un «false»
    p.evaluate("""() => { window.__b = []; const f = () => { const z = document.querySelector('#tarea'), i = z.querySelector('.barra i'); if (!z.hidden && i) __b.push([i.getBoundingClientRect().width / i.parentNode.clientWidth, z.innerText]); window.__r = requestAnimationFrame(f); }; f(); }""")
    p.click("#hoja button.fuerte:has-text('Instalar')"); p.wait_for_selector("#hoja button:has-text('Desinstalar')", timeout=30000); ok(True, "instala desde el móvil"); p.wait_for_selector("#tarea", state="hidden")
    b = p.evaluate("() => { cancelAnimationFrame(__r); return __b; }"); an = [x[0] for x in b]
    ok(len(an) > 20 and all(y >= x - 0.005 for x, y in zip(an, an[1:])), f"la barra nunca retrocede ({len(an)} cuadros)"); ok(bool(an) and an[0] < 0.2 and an[-1] > 0.97, f"la barra va de principio a fin: {an[:1]} {an[-1:]}")
    ok(not any("false" in x[1] or "undefined" in x[1] for x in b), "sin textos sueltos en la tarea")
    p.click("#hoja button:has-text('Ocultar')"); p.wait_for_selector("#hoja button:has-text('Mostrar en el catálogo')"); p.click("#hoja button:has-text('Mostrar en el catálogo')"); p.wait_for_selector("#hoja button:has-text('Ocultar')"); ok(True, "ocultar y mostrar")
    p.select_option("#hoja select", "sistema"); p.wait_for_timeout(1500); ok([a for a in tele("catalogo")["apps"] if a["id"] == "org.ejemplo.damas"][0]["cat"] == "sistema", "cambia la categoría")
    p.click("#hoja button:has-text('Ver novedades')"); p.wait_for_selector("#hoja .largo >> nth=1"); ok(True, "novedades")
    p.click("#hoja button:has-text('Desinstalar')"); p.wait_for_selector("#dialogo:not([hidden])"); p.screenshot(path=CAP + "m4-dialogo.png"); p.click("#dialogo button.rojo"); p.wait_for_selector("#hoja button.fuerte:has-text('Instalar')", timeout=30000); ok(True, "desinstala desde el móvil")
    p.go_back(); p.wait_for_selector("#hoja", state="hidden", timeout=2000); ok(True, "atrás cierra la ficha")
    NOMBRES = "() => [...document.querySelectorAll('#menu button')].filter(b => b.querySelector('.nombre > span').getBoundingClientRect().width > 12).map(b => b.dataset.v)"
    ok(p.locator("#menu svg").count() == 5, "cinco iconos en el menú"); ok(p.evaluate(NOMBRES) == ["catalogo"], "solo se lee la pestaña abierta")
    LADO = """(v) => { document.querySelector(`#menu [data-v=${v}]`).click(); const n = document.querySelector('#vista').getAnimations()[0], s = document.querySelector('.saliente').getAnimations()[0]; for (const a of [n, s]) { a.pause(); a.currentTime = 60; } const r = [document.querySelector('#vista'), document.querySelector('.saliente')].map(e => Math.sign(new DOMMatrix(getComputedStyle(e).transform).e)); for (const a of [n, s]) a.play(); return r; }"""
    ok(p.evaluate(LADO, "repos") == [1, -1], "hacia la derecha: la nueva entra por la derecha"); p.wait_for_timeout(500)
    ok(p.evaluate(LADO, "mias") == [-1, 1], "hacia la izquierda: al revés"); p.wait_for_timeout(500); ok(p.locator(".saliente").count() == 0, "la pantalla anterior desaparece"); ok(p.evaluate(NOMBRES) == ["mias"], "y solo se lee la nueva")
    for k, t in (("actualizaciones", "Actualizar"), ("mias", "Mis apps"), ("repos", "Repositorios")):
        p.click(f"#menu button:has-text('{t}')"); p.wait_for_timeout(700); revisa(p, k); p.screenshot(path=CAP + f"m5-{k}.png")
    p.fill("input[type=url]", "127.0.0.1:9000/no-esta.json"); p.click("button:has-text('Añadir')"); p.wait_for_selector("#aviso.mal:not([hidden])"); ok("https" in p.inner_text("#aviso") or "No se pudo" in p.inner_text("#aviso"), "error al añadir: " + p.inner_text("#aviso"))
    p_si = ".repo .interruptor.si"; antes = p.locator(p_si).count(); p.locator(p_si).first.click(); p.wait_for_timeout(900); ok(p.locator(p_si).count() == antes - 1, "apaga un repositorio")
    p.click(".chips button:has-text('Apagados')"); p.wait_for_timeout(300); ok(p.locator(".repo").count() == 1, "filtra los apagados"); p.locator(".repo .interruptor").first.click(); p.wait_for_timeout(900); ok(p.locator(p_si).count() == antes, "y lo vuelve a encender")
    p.fill("input[type=search]", "zzzz"); p.wait_for_timeout(200); ok(p.locator(".repo").count() == 0, "busca"); p.fill("input[type=search]", ""); p.wait_for_timeout(200)
    p.fill("input[type=url]", "a medias"); p.click("button:has-text('Comprobar ahora')"); p.wait_for_timeout(3000); ok(p.input_value("input[type=url]") == "a medias", "lo que se escribe no se borra al actualizarse"); p.fill("input[type=url]", "")
    revisa(p, "repositorios"); p.screenshot(path=CAP + "m5-repos.png")
    p.reload(); p.wait_for_selector(".fila"); ok(True, "sigue conectado al recargar")
    # IPK suelto: por archivo, con un paquete hecho al momento
    def paquete(ident):
        def tgz(nombre, datos):
            b = io.BytesIO()
            with tarfile.open(fileobj=b, mode="w:gz") as tf:
                i = tarfile.TarInfo(nombre); i.size = len(datos); tf.addfile(i, io.BytesIO(datos))
            return b.getvalue()
        out = b"!<arch>\n"
        for n, d in (("debian-binary", b"2.0\n"), ("control.tar.gz", tgz("control", f"Package: {ident}\nVersion: 1.0.0\n".encode())), ("data.tar.gz", tgz(f"usr/palm/applications/{ident}/appinfo.json", json.dumps({"id": ident, "version": "1.0.0", "type": "web", "main": "index.html", "title": ident}).encode()))):
            out += f"{n:<16}{0:<12}{0:<6}{0:<6}{'100644':<8}{len(d):<10}`\n".encode() + d + (b"\n" if len(d) % 2 else b"")
        return out
    p.click("#menu button:has-text('IPK')"); p.wait_for_selector("input[type=file]"); revisa(p, "ipk")
    p.fill("input[type=url]", "ejemplo.invalid/a.ipk")
    p.set_input_files("input[type=file]", files=[dict(name="suelta.ipk", mimeType="application/octet-stream", buffer=paquete("org.ejemplo.suelta"))])
    p.wait_for_timeout(6500); ok(p.input_value("input[type=url]") == "ejemplo.invalid/a.ipk", "ipk: repintar no borra lo escrito"); p.screenshot(path=CAP + "m6-ipk.png")
    p.click("button:has-text('Enviar e instalar')"); p.click("#dialogo button:has-text('Instalar')")
    for _ in range(60):
        t_ = [x for x in tele("estado")["tareas"] if x["id"] == "org.ejemplo.suelta" and x["fin"]]
        if t_: break
        time.sleep(0.5)
    ok(bool(t_) and t_[0]["estado"] == "hecho", f"ipk: instala el archivo enviado {t_}")
    p.set_input_files("input[type=file]", files=[dict(name="mala.ipk", mimeType="application/octet-stream", buffer=b"esto no es")])
    p.click("button:has-text('Enviar e instalar')"); p.click("#dialogo button:has-text('Instalar')"); p.wait_for_selector("#aviso.mal:not([hidden])"); ok("IPK" in p.inner_text("#aviso"), "ipk: rechaza lo que no es: " + p.inner_text("#aviso"))
    for ancho, alto in ((360, 740), (530, 1180)):
        p.set_viewport_size(dict(width=ancho, height=alto))
        for t in ("Catálogo", "Mis apps", "Repositorios"): p.click(f"#menu button:has-text('{t}')"); p.wait_for_timeout(500); revisa(p, f"{ancho} {t}")
    ok(not errores, f"consola: {errores[:4]}")
    tele("movil/quitar", {"id": tele("movil")["telefonos"][0]["id"]}); p.wait_for_selector(".entrar", timeout=15000); ok(True, "al quitar el teléfono vuelve a la entrada")
    c.close(); nav.close()
tele("movil", {"activo": False})
print(f"\n{bien} comprobaciones bien, {len(mal)} mal"); sys.exit(bool(mal))

"""La app del móvil contra la tele de verdad: instala y quita UNA app pequeña. Uso: CODIGO_URL=… (con red del equipo)."""
import json, os, sys, time, urllib.request
from playwright.sync_api import sync_playwright
url = json.loads(json.loads(open("/bazar/tests/tele/.codigo").read().strip()))["emparejando"]["url"]
with sync_playwright() as pw:
    nav = pw.chromium.launch(); c = nav.new_context(locale="es-ES", viewport=dict(width=412, height=915), is_mobile=True, has_touch=True, device_scale_factor=1); p = c.new_page(); errores = []
    p.on("pageerror", lambda e: errores.append(str(e)))
    p.goto(url); p.wait_for_selector(".fila", timeout=40000); p.screenshot(path="/bazar/tests/tele/m-catalogo.png")
    tok = p.evaluate("localStorage.getItem('bazar.telefono')")
    api = lambda r: p.evaluate("r => fetch('/api/' + r, { headers: { Authorization: 'Bearer ' + localStorage.getItem('bazar.telefono') } }).then(x => x.json())", r)
    apps = api("catalogo")["apps"]
    a = min((a for a in apps if not a["instalada"] and not a["root"] and a["compatible"] is True and not a["sinHuella"] and a["nivel"] == "oficial" and 3000 < a["tam"]), key=lambda a: a["tam"])
    print("app de prueba:", a["id"], a["tam"])
    p.evaluate("id => abre(id)", a["id"]); p.wait_for_selector("#hoja button.fuerte", timeout=40000); p.screenshot(path="/bazar/tests/tele/m-ficha.png")
    p.click("#hoja button.fuerte:has-text('Instalar')"); p.wait_for_selector("#hoja button:has-text('Desinstalar')", timeout=180000); print("instalada: sí")
    p.click("#hoja button:has-text('Desinstalar')"); p.click("#dialogo button.rojo"); p.wait_for_selector("#hoja button.fuerte:has-text('Instalar')", timeout=120000); print("desinstalada: sí")
    p.go_back(); p.click("#menu button:has-text('Mis apps')"); p.wait_for_timeout(2500); p.screenshot(path="/bazar/tests/tele/m-mias.png")
    print("errores:", errores); nav.close()

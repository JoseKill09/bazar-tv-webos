#!/usr/bin/env python3
"""Prueba la interfaz convertida en un Chromium 53 de verdad (dentro de un contenedor, sin red), por el protocolo de depuración y con el servicio inventado de tests/ui/datos.py.
Uso: interfaz.py <carpeta de la app convertida> <carpeta tests/ui> <carpeta de capturas>. Necesita Xvfb, python3 y websocket-client; el navegador va en /nav/chrome."""
import base64, json, os, subprocess, sys, threading, time, urllib.request
from http.server import BaseHTTPRequestHandler, HTTPServer
from socketserver import ThreadingMixIn
import websocket
APP, UI, CAP = sys.argv[1:4]; sys.path.insert(0, UI)
from datos import Falso
F = Falso(61); consola = []; fallos = []; bien = 0

class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def cab(self, c, t="application/json"):
        self.send_response(c); self.send_header("Content-Type", t); self.send_header("Access-Control-Allow-Origin", "*"); self.send_header("Access-Control-Allow-Headers", "Authorization, Content-Type"); self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
    def do_OPTIONS(self): self.cab(204); self.end_headers()
    def resp(self, m):
        n = int(self.headers.get("Content-Length") or 0); c, d = F.responde(m, self.path, self.rfile.read(n).decode() if n else "", self.headers.get("Authorization"))
        b = json.dumps(d).encode(); self.cab(c); self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b)
    def do_GET(self): self.resp("GET")
    def do_POST(self): self.resp("POST")
class Servidor(ThreadingMixIn, HTTPServer): daemon_threads = True
S = Servidor(("127.0.0.1", 8787), H); threading.Thread(target=S.serve_forever, daemon=True).start()
threading.Thread(target=lambda: [(F.paso(), time.sleep(0.4)) for _ in iter(int, 1)], daemon=True).start()

subprocess.Popen(["Xvfb", ":99", "-screen", "0", "1920x1080x24"], stderr=subprocess.DEVNULL); os.environ["DISPLAY"] = ":99"; time.sleep(1.5)
nav = subprocess.Popen(["/nav/chrome", "--no-sandbox", "--disable-gpu", "--user-data-dir=/tmp/perfil", "--remote-debugging-port=9222", "--window-size=1920,1080", "--window-position=0,0", "--no-first-run", "--allow-file-access-from-files",
                        "file://" + APP + "/index.html?api=http://127.0.0.1:8787"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
for _ in range(60):
    try: pag = [p for p in json.load(urllib.request.urlopen("http://127.0.0.1:9222/json")) if p["type"] == "page"][0]; break
    except Exception: time.sleep(0.5)
ws = websocket.create_connection(pag["webSocketDebuggerUrl"], timeout=30, suppress_origin=True); n = 0
def envia(m, **p):
    global n; n += 1; ws.send(json.dumps(dict(id=n, method=m, params=p)))
    while True:
        r = json.loads(ws.recv())
        if r.get("id") == n: return r.get("result", r.get("error"))
        eventos(r)
def eventos(r):
    m, p = r.get("method"), r.get("params", {})
    if m == "Runtime.consoleAPICalled" and p["type"] in ("error", "warning", "assert"): consola.append(p["type"] + ": " + " ".join(str(a.get("value", a.get("description", ""))) for a in p["args"]))
    elif m == "Runtime.exceptionThrown": d = p["exceptionDetails"]; consola.append("EXCEPCIÓN: " + str(d.get("exception", {}).get("description", d.get("text"))) + f" ({d.get('url', '')}:{d.get('lineNumber')})")
    elif m == "Log.entryAdded" and p["entry"]["level"] in ("error", "warning"): consola.append("log " + p["entry"]["level"] + ": " + p["entry"]["text"] + " " + p["entry"].get("url", ""))
def ev(js):
    r = envia("Runtime.evaluate", expression=js, returnByValue=True, awaitPromise=True)
    if "exceptionDetails" in r: raise RuntimeError(str(r["exceptionDetails"].get("exception", {}).get("description")))
    return r["result"].get("value")
def espera(js, s=15):
    t = time.time()
    while time.time() - t < s:
        if ev(js): return True
        time.sleep(0.2)
    return False
def pausa(s=0.5):
    t = time.time()
    while time.time() - t < s:
        ws.settimeout(0.1)
        try: eventos(json.loads(ws.recv()))
        except Exception: pass
    ws.settimeout(30)
CLAVES = dict(der=("ArrowRight", 39), izq=("ArrowLeft", 37), ab=("ArrowDown", 40), ar=("ArrowUp", 38), ok=("Enter", 13), atras=("Escape", 27))
def tecla(*l):
    for k in l:
        key, cod = CLAVES[k]
        for t in ("keyDown", "keyUp"): envia("Input.dispatchKeyEvent", type=t, key=key, code=key, windowsVirtualKeyCode=cod, nativeVirtualKeyCode=cod)
        pausa(0.45)
        if os.environ.get("TRAZA"): print("   ", k, "->", ev(FOCO), flush=True)
def texto(t):
    for c in t: envia("Input.dispatchKeyEvent", type="keyDown", text=c, key=c, unmodifiedText=c); envia("Input.dispatchKeyEvent", type="keyUp", key=c); pausa(0.1)
FOCO = "(() => { const a = document.activeElement, e = a && a.closest('[data-f]'); return e ? e.dataset.k : null })()"
def ok(cond, que):
    global bien
    if cond: bien += 1
    else: fallos.append(que)
    print(("bien  " if cond else "FALLO ") + que, flush=True); return cond
def foto(nombre):
    d = envia("Page.captureScreenshot", format="png"); open(os.path.join(CAP, nombre + ".png"), "wb").write(base64.b64decode(d["data"]))

for m in ("Runtime.enable", "Log.enable", "Page.enable"): envia(m)
print("Navegador:", ev("navigator.userAgent")); ok("Chrome/53." in ev("navigator.userAgent"), "es Chromium 53")
ok(espera("!!document.querySelector('.portada, .tarjeta')", 30), "abre y pinta el inicio"); espera("S.listo", 15); pausa(1); foto("01-inicio")
ok(len(ev("[...document.querySelectorAll('.tarjeta')].map(e => e.getBoundingClientRect().width)")) > 4, "hay tarjetas pintadas")
ok(ev(FOCO) is not None, "hay foco al abrir: " + str(ev(FOCO)))
f0 = ev(FOCO); tecla("der", "der", "ab"); f1 = ev(FOCO); ok(f1 and f1 != f0, f"el foco se mueve ({f0} → {f1})"); foto("02-foco")
# Catálogo
TABS = ["buscar", "inicio", "catalogo", "actualizaciones", "mias", "ajustes"]
def seccion(k):
    for _ in range(8):
        if (ev(FOCO) or "").startswith("tab-"): break
        tecla("ar")
    for _ in range(8):
        f = (ev(FOCO) or "")[4:]
        if f == k: break
        tecla("der" if TABS.index(f) < TABS.index(k) else "izq")
    tecla("ok")
tecla("ar"); seccion("catalogo"); pausa(1); n = ev("document.querySelectorAll('.pantalla.activa .tarjeta').length"); ok(n > 10, f"el catálogo pinta tarjetas ({n})"); foto("03-catalogo")
f0 = ev(FOCO); tecla("der", "ab", "ab"); ok(ev(FOCO) != f0, "el foco se mueve por el catálogo")
# Ficha
tecla("ok"); ok(espera("document.querySelector('.pantalla.activa .ficha, #p-ficha.activa, .ficha')", 8), "se abre una ficha"); pausa(1); foto("04-ficha")
ev("Foco.enfoca([...document.querySelectorAll('#p-ficha [data-k]')].find((e) => e.dataset.k === 'seg:desc'))"); pausa(1)
v = ev("(() => { const c = document.querySelector('#p-ficha .izq').getBoundingClientRect(), l = document.querySelector('.larga').getBoundingClientRect(); return [l.height, l.top - c.top, c.bottom - l.bottom] })()")
ok(v[1] > -2 and v[2] > -2 and v[0] > 200, f"la descripción se ve entera al llegar a ella ({v})"); foto("04b-descripcion")
tecla("atras"); pausa(0.8)
# Búsqueda
seccion("buscar"); pausa(0.8); print("foco en buscar:", ev(FOCO)); tecla("ok") if ev("document.activeElement.tagName") != "INPUT" else None; print("tras OK:", ev(FOCO), ev("document.activeElement.tagName")); texto("ra"); pausa(1.5)
r = ev("document.querySelectorAll('.pantalla.activa .tarjeta').length"); campo = ev("(document.activeElement || {}).value"); ok(r is not None and 0 < r < 61, f"la búsqueda filtra ({r} resultados, campo: {campo!r})"); foto("05-busqueda")
# Ajustes
seccion("ajustes"); pausa(1); ok(ev("!!document.querySelector('#p-ajustes.activa, .pantalla.activa .cuerpo-aj')"), "se abren los Ajustes"); foto("06-ajustes")
tecla("ab", "ab", "ab"); pausa(0.5); foto("07-ajustes-abajo")
sin = [c for c in consola if "favicon" not in c]
ok(not sin, "sin errores en la consola" + ("" if not sin else ": " + " | ".join(sin[:6])))
print(f"INTERFAZ {bien}/{bien + len(fallos)}"); nav.terminate(); sys.exit(1 if fallos else 0)

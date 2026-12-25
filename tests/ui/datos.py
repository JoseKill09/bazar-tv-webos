"""Servicio inventado para probar la interfaz: apps con nombres libres o ficticios y casos raros."""
import json, hashlib, time
from urllib.parse import urlparse, parse_qs

NOMBRES = """Kiosco Mural|Radio Faro|Linterna VNC|Ábaco|Visor Orbital|Nube Casera|Panel Domótico|Terminal Azul|Reloj de Arena|Lector Tinta|Mosaico|Brújula TV
Tres en Raya|Ajedrez Libre|Laberinto Pixel|Serpiente 97|Damas Chinas|Cubo Giratorio|Buzón RSS|Puente SSH|Marea|Jardín Zen|Vela|Aurora Lenta|Peces de Colores|Lluvia de Letras
Dock Norte|Escritorio Uno|Cajón de Apps|Ambiluz Libre|Tira LED|Color Pared|Transmisor|Antena Web|Sintonía|Podcastero|Fonoteca|Partitura|Metrónomo|Karaoke Casero
Servidor de Fotos|Archivador|Copia Segura|Sincronía|Monitor de Red|Termómetro|Tiempo Local|Calendario Familiar|Notas Rápidas|Pizarra|Traductor|Calculadora|Teclado Extra|Mapa Estelar|Atlas""".replace("\n", "|").split("|")
CATS = ["herramientas", "multimedia", "sistema", "servidor", "streaming", "juegos", "personalizacion", "lanzadores", "otras"]
REPOS = ["Taller Libre", "Repositorio Norte", "Apps de Casa", "Colmena"]

def svg_icono(n):
    x, t = n * 47 % 360, n % 5
    f = ['<circle cx="65" cy="65" r="34" fill="none" stroke="#fff" stroke-width="10"/><circle cx="65" cy="65" r="10" fill="#fff"/>',
         '<path d="M35 90V40l30 28 30-28v50" fill="none" stroke="#fff" stroke-width="11" stroke-linejoin="round"/>',
         '<path d="M45 35l50 30-50 30z" fill="#fff"/>', '<rect x="32" y="32" width="28" height="28" rx="6" fill="#fff"/><rect x="70" y="32" width="28" height="28" rx="6" fill="#fffa"/><rect x="32" y="70" width="28" height="28" rx="6" fill="#fffa"/><rect x="70" y="70" width="28" height="28" rx="6" fill="#fff"/>',
         '<path d="M30 80q18-50 35-15t35-20" fill="none" stroke="#fff" stroke-width="11" stroke-linecap="round"/>'][t]
    lado = 256 if n % 3 == 0 else 130 if n % 3 == 1 else 80
    return f'<svg xmlns="http://www.w3.org/2000/svg" width="{lado}" height="{lado}" viewBox="0 0 130 130"><defs><linearGradient id="g" x2="1" y2="1"><stop stop-color="hsl({x},75%,55%)"/><stop offset="1" stop-color="hsl({x+50},70%,28%)"/></linearGradient></defs><rect width="130" height="130" rx="{0 if lado == 256 else 26}" fill="url(#g)"/>{f}</svg>'

def svg_captura(n):
    x = n * 61 % 360
    c = "".join(f'<rect x="{80 + i % 5 * 230}" y="{300 + i // 5 * 190}" width="200" height="160" rx="18" fill="hsl({x + i * 23},55%,{38 + i % 3 * 8}%)"/>' for i in range(10))
    return f'<svg xmlns="http://www.w3.org/2000/svg" width="1280" height="720"><defs><linearGradient id="g" x2="1" y2="1"><stop stop-color="hsl({x},60%,30%)"/><stop offset="1" stop-color="hsl({x+70},60%,14%)"/></linearGradient></defs><rect width="1280" height="720" fill="url(#g)"/><circle cx="1050" cy="150" r="190" fill="hsl({x+40},70%,55%)" opacity=".5"/><rect x="80" y="90" width="430" height="44" rx="12" fill="#fff" opacity=".85"/><rect x="80" y="160" width="640" height="22" rx="8" fill="#fff" opacity=".4"/><rect x="80" y="200" width="520" height="22" rx="8" fill="#fff" opacity=".4"/>{c}</svg>'

def crea_apps(n=61):
    apps = []
    for i in range(n):
        nom = NOMBRES[i % len(NOMBRES)] + ("" if i < len(NOMBRES) else f" {i // len(NOMBRES) + 1}")
        repo = REPOS[i * 7 % 4]
        a = dict(id=f"org.ejemplo.app{i:03d}", titulo=nom, resumen=f"{nom}: una aplicación libre para usar cómodamente desde el sofá, con el mando.", icono=f"https://img.prueba/icono/{i}.svg", cat=CATS[i * 5 % 9],
                 captura=f"https://img.prueba/captura/{i}.svg" if i % 3 else "", descargas=(n - i) ** 2 * 7, version=f"1.{i % 9}.{i % 4}", tam=(i * 1.7 + 0.4) * 1e6, repo=repo, root=False, compatible=True, instalada="", actualiza=False, sinHuella=False, nivel=["oficial", "autor", "comunidad", "propio"][i * 7 % 4])
        o = dict(clave=f"c{i}a", repo="https://repo.prueba/apps.json", repoNombre=repo, version=a["version"], tam=a["tam"], root=False, webos=">=6.0", soc="", fuente=f"https://codigo.prueba/{i}", compatible=True, verificable=True, nivel=a["nivel"])
        parrafo = f"{nom} es un programa libre inventado para esta prueba. Funciona con el mando de la tele, recuerda lo último que hiciste y no pide cuenta.\n\n• Se maneja con las flechas y OK\n• Guarda los ajustes en la propia tele\n• Ofrece temas claros y oscuros\n\n"
        a["_"] = dict(larga=parrafo * (1 if i % 2 else 5), capturas=[f"https://img.prueba/captura/{i + k}.svg" for k in range(5)] if a["captura"] else [], elegido=o["clave"], origenes=[o])
        apps.append(a)
    def pon(i, det=None, **k):
        if i >= n: return
        apps[i].update(k); o = apps[i]["_"]["origenes"][0]
        for c in ("root", "compatible", "version"):
            if c in k: o[c] = k[c]
        o.update(det or {})
    pon(1, titulo="Radio Faro <img src=x onerror=window.XSS=1><b>negrita</b>", resumen="<script>window.XSS=1</script> Emisoras libres")
    if n < 21: return apps
    apps[1]["_"]["larga"] = "<img src=x onerror=window.XSS=1> texto normal"
    pon(3, titulo="Ábaco " + "extraordinariamente larguísimo " * 5, resumen="Una descripción corta que de corta no tiene nada. " * 8)
    pon(4, titulo="Supercalifragilístico" * 4, icono="https://img.prueba/roto.svg")
    pon(5, dict(verificable=False))
    if n >= 60:  # forks, sin mantenimiento (ids altos: no alteran el orden de las pruebas de antes)
        i = lambda k: f"org.ejemplo.app{k:03d}"
        pon(40, matriz=i(41)); pon(41, forks=[i(40), i(42)]); pon(42, matriz=i(41), matrizUrl="https://github.com/autor/original"); pon(43, matrizUrl="https://github.com/autor/fuera-del-catalogo")
        pon(55, archivada=True, actividad=1.6e12); pon(56, actividad=1.6e12)
    pon(6, root=True); pon(7, compatible=False, det=dict(webos=">=25"))
    pon(8, compatible=None, det=dict(root=None, webos="", fuente=""), descargas=0, tam=0); apps[8]["_"]["origenes"][0]["tam"] = 0
    pon(9, icono="", captura=""); apps[9]["_"]["capturas"] = []
    pon(10, icono="javascript:window.XSS=1", captura="http://inseguro.prueba/x.png"); apps[10]["_"]["capturas"] = ["http://inseguro.prueba/x.png", "https://img.prueba/roto2.svg"]
    apps[2]["_"]["origenes"] += [dict(apps[2]["_"]["origenes"][0], clave=f"c2{x}", nivel={"b": "comunidad", "c": "autor", "d": "oficial"}[x], repoNombre=r, version=v, **m) for x, r, v, m in [("b", "Repositorio Norte", "1.1.0", dict(verificable=False)), ("c", "Colmena con un nombre de repositorio muy largo para la caja", "2.0.0-beta", dict(root=True)), ("d", "Apps de Casa", "3.0", dict(compatible=False, webos=">=25"))]]
    for i, act in ((0, True), (11, False), (12, False), (13, True), (5, True), (14, False), (15, False), (16, False), (17, False)):
        apps[i].update(instalada="0.9.0" if act else apps[i]["version"], actualiza=act, ocupa=int((i * 37 % 91 + 3) * 1e6))
    return apps

class Falso:
    def __init__(self, n=61):
        self.apps = crea_apps(n); self.sello = 1; self.tareas = []; self.n = 0; self.cargando = False; self.avanza = True; self.falla = {}; self.conRoot = False; self.refresco = dict(n=0, nuevas=0, ok=True); self.caido = False; self.viejo = False; self.token = "t1"; self.posts = []; self.cuenta = {}
        self.sueltas = [dict(id="com.otra.sidecar", version="3.1", titulo="Cargada a mano"), dict(id="tv.bazar.app", version="1.0.0", titulo="Bazar TV")]
        self.repos = [dict(nombre=r, url=f"https://{i}.repo.prueba/apps.json", serie=True, nivel="oficial" if not i else "autor", activo=i != 3, estado=dict(ok=True, n=15 + i)) for i, r in enumerate(REPOS)] + [dict(nombre=f"Colección {i}", url=f"https://coleccion{i}.prueba/una/ruta/bastante/larga/para/ver/como/se/recorta/repo.json", serie=True, nivel="comunidad" if i % 3 else "autor", activo=True, estado=dict(ok=i % 4 != 1, n=i * 3, error="HTTP 404" if i % 8 == 1 else "respuesta demasiado grande y con un texto de error muy largo que ocupa varias líneas")) for i in range(54)]
        self.espacio = dict(libre=1.24e9, total=4.1e9)
        self.copiadas = 0; self.faltan = []
        self.sesion = dict(quedan="118h:42m", horas=118.7, error="", auto=False, renovada=0); self.movil = dict(activo=False, url="", error="", telefonos=[], emparejando=None)
    def fin_refresco(self, nuevas=0, ok=True): self.cargando = False; self.sello += 1; self.refresco = dict(n=self.refresco["n"] + 1, nuevas=nuevas, ok=ok)
    def app(self, i): return next((a for a in self.apps if a["id"] == i), None)
    def paso(self):
        t = next((x for x in self.tareas if not x["fin"]), None)
        if not t or not self.avanza: return
        orden = dict(espera="descargando" if t["tipo"] == "instalar" else "quitando", descargando="comprobando", comprobando="instalando", instalando="hecho", quitando="hecho")
        if t.get("cancelada"): t.update(estado="cancelada", fin=True)
        elif t["estado"] == "descargando" and t["pct"] < 90: t["pct"] += 45; return
        elif t["estado"] == "comprobando" and t["id"] in self.falla: t.update(estado="error", error=self.falla[t["id"]], fin=True)
        else: t["estado"] = orden[t["estado"]]
        if t["estado"] == "hecho":
            t.update(fin=True, pct=100); a = self.app(t["id"])
            if a: a.update(instalada=a["version"] if t["tipo"] == "instalar" else "", actualiza=False)
            self.sueltas = [s for s in self.sueltas if t["tipo"] != "quitar" or s["id"] != t["id"]]
        if t["fin"]: self.sello += 1
    def encola(self, tipo, i, titulo):
        if any(t["id"] == i and not t["fin"] for t in self.tareas): return 400, dict(error="Ya hay una tarea en marcha para esta app")
        self.n += 1; self.tareas.append(dict(n=self.n, tipo=tipo, id=i, titulo=titulo, estado="espera", pct=0, fin=False, error="", quien="la tele")); return 200, dict(tarea=self.n)
    def responde(self, metodo, url, cuerpo, token):
        u = urlparse(url); r = u.path[5:]; q = {k: v[0] for k, v in parse_qs(u.query).items()}; b = json.loads(cuerpo or "{}"); self.cuenta[r] = self.cuenta.get(r, 0) + 1
        if r == "sim-sesion": return 200, dict(token=self.token)
        if token != "Bearer " + self.token: return 401, dict(error="Sesión no válida")
        if metodo == "POST": self.posts.append((r, b))
        if r == "estado":
            self.paso(); return 200, dict(sello=self.sello, cargando=self.cargando, conRoot=self.conRoot, refresco=self.refresco, version="1.0.0", info=dict(modelName="OLED55-PRUEBA", sdkVersion="11.2.0", firmwareVersion="43.20.10"), espacio=self.espacio, copiadas=self.copiadas, faltan=len(self.faltan), sesion=self.sesion, ultima=int(time.time() * 1000) - 7.3e6, catalogoViejo=self.viejo, catalogoDe=int(time.time() * 1000) - 9e8, tareas=self.tareas[-8:])
        if r == "catalogo": return 200, dict(sello=self.sello, apps=[{k: v for k, v in a.items() if k != "_"} for a in self.apps], sueltas=self.sueltas)
        if r == "app":
            a = self.app(q["id"]); return (200, {**{k: v for k, v in a.items() if k != "_"}, **a["_"]}) if a else (404, dict(error="App no encontrada"))
        if r == "instalar":
            a = self.app(b["id"]); o = next(x for x in a["_"]["origenes"] if x["clave"] == b.get("origen", a["_"]["elegido"]))
            if o.get("root") is True and not self.conRoot and not a["instalada"] and b.get("conRoot") is not True: return 409, dict(error="Esta app pide root y tu tele no lo tiene: podría no funcionar", codigo="root")
            if not o["verificable"] and not b.get("sinHuella"): return 409, dict(error="Falta confirmar: esta app no trae huella de verificación", codigo="huella")
            return self.encola("instalar", a["id"], a["titulo"])
        if r == "desinstalar": a = self.app(b["id"]) or next(s for s in self.sueltas if s["id"] == b["id"]); return self.encola("quitar", a["id"], a["titulo"])
        if r == "cancelar": t = next(x for x in self.tareas if x["n"] == b["n"]); t["cancelada"] = t["estado"] in ("espera", "descargando"); return 200, dict(ok=t["cancelada"])
        if r == "abrir": return (500, dict(error="La tele no quiso abrir la app")) if b["id"] in self.falla else (200, dict(ok=True))
        if r == "novedades":
            a = self.app(q["id"]); i = int(a["id"][-3:]); v = [dict(version=a["version"], fecha=1766000000000, texto="• Se puede ordenar la lista con el mando\n• Arranca el doble de rápido\n• Corregido el cierre al salir <b>sin guardar</b>", nueva=True), dict(version="1.0.0", fecha=1763000000000, texto="Primera versión estable. " * 12, nueva=True)] + [dict(version=f"0.{9 - k}.0", fecha=0 if k == 2 else 1760000000000 - k * 9e8, texto="Mejoras pequeñas y traducción al español.", nueva=False) for k in range(8)]
            if i == 13: v = []
            return 200, dict(instalada=a["instalada"], disponible=a["version"], versiones=v, fuente="github" if v else "", **({} if v else dict(aviso="El autor no ha publicado las novedades de esta app.")))
        if r == "refrescar" and "siHaceMas" in b: return 200, dict(ok=True, iniciado=False)
        if r == "refrescar": self.cargando = True; return 200, dict(ok=True)
        if r == "copia": return 200, dict(total=self.copiadas, faltan=self.faltan)
        if r == "restaurar": n = sum(x["estado"] == "lista" for x in self.faltan); self.faltan = [x for x in self.faltan if x["estado"] != "lista"]; return 200, dict(puestas=n, omitidas=self.faltan)
        if r == "olvidar": self.copiadas -= len(self.faltan); self.faltan = []; return 200, dict(ok=True)
        if r == "visita": return 200, dict(ok=True)
        if r == "marca":
            a = self.app(b["id"]); a.update({k: b[k] for k in ("oculta", "fijada") if k in b}); a["actualiza"] = a["actualiza"] and not a.get("fijada"); self.sello += 1; return 200, dict(ok=True)
        if r == "categoria": a = self.app(b["id"]); a["cat"] = b["cat"] or "otras"; a["_"]["catManual"] = bool(b["cat"]); self.sello += 1; return 200, dict(ok=True, cat=a["cat"])
        if r == "volver": a = self.app(b["id"]); return self.encola("instalar", a["id"], a["titulo"])
        if r == "sesiontele":
            if "auto" in b: self.sesion["auto"] = b["auto"]
            if b.get("renovar") or b.get("auto"): self.sesion.update(quedan="999h:59m", horas=999.9)
            return 200, self.sesion
        if r == "movil":
            if metodo == "POST": self.movil.update(activo=b["activo"], url="http://192.168.1.50:8788/" if b["activo"] else "", emparejando=None)
            return 200, self.movil
        if r == "movil/emparejar": self.movil["emparejando"] = dict(pin="482913", url=self.movil["url"] + "#v=AbCdEfGh12345678", caduca=299000); return 200, self.movil
        if r == "movil/cerrar": self.movil["emparejando"] = None; return 200, self.movil
        if r == "movil/quitar": self.movil["telefonos"] = [x for x in self.movil["telefonos"] if x["id"] != b["id"]]; return 200, self.movil
        if r == "repos": return 200, dict(repos=self.repos)
        if r == "repo":
            x = next((x for x in self.repos if x["url"] == b["url"]), None); self.sello += 1
            if b["accion"] == "anadir":
                if "malo" in b["url"]: return 400, dict(error="No se pudo leer: no tiene formato de repositorio")
                self.repos.append(dict(nombre=urlparse(b["url"]).hostname, url=b["url"], serie=False, nivel="propio", activo=True, estado=dict(ok=True, n=3))); return 200, dict(ok=True, n=3)
            if b["accion"] == "quitar": self.repos.remove(x)
            else: x["activo"] = b["accion"] == "activar"
            return 200, dict(ok=True)
        return 404, dict(error="No existe")

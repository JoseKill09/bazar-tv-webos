#!/usr/bin/env python3
"""Datos del robot de Bazar TV: descargas, estrellas, actividad, forks e IPK rotos de las apps del catálogo.

  datos.py generar <carpeta>   escribe datos.json e historial.json en la carpeta (la rama «index»); lee de ahí apps.json, el índice propio

Solo lectura de GitHub. Transporte: GH_TOKEN si existe; si no y INDICE_GH=1, el programa `gh api graphql --input -`.
Lo que traen los catálogos, GitHub y los servidores de descarga es texto ajeno: se valida todo y un fallo nunca tumba lo demás.
"""
import ipaddress, json, os, random, re, socket, subprocess, sys, time, urllib.error, urllib.parse, urllib.request
from concurrent.futures import ThreadPoolExecutor
from datetime import date, datetime, timedelta, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import indice as I

AQUI = Path(__file__).resolve().parent
MAX_BYTES, MAX_APPS, MAX_PROY = 4_000_000, 20_000, 3000
LOTE, PAG_RELEASES, PAG_ASSETS, MAX_PAGINAS = 10, 30, 50, 10  # proyectos por consulta; releases y assets por página; páginas extra por proyecto
DIAS, MAX_COMPROBAR, CONC, ESPERA, MAX_SEG = 40, 3000, 4, 0.15, 480
MAX_RESP = 30_000_000
CAMPOS_GH = ("d", "dv", "d30", "e", "u", "arch", "proy", "matriz", "matrizUrl")
FECHA = re.compile(r"\d{4}-\d\d-\d\d")
VERSION = re.compile(r"\d+(\.\d+){0,3}")
GH_URL = re.compile(r"https://(?:www\.)?github\.com/([A-Za-z0-9][A-Za-z0-9-]{0,38})/([A-Za-z0-9._-]{1,100})(?:[/?#]|$)")


class Limite(I.Fallo):
    """GitHub dice que se ha pasado el límite. «espera»: los segundos que pide, si los dice."""
    espera = 0


PACIENCIA = [720]  # segundos que se puede esperar en total, en toda la pasada, a que GitHub levante el límite


def pausa(s):
    time.sleep(s if os.environ.get("INDICE_LENTO", "1") == "1" else 0)


def espera_de(cab):
    """Lo que GitHub pide esperar (Retry-After, o la hora a la que se repone el cupo si está a cero)."""
    try:
        if cab.get("Retry-After"):
            return max(1, int(cab["Retry-After"]))
        if cab.get("X-RateLimit-Remaining") == "0":
            return max(1, int(cab["X-RateLimit-Reset"]) - int(time.time()) + 2)
    except (TypeError, ValueError):
        pass
    return 0


def hoy():
    return datetime.now(timezone.utc).date()


# ---------- validación de lo ajeno ----------
def es_fecha(v):
    try:
        return isinstance(v, str) and bool(FECHA.fullmatch(v)) and bool(datetime.strptime(v, "%Y-%m-%d"))
    except ValueError:
        return False


def fecha_de(v):
    return v[:10] if isinstance(v, str) and es_fecha(v[:10]) else ""


def url_https(v, tope=1000):
    if not isinstance(v, str) or not v.startswith("https://") or len(v) > tope or re.search(r"[\x00-\x20\x7f]", v):
        return ""
    try:
        return v if urllib.parse.urlsplit(v).hostname else ""
    except ValueError:
        return ""


def proy_de(url):
    m = GH_URL.match(url or "")
    p = f"{m[1]}/{re.sub(r'[.]git$', '', m[2])}" if m else ""
    return p if I.PROYECTO.fullmatch(p) else ""


def entero(v):
    return v if type(v) is int and 0 <= v < 10 ** 12 else None


def valida_datos(d):
    """datos.json tal como lo lee Bazar TV: solo esta forma, con topes."""
    if not isinstance(d, dict) or d.get("v") != 1 or not isinstance(d.get("fecha"), str) or not re.fullmatch(r"\d{4}-\d\d-\d\dT[\d:]{8}Z", d["fecha"]):
        raise I.Fallo("datos.json con forma inesperada")
    if set(d) - {"v", "fecha", "apps", "forks", "rotos"} or not isinstance(d.get("apps"), dict) or len(d["apps"]) > MAX_APPS:
        raise I.Fallo("datos.json con forma inesperada")
    for k, a in d["apps"].items():
        if not I.ID.fullmatch(k) or not isinstance(a, dict) or set(a) - set(CAMPOS_GH) - {"forks"}:
            raise I.Fallo(f"datos.json: app no válida {str(k)[:40]}")
        ok = (all(entero(a[c]) is not None for c in ("d", "d30", "e") if c in a)
              and ("dv" not in a or (isinstance(a["dv"], dict) and len(a["dv"]) <= 60 and all(isinstance(v, str) and VERSION.fullmatch(v) and entero(n) is not None for v, n in a["dv"].items())))
              and ("u" not in a or es_fecha(a["u"])) and a.get("arch", True) is True
              and ("proy" not in a or (isinstance(a["proy"], str) and I.PROYECTO.fullmatch(a["proy"])))
              and ("matriz" not in a or (isinstance(a["matriz"], str) and I.ID.fullmatch(a["matriz"])))
              and ("matrizUrl" not in a or bool(proy_de(url_https(a["matrizUrl"], 300))))
              and ("forks" not in a or (isinstance(a["forks"], list) and len(a["forks"]) <= 300 and all(isinstance(i, str) and I.ID.fullmatch(i) for i in a["forks"]))))
        if not ok:
            raise I.Fallo(f"datos.json: valores no válidos en {k}")
    f = d.get("forks", {})
    if not isinstance(f, dict) or len(f) > MAX_APPS or any(not isinstance(a, str) or not isinstance(b, str) or not I.PROYECTO.fullmatch(a) or not I.PROYECTO.fullmatch(b) for a, b in f.items()):
        raise I.Fallo("datos.json: mapa de forks no válido")
    r = d.get("rotos", [])
    if not isinstance(r, list) or len(r) > MAX_APPS or any(not url_https(u, 2000) for u in r):
        raise I.Fallo("datos.json: lista de rotos no válida")
    return d


def valida_historial(h):
    if not isinstance(h, dict) or h.get("v") != 1 or set(h) - {"v", "f", "rotos_previos"} or not isinstance(h.get("f", {}), dict) or len(h.get("f", {})) > MAX_APPS:
        raise I.Fallo("historial.json con forma inesperada")
    for k, fotos in h.get("f", {}).items():
        if not I.ID.fullmatch(k) or not isinstance(fotos, dict) or len(fotos) > DIAS + 5 or any(not es_fecha(f) or entero(n) is None for f, n in fotos.items()):
            raise I.Fallo("historial.json: fotos no válidas")
    r = h.get("rotos_previos", [])
    if not isinstance(r, list) or len(r) > MAX_APPS or any(not url_https(u, 2000) for u in r):
        raise I.Fallo("historial.json: rotos no válidos")
    return h


def lee_valido(f, valida, defecto):
    try:
        return valida(json.loads(Path(f).read_text()))
    except (OSError, ValueError, RecursionError, I.Fallo):
        return defecto


# ---------- lista de repositorios (fuente/servicio/repos.js) y catálogo ----------
def ruta_repos():
    for c in (os.environ.get("INDICE_REPOS_JS"), AQUI.parent / "fuente/servicio/repos.js", AQUI.parent.parent / "fuente/servicio/repos.js"):
        if c and Path(c).is_file():
            return Path(c)
    raise I.Fallo("no se encuentra fuente/servicio/repos.js")


def lista_repos(f=None):
    t, vars_ = Path(f or ruta_repos()).read_text(), {}
    lit = r"(?:'[^'\n]*'|[A-Za-z_]\w*)"
    expr = rf"{lit}(?:\s*\+\s*{lit})*"
    valor = lambda e: "".join(m[1:-1] if m[0] == "'" else vars_[m] for m in re.findall(lit, e))
    for linea in re.findall(r"^const\s+(.+?);\s*$", t, re.M | re.S):
        for nombre, e in re.findall(rf"(\w+)\s*=\s*({expr})", linea):
            try:
                vars_[nombre] = valor(e)
            except KeyError:
                pass
    urls = []
    for e in re.findall(rf"\[\s*'[^'\n]*'\s*,\s*({expr})\s*\]", t):
        try:
            u = url_https(valor(e))
        except KeyError:
            continue
        if u and not u.endswith('/') and u not in urls:  # la dirección propia depende del canal y no se lee aquí
            urls.append(u)
    return urls


def descarga(u):
    return I.pide(u, tope=MAX_RESP)


def paquetes_de(d):
    """Lo que interesa de un apps.json ajeno: lista de {id, ver, ipk, src}. Todo validado; lo raro se salta."""
    sal = []
    if not isinstance(d, dict) or not isinstance(d.get("packages"), list):
        return sal
    for p in d["packages"][:5000]:
        if not isinstance(p, dict):
            continue
        m = p["manifest"] if isinstance(p.get("manifest"), dict) else {}
        i = p.get("id", m.get("id"))
        if not isinstance(i, str) or not I.ID.fullmatch(i):
            continue
        v = m.get("version", p.get("version"))
        sal.append({"id": i, "ver": v if isinstance(v, str) and VERSION.fullmatch(v) else "",
                    "ipk": url_https(m.get("ipkUrl", p.get("ipkUrl"))), "src": url_https(m.get("sourceUrl", p.get("sourceUrl")))})
    return sal


def clave(nombre, *quitar):
    """Nombre de un IPK sin versión ni etiqueta, para reconocer el mismo paquete entre lanzamientos."""
    n = re.sub(r"\.ipk$", "", urllib.parse.unquote(str(nombre)).lower())
    for q in quitar:
        q = str(q or "").lower().lstrip("v")
        if q:
            n = re.sub(rf"(?<![0-9])v?{re.escape(q)}(?![0-9])", "", n)
    n = re.sub(r"(?<![0-9])v?\d+(?:\.\d+)+(?![0-9])", "", n)
    n = re.sub(r"[^a-z0-9]+", "-", n).strip("-")
    return "" if re.fullmatch(r"[0-9a-f]{24,}", n) else n  # un IPK con nombre de huella no dice de qué app es


def clave_url(ipk, ver):
    try:
        ruta = urllib.parse.urlsplit(ipk).path
    except ValueError:
        return ""
    m = re.search(r"/releases/download/([^/]+)/", ruta)
    return clave(ruta.rsplit("/", 1)[-1], ver, m[1] if m else "")


def catalogo(carpeta):
    """-> (apps {id en minúsculas: {id, orig:[{proy, ipk, ver, src, clave}]}}, ¿falló algún repositorio?)"""
    urls = lista_repos()
    def uno(u):
        try:
            return paquetes_de(json.loads(descarga(u)))
        except (Exception, RecursionError):
            return None
    with ThreadPoolExecutor(6) as ex:
        listas = list(ex.map(uno, urls))
    propio = Path(carpeta) / "apps.json"  # el índice propio, último: es el nivel «comunidad»
    try:
        listas.append(paquetes_de(json.loads(propio.read_text())) if propio.exists() else [])
    except (OSError, ValueError, RecursionError):
        listas.append(None)
    apps, fallo = {}, any(l is None for l in listas)
    for l in listas:
        for p in l or []:
            if not p["ipk"] and not proy_de(p["src"]):
                continue
            a = apps.setdefault(p["id"].lower(), {"id": p["id"], "orig": []})
            o = {"proy": "", "ipk": p["ipk"], "ver": p["ver"], "src": p["src"], "clave": clave_url(p["ipk"], p["ver"]) if p["ipk"] else ""}
            o["proy"] = proyecto_de(o)
            if not o["ipk"] and not o["proy"]:
                continue
            if (o["proy"], o["ipk"]) not in {(x["proy"], x["ipk"]) for x in a["orig"]} and len(a["orig"]) < 30:
                a["orig"].append(o)
            if len(apps) >= MAX_APPS:
                return apps, True
    quita_alojamientos(apps)
    return apps, fallo


def proyecto_de(o):
    """Proyecto de GitHub de donde sale una app. Un IPK alojado en un repositorio (raw, blob) no dice quién lo hizo:
    solo cuenta lo que dice sourceUrl o las releases de GitHub."""
    ipk = proy_de(o["ipk"])
    if ipk and "/releases/download/" in o["ipk"]:
        return ipk
    return proy_de(o["src"]) or ipk


def quita_alojamientos(apps):
    """Si el proyecto solo se conoce porque aloja el IPK (ni releases ni un sourceUrl distinto) y es un repositorio-almacén
    (aloja varias apps, o las guarda en carpetas apps/ o con el id de la app; a menudo es un fork), no se fía: ni proyecto,
    ni fork, ni estrellas."""
    solo = lambda o, a: o["proy"] and proy_de(o["ipk"]) == o["proy"] and "/releases/download/" not in o["ipk"]
    aloja = {}
    for a in apps.values():
        for o in a["orig"]:
            if solo(o, a):
                aloja.setdefault(o["proy"].lower(), set()).add(a["id"].lower())
    for a in apps.values():
        for o in a["orig"]:
            if solo(o, a) and (len(aloja[o["proy"].lower()]) > 1 or "/apps/" in o["ipk"].lower() or "/" + a["id"].lower() + "/" in o["ipk"].lower()):
                o["proy"] = ""


# ---------- GitHub por GraphQL ----------
def transporte(consulta):
    cuerpo = json.dumps({"query": consulta}).encode()
    if os.environ.get("GH_TOKEN"):
        r = urllib.request.Request("https://api.github.com/graphql", data=cuerpo, headers={
            "Authorization": "Bearer " + os.environ["GH_TOKEN"], "Content-Type": "application/json", "User-Agent": "bazar-tv-index"})
        try:
            with urllib.request.urlopen(r, timeout=90) as x:
                b = x.read(MAX_RESP + 1)
        except urllib.error.HTTPError as e:
            f = (Limite if e.code in (403, 429) else I.Fallo)(f"GitHub HTTP {e.code}")
            f.espera = espera_de(e.headers)
            raise f
        except (urllib.error.URLError, OSError) as e:
            raise I.Fallo("GitHub: " + type(e).__name__)
    elif os.environ.get("INDICE_GH") == "1":
        try:
            p = subprocess.run(["gh", "api", "graphql", "--input", "-"], input=cuerpo, capture_output=True, timeout=180)
        except (OSError, subprocess.TimeoutExpired) as e:
            raise I.Fallo("gh: " + type(e).__name__)
        b = p.stdout
        if p.returncode and not b:
            raise (Limite if b"rate limit" in p.stderr.lower() else I.Fallo)("gh api graphql ha fallado")
    else:
        raise I.Fallo("hace falta GH_TOKEN o INDICE_GH=1")
    if len(b) > MAX_RESP:
        raise I.Fallo("respuesta demasiado grande")
    try:
        return json.loads(b)
    except (ValueError, RecursionError):
        raise I.Fallo("GitHub no devolvió JSON")


def ejecuta(consulta):
    """Datos de una consulta. Un fallo pasajero se repite una vez; el límite de peticiones se espera mientras quede paciencia."""
    fallos = limites = 0
    while True:
        try:
            r = transporte(consulta)
            break
        except Limite as e:
            s = e.espera or 60 * 2 ** limites  # sin indicación, GitHub pide al menos un minuto y doblar
            limites += 1
            if limites > 3 or s > PACIENCIA[0]:
                raise
            PACIENCIA[0] -= s
            print(f"AVISO: GitHub pide ir más despacio; se espera {s} s")
            pausa(s)
        except I.Fallo:
            fallos += 1
            if fallos > 1:
                raise
            pausa(1)
    if not isinstance(r, dict):
        raise I.Fallo("respuesta inesperada")
    for e in r.get("errors") if isinstance(r.get("errors"), list) else []:
        if isinstance(e, dict) and ("RATE_LIMIT" in str(e.get("type")).upper() or "rate limit" in str(e.get("message", "")).lower()):
            raise Limite("límite de GitHub")
    if not isinstance(r.get("data"), dict):
        raise I.Fallo("respuesta sin datos")
    return r["data"]


def pieza(alias, proy, cursor="", padres=True):
    o, n = proy.split("/")
    cur = f', after: {json.dumps(cursor)}' if cursor else ""
    return (f'{alias}: repository(owner: {json.dumps(o)}, name: {json.dumps(n)}) {{ nameWithOwner isFork isArchived pushedAt stargazerCount '
            "parent { nameWithOwner isFork parent { nameWithOwner isFork parent { nameWithOwner isFork } } } "
            f"releases(first: {PAG_RELEASES}{cur}, orderBy: {{field: CREATED_AT, direction: DESC}}) {{ pageInfo {{ hasNextPage endCursor }} "
            f"nodes {{ tagName publishedAt isDraft releaseAssets(first: {PAG_ASSETS}) {{ pageInfo {{ hasNextPage }} nodes {{ name downloadCount downloadUrl }} }} }} }} }}")


def nodo(n):
    """Un proyecto de GitHub ya validado, o None si no se puede fiar."""
    if not isinstance(n, dict) or not I.PROYECTO.fullmatch(str(n.get("nameWithOwner", ""))):
        return None
    cadena, p, abierta = [], n.get("parent"), False
    ultimo = n
    while isinstance(p, dict) and I.PROYECTO.fullmatch(str(p.get("nameWithOwner", ""))) and len(cadena) < 4:
        cadena.append(p["nameWithOwner"])
        ultimo, p = p, p.get("parent")
    abierta = ultimo.get("isFork") is True and "parent" not in ultimo and bool(cadena)
    rel = n.get("releases") if isinstance(n.get("releases"), dict) else {}
    info = rel.get("pageInfo") if isinstance(rel.get("pageInfo"), dict) else {}
    cursor = info.get("endCursor") if isinstance(info.get("endCursor"), str) and re.fullmatch(r"[A-Za-z0-9=+/_-]{1,200}", info["endCursor"]) else ""
    return {"nwo": n["nameWithOwner"], "fork": n.get("isFork") is True, "arch": n.get("isArchived") is True, "pushed": fecha_de(n.get("pushedAt")),
            "stars": entero(n.get("stargazerCount")), "cadena": cadena, "abierta": abierta, "releases": [], "mas": info.get("hasNextPage") is True, "cursor": cursor,
            "completo": True, "_rel": rel}


def suma_releases(d, rel):
    for r in rel.get("nodes") if isinstance(rel.get("nodes"), list) else []:
        if not isinstance(r, dict) or r.get("isDraft") is True:
            continue
        a = r.get("releaseAssets") if isinstance(r.get("releaseAssets"), dict) else {}
        if (a.get("pageInfo") or {}).get("hasNextPage") is True:
            d["completo"] = False  # un lanzamiento con más IPK de los que se leyeron: la suma no sería fiable
        assets = []
        for x in a.get("nodes") if isinstance(a.get("nodes"), list) else []:
            if isinstance(x, dict) and isinstance(x.get("name"), str) and x["name"].lower().endswith(".ipk") and len(x["name"]) < 300 and entero(x.get("downloadCount")) is not None:
                assets.append({"name": x["name"], "n": x["downloadCount"]})
        d["releases"].append({"tag": r["tagName"] if isinstance(r.get("tagName"), str) and len(r["tagName"]) < 100 else "", "pub": fecha_de(r.get("publishedAt")), "assets": assets})


def lee_github(proyectos):
    """-> (info {proyecto canónico en minúsculas: datos}, canon {pedido en minúsculas: canónico}, fallidos {pedidos sin datos nuevos})"""
    info, canon, fallidos, pend = {}, {}, set(), list({p.lower(): p for p in proyectos}.values())  # en el orden en que se piden
    por_alias = {}

    def lote(nombres, cursores=None):
        alias = {f"p{i}": n for i, n in enumerate(nombres)}
        datos = ejecuta("query { " + " ".join(pieza(a, n, (cursores or {}).get(n, "")) for a, n in alias.items()) + " }")
        return {n: datos.get(a) for a, n in alias.items()}

    parar = False
    for i in range(0, len(pend), LOTE):
        nombres = pend[i:i + LOTE]
        if parar:
            fallidos |= {n.lower() for n in nombres}
            continue
        if i:
            pausa(max(1, tardo))  # GitHub corta las ráfagas aunque quede cupo: se descansa lo mismo que tardó en responder
        t = time.monotonic()
        try:
            res = lote(nombres)
        except Limite as e:
            print("AVISO: límite de GitHub, se conservan los datos anteriores del resto:", e)
            parar = True
            fallidos |= {n.lower() for n in nombres}
            continue
        except Exception as e:
            print("AVISO: lote sin datos:", type(e).__name__, e)
            fallidos |= {n.lower() for n in nombres}
            continue
        finally:
            tardo = min(10, time.monotonic() - t)
        for n, x in res.items():
            d = nodo(x)
            if not d:
                fallidos.add(n.lower())  # borrado, privado o respuesta rara
                continue
            canon[n.lower()] = d["nwo"].lower()
            suma_releases(d, d.pop("_rel"))
            info.setdefault(d["nwo"].lower(), d)
            por_alias[d["nwo"].lower()] = d["nwo"]
    # más lanzamientos
    for _ in range(MAX_PAGINAS):
        mas = [d for d in info.values() if d["mas"] and d["cursor"] and not parar]
        if not mas:
            break
        for i in range(0, len(mas), LOTE):
            grupo = mas[i:i + LOTE]
            try:
                res = lote([d["nwo"] for d in grupo], {d["nwo"]: d["cursor"] for d in grupo})
            except Exception as e:
                parar = parar or isinstance(e, Limite)
                for d in grupo:
                    d["mas"], d["completo"] = False, False
                continue
            for d in grupo:
                x = nodo(res.get(d["nwo"]))
                if not x:
                    d["mas"], d["completo"] = False, False
                    continue
                d["mas"], d["cursor"] = x["mas"], x["cursor"]
                d["completo"] = d["completo"] and x["completo"]
                suma_releases(d, x.pop("_rel"))
                d["completo"] = d["completo"] and x["completo"]
    for d in info.values():
        if d["mas"]:
            d["completo"] = False
    # cadena de padres más larga que lo pedido
    for _ in range(3):
        abiertos = [d for d in info.values() if d["abierta"]]
        if not abiertos or parar:
            break
        for i in range(0, len(abiertos), LOTE):
            grupo = abiertos[i:i + LOTE]
            try:
                res = lote([d["cadena"][-1] for d in grupo])
            except Exception as e:
                parar = parar or isinstance(e, Limite)
                for d in grupo:
                    d["abierta"] = False
                continue
            for d in grupo:
                x = nodo(res.get(d["cadena"][-1]))
                d["abierta"] = False
                if x:
                    d["cadena"] += [p for p in x["cadena"] if p not in d["cadena"]]
                    d["abierta"] = x["abierta"] and len(d["cadena"]) < 12
    for d in info.values():
        d["abierta"] = False
    return info, canon, fallidos


# ---------- atribución de descargas ----------
def relacionada(a, b):
    return len(a) >= 3 and len(b) >= 3 and (a == b or a.startswith(b) or b.startswith(a))


def version_de(tag, nombre):
    t = re.sub(r"^[vV]", "", tag or "")
    if VERSION.fullmatch(t):
        return t
    m = re.search(r"(?<![0-9])\d+(?:\.\d+)+(?![0-9])", nombre)
    return m[0] if m and VERSION.fullmatch(m[0]) else ""


def atribuye(reclamos, releases):
    """reclamos {id: {claves}} de un proyecto; releases ya validados -> {id: (d, {versión: n})} solo de lo atribuible con seguridad."""
    por_id = {i: {"d": 0, "dv": {}, "visto": False} for i in reclamos}
    claves = {}
    for r in releases:
        for a in r["assets"]:
            claves.setdefault(clave(a["name"], r["tag"]), []).append((r, a))
    unica = len(reclamos) == 1  # una sola app en el proyecto: todos sus .ipk son suyos, salvo los de otro id com.x.y
    ajeno = lambda n: (m := re.match(r"([a-z][a-z0-9-]*(?:\.[a-z0-9-]+){2,})(?:_|\.ipk$)", n.lower())) and m[1] not in {i.lower() for i in reclamos}
    for k, lista in claves.items():
        exactos = {i for i, ks in reclamos.items() if k in ks}
        dueños = exactos or {i for i, ks in reclamos.items() if any(relacionada(k, x) for x in ks)}
        if not dueños and unica and not any(ajeno(a["name"]) for _, a in lista):
            dueños = set(reclamos)  # variantes o IPK renombrado
        if len(dueños) != 1:
            continue  # de nadie, o de varios: no se reparte a ojo
        i = next(iter(dueños))
        for r, a in lista:
            por_id[i]["d"] += a["n"]
            por_id[i]["visto"] = True
            v = version_de(r["tag"], a["name"])
            if v and (v in por_id[i]["dv"] or len(por_id[i]["dv"]) < 25):
                por_id[i]["dv"][v] = por_id[i]["dv"].get(v, 0) + a["n"]
    return {i: (x["d"], x["dv"]) for i, x in por_id.items() if x["visto"]}


# ---------- montaje ----------
def destino(d, en_cat, canon):
    """La original de un fork: el antepasado más cercano que esté en el catálogo; si ninguno, el padre directo."""
    return next((p for p in d["cadena"] if p.lower() in en_cat or canon.get(p.lower()) in en_cat), d["cadena"][0])


def monta(apps, info, canon, fallidos, previos):
    """-> (entradas {id: dict}, mapa de forks, ids con descargas completas y recién leídas)"""
    en_cat = {}  # proyecto canónico -> ids (spelling) que salen de él
    reclamos = {}
    for a in apps.values():
        for o in a["orig"]:
            c = canon.get(o["proy"].lower()) if o["proy"] else None
            if c:
                en_cat.setdefault(c, {}).setdefault(a["id"], set())
                for k in (o["clave"], clave(a["id"])):  # el nombre del IPK y el propio id de la app
                    if k:
                        reclamos.setdefault(c, {}).setdefault(a["id"], set()).add(k)
                        en_cat[c][a["id"]].add(k)
    atrib = {c: atribuye({i: reclamos.get(c, {}).get(i, set()) for i in ids}, info[c]["releases"]) for c, ids in en_cat.items() if c in info and info[c]["completo"]}
    entradas, frescas, mapa = {}, set(), {}
    for c in en_cat:  # mapa de forks de TODOS los orígenes del catálogo, también los que repiten el id de otra app
        if c in info and info[c]["fork"] and info[c]["cadena"]:
            mapa[c] = destino(info[c], en_cat, canon).lower()
    for a in apps.values():
        i = a["id"]
        prim = next((o["proy"] for o in a["orig"] if o["proy"]), "")
        prev = previos.get(i) if isinstance(previos.get(i), dict) else {}
        e = {}
        if not prim:
            entradas[i] = e
            continue
        c = canon.get(prim.lower())
        d = info.get(c) if c else None
        if not d:  # sin datos nuevos de este proyecto: se conserva lo que había
            if prev.get("proy", "").lower() == prim.lower():
                e = {k: prev[k] for k in CAMPOS_GH if k in prev}
            entradas[i] = e
            continue
        if c in atrib and i in atrib[c]:
            e["d"], dv = atrib[c][i]
            if dv:
                e["dv"] = dv
            frescas.add(i)
        elif prev.get("proy", "").lower() == d["nwo"].lower():
            e.update({k: prev[k] for k in ("d", "dv", "d30") if k in prev})  # lectura incompleta o no atribuible: lo anterior sigue valiendo
        if d["stars"] is not None:
            e["e"] = d["stars"]
        ultima = max([d["pushed"]] + [r["pub"] for r in d["releases"]])
        if ultima:
            e["u"] = ultima
        if d["arch"]:
            e["arch"] = True
        e["proy"] = d["nwo"]
        if d["fork"] and d["cadena"]:
            # el antepasado más cercano que esté en el catálogo; si ninguno, el padre directo
            dest = destino(d, en_cat, canon)
            dest_c = canon.get(dest.lower(), dest.lower())
            e["matrizUrl"] = "https://github.com/" + dest
            ids = en_cat.get(dest_c, {})
            if ids and i not in ids:
                ok = [x for x, ks in ids.items() if ks & reclamos.get(c, {}).get(i, set())] or (list(ids) if len(ids) == 1 else [])
                if len(ok) == 1:
                    e["matriz"] = ok[0]
        entradas[i] = e
    for i, e in entradas.items():  # forks: apps del catálogo cuya matriz es esta
        for h, f in entradas.items():
            if f.get("matriz") == i:
                e.setdefault("forks", []).append(h)
        if "forks" in e:
            e["forks"] = sorted(e["forks"])[:300]
    return entradas, mapa, frescas


def historial(hist, entradas, frescas, dia):
    f = {i: dict(v) for i, v in hist.get("f", {}).items() if i in entradas}
    for i in frescas:
        f.setdefault(i, {})[dia.isoformat()] = entradas[i]["d"]
    corte = (dia - timedelta(days=DIAS)).isoformat()
    for i in list(f):
        f[i] = {k: v for k, v in f[i].items() if k >= corte}
        if not f[i]:
            del f[i]
    return f


def d30(fotos, actual, dia):
    mejor = None
    for k, v in fotos.items():
        edad = (dia - date.fromisoformat(k)).days
        if 28 <= edad <= DIAS and (mejor is None or abs(edad - 30) < abs(mejor[0] - 30)):
            mejor = (edad, v)
    if mejor and actual >= mejor[1]:
        return round((actual - mejor[1]) * 30 / mejor[0])
    return None


# ---------- IPK rotos ----------
def publico(url):
    """Solo https a direcciones de Internet: lo que traen los catálogos no puede hacer llamar a la red de casa."""
    u = urllib.parse.urlsplit(url)
    if u.scheme != "https" or not u.hostname or u.username or u.password:
        return False
    try:
        return all(ipaddress.ip_address(x[4][0]).is_global for x in socket.getaddrinfo(u.hostname, u.port or 443, type=socket.SOCK_STREAM))
    except (OSError, ValueError):
        return False


class _Redir(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        if not publico(urllib.parse.urljoin(req.full_url, newurl)):
            raise urllib.error.URLError("redirección a un sitio no permitido")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def sonda(url):
    """Código HTTP de un IPK (HEAD y, si no sirve, GET de un byte), o None si no se pudo saber."""
    if not publico(url):
        return None
    op, cab = urllib.request.build_opener(_Redir), {"User-Agent": "bazar-tv-index"}
    ultimo = None
    for metodo, extra in (("HEAD", {}), ("GET", {"Range": "bytes=0-0"})):
        try:
            with op.open(urllib.request.Request(url, method=metodo, headers={**cab, **extra}), timeout=20) as r:
                return r.status
        except urllib.error.HTTPError as e:
            ultimo = e.code  # una URL firmada rechaza HEAD y un 404 se confirma con GET
        except (urllib.error.URLError, OSError, ValueError):
            return None
    return ultimo


def comprueba(urls, previos):
    """-> (rotos confirmados, nuevos sospechosos). Solo 404/410 en dos pasadas seguidas; cualquier otra respuesta borra la sospecha."""
    previos, urls = set(previos), sorted(set(urls))
    orden = sorted(urls, key=lambda u: (u not in previos, u))[:MAX_COMPROBAR]
    fin = time.monotonic() + MAX_SEG

    def uno(u):
        if time.monotonic() > fin:
            return u, "salta"
        time.sleep(ESPERA)
        try:
            return u, sonda(u)
        except Exception:
            return u, None
    with ThreadPoolExecutor(CONC) as ex:
        res = list(ex.map(uno, orden))
    rotos, nuevos, vistas = set(), set(), {u for u, _ in res}
    for u, c in res:
        if c in (404, 410):
            nuevos.add(u)
            if u in previos:
                rotos.add(u)
        elif c == "salta" and u in previos:
            nuevos.add(u)
    nuevos |= {u for u in urls if u in previos and u not in vistas}
    return sorted(rotos), sorted(nuevos)


# ---------- orden principal ----------
def cuenta_tele(carpeta):
    """Las apps que enseña la tienda, contadas con su propio código (contar.js, en Node). None si no se puede."""
    try:
        r = subprocess.run(["node", str(AQUI / "contar.js"), str(carpeta)], capture_output=True, text=True, timeout=600, env={k: v for k, v in os.environ.items() if k != "GH_TOKEN"})
        sys.stderr.write(r.stderr)
        d = json.loads(r.stdout)
        return d if r.returncode == 0 and all(isinstance(d.get(k), int) for k in ("n", "fallos")) and d["n"] > 0 else None
    except (OSError, ValueError, subprocess.SubprocessError):
        return None


def contador(cuenta, previo=None):
    """La insignia del README (shields.io). Sin cifra, o si falló algún catálogo y se hunde más de un 5 %, se queda la de la última vez. -> None si no hay ninguna."""
    antes = int(previo["message"].replace(",", "")) if previo else 0
    n = cuenta["n"] if cuenta else 0
    if not n or (cuenta["fallos"] and n < antes * 0.95):
        n = antes
    return {"schemaVersion": 1, "label": "Apps", "message": f"{n:,}", "color": "2ea44f"} if n else None


def valida_contador(c):
    if (not isinstance(c, dict) or set(c) != {"schemaVersion", "label", "message", "color"} or c["schemaVersion"] != 1 or c["label"] != "Apps"
            or c["color"] != "2ea44f" or not isinstance(c["message"], str) or not re.fullmatch(r"\d{1,3}(,\d{3})?", c["message"])):
        raise I.Fallo("contador.json no válido")
    return c


def escribe(f, d):
    t = json.dumps(d, ensure_ascii=False, separators=(",", ":"), sort_keys=True) + "\n"
    if len(t.encode()) > MAX_BYTES:
        raise I.Fallo("el archivo pasa de 4 MB")
    tmp = Path(str(f) + ".tmp")
    tmp.write_text(t)
    tmp.replace(f)


def generar(carpeta):
    carpeta = Path(carpeta)
    carpeta.mkdir(parents=True, exist_ok=True)
    dia = hoy()
    prev = lee_valido(carpeta / "datos.json", valida_datos, {})
    hist = lee_valido(carpeta / "historial.json", valida_historial, {"v": 1})
    apps, fallo_cat = catalogo(carpeta)
    if not apps:
        raise I.Fallo("no se ha podido leer ningún catálogo: no se toca lo publicado")
    proyectos = sorted({o["proy"] for a in apps.values() for o in a["orig"] if o["proy"]}, key=str.lower)[:MAX_PROY]
    # Primero los que aún no tienen datos y el resto al azar: si GitHub corta, no se quedan sin leer siempre los mismos
    vistos = {e["proy"].lower() for e in prev.get("apps", {}).values() if e.get("proy")}
    random.shuffle(proyectos)
    proyectos.sort(key=lambda p: p.lower() in vistos)
    info, canon, fallidos = lee_github(proyectos)
    entradas, mapa, frescas = monta(apps, info, canon, fallidos, prev.get("apps", {}))
    if fallo_cat:  # un catálogo no respondió: sus apps no desaparecen de golpe
        for i, e in prev.get("apps", {}).items():
            if i.lower() not in apps:
                entradas[i] = {k: e[k] for k in CAMPOS_GH if k in e}
    fotos = historial(hist, entradas, frescas, dia)
    for i, e in entradas.items():
        if i in frescas and (v := d30(fotos.get(i, {}), e["d"], dia)) is not None:
            e["d30"] = v
    for p, d in {p.lower(): d for p, d in prev.get("forks", {}).items()}.items():  # forks de proyectos que no se pudieron leer hoy
        if p in fallidos and p not in mapa:
            mapa[p] = d
    urls = {o["ipk"] for a in apps.values() for o in a["orig"] if o["ipk"]}
    rotos, sospechosos = comprueba(urls, hist.get("rotos_previos", []))
    salida = {"v": 1, "fecha": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
              "apps": {i: e for i, e in sorted(entradas.items()) if e}, "forks": dict(sorted(mapa.items())), "rotos": rotos}
    valida_datos(salida)
    nh = {"v": 1, "f": fotos, "rotos_previos": sospechosos}
    valida_historial(nh)
    escribe(carpeta / "datos.json", salida)
    escribe(carpeta / "historial.json", nh)
    insignia = contador(cuenta_tele(carpeta), lee_valido(carpeta / "contador.json", valida_contador, None))
    if insignia:
        escribe(carpeta / "contador.json", valida_contador(insignia))
    print(f"en la tienda: {insignia['message'] if insignia else '?'} · datos.json: {len(salida['apps'])} apps de {len(apps)} · proyectos sin datos nuevos: {len(fallidos)} · forks: {len(mapa)} · rotos: {len(rotos)} (sospechosos {len(sospechosos)})")


if __name__ == "__main__":
    if len(sys.argv) != 3 or sys.argv[1] != "generar":
        sys.exit(__doc__)
    try:
        generar(sys.argv[2])
    except I.Fallo as e:
        sys.exit(f"ERROR: {e}")

#!/usr/bin/env python3
"""Índice de Bazar TV: apps que publican su IPK en GitHub pero no tienen repositorio de webOS Homebrew.

  indice.py candidatos [carpeta] busca proyectos nuevos (con la etiqueta y otras búsquedas) y abre una incidencia por cada uno (no publica nada)
  indice.py resolver <número>   aplica la decisión de una incidencia: «approved» (+ «cat:<clave>») o «rejected»
  datos.py generar <carpeta>    (programa aparte) descargas, estrellas, forks e IPK rotos: datos.json e historial.json
  indice.py construir <carpeta> genera apps.json y los iconos con la última versión de cada app aprobada
  indice.py aplicar <carpeta>   (trabajo con permisos de escritura) valida lo que dejó el trabajo de lectura y lo copia a indice/
  indice.py cola <carpeta>      (idem) hace lo que el trabajo de lectura dejó pedido en las incidencias

El trabajo que lee archivos ajenos no escribe nada: con INDICE_COLA apunta a un archivo, las escrituras en GitHub se anotan
ahí en vez de hacerse, y solo `aplicar` y `cola` (que no leen nada ajeno) las ejecutan, tras comprobarlas.

Una app solo entra con la aprobación de quien mantiene el proyecto. Después se actualiza sola mientras no cambien
ni el proyecto de GitHub (por su número interno, no por el nombre) ni el identificador de la app.
Necesita GH_TOKEN y GITHUB_REPOSITORY en el entorno. Las decisiones llegan como etiquetas de la incidencia (las pone el bot del NAS o
una persona): «approved» con «cat:<categoría>» (la de categoría, antes), o «rejected». La <carpeta> es la rama «index».
"""
import hashlib, io, json, os, re, sys, tarfile, urllib.error, urllib.parse, urllib.request
from datetime import datetime, timedelta, timezone
from pathlib import Path

AQUI = Path(__file__).resolve().parent
APPS, RECHAZADOS = AQUI / "apps.json", AQUI / "rechazados.json"
ETIQUETA = "bazar-tv-app"
ROBOT = "github-actions[bot]"
MAX_IPK = 300_000_000
MAX_PROBADOS = 40  # proyectos que se miran por pasada: cada uno puede costar un IPK de 300 MB y el trabajo se corta a los 30 minutos
REINTENTO_DIAS = 3  # un proyecto que falló no vuelve a probarse antes, para que los rotos no tapen a los demás
# Repositorios que ya trae la tienda y donde un id repetido sería un problema (más, en INDICE_REPOS separados por espacios)
REPOS_INCLUIDOS = ("https://repo.webosbrew.org/api/apps.json", "https://repo.webosbrew.org/api/non-free/apps.json")
ID = re.compile(r"[a-z0-9][a-z0-9.+-]{1,127}", re.I)
PROYECTO = re.compile(r"[A-Za-z0-9][A-Za-z0-9-]{0,38}/[A-Za-z0-9._-]{1,100}")
FUERA = "no-bazar-tv"  # con esta etiqueta en su proyecto, un autor queda fuera sin pedírselo a nadie
CATEGORIAS = {"streaming": ("Streaming", "Streaming"), "multimedia": ("Multimedia", "Media"), "homemedia": ("Servidor", "Home server"),
              "game": ("Juegos", "Games"), "launcher": ("Lanzadores", "Launchers"), "utility": ("Herramientas", "Tools"),
              "system": ("Sistema", "System"), "amblight": ("Luces", "Ambient light"), "screensaver": ("Salvapantallas", "Screensavers")}


class Fallo(Exception):
    pass


def pide(url, datos=None, metodo=None, tope=20_000_000):
    api = url.startswith("/")
    if api and (metodo or ("POST" if datos is not None else "GET")) != "GET" and os.environ.get("INDICE_COLA"):
        with open(os.environ["INDICE_COLA"], "a") as f:  # trabajo sin permiso de escritura: se anota y lo hace otro
            f.write(json.dumps({"url": url, "datos": datos, "metodo": metodo or "POST"}) + "\n")
        return {}
    cab = {"User-Agent": "bazar-tv-index", "Accept": "application/vnd.github+json" if api else "*/*"}
    if api and os.environ.get("GH_TOKEN"):  # el permiso solo viaja a la API, nunca a los servidores de descarga
        cab["Authorization"] = "Bearer " + os.environ["GH_TOKEN"]
    r = urllib.request.Request(("https://api.github.com" + url) if api else url, headers=cab, method=metodo,
                               data=None if datos is None else json.dumps(datos).encode())
    with urllib.request.urlopen(r, timeout=60) as x:
        b = x.read(tope + 1)
    if len(b) > tope:
        raise Fallo("archivo demasiado grande")
    return json.loads(b) if api and b else b


def lee(f, si_falta):
    return json.loads(f.read_text()) if f.exists() else si_falta


def guarda(f, d):
    f.write_text(json.dumps(d, ensure_ascii=False, indent=2, sort_keys=True) + "\n")


def abre_ipk(b):
    """Devuelve (appinfo, icono, servicios) de un IPK sin ejecutar ni escribir nada de lo que trae.
    Un IPK mal hecho da siempre Fallo, nunca otra excepción: así un solo proyecto no puede parar la pasada."""
    try:
        return _abre_ipk(b)
    except Fallo:
        raise
    except Exception as e:  # tar roto, JSON absurdo, recursión, tipos inesperados...
        raise Fallo("IPK dañado: " + type(e).__name__)


def _abre_ipk(b):
    if b[:8] != b"!<arch>\n":
        raise Fallo("no es un IPK")
    p, datos = 8, None
    while p + 60 <= len(b):
        nombre, n = b[p:p + 16].decode("ascii", "replace").strip().rstrip("/"), int(b[p + 48:p + 58])
        if n < 0:
            raise Fallo("cabecera de IPK dañada")
        if nombre.startswith("data.tar"):
            datos = b[p + 60:p + 60 + n]
        p += 60 + n + n % 2
    if datos is None:
        raise Fallo("el IPK no trae datos")
    info, icono, servicios, pngs, usado = None, b"", set(), {}, 0
    with tarfile.open(fileobj=io.BytesIO(datos)) as t:
        for x in t:
            usado += x.size
            if usado > 4 * MAX_IPK:
                raise Fallo("el IPK se expande demasiado")
            n = x.name.lstrip("./")
            m = re.match(r"usr/palm/services/([^/]+)/", n)
            if m:
                servicios.add(m[1])
            m = re.match(r"usr/palm/applications/([^/]+)/(.+)$", n)
            if m and x.isfile() and m[2] == "appinfo.json" and x.size < 200_000:
                info = json.loads(t.extractfile(x).read().decode("utf-8-sig"))
                if not isinstance(info, dict):
                    raise Fallo("appinfo.json no es un objeto")
                if info.get("id") != m[1]:
                    raise Fallo("el identificador no coincide con su carpeta")
            elif m and x.isfile() and m[2].lower().endswith(".png") and x.size < 400_000 and usado < MAX_IPK and len(pngs) < 200:
                pngs[m[2]] = t.extractfile(x).read()
    if not info or not ID.fullmatch(str(info.get("id", ""))) or not re.fullmatch(r"\d+(\.\d+){0,3}", str(info.get("version", ""))):
        raise Fallo("appinfo.json falta o no es válido")
    for c in ("largeIcon", "icon"):
        icono = icono or pngs.get(str(info.get(c, "")).lstrip("./"), b"")
    return info, icono if icono[:8] == b"\x89PNG\r\n\x1a\n" else b"", sorted(servicios)


def elige(archivos, patron=""):
    l = [a for a in archivos if a["name"].lower().endswith(".ipk") and a["size"] < MAX_IPK and (not patron or re.search(patron, a["name"], re.I))]
    # Si hay varios, mejor el de 1080 o «all»; las variantes raras necesitan un patrón en apps.json
    peso = lambda a: (bool(re.search(r"720|legacy|old|beta|test|preview|x86|i686|signage|trial|lab|root|helper|updater", a["name"], re.I)), not re.search(r"1080|_all|_arm", a["name"], re.I), a["name"])
    if not l:
        raise Fallo("la última versión no trae ningún IPK")
    return sorted(l, key=peso)[0]


def mira(proyecto, patron="", previa=None):
    """Lo que publica hoy un proyecto. Si el archivo no ha cambiado se aprovecha lo que ya se sabía."""
    if not PROYECTO.fullmatch(proyecto):
        raise Fallo("nombre de proyecto no válido")
    r = pide(f"/repos/{proyecto}")
    if r["archived"] or r["disabled"]:
        raise Fallo("proyecto archivado")
    if FUERA in r.get("topics", []):
        raise Fallo("su autor no quiere que aparezca")
    v = pide(f"/repos/{proyecto}/releases/latest")
    a = elige(v["assets"], patron)
    sha = (a.get("digest") or "").removeprefix("sha256:")
    base = {"proyecto": r["full_name"], "num": r["id"], "web": r["html_url"], "descripcion": (r["description"] or "")[:240],
            "licencia": (r["license"] or {}).get("spdx_id") or "", "estrellas": r["stargazers_count"], "creado": r["created_at"][:10],
            "publicada": v["published_at"][:10], "ipk": a["browser_download_url"], "tam": a["size"], "sha": sha}
    if previa and sha and previa.get("sha") == sha:
        return {**previa, **base}, None
    b = pide(a["browser_download_url"], tope=MAX_IPK)
    real = hashlib.sha256(b).hexdigest()
    if sha and sha != real:
        raise Fallo("la huella no coincide con la de GitHub")
    info, icono, servicios = abre_ipk(b)
    extra = {}
    try:  # archivo opcional del autor con lo que un IPK no dice
        extra = json.loads(pide(f"https://raw.githubusercontent.com/{r['full_name']}/{urllib.parse.quote(r['default_branch'])}/bazar-tv.json", tope=20_000))
        extra = extra if isinstance(extra, dict) else {}
    except Exception:  # opcional: si falta o está mal hecho, se ignora (también un JSON absurdo de profundo)
        pass
    base.update(sha=real, id=info["id"], version=str(info["version"]), titulo=str(info.get("title") or info["id"])[:80], servicios=servicios)
    if isinstance(extra.get("rootRequired"), bool):
        base["root"] = extra["rootRequired"]
    if extra.get("category") in CATEGORIAS:
        base["cat"] = extra["category"]
    if isinstance(extra.get("summary"), str):
        base["resumen"] = extra["summary"][:240]
    return base, icono


def comentario_seguro(t):
    t = re.sub(r"[`<>\[\]|@#*_~\\\r\n]", " ", str(t)[:2000])  # nada de lo que escribe el autor puede dar formato ni avisar a nadie
    return re.sub(r"(?i)\b(https?|ftp|mailto):/*|\bwww\.", " ", t)[:300]  # ni quedar como enlace que se pueda pulsar


def patron_valido(v):
    """El patrón que elige archivo se busca en nombres ajenos: corto, sin grupos y con pocos comodines, para que no pueda atascar el robot."""
    return isinstance(v, str) and re.fullmatch(r"[A-Za-z0-9._+*?^$|\\-]{0,80}", v) is not None and len(re.findall(r"[+*?]", v)) <= 3


def peticion_valida(a, ok):
    """Solo crear, comentar y cerrar o reabrir incidencias, y solo con los campos que usa este programa."""
    d = a.get("datos")
    if not isinstance(a.get("url"), str) or not ok.fullmatch(a["url"]) or not isinstance(d, dict) or not d:
        return False
    fin = a["url"].rsplit("/", 1)[1]
    campos = {"title", "body", "labels"} if fin == "issues" else {"body"} if fin == "comments" else {"state"}
    if a.get("metodo") != ("PATCH" if campos == {"state"} else "POST") or set(d) - campos:
        return False
    return all(isinstance(d.get(c, ""), str) and len(d.get(c, "")) <= 60000 for c in ("title", "body")) \
        and d.get("labels", ["candidate"]) == ["candidate"] and d.get("state", "closed") in ("closed", "open")


def probados_de(carpeta):
    """Proyectos mirados hace poco (id -> fecha). Sirve para repartir el tope de cada pasada entre todos."""
    try:
        d = lee(Path(carpeta) / "probados.json", {}) if carpeta else {}
    except (OSError, ValueError, RecursionError):
        d = {}
    d = d if isinstance(d, dict) else {}
    return {str(k): v for k, v in d.items() if (dias := dias_desde(v)) is not None and 0 <= dias < 14}  # fechas corruptas o del futuro no valen


def dias_desde(v):
    """Días desde una fecha AAAA-MM-DD; None si no es una fecha de verdad (probados.json viene de fuera)."""
    try:
        return (datetime.now(timezone.utc).date() - datetime.strptime(v, "%Y-%m-%d").date()).days if isinstance(v, str) and re.fullmatch(r"\d{4}-\d\d-\d\d", v) else None
    except ValueError:
        return None


def reciente(probados, id_):
    dias = dias_desde(probados.get(str(id_)))
    return dias is not None and dias < REINTENTO_DIAS


def ids_en_repos():
    """{id de app: repositorio} de los repositorios que trae la tienda. Un fallo de red no impide nada: solo falta el aviso."""
    if not hasattr(ids_en_repos, "cache"):
        urls = list(REPOS_INCLUIDOS) + [u for u in os.environ.get("INDICE_REPOS", "").split() if u.startswith("https://")]
        def uno(u):
            try:
                d = json.loads(pide(u, tope=30_000_000))
                return [(str(p["id"]).lower(), u, p) for p in d["packages"] if isinstance(p, dict) and "id" in p]
            except Exception:
                return []
        from concurrent.futures import ThreadPoolExecutor
        filas = [f for fila in ThreadPoolExecutor(8).map(uno, urls) for f in fila]
        ids_en_repos.cache = {i: u for i, u, _ in filas}
        ids_en_repos.proyectos = {}  # id -> proyectos de GitHub con ese id en esos repositorios (para reconocer renombrados)
        for i, _, p in filas:
            m = p.get("manifest") if isinstance(p.get("manifest"), dict) else {}
            for c in (m.get("sourceUrl"), m.get("ipkUrl"), p.get("sourceUrl")):
                g = re.match(r"https://(?:www\.)?github\.com/([A-Za-z0-9][A-Za-z0-9-]{0,38})/([A-Za-z0-9._-]{1,100})", c) if isinstance(c, str) else None
                if g:
                    ids_en_repos.proyectos.setdefault(i, set()).add(f"{g[1]}/{g[2]}")
    return ids_en_repos.cache


def ya_en_catalogo(x):
    """¿Esta candidata ya está en el catálogo de otros repositorios, quizá con otro nombre (renombrada o cambiada de dueño)?
    Solo se mira donde el id coincide, y se confirma con el número interno del proyecto (GitHub redirige los nombres viejos)."""
    ids_en_repos()
    for proy in sorted(ids_en_repos.proyectos.get(x["id"].lower(), ())):
        if proy.lower() == x["proyecto"].lower():
            return True
        try:
            if pide(f"/repos/{proy}")["id"] == x["num"]:
                return True
        except Exception:
            pass
    return False


def aviso_duplicado(x):
    """Texto de aviso si el id de la app ya está en un repositorio incluido; vacío si no."""
    u = ids_en_repos().get(x["id"].lower())
    return f"El id {x['id']} ya está en el repositorio {u}: quien tenga ese id en la tele recibiría las actualizaciones de este proyecto." if u else ""


BUSQUEDAS = (f"topic:{ETIQUETA}", "topic:webos-homebrew", "topic:webosbrew", "topic:lg-webos", "topic:webos-tv", "topic:webos", "topic:lgtv",
             "webos ipk in:name,description,readme", "lg webos in:name,description", "webos tv app in:name,description")


def candidatos(carpeta=""):
    aqui = os.environ["GITHUB_REPOSITORY"]
    probados, hoy, vistos_ahora = probados_de(carpeta), datetime.now(timezone.utc).strftime("%Y-%m-%d"), 0
    vistos = {x["num"] for x in lee(APPS, {}).values()} | {x["num"] for x in lee(RECHAZADOS, {}).values()}
    abiertas, pag = set(), 1
    while True:
        l = pide(f"/repos/{aqui}/issues?labels=candidate&state=all&per_page=100&page={pag}")
        abiertas |= {i["title"].removeprefix("App: ").lower() for i in l}
        if len(l) < 100:
            break
        pag += 1
    nuevas = 0
    desde, vistas = (datetime.now(timezone.utc) - timedelta(days=4)).strftime("%Y-%m-%d"), set()
    resultados = []
    for q in BUSQUEDAS:  # la de la etiqueta, entera; las demás, solo lo movido en los últimos días
        q = q if q.endswith(ETIQUETA) else f"{q} pushed:>={desde}"
        try:
            resultados += pide(f"/search/repositories?per_page=100&sort=updated&q={urllib.parse.quote(q)}")["items"]
        except Exception as e:  # una búsqueda que falla no impide las demás
            print("AVISO: búsqueda sin resultado:", type(e).__name__)
    for r in resultados:
        if r["id"] in vistas:
            continue
        vistas.add(r["id"])
        if r["id"] in vistos or r["full_name"].lower() in abiertas or r["fork"] or nuevas >= 20 or reciente(probados, r["id"]):
            continue
        if vistos_ahora >= MAX_PROBADOS:
            break
        vistos_ahora += 1
        probados[str(r["id"])] = hoy
        try:
            x, _ = mira(r["full_name"])
        except Exception as e:  # un proyecto raro no puede parar a los demás
            print("sin IPK válido:", r["full_name"], type(e).__name__, e)
            continue
        if ya_en_catalogo(x):
            print("ya está en otro repositorio de la tienda:", r["full_name"])
            continue
        filas = [("App", f"{comentario_seguro(x['titulo'])} {x['version']}"), ("ID", x["id"]), ("Description", comentario_seguro(x["descripcion"])),
                 ("License", x["licencia"] or "none"), ("Stars / created", f"{x['estrellas']} / {x['creado']}"),
                 ("Background services", ", ".join(map(comentario_seguro, x["servicios"])) or "none"), ("Root", {True: "yes", False: "no"}.get(x.get("root"), "not stated")), ("Size", f"{x['tam'] / 1e6:.1f} MB"), ("SHA-256", x["sha"])]
        if aviso := aviso_duplicado(x):
            filas.append(("Warning", comentario_seguro(aviso)))
        cuerpo = f"https://github.com/{x['proyecto']}\n\n| | |\n|---|---|\n" + "\n".join(f"| {a} | {b} |" for a, b in filas)
        cuerpo += "\n\nAdd the label `approved` to list this app, or `rejected` to discard it. Nothing is published until then."
        pide(f"/repos/{aqui}/issues", {"title": "App: " + x["proyecto"], "body": cuerpo, "labels": ["candidate"]})
        nuevas += 1
    if carpeta:
        guarda(Path(carpeta) / "probados.json", probados)
    print("candidatas nuevas:", nuevas)


def resolver(numero):
    aqui = os.environ["GITHUB_REPOSITORY"]
    i = pide(f"/repos/{aqui}/issues/{int(numero)}")
    puestas, proyecto = {e["name"] for e in i["labels"]}, i["title"].removeprefix("App: ").strip()
    if (i.get("user") or {}).get("login") != ROBOT or i.get("pull_request"):
        sys.exit("esa incidencia no la abrió el robot: se ignora")  # si no, bastaría ponerle las dos etiquetas a una ajena
    if "candidate" not in puestas or not PROYECTO.fullmatch(proyecto):
        sys.exit("esa incidencia no es una candidata")
    if "rejected" in puestas:
        d = lee(RECHAZADOS, {})
        r = pide(f"/repos/{proyecto}")
        d[r["full_name"]] = {"num": r["id"]}
        guarda(RECHAZADOS, d)
        texto = "Not listed."
    elif "approved" in puestas:
        x, _ = mira(proyecto)
        revisada = re.search(r"\| SHA-256 \| ([0-9a-f]{64}) \|", i["body"] or "")
        if not revisada or revisada[1] != x["sha"]:
            raise SystemExit("el IPK ha cambiado desde que se abrió la incidencia: ciérrala y vuelve a buscar candidatas")
        cats = [e[4:] for e in puestas if e.startswith("cat:") and e[4:] in CATEGORIAS]  # lista cerrada; lo demás se ignora
        motivo = aprueba(x, **({"cat": cats[0]} if len(cats) == 1 else {}))
        if motivo:
            raise SystemExit(motivo)
        texto = f"Listed as `{x['id']}`. New releases will be picked up automatically."
    else:
        sys.exit("falta la etiqueta approved o rejected")
    pide(f"/repos/{aqui}/issues/{int(numero)}/comments", {"body": texto})
    pide(f"/repos/{aqui}/issues/{int(numero)}", {"state": "closed"}, "PATCH")


def aprueba(x, **mas):
    d = lee(APPS, {})
    if x["id"].lower().startswith("tv.bazar.app"):
        return "ese identificador está reservado"
    if any(o["id"] == x["id"] and p != x["proyecto"] for p, o in d.items()):
        return "otra app ya usa ese identificador"
    d[x["proyecto"]] = {"id": x["id"], "num": x["num"], **mas}
    guarda(APPS, d)
    return ""


def lista_publica(paquetes):
    """README de la rama «index»: la lista que se ve en GitHub."""
    md = lambda t: re.sub(r"([\\`*_{}\[\]<>()#|!~@])", r"\\\1", re.sub(r"\s+", " ", str(t))).strip()
    l = ["# Apps in the Bazar TV index", "", f"{len(paquetes)} apps that publish their IPK on GitHub, individually selected. This page is generated automatically.",
         "Being listed is not a security audit. Authors: to be listed or removed, see "
         f"[List your app](https://github.com/{os.environ.get('GITHUB_REPOSITORY', '')}/blob/main/docs/DEVELOPERS.md)."]
    for c, nombre in [(c, n) for c, (_, n) in CATEGORIAS.items()] + [("", "Other")]:
        suyas = sorted((p for p in paquetes if (p["category"] if p["category"] in CATEGORIAS else "") == c), key=lambda p: p["title"].lower())
        if suyas:
            l += ["", f"## {nombre} ({len(suyas)})", "", "| App | Version | Root | Description |", "|---|---|---|---|"]
            for p in suyas:
                m = p["manifest"]
                root = {True: "Yes", False: "No"}.get(m.get("rootRequired"), "Not stated")
                l.append(f"| [{md(p['title'])}]({m['sourceUrl']}) | {md(m['version'])} | {root} | {md(p['shortDescription'])} |")
    return "\n".join(l) + "\n"


def construir(carpeta):
    destino, previas, sale, paquetes = Path(carpeta), {}, {}, []
    (destino / "icons").mkdir(parents=True, exist_ok=True)
    previas = lee(destino / "estado.json", {})
    for proyecto, regla in sorted(lee(APPS, {}).items(), key=lambda t: t[0].lower()):
        try:
            x, icono = mira(proyecto, regla.get("archivo", ""), previas.get(proyecto))
            if x["num"] != regla["num"]:
                raise Fallo("el proyecto ya no es el mismo que se aprobó")
            if x["id"] != regla["id"]:
                raise Fallo(f"ha cambiado de identificador: {x['id']}")
            if icono:
                (destino / "icons" / f"{x['id']}.png").write_bytes(icono)
        except Exception as e:  # un proyecto que falla de cualquier forma no tumba el índice entero
            print("AVISO:", proyecto, "-", type(e).__name__, e)
            grave = isinstance(e, Fallo) or getattr(e, "code", 0) in (404, 451)
            if grave or proyecto not in previas:
                continue  # retirada o distinta de lo aprobado: fuera del índice
            x = previas[proyecto]  # un corte pasajero no la quita
        sale[proyecto] = x
        man = {"id": x["id"], "version": x["version"], "type": "web", "title": x["titulo"], "sourceUrl": x["web"],
               "ipkUrl": x["ipk"], "ipkHash": {"sha256": x["sha"]}, "ipkSize": x["tam"]}
        root = regla.get("root", x.get("root"))
        if isinstance(root, bool):
            man["rootRequired"] = root
        p = {"id": x["id"], "title": x["titulo"], "shortDescription": x.get("resumen") or x["descripcion"], "category": regla.get("cat") or x.get("cat") or "", "manifest": man}
        if (destino / "icons" / f"{x['id']}.png").exists():
            p["iconUri"] = man["iconUri"] = f"icons/{x['id']}.png"
        paquetes.append(p)
    aprobadas = len(lee(APPS, {}))
    if aprobadas and len(paquetes) < aprobadas / 2:
        sys.exit(f"solo se han podido leer {len(paquetes)} de {aprobadas}: no se toca el índice publicado")
    guarda(destino / "estado.json", sale)
    repo = {"paging": {"page": 1, "count": len(paquetes), "maxPage": 1, "itemsTotal": len(paquetes)}, "packages": paquetes}
    (destino / "apps.json").write_text(json.dumps(repo, ensure_ascii=False, indent=1) + "\n")
    (destino / "README.md").write_text(lista_publica(paquetes))
    vale = {p["id"] for p in paquetes}
    for f in (destino / "icons").glob("*.png"):
        if f.stem not in vale:
            f.unlink()
    print(datetime.now(timezone.utc).strftime("%Y-%m-%d"), len(paquetes), "apps de", aprobadas)


def decisiones_validas(d, rechazos):
    """apps.json / rechazados.json que vuelven del trabajo de lectura: solo la forma que escribe este programa."""
    if not isinstance(d, dict) or len(d) > 5000:
        raise Fallo("decisiones con forma inesperada")
    for k, v in d.items():
        if not PROYECTO.fullmatch(k) or not isinstance(v, dict) or not isinstance(v.get("num"), int):
            raise Fallo(f"decisión no válida: {k}")
        if rechazos:
            if set(v) != {"num"}:
                raise Fallo(f"decisión no válida: {k}")
            continue
        if not ID.fullmatch(str(v.get("id", ""))) or str(v["id"]).lower().startswith("tv.bazar.app"):
            raise Fallo(f"decisión no válida: {k}")
        if set(v) - {"id", "num", "cat", "archivo", "root"} or (v.get("cat") and v["cat"] not in CATEGORIAS) \
                or not patron_valido(v.get("archivo", "")) or not isinstance(v.get("root", True), bool):
            raise Fallo(f"decisión no válida: {k}")
    return d


def salida_valida(carpeta):
    """La rama «index» solo puede llevar estos archivos, sin enlaces, y las direcciones de descarga han de ser https."""
    carpeta, total = Path(carpeta), 0
    for p in carpeta.rglob("*"):
        if p.is_symlink():
            raise Fallo(f"enlace simbólico en el índice: {p.name}")
        if p.is_dir():
            continue
        rel = p.relative_to(carpeta).as_posix()
        if rel not in {"apps.json", "estado.json", "README.md", "vistos.json", "probados.json", "datos.json", "historial.json", ".nojekyll"} and not re.fullmatch(r"icons/[A-Za-z0-9][A-Za-z0-9.+-]{1,127}\.png", rel):
            raise Fallo(f"archivo inesperado en el índice: {rel}")
        total += p.stat().st_size
        if rel in ("datos.json", "historial.json"):
            import datos  # los validadores viven junto al programa que los escribe
            if p.stat().st_size > datos.MAX_BYTES:
                raise Fallo(f"{rel} pesa demasiado")
            try:
                (datos.valida_datos if rel == "datos.json" else datos.valida_historial)(json.loads(p.read_text()))
            except (ValueError, RecursionError):
                raise Fallo(f"{rel} no es JSON válido")
        if total > 100_000_000:
            raise Fallo("el índice pesa demasiado")
    if (carpeta / "apps.json").exists():
        for p in json.loads((carpeta / "apps.json").read_text())["packages"]:
            m = p["manifest"]
            for c in ("ipkUrl", "sourceUrl"):
                if not str(m.get(c, "")).startswith("https://"):
                    raise Fallo(f"dirección que no es https en {p['id']}")


def aplicar(res):
    """Trabajo con permisos de escritura: no lee nada ajeno, solo comprueba lo que dejó el trabajo de lectura."""
    res = Path(res)
    for nombre, destino, rechazos in (("apps.json", APPS, False), ("rechazados.json", RECHAZADOS, True)):
        if (res / nombre).exists():
            guarda(destino, decisiones_validas(json.loads((res / nombre).read_text()), rechazos))
    if (res / "salida").exists():
        salida_valida(res / "salida")


def cola(res):
    """Hace las escrituras en incidencias que pidió el trabajo de lectura, y solo las de este programa (crear, comentar, cerrar)."""
    f, aqui, hechas = Path(res) / "cola.jsonl", os.environ["GITHUB_REPOSITORY"], 0
    pedidas = [json.loads(l) for l in (f.read_text().splitlines() if f.exists() else [])[:100]]
    ok = re.compile(rf"/repos/{re.escape(aqui)}/issues(/\d+(/comments)?)?")
    for a in pedidas:
        if not isinstance(a, dict) or not peticion_valida(a, ok):
            raise Fallo(f"petición no permitida: {str(a)[:80]}")
    for a in pedidas:
        try:
            pide(a["url"], a["datos"], a["metodo"])
            hechas += 1
        except Exception as e:  # una incidencia que falla no impide las demás
            print("AVISO: no se pudo", a["metodo"], a["url"], type(e).__name__)
    print("peticiones hechas:", hechas, "de", len(pedidas))


if __name__ == "__main__":
    orden = {"candidatos": candidatos, "resolver": resolver, "construir": construir, "aplicar": aplicar, "cola": cola}.get(sys.argv[1] if len(sys.argv) > 1 else "")
    if not orden:
        sys.exit(__doc__)
    orden(*sys.argv[2:])

#!/usr/bin/env python3
"""Índice de Bazar TV: apps que publican su IPK en GitHub pero no tienen repositorio de webOS Homebrew.

  indice.py aprobar             añade a apps.json las apps aprobadas que llegan en la variable APROBAR
  datos.py generar <carpeta>    (programa aparte) descargas, estrellas, forks e IPK rotos: datos.json e historial.json
  indice.py construir <carpeta> genera apps.json y los iconos con la última versión de cada app aprobada
  indice.py aplicar <carpeta>   (trabajo con permisos de escritura) valida lo que dejó el trabajo de lectura y lo copia a indice/

El trabajo que lee archivos ajenos no escribe nada en GitHub: deja su resultado en un artefacto y solo `aplicar`, que no lee nada ajeno,
lo copia tras comprobarlo.

Una app solo entra con la aprobación de quien mantiene el proyecto, que busca y decide fuera de este repositorio. Después se actualiza sola
mientras no cambien ni el proyecto de GitHub (por su número interno, no por el nombre) ni el identificador de la app.
Usa GH_TOKEN y GITHUB_REPOSITORY del entorno. La <carpeta> es la rama «index».
"""
import hashlib, io, json, os, re, sys, tarfile, time, urllib.error, urllib.parse, urllib.request
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from pathlib import Path

AQUI = Path(__file__).resolve().parent
APPS, RECHAZADOS = AQUI / "apps.json", AQUI / "rechazados.json"
MAX_IPK = 300_000_000
LOTE, CONC, MAX_SEG, MAX_SUELTAS = 25, 4, 480, 100  # proyectos por consulta; descargas a la vez; segundos para empezar descargas; consultas sueltas por pasada
ID = re.compile(r"[a-z0-9][a-z0-9.+-]{1,127}", re.I)
PROYECTO = re.compile(r"[A-Za-z0-9][A-Za-z0-9-]{0,38}/[A-Za-z0-9._-]{1,100}")
FUERA = "no-bazar-tv"  # con esta etiqueta en su proyecto, un autor queda fuera sin pedírselo a nadie
CATEGORIAS = {"streaming": ("Streaming", "Streaming"), "multimedia": ("Multimedia", "Media"), "homemedia": ("Servidor", "Home server"),
              "game": ("Juegos", "Games"), "launcher": ("Lanzadores", "Launchers"), "utility": ("Herramientas", "Tools"),
              "system": ("Sistema", "System"), "amblight": ("Luces", "Ambient light"), "screensaver": ("Salvapantallas", "Screensavers")}


class Fallo(Exception):
    pass


class Pendiente(Exception):
    """No se ha podido mirar en esta pasada (corte, límite o falta de tiempo): no dice nada malo del proyecto."""


def pide(url, tope=20_000_000):
    """Solo lectura: este programa no escribe nada en GitHub."""
    api = url.startswith("/")
    cab = {"User-Agent": "bazar-tv-index", "Accept": "application/vnd.github+json" if api else "*/*"}
    if api and os.environ.get("GH_TOKEN"):  # el permiso solo viaja a la API, nunca a los servidores de descarga
        cab["Authorization"] = "Bearer " + os.environ["GH_TOKEN"]
    r = urllib.request.Request(("https://api.github.com" + url) if api else url, headers=cab)
    with urllib.request.urlopen(r, timeout=60) as x:
        b = x.read(tope + 1)
    if len(b) > tope:
        raise Fallo("archivo demasiado grande")
    return json.loads(b) if api and b else b


def lee(f, si_falta):
    return json.loads(f.read_text()) if f.exists() else si_falta


def guarda(f, d):
    f.write_text(json.dumps(d, ensure_ascii=False, indent=2, sort_keys=True) + "\n")


def abre_ipk(b, preferida=""):
    """Devuelve (appinfo, icono, servicios) de un IPK sin ejecutar ni escribir nada de lo que trae.
    Un IPK mal hecho da siempre Fallo, nunca otra excepción: así un solo proyecto no puede parar la pasada."""
    try:
        return _abre_ipk(b, preferida)
    except Fallo:
        raise
    except Exception as e:  # tar roto, JSON absurdo, recursión, tipos inesperados...
        raise Fallo("IPK dañado: " + type(e).__name__)


def _abre_ipk(b, preferida=""):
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
    icono, servicios, pngs, usado, infos, principal = b"", set(), {}, 0, {}, ""
    with tarfile.open(fileobj=io.BytesIO(datos)) as t:
        for x in t:
            usado += x.size
            if usado > 4 * MAX_IPK:
                raise Fallo("el IPK se expande demasiado")
            n = x.name.lstrip("./")
            m = re.match(r"usr/palm/services/([^/]+)/", n)
            if m:
                servicios.add(m[1])
            if re.fullmatch(r"usr/palm/packages/[^/]+/packageinfo\.json", n) and x.isfile() and x.size < 200_000:
                d = json.loads(t.extractfile(x).read().decode("utf-8-sig"))
                principal = str(d.get("app") or d.get("id") or "") if isinstance(d, dict) else ""
            m = re.match(r"usr/palm/applications/([^/]+)/(.+)$", n)
            if m and x.isfile() and m[2] == "appinfo.json" and x.size < 200_000:
                info = json.loads(t.extractfile(x).read().decode("utf-8-sig"))
                if not isinstance(info, dict):
                    raise Fallo("appinfo.json no es un objeto")
                if info.get("id") != m[1]:
                    raise Fallo("el identificador no coincide con su carpeta")
                infos[m[1]] = info
            elif m and x.isfile() and m[2].lower().endswith(".png") and x.size < 400_000 and usado < MAX_IPK and len(pngs) < 200:
                pngs[m[1], m[2]] = t.extractfile(x).read()
    # un IPK puede traer varias apps: vale la ya aprobada; si no, la que el paquete da como principal
    info = infos.get(preferida) or infos.get(principal) or (list(infos.values())[-1] if infos else None)
    if not info or not ID.fullmatch(str(info.get("id", ""))) or not re.fullmatch(r"\d+(\.\d+){0,3}", str(info.get("version", ""))):
        raise Fallo("appinfo.json falta o no es válido")
    for c in ("largeIcon", "icon"):
        icono = icono or pngs.get((info["id"], str(info.get(c, "")).lstrip("./")), b"")
    return info, icono if icono[:8] == b"\x89PNG\r\n\x1a\n" else b"", sorted(servicios)


def elige(archivos, patron=""):
    l = [a for a in archivos if a["name"].lower().endswith(".ipk") and a["size"] < MAX_IPK and (not patron or re.search(patron, a["name"], re.I))]
    # Si hay varios, mejor el de 1080 o «all»; las variantes raras necesitan un patrón en apps.json
    peso = lambda a: (bool(re.search(r"720|legacy|old|beta|test|preview|x86|i686|signage|trial|lab|root|helper|updater", a["name"], re.I)), not re.search(r"1080|_all|_arm", a["name"], re.I), a["name"])
    if not l:
        raise Fallo("la última versión no trae ningún IPK")
    return sorted(l, key=peso)[0]


def pieza(alias, proyecto):
    o, n = proyecto.split("/")
    return (f"{alias}: repository(owner: {json.dumps(o)}, name: {json.dumps(n)}) {{ databaseId nameWithOwner url description isArchived isDisabled "
            "stargazerCount createdAt licenseInfo { spdxId } defaultBranchRef { name } repositoryTopics(first: 30) { nodes { topic { name } } } "
            "latestRelease { publishedAt releaseAssets(first: 100) { pageInfo { hasNextPage } nodes { name size digest updatedAt downloadUrl } } } }")


def como_rest(n):
    """Un proyecto leído en lote, con la misma forma que las dos consultas sueltas; None si falta algo y hay que preguntar por él aparte."""
    try:
        v = n["latestRelease"]
        if v["releaseAssets"]["pageInfo"]["hasNextPage"] or not n["databaseId"]:
            return None
        return ({"archived": n["isArchived"], "disabled": n["isDisabled"], "topics": [t["topic"]["name"] for t in n["repositoryTopics"]["nodes"]],
                 "full_name": n["nameWithOwner"], "id": n["databaseId"], "html_url": n["url"], "description": n["description"],
                 "license": {"spdx_id": (n["licenseInfo"] or {}).get("spdxId")}, "stargazers_count": n["stargazerCount"], "created_at": n["createdAt"],
                 "default_branch": n["defaultBranchRef"]["name"]},
                {"published_at": v["publishedAt"], "assets": [{"name": a["name"], "size": a["size"], "digest": a["digest"], "updated_at": a["updatedAt"],
                                                               "browser_download_url": a["downloadUrl"]} for a in v["releaseAssets"]["nodes"]]})
    except (KeyError, TypeError):
        return None


def lee_lotes(proyectos):
    """-> {proyecto: (proyecto, versión) | Pendiente | None}. Muchos proyectos por consulta: de uno en uno se agota el cupo de GitHub.
    None = GitHub no lo ha dado completo (borrado, sin versiones...): se pregunta por él aparte para saber el motivo."""
    import datos  # la conexión por lotes, con sus esperas, vive allí
    datos.PACIENCIA[0] = min(datos.PACIENCIA[0], 180)
    sal, corte = {}, None
    for i in range(0, len(proyectos), LOTE):
        grupo = proyectos[i:i + LOTE]
        if corte:
            sal.update({p: corte for p in grupo})
            continue
        t = time.monotonic()
        try:
            d = datos.ejecuta("query { " + " ".join(pieza(f"p{j}", p) for j, p in enumerate(grupo)) + " }")
            sal.update({p: como_rest(d.get(f"p{j}")) for j, p in enumerate(grupo)})
        except Exception as e:
            fallo = Pendiente(f"GitHub no respondió: {type(e).__name__} {e}")
            sal.update({p: fallo for p in grupo})
            if type(e).__name__ == "Limite":
                corte = fallo
        datos.pausa(max(1, time.monotonic() - t))
    return sal


def mira(proyecto, patron="", previa=None, preferida="", leido=None, fin=None):
    """Lo que publica hoy un proyecto. Si el archivo no ha cambiado se aprovecha lo que ya se sabía.
    «leido»: lo que ya se leyó en lote. «fin»: a partir de esa hora no se empieza ninguna descarga."""
    if not PROYECTO.fullmatch(proyecto):
        raise Fallo("nombre de proyecto no válido")
    r = leido[0] if leido else pide(f"/repos/{proyecto}")
    if r["archived"] or r["disabled"]:
        raise Fallo("proyecto archivado")
    if FUERA in r.get("topics", []):
        raise Fallo("su autor no quiere que aparezca")
    v = leido[1] if leido else pide(f"/repos/{proyecto}/releases/latest")
    a = elige(v["assets"], patron)
    sha = (a.get("digest") or "").removeprefix("sha256:")
    base = {"proyecto": r["full_name"], "num": r["id"], "web": r["html_url"], "descripcion": (r["description"] or "")[:240],
            "licencia": (r["license"] or {}).get("spdx_id") or "", "estrellas": r["stargazers_count"], "creado": r["created_at"][:10],
            "publicada": v["published_at"][:10], "ipk": a["browser_download_url"], "tam": a["size"], "sha": sha, "subido": a.get("updated_at") or ""}
    if previa and sha and previa.get("sha") == sha:
        return {**previa, **base}, None
    # GitHub no da la huella de los archivos antiguos: si son la misma dirección, tamaño y fecha de subida, es el que ya se leyó
    if previa and not sha and previa.get("sha") and base["subido"] and all(previa.get(c) == base[c] for c in ("ipk", "tam", "subido")):
        return {**previa, **base, "sha": previa["sha"]}, None
    if fin and time.monotonic() > fin:
        raise Pendiente("sin tiempo para descargarlo en esta pasada")
    b = pide(a["browser_download_url"], tope=MAX_IPK)
    real = hashlib.sha256(b).hexdigest()
    if sha and sha != real:
        raise Fallo("la huella no coincide con la de GitHub")
    info, icono, servicios = abre_ipk(b, preferida)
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


def patron_valido(v):
    """El patrón que elige archivo se busca en nombres ajenos: corto, sin grupos y con pocos comodines, para que no pueda atascar el robot."""
    return isinstance(v, str) and re.fullmatch(r"[A-Za-z0-9._+*?^$|\\-]{0,80}", v) is not None and len(re.findall(r"[+*?]", v)) <= 3


def aprobar():
    """Añade al índice las apps que quien mantiene el proyecto ha aprobado en privado (con su bot). Llegan en APROBAR:
    [{"proyecto": "dueño/nombre", "num": número interno, "id": id de la app, "cat": categoría}]. Lo que no cuadra se salta."""
    pedidas = json.loads(os.environ.get("APROBAR") or "[]")
    if not isinstance(pedidas, list) or len(pedidas) > 30:
        raise SystemExit("lista de aprobadas con forma inesperada")
    for a in pedidas:
        try:
            if not isinstance(a, dict) or not PROYECTO.fullmatch(str(a.get("proyecto"))) or a.get("cat") not in CATEGORIAS:
                raise Fallo("petición no válida")
            x, _ = mira(a["proyecto"], preferida=str(a.get("id")))
            if x["num"] != a.get("num") or x["id"] != a.get("id"):
                raise Fallo("no es el proyecto o la app que se aprobó")
            if motivo := aprueba(x, cat=a["cat"]):
                raise Fallo(motivo)
            print("añadida:", x["proyecto"])
        except Exception as e:  # una que falla no impide las demás
            print("AVISO: no se añade", str(a)[:120], "-", type(e).__name__, e)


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
    for viejo in ("probados.json", "vistos.json"):  # de cuando la búsqueda se hacía aquí
        (destino / viejo).unlink(missing_ok=True)
    previas = lee(destino / "estado.json", {})
    reglas = dict(sorted(lee(APPS, {}).items(), key=lambda t: t[0].lower()))
    leidos = lee_lotes(list(reglas))
    sueltas = [p for p in reglas if leidos[p] is None]
    leidos.update({p: Pendiente("demasiadas consultas sueltas en esta pasada") for p in sueltas[MAX_SUELTAS:]})
    fin = time.monotonic() + MAX_SEG

    def uno(p):
        try:
            if isinstance(leidos[p], Exception):
                raise leidos[p]
            return mira(p, reglas[p].get("archivo", ""), previas.get(p), reglas[p]["id"], leidos[p], fin)
        except Exception as e:
            return e
    orden = sorted(reglas, key=lambda p: p not in previas)  # primero lo ya publicado; lo nuevo, con el tiempo que quede
    with ThreadPoolExecutor(CONC) as ex:
        hechos = dict(zip(orden, ex.map(uno, orden)))
    pendientes = 0
    for proyecto, regla in reglas.items():
        try:
            if isinstance(hechos[proyecto], Exception):
                raise hechos[proyecto]
            x, icono = hechos[proyecto]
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
                pendientes += not grave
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
    # Se compara con lo ya publicado: tras aprobar muchas de golpe, las nuevas pueden tardar varias pasadas en entrar
    antes = [p for p in reglas if p in previas] or list(reglas)
    quedan = sum(p in sale for p in antes)
    if antes and quedan < len(antes) / 2:
        sys.exit(f"solo se han podido leer {quedan} de {len(antes)}: no se toca el índice publicado")
    guarda(destino / "estado.json", sale)
    repo = {"paging": {"page": 1, "count": len(paquetes), "maxPage": 1, "itemsTotal": len(paquetes)}, "packages": paquetes}
    (destino / "apps.json").write_text(json.dumps(repo, ensure_ascii=False, indent=1) + "\n")
    (destino / "README.md").write_text(lista_publica(paquetes))
    vale = {p["id"] for p in paquetes}
    for f in (destino / "icons").glob("*.png"):
        if f.stem not in vale:
            f.unlink()
    print(datetime.now(timezone.utc).strftime("%Y-%m-%d"), len(paquetes), "apps de", len(reglas), "· para la próxima pasada:", pendientes)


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
        if rel not in {"apps.json", "estado.json", "README.md", "datos.json", "historial.json", "contador.json", "opiniones.json", ".nojekyll"} and not re.fullmatch(r"icons/[A-Za-z0-9][A-Za-z0-9.+-]{1,127}\.png", rel):
            raise Fallo(f"archivo inesperado en el índice: {rel}")
        total += p.stat().st_size
        if rel in ("datos.json", "historial.json", "contador.json"):
            import datos  # los validadores viven junto al programa que los escribe
            if p.stat().st_size > datos.MAX_BYTES:
                raise Fallo(f"{rel} pesa demasiado")
            try:
                {"datos.json": datos.valida_datos, "historial.json": datos.valida_historial, "contador.json": datos.valida_contador}[rel](json.loads(p.read_text()))
            except (ValueError, RecursionError):
                raise Fallo(f"{rel} no es JSON válido")
        if rel == "opiniones.json":
            import opiniones  # lo escribe opiniones.yml; aquí solo se conserva
            if p.stat().st_size > 200_000:
                raise Fallo(f"{rel} pesa demasiado")
            try:
                bien = opiniones.valido(json.loads(p.read_text(encoding="utf-8")))
            except (ValueError, RecursionError):
                bien = False
            if not bien:
                raise Fallo(f"{rel} no tiene la forma esperada")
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


if __name__ == "__main__":
    orden = {"aprobar": aprobar, "construir": construir, "aplicar": aplicar}.get(sys.argv[1] if len(sys.argv) > 1 else "")
    if not orden:
        sys.exit(__doc__)
    orden(*sys.argv[2:])

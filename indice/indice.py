#!/usr/bin/env python3
"""Índice de Bazar TV: apps que publican su IPK en GitHub pero no tienen repositorio de webOS Homebrew.

  indice.py candidatos          busca proyectos con la etiqueta y abre una incidencia por cada uno (no publica nada)
  indice.py resolver <número>   aplica la decisión de una incidencia: etiqueta «approved» o «rejected»
  indice.py buscar <carpeta>    manda por Telegram los proyectos nuevos con IPK, con un botón por categoría y otro para descartar
  indice.py botones <carpeta>   aplica los botones que se hayan pulsado en Telegram
  indice.py construir <carpeta> genera apps.json y los iconos con la última versión de cada app aprobada

Una app solo entra con la aprobación de quien mantiene el proyecto. Después se actualiza sola mientras no cambien
ni el proyecto de GitHub (por su número interno, no por el nombre) ni el identificador de la app.
Necesita GH_TOKEN y GITHUB_REPOSITORY en el entorno. Lo de Telegram es opcional: TELEGRAM_TOKEN (el del bot) y
TELEGRAM_CHAT (el número de la única cuenta a la que hace caso). La <carpeta> es la rama «index».
"""
import hashlib, io, json, os, re, sys, tarfile, urllib.error, urllib.parse, urllib.request
from datetime import datetime, timedelta, timezone
from pathlib import Path

AQUI = Path(__file__).resolve().parent
APPS, RECHAZADOS = AQUI / "apps.json", AQUI / "rechazados.json"
ETIQUETA = "bazar-tv-app"
MAX_IPK = 300_000_000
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
    """Devuelve (appinfo, icono, servicios) de un IPK sin ejecutar ni escribir nada de lo que trae."""
    if b[:8] != b"!<arch>\n":
        raise Fallo("no es un IPK")
    p, datos = 8, None
    while p + 60 <= len(b):
        nombre, n = b[p:p + 16].decode("ascii", "replace").strip().rstrip("/"), int(b[p + 48:p + 58])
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
    except (urllib.error.URLError, ValueError, Fallo):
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
    return re.sub(r"[`<>\[\]|@#\r\n]", " ", str(t))[:300]  # nada de lo que escribe el autor puede dar formato ni avisar a nadie


def candidatos():
    aqui = os.environ["GITHUB_REPOSITORY"]
    vistos = {x["num"] for x in lee(APPS, {}).values()} | {x["num"] for x in lee(RECHAZADOS, {}).values()}
    abiertas, pag = set(), 1
    while True:
        l = pide(f"/repos/{aqui}/issues?labels=candidate&state=all&per_page=100&page={pag}")
        abiertas |= {i["title"].removeprefix("App: ").lower() for i in l}
        if len(l) < 100:
            break
        pag += 1
    nuevas = 0
    for r in pide(f"/search/repositories?q=topic:{ETIQUETA}&sort=updated&per_page=100")["items"]:
        if r["id"] in vistos or r["full_name"].lower() in abiertas or r["fork"] or nuevas >= 20:
            continue
        try:
            x, _ = mira(r["full_name"])
        except (Fallo, urllib.error.URLError, ValueError, KeyError, tarfile.TarError) as e:
            print("sin IPK válido:", r["full_name"], e)
            continue
        filas = [("App", f"{comentario_seguro(x['titulo'])} {x['version']}"), ("ID", x["id"]), ("Description", comentario_seguro(x["descripcion"])),
                 ("License", x["licencia"] or "none"), ("Stars / created", f"{x['estrellas']} / {x['creado']}"),
                 ("Background services", ", ".join(map(comentario_seguro, x["servicios"])) or "none"), ("Size", f"{x['tam'] / 1e6:.1f} MB"), ("SHA-256", x["sha"])]
        cuerpo = f"https://github.com/{x['proyecto']}\n\n| | |\n|---|---|\n" + "\n".join(f"| {a} | {b} |" for a, b in filas)
        cuerpo += "\n\nAdd the label `approved` to list this app, or `rejected` to discard it. Nothing is published until then."
        pide(f"/repos/{aqui}/issues", {"title": "App: " + x["proyecto"], "body": cuerpo, "labels": ["candidate"]})
        nuevas += 1
    print("candidatas nuevas:", nuevas)


def resolver(numero):
    aqui = os.environ["GITHUB_REPOSITORY"]
    i = pide(f"/repos/{aqui}/issues/{int(numero)}")
    puestas, proyecto = {e["name"] for e in i["labels"]}, i["title"].removeprefix("App: ").strip()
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
        motivo = aprueba(x)
        if motivo:
            raise SystemExit(motivo)
        texto = f"Listed as `{x['id']}`. New releases will be picked up automatically."
    else:
        sys.exit("falta la etiqueta approved o rejected")
    pide(f"/repos/{aqui}/issues/{int(numero)}/comments", {"body": texto})
    pide(f"/repos/{aqui}/issues/{int(numero)}", {"state": "closed"}, "PATCH")


BUSQUEDAS = (f"topic:{ETIQUETA}", "topic:webos-homebrew", "topic:webosbrew", "topic:lg-webos", "topic:webos-tv", "topic:webos", "topic:lgtv",
             "webos ipk in:name,description,readme", "lg webos in:name,description", "webos tv app in:name,description")
MAX_AVISOS = 15


def telegram(metodo, **datos):
    """Llama al bot. Un fallo nunca enseña la dirección, porque lleva la clave dentro."""
    try:
        r = urllib.request.Request(f"https://api.telegram.org/bot{os.environ['TELEGRAM_TOKEN']}/{metodo}", data=json.dumps(datos).encode(),
                                   headers={"Content-Type": "application/json", "User-Agent": "bazar-tv-index"})
        with urllib.request.urlopen(r, timeout=30) as x:
            return json.load(x)["result"]
    except urllib.error.HTTPError as e:
        motivo = f"HTTP {e.code}"
    except (urllib.error.URLError, OSError, ValueError, KeyError) as e:
        motivo = type(e).__name__
    raise Fallo(f"Telegram ({metodo}): {motivo}")


def sin_telegram():
    if os.environ.get("TELEGRAM_TOKEN") and re.fullmatch(r"\d{4,15}", os.environ.get("TELEGRAM_CHAT", "")):
        return False
    print("Telegram no está configurado: no se hace nada")
    return True


def ficha(x):
    return "\n".join(("🆕 " + x["titulo"] + " " + x["version"], x["descripcion"] or "(sin descripción)", "",
                      f"ID: {x['id']}", f"Licencia: {x['licencia'] or 'ninguna'} · Estrellas: {x['estrellas']} · Creado: {x['creado']}",
                      f"Servicios en segundo plano: {', '.join(x['servicios']) or 'ninguno'} · {x['tam'] / 1e6:.1f} MB",
                      f"https://github.com/{x['proyecto']}"))[:3500]


def avisa(x):
    # El botón lleva el número del proyecto y el principio de la huella: se aprueba ese archivo y no otro
    boton = lambda t, k: {"text": t, "callback_data": f"{k}:{x['num']}:{x['sha'][:16]}"}
    cats = [boton(nombre, c) for c, (nombre, _) in CATEGORIAS.items()]  # elegir categoría ya es aprobar: así basta con un toque
    telegram("sendMessage", chat_id=int(os.environ["TELEGRAM_CHAT"]), text=ficha(x) + "\n\n¿En qué categoría la añado?", link_preview_options={"is_disabled": True},
             reply_markup={"inline_keyboard": [cats[i:i + 3] for i in range(0, len(cats), 3)] + [[boton("❌ Descartar", "no")]]})


def buscar(carpeta):
    if sin_telegram():
        return
    f = Path(carpeta) / "vistos.json"
    vistos = set(lee(f, [])) | {x["num"] for x in lee(APPS, {}).values()} | {x["num"] for x in lee(RECHAZADOS, {}).values()}
    desde, enviados, probados = (datetime.now(timezone.utc) - timedelta(days=4)).strftime("%Y-%m-%d"), 0, set()
    for q in BUSQUEDAS:
        q = q if q.endswith(ETIQUETA) else f"{q} pushed:>={desde}"
        for r in pide(f"/search/repositories?per_page=100&sort=updated&q={urllib.parse.quote(q)}")["items"]:
            if enviados >= MAX_AVISOS or r["id"] in vistos or r["id"] in probados or r["fork"]:
                continue
            probados.add(r["id"])
            try:
                x, _ = mira(r["full_name"])
            except (Fallo, urllib.error.URLError, ValueError, KeyError, tarfile.TarError, EOFError, OSError):
                continue  # aún no publica un IPK: se volverá a mirar cuando tenga cambios
            avisa(x)
            vistos.add(r["id"])
            enviados += 1
    f.write_text(json.dumps(sorted(vistos)) + "\n")
    print("enviados por Telegram:", enviados)


def botones(carpeta):
    """Las pulsaciones esperan en Telegram hasta 24 horas; se confirman solo después de aplicarlas."""
    if sin_telegram():
        return
    yo, ultima, hechos = int(os.environ["TELEGRAM_CHAT"]), 0, 0
    for u in telegram("getUpdates", timeout=0, allowed_updates=["callback_query"]):
        ultima, q = u["update_id"], u.get("callback_query") or {}
        m = re.fullmatch(r"([a-z]{2,12}):(\d{1,12}):([0-9a-f]{16})", q.get("data") or "")
        if not m or (m[1] != "no" and m[1] not in CATEGORIAS) or q["from"]["id"] != yo or not q.get("message"):
            continue
        try:
            r = pide(f"/repositories/{m[2]}")
            if m[1] == "no":
                guarda(RECHAZADOS, {**lee(RECHAZADOS, {}), r["full_name"]: {"num": r["id"]}})
                texto = f"❌ Descartada: {r['full_name']}"
            else:
                x, _ = mira(r["full_name"])
                if not x["sha"].startswith(m[3]):
                    avisa(x)
                    texto = f"🔄 {r['full_name']} ha publicado otra versión: te la mando de nuevo"
                else:
                    motivo = aprueba(x, cat=m[1])
                    texto = f"⚠️ {r['full_name']}: {motivo}" if motivo else f"✅ Añadida en {CATEGORIAS[m[1]][0]}: {x['titulo']} ({r['full_name']})"
            hechos += 1
        except (Fallo, urllib.error.HTTPError, ValueError, KeyError, tarfile.TarError, EOFError) as e:
            texto = f"⚠️ No se pudo aplicar: {type(e).__name__}"
        try:
            telegram("editMessageText", chat_id=yo, message_id=q["message"]["message_id"], text=texto, link_preview_options={"is_disabled": True})
        except Fallo as e:
            print(e)
    if ultima:
        telegram("getUpdates", offset=ultima + 1, timeout=0)
    print("botones aplicados:", hechos)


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
        except (Fallo, urllib.error.URLError, ValueError, KeyError, tarfile.TarError, EOFError, OSError) as e:
            print("AVISO:", proyecto, "-", e)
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


if __name__ == "__main__":
    orden = {"candidatos": candidatos, "resolver": resolver, "buscar": buscar, "botones": botones, "construir": construir}.get(sys.argv[1] if len(sys.argv) > 1 else "")
    if not orden:
        sys.exit(__doc__)
    orden(*sys.argv[2:])

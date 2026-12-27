#!/usr/bin/env python3
"""Construye salida/tv.bazar.app_X.Y.Z.ipk y su .sha256.   Uso: python3 herramientas/construir.py"""
import argparse, hashlib, io, json, re, shutil, sys, tarfile, tempfile
from pathlib import Path
sys.dont_write_bytecode = True
RAIZ = Path(__file__).resolve().parents[1]; FUENTE = RAIZ / "fuente"
sys.path.insert(0, str(Path(__file__).parent))
import empaquetar_ipk, firmar
APP, SERVICIO = "tv.bazar.app", "tv.bazar.app.service"
SOLO_SERVICIO = {"service.js", "catalogo.js", "ipk.js", "repos.js", "tele.js", "novedades.js", "package.json", "services.json", "mis-repos.js", "categorias.js", "categorias.json", "emparejar.js", "movil.js", "manual.js", "red.js", "disco.js", "web"}

def error(m): sys.exit("ERROR: " + m)
def oculto(_, nombres): return [n for n in nombres if n.startswith(".") or n == "__pycache__" or n.endswith(("~", ".md", ".map"))]

def copia_servicio(destino):
    """Copia el servicio y le quita de raíz el modo simulado."""
    hay = {f.name for f in (FUENTE / "servicio").iterdir() if not f.name.startswith(".")}
    if hay != SOLO_SERVICIO: error(f"archivos inesperados o ausentes en fuente/servicio: {sorted(hay ^ SOLO_SERVICIO)}")
    shutil.copytree(FUENTE / "servicio", destino, ignore=oculto)
    f = Path(destino) / "service.js"; t, n = re.subn(r"^const SIM = .*$", "const SIM = false;", f.read_text(), flags=re.M)
    if n != 1: error("no se encontró la línea «const SIM = …» del servicio")
    f.write_text(t)

def version():
    info, paq = (json.loads((FUENTE / f).read_text()) for f in ("tele/appinfo.json", "servicio/package.json"))
    m = re.findall(r"\bVERSION = '([^']+)'", (FUENTE / "servicio/service.js").read_text())
    if len(m) != 1: error("no se encontró la constante VERSION del servicio")
    v = {"appinfo.json": info["version"], "package.json": paq["version"], "VERSION": m[0]}
    if len(set(v.values())) != 1: error(f"las versiones no coinciden: {v}")
    if not re.fullmatch(r"\d+\.\d+\.\d+", m[0]): error(f"versión no válida: {m[0]}")
    s = json.loads((FUENTE / "servicio/services.json").read_text())
    if info["id"] != APP or paq["name"] != SERVICIO or s["id"] != SERVICIO or s["services"][0]["name"] != SERVICIO: error("los identificadores no son los del contrato")
    return info, m[0]

LINEA_LLAVES = "const INCRUSTADAS = null;"

def llaves_incrustadas(prueba, ruta):
    """Las llaves públicas que irán dentro del servicio (lista). Sin ellas no hay IPK público; una prueba puede ir sin ellas."""
    if ruta and not prueba: error("--llaves solo se admite junto a --prueba")
    try: return firmar.cargar_publicas(ruta or FUENTE / "comun/llaves-publicas.json", 1 if prueba else 2)
    except firmar.ErrorFirma as e:
        if prueba: return []
        error(f"{e}\n       (para una compilación de prueba, que no se puede publicar: --prueba)")

def incrusta_llaves(serv, llaves, prueba):
    """Sustituye, una sola vez y exactamente, `const INCRUSTADAS = null;` de catalogo.js. Una prueba lleva la marca /*prueba*/."""
    f = Path(serv) / "catalogo.js"; t = f.read_text()
    if t.count(LINEA_LLAVES) != 1 or len(re.findall(r"^const INCRUSTADAS\b", t, re.M)) != 1:
        error(f"la línea «{LINEA_LLAVES}» debe aparecer exactamente una vez en fuente/servicio/catalogo.js (aparece {t.count(LINEA_LLAVES)})")
    if not llaves and not prueba: error("una versión pública necesita las llaves públicas")
    nueva = "const INCRUSTADAS = " + (json.dumps(llaves) if llaves else "null") + ";" + (" /*prueba*/" if prueba else "")
    f.write_text(t.replace(LINEA_LLAVES, nueva))

def copia_relevancia(app, serv):
    """fuente/comun/relevancia.js (si existe) va a la tele y a la web del servicio, como idiomas.js (también con --prueba)."""
    r = FUENTE / "comun/relevancia.js"
    if r.is_file():
        for d in (app, serv / "web"): shutil.copy(r, d / "relevancia.js")

def main(argv=None):
    ap = argparse.ArgumentParser(description="Construye el IPK de Bazar TV")
    ap.add_argument("--prueba", action="store_true", help="IPK de prueba (marcado; publicar.py lo rechaza); puede ir sin llaves públicas")
    ap.add_argument("--llaves", help="solo con --prueba: otro llaves-publicas.json")
    args = ap.parse_args(argv)
    info, v = version()
    llaves = llaves_incrustadas(args.prueba, args.llaves)
    with tempfile.TemporaryDirectory(prefix="bazar-construir-") as t:
        app, serv = Path(t) / "app", Path(t) / "servicio"
        shutil.copytree(FUENTE / "tele", app, ignore=oculto)
        for f in ("Exo2.ttf", "Exo2-OFL.txt", "idiomas.js"):
            if (app / f).exists(): error(f"{f} está repetido en fuente/tele")
            shutil.copy(FUENTE / "comun" / f, app / f)
        for c in ("main", "icon", "largeIcon", "splashBackground", "bgImage"):
            if (c in info or c in ("main", "icon")) and not (app / str(info.get(c, "?"))).is_file(): error(f"appinfo.json: falta el archivo de «{c}» ({info.get(c)})")
        copia_servicio(serv)
        shutil.copy(FUENTE / "comun" / "idiomas.js", serv / "web")
        incrusta_llaves(serv, llaves, args.prueba); copia_relevancia(app, serv)
        salida = RAIZ / "salida" / f"{APP}_{v}{'-prueba' if args.prueba else ''}.ipk"; salida.parent.mkdir(exist_ok=True)
        empaquetar_ipk.main(app, salida, serv)
    b = salida.read_bytes(); nombres, p = [], 8
    while p < len(b):  # se relee lo escrito para comprobar el contenido final
        n = int(b[p + 48:p + 58])
        if b[p:p + 16].strip() == b"data.tar.gz": nombres = tarfile.open(fileobj=io.BytesIO(b[p + 60:p + 60 + n])).getnames()
        p += 60 + n + n % 2
    mal = [x for x in nombres if re.search(r"tests?/|/\.[^/]|__pycache__", x[1:])]
    if mal or not any(x.endswith("/Exo2-OFL.txt") for x in nombres): error(f"contenido inesperado en el IPK: {mal}")
    h = hashlib.sha256(b).hexdigest(); salida.with_name(salida.name + ".sha256").write_text(f"{h}  {salida.name}\n")
    print("\n".join(sorted(nombres))); print("sha256", h)

if __name__ == "__main__": main()

#!/usr/bin/env python3
"""Construye salida/webos4/bazar-tv-webos4.ipk (y su .sha256), la versión para webOS 4.x.
Antes, una vez: cd webos4 && npm ci.   Uso: python3 webos4/construir.py [--carpetas DESTINO]"""
import hashlib, os, shutil, subprocess, sys, tempfile
from pathlib import Path
sys.dont_write_bytecode = True
AQUI = Path(__file__).resolve().parent; RAIZ = AQUI.parent; sys.path.insert(0, str(RAIZ / "herramientas"))
import construir as C

def prepara(app, serv, sim=False, prueba=False):
    shutil.copytree(C.FUENTE / "tele", app, ignore=C.oculto)
    for f in ("Exo2.ttf", "Exo2-OFL.txt", "idiomas.js"): shutil.copy(C.FUENTE / "comun" / f, app / f)
    if sim: shutil.copytree(C.FUENTE / "servicio", serv, ignore=C.oculto)  # con el modo simulado, para las pruebas
    else: C.copia_servicio(serv); C.incrusta_llaves(serv, C.llaves_incrustadas(prueba, None), prueba)  # prueba: sin llaves públicas, solo para las pruebas
    shutil.copy(C.FUENTE / "comun/idiomas.js", serv / "web"); C.copia_relevancia(app, serv)
    subprocess.check_call(["node", str(AQUI / "convierte.js"), str(app), str(serv)], env=dict(os.environ, **({"BAZAR_PARA_PRUEBAS": "1"} if sim else {})))

if __name__ == "__main__":
    _, v = C.version()
    if "--carpetas" in sys.argv:  # para las pruebas: fuente/{tele,servicio,comun} ya convertidas
        d = Path(sys.argv[sys.argv.index("--carpetas") + 1]); shutil.rmtree(d, ignore_errors=True); d.mkdir(parents=True)
        prepara(d / "tele", d / "servicio", True); shutil.copytree(C.FUENTE / "comun", d / "comun")
        if "--real" in sys.argv: prepara(d / "tele-real", d / "servicio-real", prueba=True)  # el servicio tal como va en el IPK (sin modo simulado)
        sys.exit()
    with tempfile.TemporaryDirectory() as t:
        t = Path(t); prepara(t / "app", t / "servicio"); (t / "ipk").mkdir()
        subprocess.check_call([str(AQUI / "node_modules/.bin/ares-package"), "--no-minify", str(t / "app"), str(t / "servicio"), "-o", str(t / "ipk")])
        salida = RAIZ / "salida" / "webos4" / "bazar-tv-webos4.ipk"; salida.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy(next((t / "ipk").glob("*.ipk")), salida)
    h = hashlib.sha256(salida.read_bytes()).hexdigest(); salida.with_name(salida.name + ".sha256").write_text(f"{h}  {salida.name}\n")
    print(salida, v, salida.stat().st_size, h)

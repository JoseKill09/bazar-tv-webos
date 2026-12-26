#!/usr/bin/env python3
"""Construye salida/tv.bazar.app_X.Y.Z_webos4.ipk, la versión para webOS 4.x.
Antes, una vez: cd webos4 && npm ci.   Uso: python3 webos4/construir.py [--carpetas DESTINO]"""
import hashlib, shutil, subprocess, sys, tempfile
from pathlib import Path
sys.dont_write_bytecode = True
AQUI = Path(__file__).resolve().parent; RAIZ = AQUI.parent; sys.path.insert(0, str(RAIZ / "herramientas"))
import construir as C

def prepara(app, serv, sim=False):
    shutil.copytree(C.FUENTE / "tele", app, ignore=C.oculto)
    for f in ("Exo2.ttf", "Exo2-OFL.txt", "idiomas.js"): shutil.copy(C.FUENTE / "comun" / f, app / f)
    if sim: shutil.copytree(C.FUENTE / "servicio", serv, ignore=C.oculto)  # con el modo simulado, para las pruebas
    else: C.copia_servicio(serv); C.incrusta_llaves(serv, C.llaves_incrustadas(False, None), False)
    shutil.copy(C.FUENTE / "comun/idiomas.js", serv / "web"); C.copia_relevancia(app, serv)
    subprocess.check_call(["node", str(AQUI / "convierte.js"), str(app), str(serv)])

if __name__ == "__main__":
    _, v = C.version()
    if "--carpetas" in sys.argv:  # para las pruebas: fuente/{tele,servicio,comun} ya convertidas
        d = Path(sys.argv[sys.argv.index("--carpetas") + 1]); shutil.rmtree(d, ignore_errors=True); d.mkdir(parents=True)
        prepara(d / "tele", d / "servicio", True); shutil.copytree(C.FUENTE / "comun", d / "comun"); sys.exit()
    with tempfile.TemporaryDirectory() as t:
        t = Path(t); prepara(t / "app", t / "servicio"); (t / "ipk").mkdir()
        subprocess.check_call([str(AQUI / "node_modules/.bin/ares-package"), "--no-minify", str(t / "app"), str(t / "servicio"), "-o", str(t / "ipk")])
        salida = RAIZ / "salida" / f"{C.APP}_{v}_webos4.ipk"; salida.parent.mkdir(exist_ok=True)
        shutil.copy(next((t / "ipk").glob("*.ipk")), salida)
    print(salida, salida.stat().st_size, hashlib.sha256(salida.read_bytes()).hexdigest())

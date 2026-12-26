#!/usr/bin/env python3
"""Convierte el servicio para webOS 4.x en DESTINO/{servicio,comun}. La interfaz aún no se convierte, así que no se crea ningún IPK.
Antes, una vez: cd webos4 && npm ci.   Uso: python3 webos4/construir.py --carpetas DESTINO"""
import argparse, shutil, subprocess, sys
from pathlib import Path
sys.dont_write_bytecode = True
AQUI = Path(__file__).resolve().parent; RAIZ = AQUI.parent; sys.path.insert(0, str(RAIZ / "herramientas"))
import construir as C

if __name__ == "__main__":
    ap = argparse.ArgumentParser(); ap.add_argument("--carpetas", required=True, help="carpeta nueva donde dejar el resultado")
    d = Path(ap.parse_args().carpetas)
    if d.exists(): C.error(f"{d} ya existe")
    d.mkdir(parents=True); serv = d / "servicio"
    shutil.copytree(C.FUENTE / "servicio", serv, ignore=C.oculto)  # con el modo simulado, para las pruebas
    shutil.copy(C.FUENTE / "comun/idiomas.js", serv / "web"); C.copia_relevancia(serv / "web", serv)
    shutil.copytree(C.FUENTE / "comun", d / "comun")
    subprocess.check_call(["node", str(AQUI / "convierte.js"), str(serv)])

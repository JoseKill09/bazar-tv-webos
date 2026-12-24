#!/usr/bin/env python3
"""Prepara los archivos de una release en salida/release/. No sube nada a ningún sitio.

Uso: python3 herramientas/publicar.py
Deja el IPK, su huella, repo.json (lo que lee Bazar TV para actualizarse), el manifiesto y el icono.
"""
import hashlib, json, shutil, subprocess, sys
from pathlib import Path

RAIZ = Path(__file__).resolve().parent.parent
CUENTA = "JoseKill09/bazar-tv-webos"
ARCHIVO = "bazar-tv.ipk"
RESUMEN = "Unofficial webOS app store for LG TVs: browse, install and update homebrew apps. No root required."


def main():
    # En la copia de trabajo, la release sale de la carpeta ya filtrada para publicar
    if (RAIZ / "herramientas/exportar.py").exists():
        subprocess.run([sys.executable, str(RAIZ / "herramientas/exportar.py")], check=True)
        copia = RAIZ / "publicar"
        subprocess.run([sys.executable, str(copia / "herramientas/publicar.py")], check=True, stdout=subprocess.DEVNULL)
        shutil.rmtree(RAIZ / "salida/release", ignore_errors=True)
        shutil.copytree(copia / "salida/release", RAIZ / "salida/release")
        shutil.rmtree(copia / "salida")
        print(f"Release pública preparada en {RAIZ / 'salida/release'}")
        return
    mios = (RAIZ / "fuente/servicio/mis-repos.js").read_text()
    if not mios.rstrip().endswith("module.exports = [];"):
        sys.exit("ERROR: fuente/servicio/mis-repos.js lleva tus repositorios; una versión pública tiene que ir con la lista vacía.")
    subprocess.run([sys.executable, str(RAIZ / "herramientas/construir.py")], check=True, stdout=subprocess.DEVNULL)
    v = json.loads((RAIZ / "fuente/tele/appinfo.json").read_text())["version"]
    ipk = RAIZ / "salida" / f"tv.bazar.app_{v}.ipk"
    datos = ipk.read_bytes()
    sha = hashlib.sha256(datos).hexdigest()
    destino = RAIZ / "salida" / "release"
    if destino.exists():
        shutil.rmtree(destino)
    destino.mkdir(parents=True)
    shutil.copy(ipk, destino / ARCHIVO)  # nombre fijo: así sirve el enlace releases/latest/download/…
    (destino / (ARCHIVO + ".sha256")).write_text(f"{sha}  {ARCHIVO}\n")
    shutil.copy(RAIZ / "fuente/tele/icono-130.png", destino / "icon.png")
    etiqueta = "v" + v.removesuffix(".0")  # 1.0.0 se publica como v1.0
    base = f"https://github.com/{CUENTA}/releases/download/{etiqueta}/"
    web = f"https://github.com/{CUENTA}"
    manifiesto = {
        "id": "tv.bazar.app", "version": v, "type": "web", "title": "Bazar TV", "appDescription": RESUMEN,
        "iconUri": base + "icon.png", "sourceUrl": web, "rootRequired": False,
        "ipkUrl": base + ARCHIVO, "ipkHash": {"sha256": sha}, "ipkSize": len(datos),
    }
    repo = {"paging": {"page": 1, "count": 1, "maxPage": 1, "itemsTotal": 1}, "packages": [{
        "id": "tv.bazar.app", "title": "Bazar TV", "iconUri": base + "icon.png", "shortDescription": RESUMEN,
        "manifestUrl": base + "tv.bazar.app.manifest.json", "manifest": manifiesto,
    }]}
    for nombre, contenido in (("tv.bazar.app.manifest.json", manifiesto), ("repo.json", repo)):
        (destino / nombre).write_text(json.dumps(contenido, indent=2) + "\n")
    (RAIZ / "docs").mkdir(exist_ok=True)
    (RAIZ / "docs/r.json").write_text(json.dumps(repo, indent=2) + "\n")  # dirección corta para Homebrew Channel
    print(f"Release {etiqueta} preparada en {destino}")
    for f in sorted(destino.iterdir()):
        print(f"  {f.name}  ({f.stat().st_size} bytes)")


if __name__ == "__main__":
    main()

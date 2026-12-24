#!/usr/bin/env python3
"""Prepara los archivos de una release en salida/release/. No sube nada a ningún sitio.

Uso: python3 herramientas/publicar.py
La release lleva solo el IPK. En docs/ quedan r.json (lo que leen Bazar TV y Homebrew Channel) y el manifiesto:
r.json se sube DESPUÉS de publicar la release, porque ya anuncia el IPK nuevo.
"""
import hashlib, json, shutil, subprocess, sys
from pathlib import Path

RAIZ = Path(__file__).resolve().parent.parent
CUENTA = "JoseKill09/bazar-tv-webos"
ARCHIVO = "bazar-tv.ipk"
RESUMEN = "Unofficial webOS app store for LG TVs: browse, install and update homebrew apps. No root required."


def main():
    mios = (RAIZ / "fuente/servicio/mis-repos.js").read_text()
    if not mios.rstrip().endswith("module.exports = [];"):
        sys.exit("ERROR: fuente/servicio/mis-repos.js debe llevar la lista vacía para publicar.")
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
    etiqueta = "v" + v.removesuffix(".0")  # 1.0.0 se publica como v1.0
    base = f"https://github.com/{CUENTA}/releases/download/{etiqueta}/"
    web = f"https://github.com/{CUENTA}"
    docs = f"https://raw.githubusercontent.com/{CUENTA}/main/docs/"
    manifiesto = {
        "id": "tv.bazar.app", "version": v, "type": "web", "title": "Bazar TV", "appDescription": RESUMEN,
        "iconUri": docs + "img/icon.png", "sourceUrl": web, "rootRequired": False,
        "ipkUrl": base + ARCHIVO, "ipkHash": {"sha256": sha}, "ipkSize": len(datos),
    }
    repo = {"paging": {"page": 1, "count": 1, "maxPage": 1, "itemsTotal": 1}, "packages": [{
        "id": "tv.bazar.app", "title": "Bazar TV", "iconUri": docs + "img/icon.png", "shortDescription": RESUMEN,
        "manifestUrl": docs + "tv.bazar.app.manifest.json", "manifest": manifiesto,
    }]}
    (RAIZ / "docs").mkdir(exist_ok=True)
    for nombre, contenido in (("tv.bazar.app.manifest.json", manifiesto), ("r.json", repo)):
        (RAIZ / "docs" / nombre).write_text(json.dumps(contenido, indent=2) + "\n")
    print(f"Release {etiqueta} preparada en {destino}")
    for f in sorted(destino.iterdir()):
        print(f"  {f.name}  ({f.stat().st_size} bytes)")


if __name__ == "__main__":
    main()

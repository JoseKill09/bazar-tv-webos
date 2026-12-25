#!/usr/bin/env python3
"""Prepara los archivos de una release en salida/release/. No sube nada a ningún sitio.

Uso: python3 herramientas/publicar.py
Sin firma válida o sin versión mayor que la ya publicada, se detiene. Con --apk app.apk prepara en cambio la release de Android
(firma el APK, crea docs/android.json y deja salida/release-android/bazar-tv.apk).
La release lleva solo el IPK. En docs/ quedan r.json (lo que leen Bazar TV y Homebrew Channel) y el manifiesto:
r.json se sube DESPUÉS de publicar la release, porque ya anuncia el IPK nuevo.
"""
import argparse, hashlib, json, shutil, subprocess, sys
from pathlib import Path
sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parent))
import firmar

RAIZ = Path(__file__).resolve().parent.parent
CUENTA = "JoseKill09/bazar-tv-webos"
ARCHIVO = "bazar-tv.ipk"
RESUMEN = "Unofficial webOS app store for LG TVs: browse, install and update homebrew apps. No root required."


def main(argv=None):
    ap = argparse.ArgumentParser(description="Prepara una release firmada. No sube nada.")
    ap.add_argument("--llave", default="principal", help="principal (por defecto), reserva o ruta a la llave")
    ap.add_argument("--apk", help="en vez del IPK, prepara la release de Android con este APK sin firmar")
    ap.add_argument("--ya-firmado", action="store_true", help="el APK ya está firmado con el almacén de Android")
    ap.add_argument("--notas-en"), ap.add_argument("--notas-es")
    ap.add_argument("--anterior", help="r.json (o android.json) ya publicado, para exigir una versión mayor")
    args = ap.parse_args(argv)
    try:
        preparar(args)
    except firmar.ErrorFirma as e:
        sys.exit(f"ERROR: {e}")


def preparar(args):
    if args.apk:
        return preparar_android(args)
    mios = (RAIZ / "fuente/servicio/mis-repos.js").read_text()
    if not mios.rstrip().endswith("module.exports = [];"):
        sys.exit("ERROR: fuente/servicio/mis-repos.js debe llevar la lista vacía para publicar.")
    subprocess.run([sys.executable, str(RAIZ / "herramientas/construir.py")], check=True, stdout=subprocess.DEVNULL)
    v = json.loads((RAIZ / "fuente/tele/appinfo.json").read_text())["version"]
    ipk = RAIZ / "salida" / f"tv.bazar.app_{v}.ipk"
    datos = ipk.read_bytes()
    sha = hashlib.sha256(datos).hexdigest()
    # Antes de escribir nada: llaves de verdad dentro del IPK, versión mayor y firma que se verifica
    publicas = firmar.cargar_publicas(RAIZ / "fuente/comun/llaves-publicas.json", 2)
    ver, incrustadas, prueba = firmar.ipk_info(ipk)
    if prueba or incrustadas != publicas or ver != v:
        raise firmar.ErrorFirma("el IPK no es una compilación pública válida (de prueba, o sin las llaves públicas del proyecto)")
    firmar.exigir_mayor(v, firmar.leer_anterior(args.anterior or RAIZ / "docs/r.json", "r"), "IPK")
    firma = firmar.firmar_texto(firmar.texto_tele(v, sha), firmar.ruta_llave(args.llave), publicas)
    destino = RAIZ / "salida" / "release"
    if destino.exists():
        shutil.rmtree(destino)
    destino.mkdir(parents=True)
    shutil.copy(ipk, destino / ARCHIVO)  # nombre fijo: así sirve el enlace releases/latest/download/…
    etiqueta = escribir_docs_tele(RAIZ / "docs", v, sha, len(datos), firma)
    print(f"Release {etiqueta} preparada en {destino}")
    for f in sorted(destino.iterdir()):
        print(f"  {f.name}  ({f.stat().st_size} bytes)")


def escribir_docs_tele(docs, v, sha, tam, firma):
    """r.json y manifiesto que anuncian el IPK. Devuelve la etiqueta de la release."""
    etiqueta = "v" + v.removesuffix(".0")  # 1.0.0 se publica como v1.0
    base = f"https://github.com/{CUENTA}/releases/download/{etiqueta}/"
    web = f"https://github.com/{CUENTA}"
    crudo = f"https://raw.githubusercontent.com/{CUENTA}/main/docs/"
    manifiesto = {
        "id": "tv.bazar.app", "version": v, "type": "web", "title": "Bazar TV", "appDescription": RESUMEN,
        "iconUri": crudo + "img/icon.png", "sourceUrl": web, "rootRequired": False,
        "ipkUrl": base + ARCHIVO, "ipkHash": {"sha256": sha}, "ipkSize": tam, "firma": firma,
    }
    repo = {"paging": {"page": 1, "count": 1, "maxPage": 1, "itemsTotal": 1}, "packages": [{
        "id": "tv.bazar.app", "title": "Bazar TV", "iconUri": crudo + "img/icon.png", "shortDescription": RESUMEN,
        "manifestUrl": crudo + "tv.bazar.app.manifest.json", "manifest": manifiesto,
    }]}
    docs.mkdir(parents=True, exist_ok=True)
    for nombre, contenido in (("tv.bazar.app.manifest.json", manifiesto), ("r.json", repo)):
        (docs / nombre).write_text(json.dumps(contenido, indent=2) + "\n")
    return etiqueta


def preparar_android(args):
    publicas = RAIZ / "fuente/comun/llaves-publicas.json"
    firmar.cargar_publicas(publicas, 2)
    app = next((d / "bazar-tv-android" for d in (RAIZ.parent, RAIZ.parent.parent) if (d / "bazar-tv-android").is_dir()), RAIZ.parent / "bazar-tv-android")
    j = firmar.preparar_android(args.apk, RAIZ / "salida/release-android", RAIZ / "docs", firmar.ruta_llave(args.llave), args.notas_en, args.notas_es,
                                publicas, app / "app/src/main/assets/llaves-publicas.json",
                                anterior=args.anterior or RAIZ / "docs/android.json", ya_firmado=args.ya_firmado)
    print(f"Release Android v{j['versionName']} (código {j['versionCode']}) preparada en {RAIZ / 'salida/release-android'}")


if __name__ == "__main__":
    main()

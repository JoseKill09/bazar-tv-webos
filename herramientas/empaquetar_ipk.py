#!/usr/bin/env python3
"""Empaqueta una app webOS (y sus servicios) en un IPK, sin ares-cli.
Uso: empaquetar_ipk.py <carpeta_app> <salida.ipk> [<carpeta_servicio> ...]"""
import gzip, io, json, sys, tarfile
from pathlib import Path

def tgz(entradas):
    b = io.BytesIO()
    # sin fecha: el mismo código da siempre el mismo archivo y la misma huella
    with gzip.GzipFile(fileobj=b, mode="wb", filename="", mtime=0) as z, tarfile.open(fileobj=z, mode="w", format=tarfile.GNU_FORMAT) as t:
        vistos = set()
        for nombre, datos in entradas:
            partes = nombre.split("/")[:-1]
            for i in range(1, len(partes) + 1):
                d = "/".join(partes[:i])
                if d not in vistos:
                    vistos.add(d); x = tarfile.TarInfo("./" + d); x.type = tarfile.DIRTYPE; x.mode = 0o755; t.addfile(x)
            x = tarfile.TarInfo("./" + nombre); x.size = len(datos); x.mode = 0o644; t.addfile(x, io.BytesIO(datos))
    return b.getvalue()

def arbol(carpeta, destino):
    c = Path(carpeta)
    return [(f"{destino}/{f.relative_to(c)}", f.read_bytes()) for f in sorted(c.rglob("*")) if f.is_file()]

def main(app, salida, *servicios):
    info = json.loads((Path(app) / "appinfo.json").read_text()); ident = info["id"]
    ents = arbol(app, f"usr/palm/applications/{ident}"); ids = []
    for s in servicios:
        sid = json.loads((Path(s) / "services.json").read_text())["id"]; ids.append(sid)
        ents += arbol(s, f"usr/palm/services/{sid}")
    pk = {"id": ident, "version": info["version"], "app": ident}
    if ids: pk["services"] = ids
    ents.append((f"usr/palm/packages/{ident}/packageinfo.json", json.dumps(pk, indent=2).encode()))
    tam = sum(len(d) for _, d in ents)
    ctl = (f"Package: {ident}\nVersion: {info['version']}\nSection: misc\nPriority: optional\nArchitecture: all\n"
           f"Installed-Size: {tam}\nMaintainer: N/A <nobody@example.com>\nDescription: This is a webOS application.\n"
           "webOS-Package-Format-Version: 2\nwebOS-Packager-Version: x.y.x\n").encode()
    out = b"!<arch>\n"
    for n, d in (("debian-binary", b"2.0\n"), ("control.tar.gz", tgz([("control", ctl)])), ("data.tar.gz", tgz(ents))):
        out += f"{n:<16}{0:<12}{0:<6}{0:<6}{'100644':<8}{len(d):<10}`\n".encode() + d + (b"\n" if len(d) % 2 else b"")
    Path(salida).write_bytes(out); print(salida, len(out), "bytes")

if __name__ == "__main__": main(*sys.argv[1:])

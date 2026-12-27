#!/usr/bin/env python3
"""Ejecuta los tests del servicio en contenedores temporales SIN RED.
El ejecutor (node:test) corre siempre en Node 22; el SERVICIO se lanza con el node de la versión elegida (se extrae de su imagen),
y los módulos que los tests cargan en proceso se prueban además dentro de cada Node (tests/servicio/compat/).
Uso: python3 tests/servicio/ejecutar.py [--node 12.21.0|16.20.2|20.12.2|22|todas] [filtro de nombre]"""
import argparse, re, subprocess, sys, tempfile
from pathlib import Path
sys.dont_write_bytecode = True
RAIZ = Path(__file__).resolve().parents[2]; sys.path.insert(0, str(RAIZ / "tests/sim"))
import genera
VERSIONES = ["12.21.0", "16.20.2", "20.12.2", "22"]
ap = argparse.ArgumentParser(); ap.add_argument("--node", default="22", help="versión de Node del servicio, o «todas»"); ap.add_argument("filtro", nargs="?"); ap.add_argument("-v", "--verboso", action="store_true"); a = ap.parse_args()
elegidas = VERSIONES if a.node == "todas" else [v for v in VERSIONES if v == a.node or v.split(".")[0] == a.node]
if not elegidas: sys.exit(f"versión desconocida: {a.node} (usa {', '.join(VERSIONES)} o todas)")
def cuenta(t, k):
    m = re.findall(rf"^ℹ {k} (\d+)", t, flags=re.M); return sum(map(int, m))
def corre(cmd):
    r = subprocess.run(cmd, capture_output=True, text=True, errors="replace"); t = r.stdout + r.stderr
    if a.verboso or r.returncode: print("\n".join(l for l in t.splitlines() if a.verboso or re.match(r"^(✖|\s+(Assertion|Error)|\s+at /bazar|ℹ (tests|pass|fail)|.*FALLO)", l) or "failing" in l))
    return r.returncode, t
tabla = []
with tempfile.TemporaryDirectory(prefix="bazar-tests-") as t:
    genera.genera(Path(t) / "generado")
    # La parte «real» usa el servicio con el mismo cambio que hace construir.py
    sys.path.insert(0, str(RAIZ / "herramientas"))
    import construir
    construir.copia_servicio(Path(t) / "servicio")
    for v in elegidas:
        extra, env = [], []
        if v != "22":  # el node de esa imagen, montado en el contenedor del ejecutor para lanzar con él el servicio
            d = Path(t) / f"nodo-{v}"; d.mkdir()
            if subprocess.call(["docker", "run", "--rm", "-v", f"{d}:/salida", f"node:{v}-slim", "cp", "/usr/local/bin/node", "/salida/node"]): sys.exit(f"no se pudo sacar node {v}")
            extra = ["-v", f"{d}/node:/nodo/node:ro"]; env = ["-e", "NODE_SERVICIO=/nodo/node"]
        base = ["docker", "run", "--rm", "--init", "--network", "none", "-v", f"{RAIZ}/fuente:/bazar/fuente:ro", "-v", f"{RAIZ}/tests:/bazar/tests:ro", "-v", f"{t}:/t:ro", *extra,
                "-e", "SIM_GENERADO=/t/generado", "-e", "SERVICIO=/t/servicio", *env, "node:22-slim", "node", "--test", "--test-reporter=spec"]
        if a.filtro: base.append("--test-name-pattern=" + a.filtro)
        print(f"=== Node {v} ===", flush=True); p = f = 0; fallos = []
        for grupo in (["catalogo", "ipk", "novedades", "servicio", "ampliacion", "copia", "nuevo", "raiz", "seguridad", "tanda2", "espacio"], ["real/tele"]):
            c, s = corre(base + [f"/bazar/tests/servicio/{g}.test.js" for g in grupo]); p += cuenta(s, "pass"); f += cuenta(s, "fail")
            fallos += [re.sub(r' \(\d.*', '', l[2:].strip()) for l in s.splitlines() if l.startswith('✖') and 'failing' not in l]
        # Módulos y red.js dentro del propio Node
        c, s = corre(["docker", "run", "--rm", "--init", "--network", "none", "-v", f"{RAIZ}/fuente:/bazar/fuente:ro", "-v", f"{RAIZ}/tests:/bazar/tests:ro", "-e", "SIM_GENERADO=/t/generado", "-v", f"{t}:/t:ro",
                      f"node:{v}-slim", "node", "/bazar/tests/servicio/compat/principal.js"])
        m = re.search(r"COMPAT (\d+)/(\d+)", s); cp_, ct = (int(m.group(1)), int(m.group(2))) if m else (0, 0)
        cf = re.findall(r"^FALLO (.*)$", s, flags=re.M) or ([] if m else ["el script no terminó"])
        tabla.append((v, p, p + f, sorted(set(fallos)), cp_, ct, cf))
print("\nNode      | node:test (servicio) | compat (módulos + red.js)")
for v, p, tt, fallos, cp_, ct, cf in tabla:
    print(f"{v:9} | {p}/{tt}".ljust(32) + f"| {cp_}/{ct}")
    for x in fallos: print("    ✖", x)
    for x in cf: print("    ✖ compat:", x)
sys.exit(1 if any(tt != p or fallos or cf or cp_ != ct for v, p, tt, fallos, cp_, ct, cf in tabla) else 0)

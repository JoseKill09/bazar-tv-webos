#!/usr/bin/env python3
"""Arranca Bazar TV simulada en un contenedor temporal (no toca ninguna tele).
Uso: python3 tests/sim/lanzar.py [--internet] [--fondo] [--nombre bazar-tv-sim]
  Interfaz:  http://127.0.0.1:8080/?api=http://127.0.0.1:8787
  --internet usa los repositorios reales de repos.js; instalar sigue siendo simulado.
  --fondo    lo deja en segundo plano; se para con: docker stop bazar-tv-sim
Desde otro contenedor (Playwright): docker run --rm --network container:bazar-tv-sim … y las mismas direcciones."""
import argparse, subprocess, sys, tempfile
from pathlib import Path
sys.dont_write_bytecode = True; sys.path.insert(0, str(Path(__file__).parent))
import genera
RAIZ = Path(__file__).resolve().parents[2]
p = argparse.ArgumentParser(); p.add_argument("--internet", action="store_true"); p.add_argument("--fondo", action="store_true"); p.add_argument("--nombre", default="bazar-tv-sim"); a = p.parse_args()
t = tempfile.mkdtemp(prefix="bazar-sim-"); genera.genera(t)  # queda en /tmp: en segundo plano el contenedor lo sigue usando
o = ["docker", "run", "--rm", "--init", "--name", a.nombre, "-p", "127.0.0.1:8787:8787", "-p", "127.0.0.1:8080:8080",
     "-v", f"{RAIZ}/fuente:/bazar/fuente:ro", "-v", f"{RAIZ}/tests/sim:/bazar/sim:ro", "-v", f"{t}:/generado:ro", "-e", "SIM_GENERADO=/generado", "-e", "SIM_FUENTE=/bazar/fuente"]
if a.internet: o += ["-e", "SIM_INTERNET=1"]
if a.fondo: o.append("-d")
print("Interfaz: http://127.0.0.1:8080/?api=http://127.0.0.1:8787", flush=True)
sys.exit(subprocess.call(o + ["node:22-slim", "node", "/bazar/sim/conjunto.js"]))

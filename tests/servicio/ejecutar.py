#!/usr/bin/env python3
"""Ejecuta los tests del servicio en contenedores temporales SIN RED (node:22-slim).
Uso: python3 tests/servicio/ejecutar.py [filtro de nombre]"""
import re, subprocess, sys, tempfile
from pathlib import Path
sys.dont_write_bytecode = True
RAIZ = Path(__file__).resolve().parents[2]; sys.path.insert(0, str(RAIZ / "tests/sim"))
import genera
fallos = 0
with tempfile.TemporaryDirectory(prefix="bazar-tests-") as t:
    genera.genera(Path(t) / "generado")
    # La parte «real» usa el servicio con el mismo cambio que hace construir.py
    sys.path.insert(0, str(RAIZ / "herramientas"))
    import construir
    construir.copia_servicio(Path(t) / "servicio")
    base = ["docker", "run", "--rm", "--init", "--network", "none", "-v", f"{RAIZ}/fuente:/bazar/fuente:ro", "-v", f"{RAIZ}/tests:/bazar/tests:ro", "-v", f"{t}:/t:ro",
            "-e", "SIM_GENERADO=/t/generado", "-e", "SERVICIO=/t/servicio", "node:22-slim", "node", "--test", "--test-reporter=spec"]
    if len(sys.argv) > 1: base.append("--test-name-pattern=" + sys.argv[1])
    for grupo in (["catalogo", "ipk", "novedades", "servicio", "ampliacion", "copia", "nuevo", "raiz", "seguridad", "tanda2"], ["real/tele"]):
        fallos |= subprocess.call(base + [f"/bazar/tests/servicio/{g}.test.js" for g in grupo])
sys.exit(1 if fallos else 0)

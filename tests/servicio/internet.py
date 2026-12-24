#!/usr/bin/env python3
"""Prueba real de solo lectura con Internet (no instala nada).   Uso: python3 tests/servicio/internet.py [n.º de IPK, 5]"""
import subprocess, sys
from pathlib import Path
R = Path(__file__).resolve().parents[2]
sys.exit(subprocess.call(["docker", "run", "--rm", "--init", "-v", f"{R}/fuente:/bazar/fuente:ro", "-v", f"{R}/tests:/bazar/tests:ro", "-e", "SIM_FUENTE=/bazar/fuente",
                          "-e", f"IPKS={int(sys.argv[1]) if len(sys.argv) > 1 else 5}", "node:22-slim", "node", "/bazar/tests/servicio/internet.js"]))

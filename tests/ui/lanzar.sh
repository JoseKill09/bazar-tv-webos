#!/bin/sh
# Prueba la interfaz en Docker. Uso: tests/ui/lanzar.sh [prueba_ui.py|generar_iconos.py]
# El paquete de Python no viene en la imagen: se instala una vez en ~/.cache/bazar-ui.
R=$(cd "$(dirname "$0")/../.." && pwd); D="$HOME/.cache/bazar-ui"; mkdir -p "$D"
exec docker run --rm --init --ipc=host $RED -v "$R:/bazar" -v "$D:/deps" -e PYTHONPATH=/deps -e PYTHONDONTWRITEBYTECODE=1 mcr.microsoft.com/playwright/python:v1.49.1-noble \
  sh -c '[ -d /deps/PIL ] || pip install -q --target /deps playwright==1.49.0 pillow 2>&1 | grep -v WARNING; python3 -u /bazar/tests/ui/'"${1:-prueba_ui.py} $2 $3 $4"

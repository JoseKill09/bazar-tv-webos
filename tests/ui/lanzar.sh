#!/bin/sh
# Prueba la interfaz en Docker. Uso: tests/ui/lanzar.sh [prueba_ui.py|prueba_movil.py]
# Otro navegador: NAVEGADOR=/ruta/chrome-linux (carpeta con «chrome»; se monta en solo lectura) y CAPTURAS=/ruta/carpeta (opcional).
# El paquete de Python no viene en la imagen: se instala una vez en ~/.cache/bazar-ui.
R=$(cd "$(dirname "$0")/../.." && pwd); D="$HOME/.cache/bazar-ui"; mkdir -p "$D"
NAV=""; [ -n "$NAVEGADOR" ] && NAV="-v $NAVEGADOR:/nav:ro -e BAZAR_CHROME=/nav/chrome"
[ -n "$CAPTURAS" ] && mkdir -p "$CAPTURAS" && NAV="$NAV -v $CAPTURAS:/cap -e BAZAR_CAP=/cap/"
exec docker run --rm --init --ipc=host $RED $NAV -v "$R:/bazar" -v "$D:/deps" -e PYTHONPATH=/deps -e PYTHONDONTWRITEBYTECODE=1 mcr.microsoft.com/playwright/python:v1.49.1-noble \
  sh -c '[ -d /deps/PIL ] || pip install -q --target /deps playwright==1.49.0 pillow 2>&1 | grep -v WARNING; python3 -u /bazar/tests/ui/'"${1:-prueba_ui.py} $2 $3 $4"

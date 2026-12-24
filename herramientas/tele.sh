#!/bin/bash
# Ejecuta en la tele la orden pasada como argumento (usuario prisoner, sin root).
# Necesita el modo desarrollador. Configuración: TV_IP (y, opcional, TV_KEY: la clave SSH que da Key Server) en el entorno o en ~/.config/webos-tv/env
D="$HOME/.config/webos-tv"
[ -f "$D/env" ] && . "$D/env"
: "${TV_IP:?Falta TV_IP: la dirección de tu tele}"
exec timeout "${T:-60}" ssh ${TTY--tt} -i "${TV_KEY:-$D/tv_rsa}" -p 9922 -o LogLevel=ERROR -o IdentitiesOnly=yes -o BatchMode=yes -o ConnectTimeout=8 -o UserKnownHostsFile="$D/known_hosts" -o StrictHostKeyChecking=accept-new -o HostKeyAlgorithms=+ssh-rsa -o PubkeyAcceptedAlgorithms=+ssh-rsa "prisoner@$TV_IP" "$1"

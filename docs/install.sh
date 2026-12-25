#!/bin/sh
# Installs the latest Bazar TV release on an LG TV with Developer Mode and Key Server on.
# Linux, macOS and Termux (Android):  curl -fsSL https://josekill09.github.io/bazar-tv-webos/install.sh | sh
# Optional, to skip the questions:    ... | TV_IP=192.168.1.50 TV_PASSPHRASE=ABC123 sh
# Nothing is left on this device: the TV key and the download are deleted when it ends.

main() {
  set -u
  REPO="${BAZAR_REPO:-https://raw.githubusercontent.com/JoseKill09/bazar-tv-webos/main/docs/r.json}"
  case "${LC_ALL:-${LC_MESSAGES:-${LANG:-en}}}" in es*) ES=1 ;; *) ES= ;; esac
  T=$(mktemp -d) || exit 1
  trap fin EXIT; trap 'exit 130' INT TERM
  # Only https for GitHub, redirects included (a custom BAZAR_REPO is the user's own choice)
  PROTO="--proto =https --proto-redir =https"; [ -z "${BAZAR_REPO:-}" ] || PROTO=""
  # Random names on the TV, so that another app cannot guess them and swap the file between the check and the install
  N=$(od -An -N8 -tx1 /dev/urandom | tr -d ' \n'); [ ${#N} = 16 ] || fail "No random numbers available." "No hay números aleatorios disponibles."
  RIPK=/media/developer/temp/bazar-$N.ipk; RLOG=/media/developer/temp/bazar-$N.log; SENT=

  for c in curl ssh ssh-keygen; do
    command -v "$c" >/dev/null 2>&1 && continue
    if [ -n "${TERMUX_VERSION:-}" ]; then fail "Missing: $c. Run: pkg install curl openssh" "Falta $c. Ejecuta: pkg install curl openssh"
    else fail "Missing: $c. Install curl and the OpenSSH client." "Falta $c. Instala curl y el cliente OpenSSH."; fi
  done

  say "Bazar TV installer. On the TV, open the Developer Mode app and leave it open with Key Server on." \
      "Instalador de Bazar TV. En la tele, abre la app Developer Mode y déjala abierta con Key Server encendido."

  # 1. The TV: with Key Server on, it offers its (encrypted) key on port 9991
  IP="${TV_IP:-}"
  [ -n "$IP" ] || find_tv
  while :; do
    [ -n "$IP" ] || IP=$(ask "TV IP address: " "Dirección IP de la tele: ") || exit 1
    case "$IP" in *[!0-9.]*|"") ;; *) curl -fs -m 6 -o "$T/key" "http://$IP:9991/webos_rsa" && grep -q "PRIVATE KEY" "$T/key" && break ;; esac
    say "No answer from $IP. Check that Key Server is on and that both are on the same network." \
        "$IP no responde. Comprueba que Key Server esté encendido y que ambos estén en la misma red."
    [ -z "${TV_IP:-}" ] || exit 1
    IP=
  done
  chmod 600 "$T/key"

  # 2. The 6-character passphrase opens that key
  n=0
  while :; do
    P="${TV_PASSPHRASE:-}"
    [ -n "$P" ] || P=$(ask "Passphrase shown on the TV: " "Clave (passphrase) que muestra la tele: ") || exit 1
    ssh-keygen -p -P "$P" -N "" -f "$T/key" >/dev/null 2>&1 && break
    n=$((n + 1))
    say "Wrong passphrase. Upper and lower case matter." "Clave incorrecta. Distingue mayúsculas y minúsculas."
    { [ -z "${TV_PASSPHRASE:-}" ] && [ "$n" -lt 5 ]; } || exit 1
  done

  # 3. Latest release, checked against its published SHA-256
  say "Downloading Bazar TV..." "Descargando Bazar TV..."
  curl -fsSL $PROTO -m 60 -o "$T/r.json" "$REPO" || fail "GitHub could not be reached." "No se pudo conectar con GitHub."
  URL=$(sed -n 's/.*"ipkUrl": *"\([^"]*\)".*/\1/p' "$T/r.json" | head -n 1)
  SHA=$(sed -n 's/.*"sha256": *"\([0-9a-f]*\)".*/\1/p' "$T/r.json" | head -n 1)
  curl -fsSL $PROTO -m 300 -o "$T/bazar.ipk" "$URL" || fail "The download failed." "Falló la descarga."
  if command -v sha256sum >/dev/null 2>&1; then REAL=$(sha256sum "$T/bazar.ipk"); else REAL=$(shasum -a 256 "$T/bazar.ipk"); fi
  { [ -n "$SHA" ] && [ "${REAL%% *}" = "$SHA" ]; } || fail "The downloaded file does not match its checksum. Not installed." "El archivo descargado no coincide con su huella. No se ha instalado."

  # 4. Send, install and open
  say "Installing on the TV..." "Instalando en la tele..."
  SENT=1
  tv -T "cat > $RIPK; sha256sum $RIPK" < "$T/bazar.ipk" >"$T/sent" 2>"$T/err"
  grep -q "^$SHA" "$T/sent" || { cat "$T/err" >&2; fail "The file did not reach the TV intact. Not installed." "El archivo no llegó entero a la tele. No se ha instalado."; }
  tv -tt "luna-send-pub -w 90000 -i luna://com.webos.appInstallService/dev/install '{\"id\":\"tv.bazar.app\",\"ipkUrl\":\"$RIPK\",\"subscribe\":true}' > $RLOG 2>&1 & P=\$!; n=0; while [ \$n -lt 90 ] && ! grep -Eq '\"state\": *\"installed\"|FAILED|errorText|\"returnValue\": *false' $RLOG; do sleep 1; n=\$((n+1)); done; kill \$P 2>/dev/null; cat $RLOG; rm -f $RLOG $RIPK" </dev/null >"$T/log" 2>/dev/null
  grep -Eq '"state": *"installed"' "$T/log" || { tail -n 5 "$T/log" >&2; fail "The TV did not confirm the installation." "La tele no confirmó la instalación."; }
  tv -tt 'luna-send-pub -n 1 luna://com.webos.applicationManager/launch "{\"id\":\"tv.bazar.app\"}"' </dev/null >/dev/null 2>&1
  say "Done: Bazar TV is open on your TV. You can turn Key Server off now. Developer Mode expires after a while; Bazar TV has an option to renew the session (Settings > Your TV)." \
      "Listo: Bazar TV está abierta en tu tele. Ya puedes apagar Key Server. El modo desarrollador caduca al cabo de un tiempo; Bazar TV tiene una opción para renovar la sesión (Ajustes > Tu tele)."
}

fin() { # whatever happens: remove what we left on the TV (if anything) and everything on this device
  if [ -n "${SENT:-}" ] && [ -s "$T/key" ]; then tv -T "rm -f $RIPK $RLOG" </dev/null >/dev/null 2>&1; fi
  rm -rf "$T"
}

say() { if [ -n "$ES" ]; then printf '%s\n' "$2"; else printf '%s\n' "$1"; fi; }
fail() { say "$1" "$2" >&2; exit 1; }
ask() { # the script itself arrives on standard input, so questions use the terminal
  say "$1" "$2" | tr -d '\n' >/dev/tty; IFS= read -r r </dev/tty || return 1; printf '%s' "$r" | tr -d ' \r'
}
tv() { # old TVs only accept ssh-rsa; the PubkeyAcceptedKeyTypes name works in old and new OpenSSH
  m=$1; shift
  ssh "$m" -i "$T/key" -p 9922 -o LogLevel=ERROR -o IdentitiesOnly=yes -o BatchMode=yes -o ConnectTimeout=10 -o StrictHostKeyChecking=no \
    -o UserKnownHostsFile=/dev/null -o HostKeyAlgorithms=+ssh-rsa -o PubkeyAcceptedKeyTypes=+ssh-rsa "prisoner@$IP" "$@"
}
find_tv() {
  ME=$( { ip -4 route get 1.1.1.1 | sed -n 's/.* src \([0-9.]*\).*/\1/p'; ipconfig getifaddr en0; ipconfig getifaddr en1; ifconfig | sed -n 's/.*inet \(addr:\)\{0,1\}\(1[097][0-9.]*\).*/\2/p' | grep -v '^127'; } 2>/dev/null | head -n 1)
  case "$ME" in 10.*|192.168.*|172.*) ;; *) return ;; esac
  say "Looking for the TV on your network..." "Buscando la tele en tu red..."
  mkdir "$T/red"
  curl -s -Z --parallel-max 64 --connect-timeout 2 -m 5 -o "$T/red/#1" "http://${ME%.*}.[1-254]:9991/webos_rsa" >/dev/null 2>&1
  F=$(grep -l "PRIVATE KEY" "$T"/red/* 2>/dev/null)
  [ "$(printf '%s\n' "$F" | grep -c .)" = 1 ] || return
  IP="${ME%.*}.${F##*/}"
  say "TV found: $IP" "Tele encontrada: $IP"
}
main

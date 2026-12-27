#!/bin/sh
# Pasa las pruebas con el servicio convertido corriendo en un Node.js 0.12 de verdad. SIN RED y sin otra carga a la vez (con otra batería en marcha salen fallos falsos).
# Uso: NODE012=/ruta/a/node webos4/pruebas.sh [filtro]
# Antes, con red, una vez: npm ci --ignore-scripts en webos4/ y «npm pack node-linux-x64@0.12.18» (el node va en package/bin/node). El contenedor necesita node 22, python3 y openssl.
A=$(cd "$(dirname "$0")" && pwd); T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
export NODE012="${NODE012:-node}"; B="$T/bazar"
python3 -B "$A/construir.py" --carpetas "$B/fuente" --real || exit 1
cp -r "$A/../tests" "$B/tests"
# Un guion escrito en JavaScript moderno, pasado a lo que entiende Node.js 0.12 (el ejecutor de pruebas y los generadores sí son modernos)
convierte() { node -e '
const b=require("'"$A"'/node_modules/@babel/core"),fs=require("fs"),f=process.argv[1];
fs.writeFileSync(f,b.transformFileSync(f,{babelrc:false,configFile:false,sourceType:"script",presets:[["'"$A"'/node_modules/@babel/preset-env",{targets:{node:"0.12"},modules:false}]]}).code)' "$1"; }
mkdir -p "$T/p"; cp "$A"/pruebas/*.js "$A"/pruebas/*.sh "$T/p/"
for f in "$B/tests/sim/tele.js" "$B"/tests/servicio/compat/*.js "$B/tests/servicio/real/tele-nodo.js" "$B/tests/servicio/real/modulos/webos-service/index.js" "$T/p/tls.js" "$T/p/tls-internet.js" "$T/p/firma.js"; do convierte "$f" || exit 1; done
python3 -B -c 'import sys;sys.path.insert(0,sys.argv[1]);import genera;genera.genera(sys.argv[2])' "$A/../tests/sim" "$T/gen"
export SIM_FUENTE="$B/fuente" SIM_GENERADO="$T/gen" SERVICIO="$B/fuente/servicio" NODE_SERVICIO="$NODE012"
FALLOS=0; paso() { echo "== $1"; }
paso "sintaxis: todos los archivos del servicio y de las pruebas compilan en Node.js 0.12"
for f in "$B"/fuente/servicio/*.js "$B"/fuente/servicio-real/*.js; do "$NODE012" -e 'new (require("vm").Script)(require("fs").readFileSync(process.argv[1],"utf8"),{filename:process.argv[1]})' "$f" || { echo "NO COMPILA: $f"; FALLOS=1; }; done
paso "lanzador (sin ENOMEM, relanzado y límite)"; "$NODE012" "$A/lanzador.prueba.js" || FALLOS=1
paso "servicio: node:test con el servicio en Node.js 0.12"
# Las pruebas del servicio están escritas para el canal moderno (BAZAR_CANAL vacío en el simulador). Solo cambian, en la copia, las tres comprobaciones
# de lo grabado en repos.js: aquí el canal es «webos4» y la dirección propia, r-webos4.json. Los demás canales los recorre la prueba «T6 canal» y pruebas/firma.js.
cd "$B/tests/servicio"
sed -i "s|A.equal(R.CANAL, '', |A.equal(R.CANAL, 'webos4', |; s|/main/docs/r.json');|/main/docs/r-webos4.json');|; s|\^const CANAL = '';\$/m|^const CANAL = 'webos4';\$/m|" nuevo.test.js
sed -i "s|/main/docs/r.json');|/main/docs/r-webos4.json');|" ampliacion.test.js
grep -c "r-webos4.json" nuevo.test.js ampliacion.test.js
BAZAR_CANAL= node --test --test-concurrency=2 --test-reporter="${INFORME:-dot}" ${1:+--test-name-pattern="$1"} servicio.test.js ampliacion.test.js copia.test.js nuevo.test.js raiz.test.js seguridad.test.js tanda2.test.js catalogo.test.js ipk.test.js novedades.test.js espacio.test.js || FALLOS=1
paso "servicio tal como va en el IPK (sin simulador) con luna-send-pub de mentira"
SERVICIO="$B/fuente/servicio-real" node --test --test-reporter="${INFORME:-dot}" real/tele.test.js || FALLOS=1
paso "módulos y red.js dentro de Node.js 0.12 (tests/servicio/compat)"
# Dos de esas pruebas no pueden valer en 0.12 por cómo están escritas, no por el servicio: una genera llaves con una función moderna de crypto (la firma se prueba aparte, abajo)
# otra comprueba que Node sea 12 o más y otra pide dns.lookup con all:true, que 0.12 no tiene (nunca lo pide: net.connect lo usa sin esa opción; las partes que sí pueden valer
# de esa prueba, rechazar lo privado, pasan antes). Cualquier otro fallo, o que el script no termine, cuenta.
"$NODE012" "$T/p/arranca.js" "$B/fuente/servicio" "$B/tests/servicio/compat/principal.js" > "$T/compat.txt" 2>&1; cat "$T/compat.txt"
grep -q '^COMPAT ' "$T/compat.txt" || FALLOS=1
grep '^FALLO ' "$T/compat.txt" | grep -v -e '^FALLO catalogo: firma válida con ECDSA' -e '^FALLO apis de Node 12.21' -e '^FALLO red: la resolución propia' && FALLOS=1
paso "TLS de verdad: certificado bueno, caducado, de otro nombre y autofirmado (también con NODE_TLS_REJECT_UNAUTHORIZED=0)"
mkdir "$T/certs" && sh "$T/p/genera-certs.sh" "$T/certs" >/dev/null || FALLOS=1
for r in "" 0; do BAZAR_SIMULADO=1 BAZAR_CA="$T/certs/ca.pem" NODE_TLS_REJECT_UNAUTHORIZED=$r "$NODE012" "$T/p/arranca.js" "$B/fuente/servicio" "$T/p/tls.js" "$T/certs" || FALLOS=1; done
paso "firma ECDSA de la propia tienda: buena, alterada, de otro canal"
node "$A/pruebas/firma-claves.js" "$T/claves.json" && "$NODE012" "$T/p/arranca.js" "$B/fuente/servicio" "$T/p/firma.js" "$T/claves.json" || FALLOS=1
echo; [ "$FALLOS" = 0 ] && echo "TODO BIEN" || echo "HAY FALLOS"; exit $FALLOS

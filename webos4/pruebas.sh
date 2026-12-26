#!/bin/sh
# Pasa las pruebas del servicio con el código convertido corriendo en un Node.js 0.12 de verdad.
# Uso: NODE012=/ruta/a/node webos4/pruebas.sh [filtro]      (NODE012 sale de: npm i node@0.12.18)
A=$(cd "$(dirname "$0")" && pwd); T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
python3 -B "$A/construir.py" --carpetas "$T/bazar/fuente" || exit 1
cp -r "$A/../tests" "$T/bazar/tests"
# El lanzador de pruebas es moderno; solo el servicio corre en el Node.js antiguo
sed -i 's/cp\.spawn(process\.execPath/cp.spawn(process.env.NODE012 || process.execPath/; s/NODE_TEST_CONTEXT: /BAZAR_PRUEBA_FIRMA: "1", NODE_TEST_CONTEXT: /' "$T/bazar/tests/servicio/ayuda.js"
node -e '
const b=require("'"$A"'/node_modules/@babel/core"),fs=require("fs"),f=process.argv[1];
fs.writeFileSync(f,b.transformFileSync(f,{babelrc:false,configFile:false,sourceType:"script",presets:[["'"$A"'/node_modules/@babel/preset-env",{targets:{node:"0.12"},modules:false}]]}).code)' "$T/bazar/tests/sim/tele.js"
python3 -B -c 'import sys;sys.path.insert(0,sys.argv[1]);import genera;genera.genera(sys.argv[2])' "$A/../tests/sim" "$T/gen"
export SIM_FUENTE="$T/bazar/fuente" SIM_GENERADO="$T/gen" SERVICIO="$T/bazar/fuente/servicio"
"${NODE012:-node}" "$A/lanzador.prueba.js" || exit 1
cd "$T/bazar/tests/servicio" && node --test --test-reporter="${INFORME:-dot}" ${1:+--test-name-pattern="$1"} servicio.test.js ampliacion.test.js copia.test.js nuevo.test.js raiz.test.js seguridad.test.js tanda2.test.js catalogo.test.js ipk.test.js novedades.test.js

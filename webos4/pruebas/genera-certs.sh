#!/bin/sh
# Certificados de prueba para tls.js: una CA propia y, para «localhost»: uno bueno, uno caducado, uno con otro nombre y uno autofirmado.
# Uso: genera-certs.sh <carpeta vacía>
set -e; D="$1"; cd "$D"
cat > ca.cnf <<X
[ca]
default_ca=c
[c]
dir=.
database=index.txt
new_certs_dir=.
serial=serie.txt
default_md=sha256
policy=p
unique_subject=no
copy_extensions=copy
[p]
commonName=supplied
[req]
distinguished_name=dn
prompt=no
[dn]
CN=x
X
: > index.txt; echo 01 > serie.txt
openssl req -x509 -newkey rsa:2048 -nodes -keyout ca.key -out ca.pem -days 3650 -subj "/CN=Autoridad de prueba" -sha256 2>/dev/null
nuevo() { # nombre, nombre DNS del certificado, opciones de «openssl ca»
  n="$1"; dns="$2"; shift 2
  openssl req -newkey rsa:2048 -nodes -keyout "$n.key" -out "$n.csr" -subj "/CN=$dns" -addext "subjectAltName=DNS:$dns" 2>/dev/null
  openssl ca -config ca.cnf -batch -notext -cert ca.pem -keyfile ca.key -in "$n.csr" -out "$n.pem" "$@" 2>/dev/null
}
nuevo bueno localhost -days 30
nuevo caducado localhost -startdate 20200101000000Z -enddate 20200102000000Z
nuevo otronombre otro.ejemplo.org -days 30
openssl req -x509 -newkey rsa:2048 -nodes -keyout auto.key -out auto.pem -days 30 -subj "/CN=localhost" -addext "subjectAltName=DNS:localhost" -sha256 2>/dev/null
ls *.pem

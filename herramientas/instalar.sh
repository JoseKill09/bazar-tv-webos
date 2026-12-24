#!/bin/bash
# Sube el IPK a la tele, lo instala y abre la app.   Uso: herramientas/instalar.sh salida/tv.bazar.app_X.Y.Z.ipk
cd "$(dirname "$0")/.."
TTY= herramientas/tele.sh 'cat > /media/developer/temp/bazar.ipk' < "$1" || exit 1
T=120 herramientas/tele.sh 'luna-send-pub -w 90000 -i luna://com.webos.appInstallService/dev/install "{\"id\":\"tv.bazar.app\",\"ipkUrl\":\"/media/developer/temp/bazar.ipk\",\"subscribe\":true}" & P=$!; sleep 25; kill $P 2>/dev/null' | grep -o '"state":"[a-z ]*"\|errorText.*' | tail -3
herramientas/tele.sh 'luna-send-pub -n 1 luna://com.webos.applicationManager/launch "{\"id\":\"tv.bazar.app\"}"'

# Bazar TV para webOS 4.x (teles LG de 2018 y 2019) — beta

Autoría: la adaptación a webOS 4 (conversión del código, compatibilidad con Node.js 0.12 y Chromium 53, lanzador de programas, pruebas en Node 0.12 y la primera
versión probada en una LG OLED65E9PLA con webOS 4.10.0) es de **jhonnyfRiKi** (pull request 74). Esta versión la adapta a la 1.1; el diseño y la autoría son suyos.

El código de `fuente/` no se toca: esta carpeta lo convierte al compilar.

| | webOS 4.x | Qué se hace |
| --- | --- | --- |
| Servicio | Node.js 0.12 | Se traduce a ES5. `compat/nodo.js` aporta `Buffer`, `fs`, `crypto`, `zlib`, flujos con `for await`, `http`/`https` tal como los usa `red.js` y las raíces de certificados actuales |
| Interfaz | Chromium 53 | Se traduce el JavaScript. `compat/tele.js` aporta lo que falta (`AbortController`, `scrollTo` con opciones, `isConnected`…). `grid`, `gap`, colores con transparencia y otros estilos se sustituyen (`convierte.js` y `webos4.css`) |
| Tipografía | La rechaza | Se le quita una marca de los glifos y va dentro del CSS |
| Programas | `spawn ENOMEM` | Todo lo que lanza programas (`luna-send-pub`, `df`) pasa por `compat/lanzador.js`, un proceso pequeño que arranca antes que nada; si muere se relanza (hasta 5 veces seguidas) |

## Qué cambió respecto a la beta anterior
- Versión: la de `fuente/` (1.1.0), mismo id `tv.bazar.app`.
- **Ahora se actualiza sola, pero solo desde su canal** (`webos4`): `convierte.js` graba `const CANAL = 'webos4';` en `repos.js` (línea legible en el IPK, la comprueba `herramientas/firmar.py`).
  La firma ECDSA se comprueba con el canal; una firma de otro canal se rechaza.
- Red: todo `https` del servicio usa las raíces de Mozilla actuales (más dos cruzadas antiguas), valida siempre certificado y nombre y no se puede apagar
  (ni con `NODE_TLS_REJECT_UNAUTHORIZED=0`). `compat/nodo.js` adapta `request(url, opciones)`, `reusedSocket`, `destroy()`, el evento `aborted`, la opción `lookup`
  (destinos privados) y detecta un gzip cortado (Node 0.12 lo daba por bueno).
- `disco.js` y `tele.js` lanzan programas por el lanzador (con `env` y plazo). El lanzador se relanza si muere.
- La licencia MIT de core-js va en el IPK (`core-js-LICENSE.txt`, en la app y en el servicio).
- `convierte.js` falla con un mensaje claro si un texto que busca ya no existe (`cambia()`), y si algún archivo del servicio lanza programas sin pasar por el lanzador.

## Compilar
```sh
cd webos4 && npm ci --ignore-scripts && cd ..    # con red, una vez (dependencias del package-lock.json)
python3 webos4/construir.py                      # salida/webos4/bazar-tv-webos4.ipk y su .sha256
```

## Pruebas (sin red, en un contenedor con node 22, python3 y openssl; nada más en marcha a la vez)
1. Con red, una vez: `npm ci --ignore-scripts` en `webos4/` y `npm pack node-linux-x64@0.12.18` (el `node` queda en `package/bin/node`).
2. Sin red (`docker run --network none`): `NODE012=/ruta/package/bin/node sh webos4/pruebas.sh`. Pasa, con el servicio convertido en un Node.js 0.12 de verdad:
   compilación de cada archivo, lanzador (con `ENOMEM`, relanzado y límite), las pruebas del servicio, el servicio sin simulador, `tests/servicio/compat`,
   TLS (certificado bueno, caducado, de otro nombre y autofirmado, también con `NODE_TLS_REJECT_UNAUTHORIZED=0`) y la firma (buena, alterada, de otro canal).
   Dos pruebas de `compat` y una de `dns.lookup(all)` no pueden valer en 0.12 por cómo están escritas; `pruebas.sh` las tolera por nombre y avisa.
3. Con red: `node pruebas/arranca.js <servicio convertido> pruebas/tls-internet.js` (pasado antes por Babel como en `pruebas.sh`) comprueba GitHub (solo GET).
4. Interfaz: `pruebas/interfaz.py` maneja un Chromium 53 por el protocolo de depuración (inicio, foco, catálogo, ficha, búsqueda, Ajustes, consola). Hace falta
   Chromium 53 (instantánea 402004 de `chromium-browser-snapshots`, Linux_x64), Xvfb y `websocket-client`, **en una imagen Ubuntu 18.04**: en 22.04 se cae al abrir (GTK2/pango).

## Lo que NO se ha comprobado (lo hace quien tenga la tele)
- Nada de esta versión 1.1 ha estado en una tele real. La última prueba real es la de la beta anterior (webOS 4.10.0, firmware 05.50.00: abre, carga el catálogo, instala y quita una app).
- La batería completa de `pruebas.sh` no se repitió entera tras los últimos arreglos (zlib, gzip cortado, ajuste del canal en las pruebas): sí pasaron por separado el lanzador,
  TLS, firma, `compat` (salvo los fallos tolerados), el servicio sin simulador y la interfaz (11 de 11, sin errores en la consola). Conviene repetirla.
- `fuente/` seguía cambiando mientras se probaba: la última pasada completa fue con una copia de hace un rato; el IPK sí está hecho con la `fuente/` del momento del cierre.
- El ajuste con `sed` de `pruebas.sh` (tres comprobaciones del canal y la dirección propia en la copia de las pruebas) se corrigió al final y **no se ha vuelto a ejecutar**.
- TLS contra GitHub desde Node 0.12: preparado (`tls-internet.js`), **no ejecutado**.
- Se probó en Chromium 53.0.2779.0 (instantánea), no en el de la tele: el motor de la tele puede diferir.
- En la tele: la actualización de la propia tienda por su canal (aún no existe `r-webos4.json` publicado), la renovación de la sesión del modo desarrollador y actualizar una app.

### Pasos para quien tenga la tele (sin programar)
1. Tele con modo desarrollador y Key Server activados; instalar `bazar-tv-webos4.ipk` con webOS Dev Manager.
2. Abrir Bazar TV: debe cargar el catálogo y poder moverse con el mando (flechas, OK, Atrás). Anotar cualquier texto cortado o letra fuera de sitio.
3. Probar Buscar, abrir una ficha, Ajustes y «Tu tele» (modelo, espacio libre).
4. Instalar y quitar una app pequeña; probar «Actualizar» sobre una app que tenga versión nueva.
5. Comprobar que no sale «spawn ENOMEM»; si sale, apuntar cuándo.
6. Cuando exista el índice del canal, comprobar que ofrece una versión nueva de sí misma y la instala (y que no ofrece la normal).

Límite en la tele de la beta anterior: no deja que Bazar TV lea ni renueve la sesión del modo desarrollador. «Renovar ahora» abre la app Developer Mode de LG y «Mantenerlo activo» no puede renovarla por su cuenta.

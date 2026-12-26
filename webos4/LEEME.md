# Bazar TV para webOS 4.x (teles LG de 2018 y 2019)

El código de `fuente/` no se toca: esta carpeta lo convierte al compilar.

| | webOS 4.x | Qué se hace |
| --- | --- | --- |
| Servicio | Node.js 0.12 | Se traduce a ES5. `compat/nodo.js` aporta `fetch`, `AbortSignal`, `for await`, funciones de `fs`, `crypto` y `Buffer`, y certificados raíz actuales |
| Interfaz | Chromium 53 | Se traduce el JavaScript. `compat/tele.js` aporta lo que falta del navegador. `grid`, `gap` y otros estilos se sustituyen (`convierte.js` y `webos4.css`) |
| Tipografía | La rechaza | Se le quita una marca de los glifos y va dentro del CSS |

Diferencia de comportamiento: esta versión **no se actualiza sola**, porque la oficial no funciona en webOS 4.
Para actualizarla hay que recompilar e instalar encima.

```sh
cd webos4 && npm ci && cd ..
python3 webos4/construir.py                      # salida/tv.bazar.app_X.Y.Z_webos4.ipk
NODE012=/ruta/node-0.12 webos4/pruebas.sh        # pruebas del servicio en Node.js 0.12 (npm i node@0.12.18)
```

Dos pruebas sobre la actualización de la propia tienda fallan también con el código original.

Los programas de la tele se lanzan desde un proceso pequeño (`compat/lanzador.js`): con el servicio entero, la tele respondía «spawn ENOMEM».

Probado en una LG OLED65E9PLA (webOS 4.10.0, firmware 05.50.00): la app abre, carga el catálogo completo, lee los datos de la tele
e instala y quita una app (Fruit Ninja), que funciona. Pendiente de comprobar en la tele: actualizar una app.

Límite en esa tele: no deja que Bazar TV lea ni renueve la sesión del modo desarrollador. «Renovar ahora» abre la app Developer Mode de LG
para hacerlo ahí, y «Mantenerlo activo» no puede renovarla por su cuenta.

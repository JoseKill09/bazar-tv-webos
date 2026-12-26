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

Probado en una LG OLED65E9PLA (webOS 4.x): la app abre y funciona. Falta anotar la versión exacta y qué funciones se han comprobado.

# Bazar TV para webOS 4.x (en preparación)

Primer paso: el **servicio**. La interfaz aún no se convierte, así que todavía no se genera ningún IPK.
El código de `fuente/` no se toca: esta carpeta convierte una copia.

webOS 4.x usa [Node.js 0.12](https://webostv.developer.lge.com/develop/guides/js-service-basics). El servicio se traduce a ES5 y
`compat/nodo.js` aporta lo que falta: `fetch`, `AbortSignal`, `for await`, funciones de `fs`, `crypto` y `Buffer`, y certificados raíz actuales.

Diferencia de comportamiento: esta versión **no se actualiza sola**, porque la oficial no funciona en webOS 4.

```sh
cd webos4 && npm ci && cd ..
NODE012=/ruta/node-0.12 webos4/pruebas.sh        # pruebas del servicio en Node.js 0.12 (npm i node@0.12.18)
```

Probado solo en simulación, no en una tele. Dos pruebas sobre la actualización de la propia tienda fallan también con el código original.

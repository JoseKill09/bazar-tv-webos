#!/usr/bin/env python3
"""Opiniones de la comunidad sobre Bazar TV en cada tele: recuentos por versión de webOS y resultado.

  opiniones.py generar <incidencias.json> <opiniones.json>   lee la lista de incidencias (gh issue list --json number,author,labels,body) y escribe los recuentos
  opiniones.py comprobar <opiniones.json>                    sale con error si el archivo no tiene exactamente la forma que escribe este programa
  opiniones.py cambio <nuevo.json> <anterior.json>           sale con 0 si los datos cambian (sin contar la fecha) y con 1 si son iguales

Una incidencia cuenta solo si lleva las etiquetas «tv-report» y «confirmed» (la segunda la pone el autor a mano tras revisarla).
Lo que escribe una persona en el formulario es dato ajeno: solo se aceptan opciones exactas del desplegable y un modelo y una versión con
patrón estricto; lo que no encaje se descarta y se avisa en el registro con un motivo fijo (nunca con el texto recibido).
En la salida no hay nombres de usuario ni texto libre. Solo biblioteca estándar.
"""
import json, re, sys
from datetime import datetime, timezone

ETIQUETAS = ("tv-report", "confirmed")
# Títulos de los campos tal como los escribe GitHub tras «### » (deben coincidir con los «label» de tv_report.yml; hay una prueba que lo comprueba).
CAMPOS = {"Result / Resultado": "result", "TV model / Modelo de la tele": "model", "webOS version / Versión de webOS": "webos",
          "What was tested / Qué se probó": "tested", "Bazar TV version / Versión de Bazar TV": "bazar"}
# Opciones de los desplegables (texto exacto del formulario -> valor que se guarda).
RESULTADOS = {"Works / Funciona": "funciona", "Partly works / Funciona a medias": "medias", "Does not work / No funciona": "no"}
WEBOS = {"webOS 26": "26", "webOS 25": "25", "webOS 24": "24", "webOS 23": "23", "webOS 22": "22",
         "webOS 6": "6", "webOS 5": "5", "webOS 4 or older / webOS 4 o anterior": "4-", "Not sure / No lo sé": "?"}
PROBADO = {"The app on the TV / La app en la tele": "tele", "Phone only / Solo el móvil": "movil"}
OPCIONES = {"result": RESULTADOS, "webos": WEBOS, "tested": PROBADO}
MODELO = re.compile(r"[A-Z0-9][A-Z0-9-]{3,23}")
VERSION = re.compile(r"\d{1,2}\.\d{1,3}(\.\d{1,3})?")
FECHA = re.compile(r"\d{4}-\d\d-\d\d")
TITULO = re.compile(r"^### (.*?)[ \t]*$", re.M)
MAX_INCIDENCIAS, MAX_CUERPO, MAX_MODELOS, MAX_N = 5000, 20_000, 40, 100_000
VALORES_WEBOS, VALORES_PROBADO, VALORES_RESULTADO = set(WEBOS.values()), set(PROBADO.values()), set(RESULTADOS.values())


def secciones(cuerpo):
    """{clave: texto} de los campos conocidos del cuerpo. None si algún campo conocido sale dos veces (cuerpo manipulado)."""
    partes = TITULO.split(cuerpo.replace("\r\n", "\n").replace("\r", "\n"))  # [antes, título, texto, título, texto…]
    dic = {}
    for titulo, texto in zip(partes[1::2], partes[2::2]):
        clave = CAMPOS.get(titulo)
        if clave:
            if clave in dic:
                return None
            dic[clave] = texto.strip()
    return dic


def modelo(texto):
    """Modelo normalizado (mayúsculas, sin espacios ni «LG» delante) o None."""
    if "\n" in texto:
        return None
    m = re.sub(r"\s+", "", texto).upper()
    m = m[2:] if m.startswith("LG") and len(m) > 6 else m
    return m if MODELO.fullmatch(m) and re.search(r"\d", m) else None


def leer(inc):
    """(numero, autor, modelo, webos, probado, resultado) de una incidencia, o (None, motivo) si no vale."""
    num = inc.get("number") if isinstance(inc, dict) else None
    if not isinstance(num, int) or isinstance(num, bool):
        return None, "sin número"
    etiquetas = {e.get("name") for e in inc.get("labels") or [] if isinstance(e, dict)}
    if not set(ETIQUETAS) <= etiquetas:
        return None, "sin las dos etiquetas"
    cuerpo = inc.get("body")
    if not isinstance(cuerpo, str) or not cuerpo.strip():
        return None, "cuerpo vacío"
    d = secciones(cuerpo[:MAX_CUERPO])
    if d is None:
        return None, "campo repetido"
    if not all(k in d for k in ("result", "model", "webos", "tested", "bazar")):
        return None, "faltan campos"
    v = {k: OPCIONES[k].get(d[k]) for k in OPCIONES}
    if not all(v.values()):
        return None, "opción no válida"
    m = modelo(d["model"])
    if not m:
        return None, "modelo no válido"
    if not VERSION.fullmatch(d["bazar"]):
        return None, "versión de Bazar TV no válida"
    autor = inc.get("author")
    autor = autor.get("login") if isinstance(autor, dict) else None
    return (num, autor.lower() if isinstance(autor, str) and autor else None, m, v["webos"], v["tested"], v["result"]), None


def generar(incidencias, hoy=None):
    """Recuentos a partir de la lista de incidencias. Misma persona y misma tele: cuenta solo su informe más reciente."""
    validas = {}  # (autor, modelo) -> informe; sin autor conocido no se puede agrupar y cada incidencia cuenta como una persona
    for inc in incidencias[:MAX_INCIDENCIAS]:
        r, motivo = leer(inc)
        if r is None:
            if motivo not in ("sin las dos etiquetas",):
                print(f"AVISO: una incidencia descartada ({motivo})" + (f", n.º {inc['number']}" if isinstance(inc, dict) and isinstance(inc.get("number"), int) else ""))
            continue
        num, autor, m = r[0], r[1], r[2]
        clave = (autor, m) if autor else (f"#{num}", m)
        if clave not in validas or validas[clave][0] < num:
            validas[clave] = r
    versiones, total = {}, 0
    for _, _, m, w, p, res in validas.values():
        celda = versiones.setdefault(w, {}).setdefault(p, {}).setdefault(res, {"n": 0, "modelos": set()})
        celda["n"] += 1
        celda["modelos"].add(m)
        total += 1
    for w in versiones.values():
        for p in w.values():
            for celda in p.values():
                celda["modelos"] = sorted(celda["modelos"])[:MAX_MODELOS]
    fecha = (hoy or datetime.now(timezone.utc)).strftime("%Y-%m-%d")
    return {"formato": 1, "generado": fecha, "total": total, "versiones": versiones}


def valido(d):
    """True solo si «d» tiene exactamente la forma que escribe generar()."""
    try:
        if not isinstance(d, dict) or set(d) != {"formato", "generado", "total", "versiones"} or d["formato"] != 1:
            return False
        if not isinstance(d["generado"], str) or not FECHA.fullmatch(d["generado"]) or not datetime.strptime(d["generado"], "%Y-%m-%d"):
            return False
        if type(d["total"]) is not int or not isinstance(d["versiones"], dict):
            return False
        suma = 0
        for w, ps in d["versiones"].items():
            if w not in VALORES_WEBOS or not isinstance(ps, dict) or not ps:
                return False
            for p, rs in ps.items():
                if p not in VALORES_PROBADO or not isinstance(rs, dict) or not rs:
                    return False
                for r, celda in rs.items():
                    if r not in VALORES_RESULTADO or not isinstance(celda, dict) or set(celda) != {"n", "modelos"}:
                        return False
                    n, ms = celda["n"], celda["modelos"]
                    if type(n) is not int or not 1 <= n <= MAX_N or not isinstance(ms, list) or not 1 <= len(ms) <= MAX_MODELOS:
                        return False
                    if any(not isinstance(m, str) or not MODELO.fullmatch(m) for m in ms) or len(set(ms)) != len(ms) or len(ms) > n:
                        return False
                    suma += n
        return suma == d["total"]
    except (KeyError, TypeError, ValueError):
        return False


def carga(ruta):
    with open(ruta, encoding="utf-8") as f:
        return json.load(f)


def main(a):
    try:
        if len(a) == 4 and a[1] == "generar":
            inc = carga(a[2])
            if not isinstance(inc, list):
                sys.exit("opiniones: la entrada no es una lista de incidencias")
            salida = generar(inc)
            with open(a[3], "w", encoding="utf-8") as f:
                json.dump(salida, f, ensure_ascii=False, indent=1, sort_keys=True)
                f.write("\n")
            print(f"opiniones: {salida['total']} informes confirmados de {len(inc)} incidencias")
        elif len(a) == 3 and a[1] == "comprobar":
            if not valido(carga(a[2])):
                sys.exit("opiniones: el archivo no tiene la forma esperada")
            print("opiniones: archivo correcto")
        elif len(a) == 4 and a[1] == "cambio":
            nuevo = carga(a[2])
            try:
                antes = carga(a[3])
            except (OSError, ValueError):
                antes = None
            sys.exit(1 if isinstance(antes, dict) and {**antes, "generado": ""} == {**nuevo, "generado": ""} else 0)
        else:
            sys.exit(__doc__)
    except (OSError, ValueError) as e:
        sys.exit(f"opiniones: no se pudo leer o escribir un archivo ({type(e).__name__})")


if __name__ == "__main__":
    main(sys.argv)

#!/usr/bin/env python3
"""Genera repositorios e IPK reales (con herramientas/empaquetar_ipk.py) para el simulador y los tests.
Uso: genera.py <carpeta_de_salida>. Todos los programas son inventados."""
import base64, contextlib, hashlib, io, json, random, struct, sys, tempfile, zlib
from pathlib import Path

sys.dont_write_bytecode = True
RAIZ = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(RAIZ / "herramientas"))
import empaquetar_ipk

def png(an, al, color, semilla):
    """Dibujo plano: fondo degradado y unas cajas; comprime mucho."""
    r = random.Random(semilla); cajas = [(r.randrange(an), r.randrange(al), an // 5 + r.randrange(an // 4), al // 8 + r.randrange(al // 4), r.choice((-45, 60, 90))) for _ in range(5)]
    filas = bytearray()
    for y in range(al):
        filas.append(0); base = [max(0, min(255, c - 50 * y // al)) for c in color]; fila = bytearray(bytes(base) * an)
        for cx, cy, w, h, d in cajas:
            if cy <= y < cy + h:
                f = min(an, cx + w); fila[cx * 3:f * 3] = bytes(max(0, min(255, c + d)) for c in base) * (f - cx)
        filas += fila
    t = lambda n, d: struct.pack(">I", len(d)) + n + d + struct.pack(">I", zlib.crc32(n + d))
    return b"\x89PNG\r\n\x1a\n" + t(b"IHDR", struct.pack(">IIBBBBB", an, al, 8, 2, 0, 0, 0)) + t(b"IDAT", zlib.compress(bytes(filas), 9)) + t(b"IEND", b"")

data = lambda b: "data:image/png;base64," + base64.b64encode(b).decode()

def ipk(destino, ident, version, relleno=1000):
    with tempfile.TemporaryDirectory() as t:
        t = Path(t)
        (t / "appinfo.json").write_text(json.dumps({"id": ident, "version": version, "type": "web", "main": "index.html", "title": ident}))
        (t / "index.html").write_text("<!doctype html><title>Prueba</title>")
        (t / "relleno.bin").write_bytes(random.Random(ident + version).randbytes(relleno))
        with contextlib.redirect_stdout(io.StringIO()): empaquetar_ipk.main(t, destino)
    b = Path(destino).read_bytes()
    return hashlib.sha256(b).hexdigest(), len(b)

APPS = [  # id, título, resumen, categoría, versión
    ("reloj", "Reloj de mesa", "Hora, fecha y temporizador en grande", "utility", "1.2.0"),
    ("notas", "Notas rápidas", "Apunta la compra desde el sofá", "utility", "2.0.1"),
    ("bloques", "Bloques de colores", "Encaja piezas antes de que lleguen arriba", "game", "3.1.0"),
    ("laberinto", "Laberinto infinito", "Un laberinto distinto cada vez", "game", "0.9.4"),
    ("damas", "Damas en familia", "Dos jugadores con el mismo mando", "game", "1.0.0"),
    ("visor", "Visor de fotos", "Álbumes de tu red local a pantalla completa", "multimedia", "4.2.0"),
    ("radio", "Radio libre", "Emisoras por Internet sin anuncios propios", "multimedia", "1.7.3"),
    ("musica", "Fonoteca", "Tu colección de audio ordenada por carpetas", "multimedia", "2.3.0"),
    ("nube", "Cliente de nube casera", "Conecta con tu servidor doméstico", "homemedia", "5.0.2"),
    ("copias", "Copias en casa", "Consulta el estado de tus copias de seguridad", "homemedia", "1.1.0"),
    ("canal", "Canal abierto", "Vídeos con licencia libre", "streaming", "0.8.1"),
    ("clases", "Aula en directo", "Emisiones de cursos abiertos", "streaming", "1.4.0"),
    ("navegador", "Navegador ligero", "Páginas web pensadas para el mando", "internet", "2.2.2"),
    ("tiempo", "El tiempo", "Previsión para la semana", "utility", "1.0.9"),
    ("monitor", "Monitor del sistema", "Memoria, red y temperatura", "system", "0.5.0"),
    ("archivos", "Gestor de archivos", "Copia y ordena lo que hay en la tele", "system", "1.6.0"),
    ("inicio", "Inicio sencillo", "Un lanzador con botones grandes", "launcher", "3.0.0"),
    ("rejilla", "Rejilla", "Todas tus apps en una sola pantalla", "launcher", "1.3.1"),
    ("luces", "Luz ambiental", "Acompaña la imagen con tus tiras de luces", "amblight", "2.1.0"),
    ("lampara", "Lámpara", "La tele como lámpara de colores", "amblight", "1.0.2"),
    ("burbujas", "Burbujas", "Salvapantallas relajante", "screensaver", "1.0.0"),
    ("estrellas", "Cielo estrellado", "Salvapantallas con constelaciones", "screensaver", "1.5.0"),
    ("traductor", "Traductor de bolsillo", "Frases útiles en doce idiomas", "otra-cosa", "0.2.0"),
    ("agenda", "Agenda compartida", "Un calendario para toda la casa y con un nombre bastante largo para probar cortes", "utility", "1.9.9"),
]

def genera(salida):
    s = Path(salida); (s / "ipk").mkdir(parents=True, exist_ok=True); (s / "manifiestos").mkdir(exist_ok=True)
    def paquete(clave, titulo, corto, cat, version, **k):
        ident = "org.ejemplo." + clave; arch = f"ipk/{ident}_{version}{k.get('marca', '')}.ipk"
        sha, tam = ipk(s / arch, k.get("dentro", ident), version, k.get("relleno", 400_000)); r = random.Random(clave); color = [r.randrange(60, 230) for _ in range(3)]
        m = {"id": ident, "version": version, "type": "web", "title": titulo, "appDescription": corto, "ipkUrl": arch, "ipkSize": tam, "rootRequired": k.get("root", False), "ipkHash": {"sha256": k.get("sha", sha)}}
        if k.get("sin_huella"): del m["ipkHash"]
        if clave not in ("monitor", "copias"):  # estas dos quedan sin novedades
            m["sourceUrl"] = f"https://github.com/ejemplo/{clave}"; d = s / f"github/repos/ejemplo/{clave}"; d.mkdir(parents=True, exist_ok=True)
            x, y, z = (int(n) for n in version.split(".")); vs = [version] + [f"{x}.{y - 1}.{n}" for n in (2, 1, 0) if y] + [f"{max(0, x - 1)}.{n}.0" for n in (5, 4)]
            if k.get("marca") is None: (d / "releases").write_text(json.dumps([{"tag_name": "v" + v, "name": f"{titulo} {v}", "draft": False, "prerelease": i == 1, "published_at": f"2026-{12 - i:02d}-05T10:00:00Z", "assets": [{"name": f"{ident}_{v}_all.ipk"}],
                "body": f"### Novedades\n- **Arranque** más rápido\n- Corregido el foco al volver atrás\n- Textos más claros en `Ajustes`\n\nMás detalles en [la web](https://ejemplo.org/{clave})." if i % 3 != 2 else ""} for i, v in enumerate(dict.fromkeys(vs))]))
        return {"id": ident, "title": titulo, "shortDescription": corto, "category": cat, "iconUri": data(png(160, 160, color, clave)), "manifest": m,
                "description": f"<p>{corto}.</p><ul><li>Funciona sin cuenta</li><li>Se maneja con el mando</li></ul><p>Programa inventado para el simulador de Bazar TV.</p>",
                "screenshots": [data(png(1280, 720, color, clave + str(i))) for i in range(3)] if len(clave) % 2 else [],
                "requirements": {"webosRelease": k.get("webos", ">=4.0")}, "stats": {"downloads": r.randrange(60000)}}
    principal = [paquete(*a, **({"sin_huella": True} if a[0] == "traductor" else {})) for a in APPS]
    principal += [
        paquete("raiz", "Ajustes profundos", "Solo para teles con root", "system", "1.0.0", root=True),
        paquete("antigua", "Mando clásico", "Solo para teles antiguas", "utility", "1.0.0", webos="<=6"),
        paquete("rota", "Descarga estropeada", "Su huella no coincide", "utility", "1.0.0", sha="0" * 64),
        paquete("impostora", "Paquete impostor", "Dentro lleva otra app", "utility", "1.0.0", dentro="org.ejemplo.otra"),
        paquete("grande", "Descarga larga", "Para ver el progreso y cancelar", "multimedia", "1.0.0", relleno=6_000_000)]
    comunidad = [paquete("reloj", "Reloj de otra gente", "Copia con versión más alta", "utility", "9.0.0", marca="-copia"),
                 paquete("bloques", "Bloques de colores", "La misma app en otra recopilación", "game", "3.1.0"),
                 paquete("faro", "Faro", "Localiza el mando perdido", "utility", "0.4.0")]
    suelto = comunidad[2]; (s / "manifiestos/faro.json").write_text(json.dumps({**suelto.pop("manifest"), "ipkUrl": "../ipk/org.ejemplo.faro_0.4.0.ipk"})); suelto["manifestUrl"] = "manifiestos/faro.json"
    (s / "principal.json").write_text(json.dumps({"paging": {"nextUrl": "principal-2.json"}, "packages": principal[:15]}))
    (s / "principal-2.json").write_text(json.dumps({"paging": {"nextUrl": None}, "packages": principal[15:]}))
    (s / "comunidad.json").write_text(json.dumps({"packages": comunidad}))
    # Piezas para los tests
    piezas = {"buena-1.0.0": ("org.ejemplo.buena", "1.0.0", 5000), "buena-1.2.0": ("org.ejemplo.buena", "1.2.0", 5000), "buena-9.0.0": ("org.ejemplo.buena", "9.0.0", 5000),
              "segunda-1.0.0": ("org.ejemplo.segunda", "1.0.0", 5000), "tercera-1.0.0": ("org.ejemplo.tercera", "1.0.0", 5000), "grande-1.0.0": ("org.ejemplo.grande", "1.0.0", 2_000_000)}
    (s / "piezas").mkdir(exist_ok=True); indice = {}
    for n, (i, v, r) in piezas.items():
        sha, tam = ipk(s / f"piezas/{n}.ipk", i, v, r); indice[n] = {"id": i, "version": v, "sha": sha, "tam": tam}
    (s / "piezas/indice.json").write_text(json.dumps(indice))

if __name__ == "__main__": genera(sys.argv[1])

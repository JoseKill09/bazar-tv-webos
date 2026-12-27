#!/usr/bin/env python3
"""Firma una versión de Bazar TV (IPK de la tele o APK de Android) según FIRMA.md. No sube nada.

  firmar.py ipk  archivo.ipk [--llave principal|reserva|ruta]     añade «firma» a docs/r.json
  firmar.py apk  app.apk --notas-en "…" --notas-es "…" [--ya-firmado]   firma el APK (apksigner) y crea docs/android.json
  firmar.py verificar archivo.ipk|archivo.apk FIRMA_BASE64

La contraseña se pide en el momento, sin mostrarla; nunca va en argumentos ni en variables de entorno.
La firma se comprueba enseguida con las llaves públicas: si no cuadra, no se escribe nada.
"""
import argparse, base64, getpass, hashlib, io, json, os, re, shutil, struct, subprocess, sys, tarfile, tempfile, zipfile
from pathlib import Path

sys.dont_write_bytecode = True
RAIZ = Path(__file__).resolve().parent.parent
CUENTA = "JoseKill09/bazar-tv-webos"
ID_TELE, ID_ANDROID = "tv.bazar.app", "tv.bazar.android"
LLAVES_EN_IPK = "usr/palm/services/tv.bazar.app.service/catalogo.js"
CANAL_EN_IPK = "usr/palm/services/tv.bazar.app.service/repos.js"
IMAGEN_JAVA = "eclipse-temurin:17-jdk"
PREFIJO_SPKI = bytes.fromhex("3059301306072a8648ce3d020106082a8648ce3d03010703420004")  # ECDSA P-256 sin comprimir


class ErrorFirma(Exception):
    pass


class ErrorClave(ErrorFirma):
    pass


# ---------- Textos que se firman ----------
CANALES = ("", "webos5", "webos4")  # "" = moderno (webOS 22-26); lista permitida
ARCHIVO_CANAL = {"": "bazar-tv.ipk", "webos5": "bazar-tv-webos5.ipk", "webos4": "bazar-tv-webos4.ipk"}  # nombre en la release y en el intercambio
INDICE_CANAL = {"": "r.json", "webos5": "r-webos5.json", "webos4": "r-webos4.json"}
MANIFIESTO_CANAL = {"": "tv.bazar.app.manifest.json", "webos5": "tv.bazar.app.manifest-webos5.json", "webos4": "tv.bazar.app.manifest-webos4.json"}
PARA_TELES = {"": "teles modernas (webOS 22 a 26)", "webos5": "teles webOS 5 y 6", "webos4": "teles webOS 4 (beta)"}


def texto_tele(version, sha, canal=""):
    """Moderno (canal vacío): sin cambios. Los demás canales añaden una línea con el canal."""
    if canal not in CANALES:
        raise ErrorFirma(f"canal no permitido: {canal!r}")
    return f"{ID_TELE}\n{version}\n{sha}" + (f"\n{canal}" if canal else "")


def texto_android(version_code, sha):
    return f"{ID_ANDROID}\n{int(version_code)}\n{sha}"


def version_tupla(v):
    if not re.fullmatch(r"\d+(\.\d+)*", str(v)):
        raise ErrorFirma(f"versión no válida: {v!r}")
    return tuple(int(x) for x in str(v).split("."))


def exigir_mayor(nueva, anterior, que):
    """Solo se publica una versión MAYOR que la ya publicada."""
    if anterior is None:
        return
    a = version_tupla(anterior) if isinstance(anterior, str) else (int(anterior),)
    n = version_tupla(nueva) if isinstance(nueva, str) else (int(nueva),)
    if n <= a:
        raise ErrorFirma(f"{que}: la versión {nueva} no es mayor que la ya publicada ({anterior}). Sube la versión antes de publicar.")


# ---------- Llaves públicas ----------
def validar_publica(b64):
    try:
        der = base64.b64decode(b64, validate=True)
    except Exception:
        raise ErrorFirma("una llave pública no es base64 válido")
    if len(der) != 91 or not der.startswith(PREFIJO_SPKI):
        raise ErrorFirma("una llave pública no es una ECDSA P-256 (SPKI) válida")
    return der


def cargar_publicas(ruta, minimo=1):
    ruta = Path(ruta)
    if not ruta.is_file():
        raise ErrorFirma(f"falta {ruta}. Crea las llaves con: bash herramientas/crear-llaves.sh")
    try:
        llaves = json.loads(ruta.read_text())["llaves"]
    except Exception:
        raise ErrorFirma(f"{ruta} no tiene el formato {{\"llaves\": [...]}}")
    if not isinstance(llaves, list) or len(llaves) < minimo:
        raise ErrorFirma(f"{ruta} no tiene llaves públicas todavía. Crea las llaves con: bash herramientas/crear-llaves.sh")
    for k in llaves:
        validar_publica(k)
    return llaves


def _pem_publica(b64):
    return "-----BEGIN PUBLIC KEY-----\n" + "\n".join(b64[i:i + 64] for i in range(0, len(b64), 64)) + "\n-----END PUBLIC KEY-----\n"


def verificar(texto, firma_b64, publicas):
    """True si la firma vale con alguna de las llaves públicas."""
    try:
        firma = base64.b64decode(firma_b64, validate=True)
    except Exception:
        return False
    if not firma or firma[0] != 0x30:
        return False
    with tempfile.TemporaryDirectory(prefix="bazar-verif-") as t:
        sig = Path(t) / "firma.der"
        sig.write_bytes(firma)
        for i, k in enumerate(publicas):
            pem = Path(t) / f"p{i}.pem"
            pem.write_text(_pem_publica(k))
            r = subprocess.run(["openssl", "dgst", "-sha256", "-verify", str(pem), "-signature", str(sig)],
                               input=texto.encode(), capture_output=True)
            if r.returncode == 0:
                return True
    return False


# ---------- Firmar ----------
def ruta_llave(nombre):
    if nombre in ("principal", "reserva"):
        base = Path(os.environ.get("BAZAR_LLAVES_DIR") or Path.home() / "bazar-tv-llaves")
        return base / nombre / f"{nombre}.key.enc"
    return Path(nombre).expanduser()


def ruta_jks():
    return Path(os.environ.get("BAZAR_LLAVES_DIR") or Path.home() / "bazar-tv-llaves") / "android" / "bazar-tv.jks"


def _firmar_openssl(llave, texto, clave):
    r, w = os.pipe()
    try:
        os.write(w, clave.encode() + b"\n")
        os.close(w)
        p = subprocess.run(["openssl", "dgst", "-sha256", "-sign", str(llave), "-passin", f"fd:{r}", "-binary"],
                           input=texto.encode(), capture_output=True, pass_fds=(r,))
    finally:
        os.close(r)
    if p.returncode != 0 or not p.stdout or p.stdout[0] != 0x30:
        raise ErrorClave("contraseña incorrecta (o la llave está dañada)")
    return base64.b64encode(p.stdout).decode()


def pedir_clave(texto="Contraseña de la llave de firma: "):
    return getpass.getpass(texto)


def con_clave(accion, intentos=3, aviso="Contraseña: "):
    """Pide la contraseña y llama a accion(clave); si es incorrecta, deja reintentar."""
    for n in range(intentos):
        clave = pedir_clave(aviso)
        try:
            return accion(clave)
        except ErrorClave as e:
            print(f"  {e}", file=sys.stderr)
    raise ErrorFirma("demasiados intentos con la contraseña")


def firmar_texto(texto, llave, publicas, clave=None):
    """Firma y comprueba al instante con las públicas. Devuelve la firma en base64."""
    llave = Path(llave)
    if not llave.is_file():
        raise ErrorFirma(f"no encuentro la llave {llave}. ¿Has ejecutado crear-llaves.sh?")
    if RAIZ in llave.resolve().parents:
        raise ErrorFirma("la llave de firma no puede estar dentro del proyecto")
    f = (lambda c: _firmar_openssl(llave, texto, c))
    firma = f(clave) if clave is not None else con_clave(f, aviso=f"Contraseña de la llave ({llave.parent.name}): ")
    if not verificar(texto, firma, publicas):
        raise ErrorFirma("la firma NO se verifica con las llaves públicas del proyecto: esa llave no es de las publicadas. No se escribe nada.")
    return firma


# ---------- Leer un IPK ----------
def _miembros_ar(b):
    if b[:8] != b"!<arch>\n":
        raise ErrorFirma("no es un IPK válido")
    p = 8
    while p < len(b):
        nombre, n = b[p:p + 16].decode().strip().rstrip("/"), int(b[p + 48:p + 58])
        yield nombre, b[p + 60:p + 60 + n]
        p += 60 + n + n % 2


def canal_de_repos(js):
    """Canal de la única línea `const|var|let CANAL = '…';` (comillas simples o dobles). Sin línea: moderno de la 1.0."""
    f = re.findall(r"^[ \t]*(?:const|var|let)[ \t]+CANAL[ \t]*=[ \t]*('[^'\n]*'|\"[^\"\n]*\")[ \t]*;?[ \t]*(?://.*)?$", js, re.M)
    if len(f) > 1 or len(re.findall(r"\b(?:const|var|let)\s+CANAL\b", js)) != len(f):
        raise ErrorFirma("el IPK no tiene la línea CANAL de repos.js una sola vez, con un texto fijo")
    canal = f[0][1:-1] if f else ""
    if canal not in CANALES:
        raise ErrorFirma(f"el IPK trae un canal desconocido: {canal!r} (permitidos: {', '.join(repr(c) for c in CANALES)})")
    return canal


def ipk_info(ruta):
    """(versión, llaves incrustadas o None, marcado_como_prueba, canal). Acepta el ar de ares-package (nombres sin «./», var en vez de const)."""
    version, llaves, prueba, canal, repos = None, None, False, "", 0
    for nombre, datos in _miembros_ar(Path(ruta).read_bytes()):
        if nombre == "control.tar.gz":
            t = tarfile.open(fileobj=io.BytesIO(datos))
            m = next((x for x in t.getmembers() if x.isfile() and x.name.lstrip("./") == "control"), None)
            if not m: raise ErrorFirma("el IPK no trae el archivo control")
            v = re.search(r"^Version: (.+)$", t.extractfile(m).read().decode(), re.M)
            version = v.group(1).strip() if v else None
        elif nombre == "data.tar.gz":
            t = tarfile.open(fileobj=io.BytesIO(datos))
            for m in t.getmembers():
                n = m.name[2:] if m.name.startswith("./") else m.name
                if n == LLAVES_EN_IPK:
                    f = re.findall(r"^(?:const|var|let) INCRUSTADAS = (.*?);( /\*prueba\*/)?$", t.extractfile(m).read().decode(), re.M)
                    if len(f) != 1: raise ErrorFirma("el IPK no tiene la línea de llaves incrustadas de catalogo.js (una sola vez)")
                    try: llaves = json.loads(f[0][0])
                    except ValueError: raise ErrorFirma("las llaves incrustadas del IPK no se pueden leer")
                    prueba = bool(f[0][1])
                elif n == CANAL_EN_IPK:
                    canal, repos = canal_de_repos(t.extractfile(m).read().decode()), repos + 1
    if not version:
        raise ErrorFirma("el IPK no trae versión")
    if repos > 1: raise ErrorFirma("el IPK trae repos.js más de una vez")
    return version, llaves, prueba, canal


# ---------- Leer un APK (AndroidManifest.xml binario) ----------
def _cadenas(d, pos):
    cuenta, _, flags, inicio = struct.unpack_from("<IIII", d, pos + 8)
    utf8, out = bool(flags & 0x100), []
    for i in range(cuenta):
        off = struct.unpack_from("<I", d, pos + 28 + 4 * i)[0]
        q = pos + inicio + off
        if utf8:
            q += 2 if d[q] & 0x80 else 1
            n = d[q]
            if n & 0x80:
                n = ((n & 0x7F) << 8) | d[q + 1]
                q += 1
            q += 1
            out.append(d[q:q + n].decode("utf-8", "replace"))
        else:
            n = struct.unpack_from("<H", d, q)[0]
            q += 2
            if n & 0x8000:
                n = ((n & 0x7FFF) << 16) | struct.unpack_from("<H", d, q)[0]
                q += 2
            out.append(d[q:q + 2 * n].decode("utf-16-le", "replace"))
    return out


def apk_info(ruta):
    """(versionCode, versionName) leídos del propio APK."""
    try:
        d = zipfile.ZipFile(ruta).read("AndroidManifest.xml")
        if struct.unpack_from("<H", d, 0)[0] != 3:
            raise ValueError
        pos, cad, ids = struct.unpack_from("<H", d, 2)[0], [], []
        while pos + 8 <= len(d):
            t, h, s = struct.unpack_from("<HHI", d, pos)
            if s < 8:
                break
            if t == 1:
                cad = _cadenas(d, pos)
            elif t == 0x180:
                ids = list(struct.unpack_from(f"<{(s - h) // 4}I", d, pos + h))
            elif t == 0x102:
                nombre = struct.unpack_from("<i", d, pos + 20)[0]
                if cad[nombre] == "manifest":
                    ini, tam, cuenta = struct.unpack_from("<HHH", d, pos + 24)
                    codigo = nombre_v = None
                    for i in range(cuenta):
                        a = pos + 16 + ini + i * tam
                        _, n, crudo, _, _, tipo, dato = struct.unpack_from("<iiiHBBI", d, a)
                        clave = cad[n] if 0 <= n < len(cad) else ""
                        rid = ids[n] if 0 <= n < len(ids) else 0
                        if clave == "versionCode" or rid == 0x0101021b:
                            codigo = dato
                        elif clave == "versionName" or rid == 0x0101021c:
                            nombre_v = cad[crudo] if crudo >= 0 else (cad[dato] if tipo == 3 else None)
                    if codigo is None or not nombre_v:
                        raise ValueError
                    return codigo, nombre_v
            pos += s
    except (KeyError, zipfile.BadZipFile):
        raise ErrorFirma("el APK no se puede leer (¿es un APK?)")
    except (ValueError, struct.error, IndexError):
        pass
    raise ErrorFirma("no se pudo leer versionCode y versionName del APK")


# ---------- Firma del APK con apksigner (almacén de Android) ----------
def _sdk_bt():
    base = Path(os.environ.get("BAZAR_SDK") or Path.home() / ".cache/bazar-android/sdk") / "build-tools"
    c = sorted(base.glob("*/lib/apksigner.jar")) if base.is_dir() else []
    if not c:
        raise ErrorFirma(f"no encuentro apksigner en {base} (variable BAZAR_SDK para otro SDK)")
    return c[-1].parent.parent


def _docker_java(montajes, args, clave):
    cmd = ["docker", "run", "--rm", "-i", "--network", "none"]
    for a, b, modo in montajes:
        cmd += ["-v", f"{a}:{b}:{modo}"]
    return subprocess.run(cmd + [IMAGEN_JAVA, *args], input=(clave + "\n").encode() if clave is not None else None, capture_output=True)


def firmar_apk_android(entrada, salida, jks, clave):
    """Firma el APK con el almacén (la contraseña va por la entrada estándar del contenedor, sin red)."""
    bt, jks = _sdk_bt(), Path(jks)
    if not jks.is_file():
        raise ErrorFirma(f"no encuentro el almacén {jks}. ¿Has ejecutado crear-llaves.sh?")
    with tempfile.TemporaryDirectory(prefix="bazar-apk-") as t:
        shutil.copy(entrada, Path(t) / "entrada.apk")
        mont = [(bt, "/bt", "ro"), (jks.parent, "/k", "ro"), (t, "/w", "rw")]
        r = _docker_java(mont, ["java", "-jar", "/bt/lib/apksigner.jar", "sign", "--ks", f"/k/{jks.name}", "--ks-type", "pkcs12",
                                "--ks-key-alias", "bazar-tv", "--ks-pass", "stdin", "--out", "/w/firmado.apk", "/w/entrada.apk"], clave)
        if r.returncode != 0 or not (Path(t) / "firmado.apk").exists():
            err = (r.stderr + r.stdout).decode(errors="replace")
            if re.search(r"password|keystore|tampered|integrity", err, re.I):
                raise ErrorClave("contraseña incorrecta del almacén de Android")
            raise ErrorFirma("apksigner no pudo firmar el APK:\n" + err[-600:])
        v = _docker_java(mont, ["java", "-jar", "/bt/lib/apksigner.jar", "verify", "/w/firmado.apk"], None)
        if v.returncode != 0:
            raise ErrorFirma("apksigner verify rechaza el APK firmado:\n" + (v.stderr + v.stdout).decode(errors="replace")[-600:])
        Path(salida).parent.mkdir(parents=True, exist_ok=True)
        shutil.copy(Path(t) / "firmado.apk", salida)


# ---------- Publicar la firma ----------
def anadir_firma_r(docs, firma, canal=""):
    """Pone «firma» en el objeto manifest del índice del canal (r.json, r-webos4.json…) y en su manifiesto suelto, si está."""
    docs = Path(docs)
    r = docs / INDICE_CANAL[canal]
    j = json.loads(r.read_text())
    j["packages"][0]["manifest"]["firma"] = firma
    r.write_text(json.dumps(j, indent=2) + "\n")
    m = docs / MANIFIESTO_CANAL[canal]
    if m.exists():
        j = json.loads(m.read_text())
        j["firma"] = firma
        m.write_text(json.dumps(j, indent=2) + "\n")


def crear_android_json(docs, apk, salida_apk, nuevo_codigo, nombre, sha, notas_en, notas_es, firma, cuenta=CUENTA):
    j = {"versionCode": nuevo_codigo, "versionName": nombre,
         "url": f"https://github.com/{cuenta}/releases/download/v{nombre}/bazar-tv.apk",
         "sha256": sha, "bytes": Path(salida_apk).stat().st_size, "notas": {"en": notas_en, "es": notas_es}, "firma": firma}
    Path(docs).mkdir(parents=True, exist_ok=True)
    (Path(docs) / "android.json").write_text(json.dumps(j, indent=2, ensure_ascii=False) + "\n")
    return j


def leer_anterior(ruta, clave):
    ruta = Path(ruta) if ruta else None
    if not ruta or not ruta.is_file():
        return None
    try:
        j = json.loads(ruta.read_text())
        return j["packages"][0]["manifest"]["version"] if clave == "r" else j["versionCode"]
    except Exception:
        raise ErrorFirma(f"{ruta} no se puede leer: no se sabe qué versión hay publicada")


def preparar_android(apk, salida_dir, docs, llave, notas_en, notas_es, publicas_tele, publicas_android, anterior=None, ya_firmado=False, jks=None, clave=None):
    """Firma el APK y crea docs/android.json. Devuelve el JSON."""
    codigo, nombre = apk_info(apk)
    exigir_mayor(codigo, leer_anterior(anterior, "a"), "APK")
    if not (notas_en and notas_es):
        raise ErrorFirma("faltan las notas de la versión (--notas-en y --notas-es)")
    llaves_app = cargar_publicas(publicas_android)
    llaves = cargar_publicas(publicas_tele)
    if llaves_app != llaves:
        raise ErrorFirma("las llaves públicas de la app de Android no coinciden con las del proyecto")
    final = Path(salida_dir) / "bazar-tv.apk"
    if ya_firmado:
        Path(salida_dir).mkdir(parents=True, exist_ok=True)
        shutil.copy(apk, final)
        firma_clave = clave
    else:
        def paso(c):
            firmar_apk_android(apk, final, jks or ruta_jks(), c)
            return c
        firma_clave = paso(clave) if clave is not None else con_clave(paso, aviso="Contraseña (almacén de Android y llave): ")
    sha = hashlib.sha256(final.read_bytes()).hexdigest()
    cod2, nom2 = apk_info(final)
    if (cod2, nom2) != (codigo, nombre):
        raise ErrorFirma("el APK firmado no coincide con el original")
    firma = firmar_texto(texto_android(codigo, sha), llave, llaves, clave=firma_clave)
    return crear_android_json(docs, apk, final, codigo, nombre, sha, notas_en, notas_es, firma)


def main(argv=None):
    ap = argparse.ArgumentParser(description="Firma versiones de Bazar TV")
    sub = ap.add_subparsers(dest="cmd", required=True)
    for n in ("ipk", "apk"):
        s = sub.add_parser(n)
        s.add_argument("archivo")
        s.add_argument("--llave", default="principal", help="principal, reserva o ruta a la llave")
        s.add_argument("--publicas", default=str(RAIZ / "fuente/comun/llaves-publicas.json"))
        s.add_argument("--docs", default=str(RAIZ / "docs"))
        s.add_argument("--anterior", help="r.json / android.json publicado, para exigir una versión mayor")
    s = sub.choices["apk"]
    s.add_argument("--notas-en"), s.add_argument("--notas-es")
    s.add_argument("--ya-firmado", action="store_true")
    s.add_argument("--jks"), s.add_argument("--publicas-android", default=str(RAIZ.parent / "bazar-tv-android/app/src/main/assets/llaves-publicas.json"))
    s.add_argument("--salida", default=str(RAIZ / "salida/release-android"))
    v = sub.add_parser("verificar")
    v.add_argument("archivo"), v.add_argument("firma")
    v.add_argument("--publicas", default=str(RAIZ / "fuente/comun/llaves-publicas.json"))
    a = ap.parse_args(argv)
    try:
        if a.cmd == "verificar":
            ruta = Path(a.archivo)
            sha = hashlib.sha256(ruta.read_bytes()).hexdigest()
            texto = texto_tele(ipk_info(ruta)[0], sha, ipk_info(ruta)[3]) if ruta.suffix == ".ipk" else texto_android(apk_info(ruta)[0], sha)
            ok = verificar(texto, a.firma, cargar_publicas(a.publicas))
            print("firma válida" if ok else "firma NO válida")
            return 0 if ok else 1
        if a.cmd == "ipk":
            version, incrustadas, prueba, canal = ipk_info(a.archivo)
            if prueba:
                raise ErrorFirma("este IPK está marcado como de prueba: no se firma")
            exigir_mayor(version, leer_anterior(a.anterior or Path(a.docs) / INDICE_CANAL[canal], "r"), "IPK")
            publicas = cargar_publicas(a.publicas)
            if incrustadas != publicas:
                raise ErrorFirma("las llaves públicas del IPK no son las del proyecto: reconstrúyelo con construir.py")
            sha = hashlib.sha256(Path(a.archivo).read_bytes()).hexdigest()
            firma = firmar_texto(texto_tele(version, sha, canal), ruta_llave(a.llave), publicas)
            if (Path(a.docs) / INDICE_CANAL[canal]).exists():
                anadir_firma_r(a.docs, firma, canal)
                print(f"Firma añadida a {Path(a.docs) / INDICE_CANAL[canal]}")
            else:
                print("firma:", firma)
        else:
            j = preparar_android(a.archivo, a.salida, a.docs, ruta_llave(a.llave), a.notas_en, a.notas_es, a.publicas, a.publicas_android,
                                 anterior=a.anterior or Path(a.docs) / "android.json", ya_firmado=a.ya_firmado, jks=a.jks)
            print(f"APK {j['versionName']} (código {j['versionCode']}) firmado: {Path(a.salida) / 'bazar-tv.apk'} y {Path(a.docs) / 'android.json'}")
    except ErrorFirma as e:
        sys.exit(f"ERROR: {e}")
    return 0


if __name__ == "__main__":
    sys.exit(main())

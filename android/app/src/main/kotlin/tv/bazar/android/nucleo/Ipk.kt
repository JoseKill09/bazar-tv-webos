package tv.bazar.android.nucleo

import java.io.ByteArrayInputStream
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.GZIPInputStream

/** Paso a Kotlin de fuente/servicio/ipk.js y manual.js: el nombre real del paquete dentro de un IPK, lo que ocupará y de una dirección a sus .ipk. */
internal object Ipk {
    private const val MAX_CONTROL = 1_000_000; private const val MAX_TAR = 5_000_000
    private const val MAX_DATOS = 2_000_000_000L; private const val MAX_TEXTO = 200_000L
    private val LATIN1 = Charsets.ISO_8859_1
    private val SALTO = Regex("\\r?\\n"); private val PAQUETE = Regex("^[pP][aA][cC][kK][aA][gG][eE]:")

    /** Solo vale el campo del archivo «control»: otro archivo del tar podría contener un «Package:» falso. Null = ninguno, ambiguo o roto. */
    internal fun nombreEnTar(t: ByteArray): String? {
        var id: String? = null; var p = 0L
        while (p + 512 <= t.size && t[p.toInt()].toInt() != 0) {
            val q = p.toInt()
            val nombre = String(t, q, 100, LATIN1).substringBefore('\u0000').let { if (it.startsWith("./")) it.substring(2) else if (it.startsWith("/")) it.substring(1) else it }
            val n = Js.parseOctal(String(t, q + 124, 12, LATIN1)); val tipo = t[q + 156].toInt()
            if (n < 0) return null // con un tamaño negativo el recorrido de JavaScript podría no acabar nunca
            if (nombre == "control" && (tipo == 48 || tipo == 0)) {
                if (!id.isNullOrEmpty()) return null // dos «control»: ambiguo, se rechaza
                val ini = q + 512; val fin = minOf(t.size.toLong(), ini + n).toInt()
                val l = String(t, minOf(ini, t.size), maxOf(0, fin - ini), LATIN1).split(SALTO).filter { PAQUETE.containsMatchIn(it) }
                if (l.size != 1) return null
                id = Js.trim(l[0].substring(8))
            }
            p += 512 + Math.ceil(n / 512.0).toLong() * 512
        }
        return id
    }

    private fun campoNumero(c: ByteArray, de: Int, a: Int): Long? { val d = Js.parseInt10(String(c, de, a - de, LATIN1)) ?: return null; return if (d >= 0 && d < 1e15) d.toLong() else null }
    private fun nombreAr(c: ByteArray) = Js.trim(String(c, 0, 16, LATIN1)).let { if (it.endsWith("/")) it.dropLast(1) else it }

    /** El id que lleva dentro el IPK (ar > control.tar.gz > control). "" si el campo viene vacío; null si no es un IPK válido. */
    fun idDelIpk(ruta: File): String? = try {
        RandomAccessFile(ruta, "r").use { f ->
            val tam = f.length(); val cab = ByteArray(60)
            if (tam < 8) return@use null
            f.seek(0); f.readFully(cab, 0, 8)
            if (String(cab, 0, 8, LATIN1) != "!<arch>\n") return@use null
            var pos = 8L
            while (pos + 60 <= tam) {
                f.seek(pos); f.readFully(cab, 0, 60)
                val nombre = nombreAr(cab); val n = campoNumero(cab, 48, 58) ?: return@use null
                if (nombre == "control.tar.gz") {
                    if (n > MAX_CONTROL) return@use null
                    val b = ByteArray(n.toInt()); f.seek(pos + 60); var hecho = 0
                    while (hecho < b.size) { val r = f.read(b, hecho, b.size - hecho); if (r <= 0) break; hecho += r }
                    return@use nombreEnTar(descomprime(b) ?: return@use null)
                }
                pos += 60 + n + (n % 2)
            }
            null
        }
    } catch (e: Exception) { null }

    /** gunzip con tope de salida: una bomba de compresión no puede llenar la memoria. */
    private fun descomprime(b: ByteArray): ByteArray? = try {
        GZIPInputStream(ByteArrayInputStream(b)).use { g ->
            val sal = java.io.ByteArrayOutputStream(); val buf = ByteArray(16384)
            while (true) { val r = g.read(buf); if (r < 0) break; sal.write(buf, 0, r); if (sal.size() > MAX_TAR) return null }
            sal.toByteArray()
        }
    } catch (e: java.io.IOException) { null }

    /**
     * El sistema instala en la carpeta que trae el paquete, no en la que dice «control»: las dos tienen que ser la misma app.
     * Sin esto, un paquete podría decir que es una app y pisar otra. Se lee data.tar.gz al vuelo, sin escribir nada.
     */
    fun coincide(ruta: File, id: String): Boolean = try { Interior(id).revisa(ruta) } catch (e: Exception) { false }

    private class Interior(private val id: String) {
        private val enlaces = HashSet<String>(); private var largo: String? = null; private var destino: String? = null; private var ficha = false

        private fun sitio(f: RandomAccessFile): LongRange? {
            val tam = f.length(); val cab = ByteArray(60); var datos: LongRange? = null; var controles = 0; var pos = 8L
            while (pos + 60 <= tam) {
                f.seek(pos); f.readFully(cab, 0, 60)
                val nombre = nombreAr(cab); val n = campoNumero(cab, 48, 58) ?: return null
                if (pos + 60 + n > tam) return null
                if (nombre.startsWith("control.tar")) controles++
                if (nombre.startsWith("data.tar")) { if (datos != null || nombre != "data.tar.gz" || n == 0L) return null; datos = (pos + 60) until (pos + 60 + n) }
                pos += 60 + n + (n % 2)
            }
            return if (controles == 1) datos else null
        }

        fun revisa(ruta: File): Boolean {
            val r = RandomAccessFile(ruta, "r").use { sitio(it) } ?: return false
            ruta.inputStream().use { base ->
                base.channel.position(r.first)
                var quedan = r.last - r.first + 1
                val tramo = object : java.io.InputStream() {
                    override fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) < 1) -1 else b[0].toInt() and 255 }
                    override fun read(b: ByteArray, off: Int, len: Int): Int { if (len == 0) return 0; if (quedan <= 0) return -1; val n = base.read(b, off, minOf(len.toLong(), quedan).toInt()); if (n > 0) quedan -= n; return n }
                    override fun available(): Int = minOf(quedan, 65536L).toInt() // GZIPInputStream lo mira para saber si sigue otro bloque gzip
                }
                GZIPInputStream(tramo, 65536).use { return recorre(it) }
            }
        }

        /** Lee [n] bytes justos; null si no queda nada. Si se corta a medias, falla. */
        private fun lee(g: GZIPInputStream, n: Int): ByteArray? {
            val b = ByteArray(n); var hecho = 0
            while (hecho < n) { val k = g.read(b, hecho, n - hecho); if (k < 0) break; hecho += k }
            if (hecho == 0) return null
            if (hecho < n) throw java.io.EOFException()
            return b
        }

        private val CARPETAS = setOf("applications", "services", "packages")

        /**
         * Solo rutas de la propia app (usr/palm/applications/<id>), de sus servicios (usr/palm/services/<id>[.x]) y de su ficha de paquete (usr/palm/packages/<id>);
         * lo de arriba, solo como carpetas. Los enlaces no pueden apuntar fuera de la carpeta de su dueño ni se escribe a través de ellos. Igual que ipk.js.
         */
        private fun rutaValida(p: List<String>, tipo: Char, enlace: String): Boolean {
            if (p.isEmpty()) return true
            if (p[0] != "usr" || (p.size > 1 && p[1] != "palm") || (p.size > 2 && p[2] !in CARPETAS)) return false
            if (p.size > 3 && !(p[3] == id || (p[2] == "services" && p[3].startsWith("$id.")))) return false
            if (p.size < 4 && tipo != '5') return false
            if (tipo == '1' || tipo == '2') { // el destino de un enlace no puede salir de la carpeta de su dueño
                val q = if (tipo == '1') ArrayList<String>() else ArrayList(p.dropLast(1))
                if (p.size < 4 || enlace.isEmpty() || enlace.startsWith("/")) return false
                for (x in enlace.split('/')) { if (x == "..") { if (q.isNotEmpty()) q.removeAt(q.size - 1) } else if (x.isNotEmpty() && x != ".") q.add(x) }
                if (q.size < 4 || q.subList(0, 4) != p.subList(0, 4)) return false
            }
            return true
        }

        private fun recorre(g: GZIPInputStream): Boolean {
            val tirar = ByteArray(65536); var total = 0L
            while (true) {
                val c = lee(g, 512) ?: break
                total += 512; if (total > MAX_DATOS) return false
                if (c.all { it.toInt() == 0 }) continue // bloque vacío: el final o relleno
                if (c[124].toInt() and 128 != 0) return false
                val n = Js.parseOctal(String(c, 124, 12, LATIN1)); if (n < 0) return false
                val bloques = (n + 511) / 512 * 512
                total += bloques; if (total > MAX_DATOS) return false
                val tipo = if (c[156].toInt() == 0) '0' else (c[156].toInt() and 255).toChar()
                if (tipo == 'g') return false // cambiaría el nombre de todo lo que sigue
                if (tipo == 'L' || tipo == 'K' || tipo == 'x') {
                    if (n == 0L || n > MAX_TEXTO) return false
                    val b = (lee(g, bloques.toInt()) ?: return false).copyOf(n.toInt())
                    when (tipo) { 'L' -> largo = texto(b, 0, b.size); 'K' -> destino = texto(b, 0, b.size); else -> if (!registros(b)) return false }
                    continue
                }
                val pre = if (String(c, 257, 5, LATIN1) == "ustar" && c[263].toInt() == 48) texto(c, 345, 155) else ""
                val nombre = largo ?: ((if (pre.isEmpty()) "" else "$pre/") + texto(c, 0, 100)); largo = null
                val p = nombre.split('/').filter { it.isNotEmpty() && it != "." }
                if (".." in p) return false
                val enlace = destino ?: texto(c, 157, 100); destino = null
                if (tipo == '3' || tipo == '4' || tipo == '6') return false // ni dispositivos ni tuberías
                if (!rutaValida(p, tipo, enlace)) return false
                for (i in 1 until p.size) if (p.subList(0, i).joinToString("/") in enlaces) return false // nada puede escribirse a través de un enlace
                if (tipo == '2') enlaces.add(p.joinToString("/"))
                if (p.size > 3 && p[0] == "usr" && p[1] == "palm" && p[2] == "applications" && p.size == 5 && p[4] == "appinfo.json") {
                    if ((tipo != '0' && tipo != '7') || n == 0L || n > MAX_TEXTO) return false
                    val b = (lee(g, bloques.toInt()) ?: return false)
                    if (Js.prop(Json.lee(String(b, 0, n.toInt(), Charsets.UTF_8).removePrefix("\uFEFF")), "id") != id) return false
                    ficha = true; continue
                }
                if (tipo == '1' || tipo == '2' || tipo == '5') continue
                var falta = bloques
                while (falta > 0) { val k = g.read(tirar, 0, minOf(falta, tirar.size.toLong()).toInt()); if (k < 0) return false; falta -= k }
            }
            return ficha
        }

        private fun texto(b: ByteArray, de: Int, n: Int) = String(b, de, n, Charsets.UTF_8).substringBefore('\u0000')

        /** Registros «largo clave=valor» de una cabecera pax. */
        private fun registros(b: ByteArray): Boolean {
            var i = 0
            while (i < b.size) {
                var e = i; while (e < b.size && b[e].toInt() != 32) e++
                val l = String(b, i, e - i, LATIN1).toIntOrNull() ?: return false
                if (e >= b.size || l <= e - i + 1 || l > b.size - i) return false
                val r = String(b, e + 1, i + l - 1 - (e + 1), Charsets.UTF_8)
                if (r.startsWith("path=")) largo = r.substring(5)
                if (r.startsWith("linkpath=")) destino = r.substring(9)
                if (r.startsWith("size=")) return false
                i += l
            }
            return true
        }
    }

    /** Lo que ocupará un IPK que ya está en disco: el final de data.tar.gz dice su tamaño sin comprimir. */
    fun ocupaArchivo(ruta: File): Long? = try {
        RandomAccessFile(ruta, "r").use { f ->
            val tam = f.length(); val c = ByteArray(60); var i = 8L
            while (i + 60 <= tam) {
                f.seek(i); f.readFully(c, 0, 60)
                val nombre = nombreAr(c); val n = campoNumero(c, 48, 58) ?: return@use null
                if (nombre == "data.tar.gz") { val u = ByteArray(4); f.seek(i + 60 + n - 4); return@use if (f.read(u, 0, 4) == 4) ((u[0].toLong() and 255) or ((u[1].toLong() and 255) shl 8) or ((u[2].toLong() and 255) shl 16) or ((u[3].toLong() and 255) shl 24)) else null }
                i += 60 + n + (n and 1)
            }
            null
        }
    } catch (e: Exception) { null }
}

internal class ArchivoResuelto(val url: String, val nombre: String? = null, val tam: Long = 0, val version: String = "")

internal object Manual {
    private val GITHUB = Regex("^(?:www\\.)?github\\.com\\z"); private val IPK = Regex("\\.[iI][pP][kK]\\z"); private val DOT_GIT = Regex("\\.git\\z")
    /** encodeURIComponent */
    fun codifica(s: String): String {
        val sb = StringBuilder(); var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c in "-_.!~*'()") { sb.append(c); i++; continue }
            val cp = if (Character.isHighSurrogate(c) && i + 1 < s.length && Character.isLowSurrogate(s[i + 1])) Character.toCodePoint(c, s[i + 1]) else if (Character.isSurrogate(c)) throw IllegalArgumentException("URI malformed") else c.code
            for (b in String(Character.toChars(cp)).toByteArray(Charsets.UTF_8)) sb.append('%').append("0123456789ABCDEF"[(b.toInt() shr 4) and 15]).append("0123456789ABCDEF"[b.toInt() and 15])
            i += Character.charCount(cp)
        }
        return sb.toString()
    }

    /** Una dirección de GitHub que no es el IPK en sí (el repositorio o una publicación) se traduce a sus archivos .ipk. [baja] recibe (url, tope, plazo en ms). */
    suspend fun resuelve(url: String, baja: suspend (String, Int, Long) -> String, api: String): List<ArchivoResuelto> {
        val u = Url.parse(url) ?: throw IllegalArgumentException("URL"); val p = u.pathname.split('/').filter { it.isNotEmpty() }
        if (!GITHUB.matches(u.hostname) || (p.getOrNull(2) == "releases" && p.contains("download"))) return listOf(ArchivoResuelto(url))
        if (p.getOrNull(2) == "blob" || p.getOrNull(2) == "raw") return listOf(ArchivoResuelto("https://raw.githubusercontent.com/${p[0]}/${p[1]}/${p.drop(3).joinToString("/")}"))
        if (p.size < 2 || (p.getOrNull(2) != null && p[2] != "releases")) return listOf(ArchivoResuelto(url))
        val repo = "$api/repos/${codifica(p[0])}/${codifica(DOT_GIT.replaceFirst(p[1], ""))}/releases"
        val etiqueta = if (p.getOrNull(2) == "releases" && p.getOrNull(3) == "tag" && p.getOrNull(4) != null) Js.decodeURIComponent(p.drop(4).joinToString("/")) else ""
        val d = Json.lee(baja(if (etiqueta.isNotEmpty()) "$repo/tags/${codifica(etiqueta)}" else "$repo?per_page=15", 3_000_000, 15000))
        val lista = (if (d is List<*>) d else listOf(d)).filter { x -> Js.truthy(x) && !Js.truthy(Js.prop(x, "draft")) && Js.prop(x, "assets") is List<*> }
        fun con(x: Any?) = (Js.prop(x, "assets") as List<*>).filter { a -> Js.truthy(a) && IPK.containsMatchIn(Js.str(Js.o(Js.prop(a, "name"), ""))) && Js.prop(a, "browser_download_url") is String }
        val una = lista.firstOrNull { !Js.truthy(Js.prop(it, "prerelease")) && con(it).isNotEmpty() } ?: lista.firstOrNull { con(it).isNotEmpty() } ?: return emptyList()
        return con(una).take(8).map { a -> ArchivoResuelto(Js.prop(a, "browser_download_url") as String, Js.str(Js.prop(a, "name")), Js.num(Js.prop(a, "size")).let { if (it.isNaN() || it == 0.0) 0L else it.toLong() }, Js.str(Js.o(Js.prop(una, "tag_name"), ""))) }
    }

    private val CORTE = Regex("[?#]"); private val BARRAS = Regex("[\\\\/]"); private val CONTROL = Regex("[\\u0000-\\u001f<>]")
    /** El nombre que se enseña mientras no se sepa qué app es. */
    fun nombre(v: String?): String {
        var s = v ?: ""
        try { s = Js.decodeURIComponent(s) } catch (e: IllegalArgumentException) {}
        val n = CONTROL.replace(BARRAS.split(CORTE.split(s, 2)[0]).last(), "").let { if (it.length > 80) it.substring(0, 80) else it }
        return n.ifEmpty { "archivo.ipk" }
    }
}

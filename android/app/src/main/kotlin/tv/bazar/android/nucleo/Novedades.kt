package tv.bazar.android.nucleo

import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import tv.bazar.android.tienda.Novedad
import tv.bazar.android.tienda.Novedades

/** Como replaceFirst, pero con la sustitución calculada. */
internal fun Regex.primero(s: String, f: (MatchResult) -> String): String { val m = find(s) ?: return s; return s.substring(0, m.range.first) + f(m) + s.substring(m.range.last + 1) }

/** Una publicación de GitHub (con [etiqueta] e [ipks]) o una versión de un archivo de cambios (con [version]). */
internal data class Dato(val texto: String, val version: String = "", val etiqueta: String = "", val nombre: String = "", val previa: Boolean = false, val fecha: Long = 0, val ipks: List<String> = emptyList())
internal class Vecina(val id: String, val familia: String)
internal class VecinaIpk(val id: String, val ipk: String)

/** Paso a Kotlin de fuente/servicio/novedades.js: qué trae cada versión, de las publicaciones de GitHub o de un archivo de cambios. */
internal object Cambios {
    const val FRESCO = 6 * 3600_000L; const val MAX_VERSIONES = 20; const val MAX_COPIAS = 60

    private val WS = Js.WS; private const val P = Js.PALABRA
    private val LINEA_FUERA = Regex("^[$WS]{0,20}(?:```|~~~|\\[![$P]{1,20}\\]|\\|?[$WS:|\\-]{0,200}-{3}[$WS:|\\-]{0,200}\\z|[*_=\\-]{3,200}[$WS]{0,20}\\z|\\**${Js.ci("full changelog")}\\**[$WS]?:)")
    private val CITA = Regex("^[$WS]{0,20}(?:>[$WS]?){1,5}"); private val TITULO = Regex("^[$WS]{0,20}#{1,6}[$WS]{1,20}")
    private val VINETA = Regex("^([$WS]{0,20})[*+\\-][$WS]{1,20}(?:\\[[ xX]\\][$WS])?"); private val BARRA_INI = Regex("^[$WS]{0,20}\\|"); private val BARRA_FIN = Regex("\\|[$WS]{0,20}\\z"); private val BARRA_MEDIO = Regex("[$WS]\\|[$WS]")
    private val IMAGEN = Regex("!\\[[^\\[\\]\\n]{0,300}\\]\\([^()\\n]{0,1000}\\)"); private val ENLACE = Regex("\\[([^\\[\\]\\n]{0,300})\\]\\([^()\\n]{0,1000}\\)")
    private val PULL = Regex("https://github\\.com/[$P.\\-]{1,40}/[$P.\\-]{1,100}/(?:pull|issues)/([0-9]{1,9})")
    private val ENFASIS = Regex("\\*\\*|~~|`")
    private val BAJO2 = Regex("(^|[$WS(])__(?=[^$WS])([^_\\n]{1,300})__")
    private val ENFASIS1 = Regex("(${Js.INICIO_LINEA}|[$WS(])[*_](?=[^$WS])([^*_\\n]{1,300})[*_](?=${Js.FIN_LINEA}|[$WS.,:;!?)])")
    private val ESCAPE = Regex("\\\\([\\\\*_#`~\\[\\]()>.!\\-])")
    private val COLA = Regex("[$WS]+[^$WS]{0,40}\\z")

    /** Markdown a texto. Todas las repeticiones están acotadas para que un texto hostil no bloquee nada. */
    fun mdATexto(md: String?, max: Int = 1800): String {
        var t = (md ?: "").let { if (it.length > 20000) it.substring(0, 20000) else it }.replace("\r", "")
        t = t.split("<!--").mapIndexed { i, x -> if (i == 0) x else { val k = x.indexOf("-->"); if (k < 0) "" else x.substring(k + 3) } }.joinToString("")
        t = t.split('\n').filter { !LINEA_FUERA.containsMatchIn(it) }.joinToString("\n") { l0 ->
            var l = CITA.replaceFirst(l0, ""); l = TITULO.replaceFirst(l, "")
            l = VINETA.primero(l) { it.groupValues[1] + "• " }
            l = BARRA_INI.replaceFirst(l, ""); l = BARRA_FIN.replaceFirst(l, ""); BARRA_MEDIO.replace(l, " · ")
        }
        t = IMAGEN.replace(t, ""); t = ENLACE.replace(t) { it.groupValues[1] }
        t = PULL.replace(t) { "#" + it.groupValues[1] }
        t = ENFASIS.replace(t, "")
        t = BAJO2.replace(t) { it.groupValues[1] + it.groupValues[2] }
        t = ENFASIS1.replace(t) { it.groupValues[1] + it.groupValues[2] }
        t = ESCAPE.replace(t) { it.groupValues[1] }
        t = Catalogo.sinHtml(t)
        return if (t.length > max) COLA.replaceFirst(t.substring(0, max - 1), "") + "…" else t
    }

    // ---- Versiones y a qué app pertenecen
    class Partes(val version: String, val familia: String)
    private val CON_PUNTOS = Regex("^(${Js.PUNTO}*?)([0-9]{1,9}(?:\\.[0-9]{1,9}){1,5})(${Js.PUNTO}*)\\z")
    private val SOLO_NUM = Regex("^(${Js.PUNTO}*?)([0-9]{1,12})()\\z")
    private val COLA_VERSION = Regex("^[-+._]?(?:${listOf("alpha", "beta", "rc", "pre", "preview", "dev", "hotfix", "patch", "build", "nightly").joinToString("|") { Js.ci(it) }}|[a-zA-Z]?[0-9])[$P.+\\-]*\\z")
    private val V_FINAL = Regex("(^|[^a-z])v\\z"); private val NO_ALFANUM_FIN = Regex("[^a-z0-9]+\\z"); private val PALABRA_SUELTA = Regex("^(?:release|version|ver|rel|stable|build|r)\\z"); private val NO_ALFANUM_INI = Regex("^[^a-z0-9]+")
    fun partes(etiqueta: String?): Partes {
        val e = (etiqueta ?: "").let { if (it.length > 120) it.substring(0, 120) else it }
        val m = CON_PUNTOS.find(e) ?: SOLO_NUM.find(e) ?: return Partes("", e.lowercase())
        val m3 = m.groupValues[3]
        val cola = if (COLA_VERSION.matches(m3)) m3 else ""
        var ante = m.groupValues[1].lowercase(); ante = V_FINAL.primero(ante) { it.groupValues[1] }; ante = NO_ALFANUM_FIN.replaceFirst(ante, ""); ante = PALABRA_SUELTA.replaceFirst(ante, "")
        return Partes(m.groupValues[2] + cola, if (cola.isNotEmpty() || m3.isEmpty()) ante else ante + "|" + NO_ALFANUM_INI.replaceFirst(m3.lowercase(), ""))
    }
    fun archivo(u: String): String = try { Js.decodeURIComponent(Url.parse(u)!!.pathname.split('/').last()).lowercase() } catch (e: Exception) { "" }
    private val CUALQUIER_VERSION = Regex("[-_. ]?v?[0-9]{1,9}(?:\\.[0-9]{1,9}){1,5}(?:[-_.]?(?:alpha|beta|rc|dev)[.0-9]{0,9})?"); private val COLA_NOMBRE = Regex("[-_.](?:all|arm|noarch|webos)\\z")
    fun sinVersion(n: String): String = NO_ALFANUM_FIN.replaceFirst(COLA_NOMBRE.replaceFirst(CUALQUIER_VERSION.replace(n.removeSuffix0(".ipk"), ""), ""), "")
    private fun String.removeSuffix0(s: String) = if (endsWith(s)) substring(0, length - s.length) else this
    fun llevaId(n: String, id: String): Boolean {
        val i = n.indexOf(id.lowercase()); if (i < 0) return false
        val f = n.substring(minOf(i + id.length, n.length))
        val antes = if (i > 0) n[i - 1] else ' '
        return !(antes in 'a'..'z' || antes in '0'..'9' || antes == '.') && (f.isEmpty() || f == ".ipk" || !(f[0] in 'a'..'z' || f[0] in '0'..'9' || f[0] == '.'))
    }
    private val GITHUB = Regex("^(?:www\\.)?github\\.com\\z"); private val DUENO = Regex("^[a-zA-Z0-9][a-zA-Z0-9\\-]{0,38}\\z"); private val REPO = Regex("^[$P.\\-]{1,100}\\z"); private val SOLO_PUNTOS = Regex("^\\.+\\z"); private val DOT_GIT = Regex("\\.[gG][iI][tT]\\z")
    fun repoDe(u: String?): String? {
        val x = Url.parse(u ?: return null) ?: return null
        if (!GITHUB.matches(x.hostname) || x.esquema != "https") return null
        val trozos = x.pathname.split('/').drop(1); val d = trozos.getOrNull(0) ?: ""; val r = DOT_GIT.replaceFirst(trozos.getOrNull(1) ?: "", "")
        return if (DUENO.matches(d) && REPO.matches(r) && !SOLO_PUNTOS.matches(r)) "$d/$r" else null
    }
    private val DESCARGA = Regex("^https://(?:www\\.)?github\\.com/[^/]+/[^/]+/releases/download/([^/]+)/")
    fun etiquetaDe(u: String?): String { val m = DESCARGA.find(u ?: ""); return try { if (m != null) Js.decodeURIComponent(m.groupValues[1]) else "" } catch (e: IllegalArgumentException) { "" } }

    /** Publicaciones de un repositorio → solo las de esta app, aunque publique varias. [o] aporta su ipk y su versión. */
    fun deLaApp(pubs: List<Dato>, id: String, ipkO: String, versionO: String, vecinas: List<Vecina>, preliminar: String): List<Dato> {
        val mio = archivo(ipkO); val mia = sinVersion(mio); val actual = etiquetaDe(ipkO)
        fun es(n: String) = llevaId(n, id) || (mia.isNotEmpty() && sinVersion(n) == mia)
        fun deOtra(n: String) = vecinas.any { llevaId(n, it.id) || (it.familia.isNotEmpty() && sinVersion(n) == it.familia) }
        val igual = pubs.firstOrNull { it.etiqueta == actual } ?: pubs.firstOrNull { p -> p.ipks.any { es(it) } }
            ?: pubs.firstOrNull { partes(it.etiqueta).version.isNotEmpty() && Catalogo.compara(partes(it.etiqueta).version, versionO) == 0 }
        val familia = if (igual != null && partes(igual.etiqueta).version.isNotEmpty()) partes(igual.etiqueta).familia else ""
        val sal = LinkedHashMap<String, Dato>()
        for (p in pubs) {
            val e = partes(p.etiqueta); val propio = p.ipks.firstOrNull { es(it) }
            if (propio == null && ((p.ipks.isNotEmpty() && p.ipks.all { deOtra(it) }) || (e.version.isNotEmpty() && e.familia != familia) || (e.version.isEmpty() && p.etiqueta != actual))) continue
            // Un lote con varias apps lleva la versión de cada una en el nombre de su archivo
            var version = e.version
            val enArchivo = if (propio != null) partes(COLA_NOMBRE.replaceFirst(propio.removeSuffix0(".ipk"), "")).version else ""
            if (p.etiqueta == actual) version = versionO
            else if (propio != null && enArchivo.isNotEmpty() && enArchivo.contains('.') && !(version.contains('.') && propio.contains(version))) version = enArchivo
            if (version.isEmpty()) version = partes(p.nombre).version
            if (version.isEmpty()) continue
            if (!sal.containsKey(version)) sal[version] = Dato(version = version, previa = p.previa, fecha = p.fecha, texto = (if (p.previa) preliminar + (if (p.texto.isNotEmpty()) "\n" else "") else "") + p.texto)
        }
        return sal.values.toList()
    }

    private val ES_HTML = Regex("^[$WS]*(?:<!${Js.ci("doctype")}|<${Js.ci("html")}|<${Js.ci("h")}[0-9]|<${Js.ci("p")}${Js.SIN_PALABRA_DESPUES}|<${Js.ci("div")}|<${Js.ci("ul")})")
    private val TITULO_VERSION = Regex("^[$WS]{0,3}(?:#{1,4}[$WS]{1,5}|\\*\\*|(?=\\[?[vV]?[0-9]{1,9}\\.[0-9]{1,9}(?:\\.[0-9]{1,9})?\\]?[$WS]{0,5}(?:\\z|[-–—:(])))" +
        "(?:[vV][eE][rR][sS][iI][oOóÓ][nN][$WS]|${Js.ci("release")}[$WS])?\\[?[vV]?([0-9]{1,9}(?:\\.[0-9]{1,9}){1,5}(?:-[$P.]{1,30})?)\\]?(${Js.PUNTO}{0,120})\\z")
    private val FECHA_ISO = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
    /** Archivo de cambios: se parte por los títulos que contienen un número de versión. */
    fun deCambios(t0: String, disponible: String): List<Dato> {
        val t = if (ES_HTML.containsMatchIn(t0)) Catalogo.sinHtml(t0) else t0
        class V(val version: String, val fecha: Long) { val l = ArrayList<String>() }
        val sal = ArrayList<V>(); var v: V? = null
        for (l in (if (t.length > 200000) t.substring(0, 200000) else t).split('\n')) {
            val m = TITULO_VERSION.find(l)
            if (m != null) { if (sal.size >= MAX_VERSIONES) break; val f = FECHA_ISO.find(m.groupValues[2]); v = V(m.groupValues[1], if (f != null) Js.fecha(f.value) else 0).also { sal.add(it) } }
            else v?.l?.add(l)
        }
        if (sal.isNotEmpty()) return sal.map { Dato(version = it.version, fecha = it.fecha, texto = mdATexto(it.l.joinToString("\n"))) }
        val uno = mdATexto(t); return if (uno.isNotEmpty()) listOf(Dato(version = disponible, fecha = 0, texto = uno)) else emptyList()
    }
}

/** El estado de la consulta: copias en disco, una petición a la vez por clave y pausa cuando GitHub limita. Pide y guarda a través de lo que se le dé. */
internal class ConsultaNovedades(
    private val api: String, private val pide: suspend (String, Map<String, String>) -> Resp, private val archivo: File?, private val textos: Textos,
    private val scope: CoroutineScope, private val ahora: () -> Long = System::currentTimeMillis,
) {
    private class Copia(val cuando: Long, val etag: String, val datos: List<Dato>)
    private class Resultado(val datos: List<Dato>, val aviso: String? = null)
    private val lock = Any()
    private val copias = LinkedHashMap<String, Copia>()
    private val enCurso = HashMap<String, Deferred<Resultado>>()
    @Volatile private var pausa = 0L
    private val AGENTE = mapOf("Accept" to "application/vnd.github+json", "X-GitHub-Api-Version" to "2022-11-28")

    init { cargaDeDisco() }

    private fun cargaDeDisco() {
        val t = try { archivo?.takeIf { it.isFile && it.length() < 20_000_000 }?.readText() } catch (e: Exception) { null } ?: return
        val raiz = try { Json.lee(t) } catch (e: JsonMalo) { return } as? Map<*, *> ?: return
        for ((k, c) in raiz) {
            if (k !is String || c !is Map<*, *>) continue
            val cuando = c["cuando"] as? Double ?: continue; val lista = c["datos"] as? List<*> ?: continue
            val datos = lista.map { p -> dato(p) ?: return@map null }
            if (datos.any { it == null }) continue
            copias[k] = Copia(cuando.toLong(), (c["etag"] as? String).orEmpty(), datos.filterNotNull())
        }
    }
    private fun dato(p: Any?): Dato? {
        if (p !is Map<*, *>) return null
        val texto = p["texto"] as? String ?: return null; val fecha = (p["fecha"] as? Double)?.toLong() ?: 0
        val version = p["version"]
        if (version is String && version.isNotEmpty()) return Dato(texto = texto, version = version, fecha = fecha, previa = p["previa"] == true)
        if (Js.truthy(version)) return null
        val ipks = (p["ipks"] as? List<*>)?.takeIf { l -> l.all { it is String } }?.map { it as String } ?: return null
        return Dato(texto = texto, etiqueta = p["etiqueta"] as? String ?: return null, nombre = p["nombre"] as? String ?: return null, previa = p["previa"] == true, fecha = fecha, ipks = ipks)
    }
    private fun guarda() {
        val f = archivo ?: return
        val datos = synchronized(lock) { copias.mapValues { (_, c) -> mapOf("cuando" to c.cuando, "etag" to c.etag, "datos" to c.datos.map { d ->
            if (d.version.isNotEmpty()) mapOf("version" to d.version, "fecha" to d.fecha, "texto" to d.texto, "previa" to d.previa)
            else mapOf("etiqueta" to d.etiqueta, "nombre" to d.nombre, "previa" to d.previa, "fecha" to d.fecha, "texto" to d.texto, "ipks" to d.ipks) }) } }
        try { val tmp = File(f.path + ".tmp"); tmp.writeText(Json.escribe(datos)); if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) } } catch (e: Exception) { /* sin copia en disco, no pasa nada */ }
    }
    private fun anota(k: String, c: Copia) { synchronized(lock) { copias.remove(k); copias[k] = c; while (copias.size > Cambios.MAX_COPIAS) copias.remove(copias.keys.first()) }; guarda() }
    private fun copia(k: String) = synchronized(lock) { copias[k] }

    private suspend fun trae(k: String, url: String, lee: (String) -> List<Dato>, vieja: Boolean, github: Boolean): Resultado {
        val c = copia(k); val edad = if (c != null) Math.abs(ahora() - c.cuando) else Long.MAX_VALUE
        if (c != null && edad < (if (vieja) 30 * 60_000L else Cambios.FRESCO)) return Resultado(c.datos)
        val d = synchronized(lock) {
            enCurso[k] ?: scope.async(start = CoroutineStart.LAZY) {
                try { consulta(k, url, lee, c, edad, github) } finally { synchronized(lock) { enCurso.remove(k) } }
            }.also { enCurso[k] = it; it.start() }
        }
        return d.await()
    }
    private suspend fun consulta(k: String, url: String, lee: (String) -> List<Dato>, c: Copia?, edad: Long, github: Boolean): Resultado {
        fun conCopia(aviso: String) = if (c != null) Resultado(c.datos, textos.conCopia(aviso, edad)) else Resultado(emptyList(), aviso)
        if (github && ahora() < pausa) return conCopia(textos.limiteGithub())
        try {
            val r = pide(url, (if (github) AGENTE else emptyMap()) + (if (c != null && c.etag.isNotEmpty()) mapOf("If-None-Match" to c.etag) else emptyMap()))
            if (r.codigo == 304 && c != null) { anota(k, Copia(ahora(), c.etag, c.datos)); return Resultado(c.datos) }
            if (r.codigo == 403 || r.codigo == 429) {
                val ra = Js.num(r.cab("retry-after")).let { if (it.isNaN()) 0.0 else it }
                val s = if (ra != 0.0) ra else if (r.cab("x-ratelimit-remaining") == "0") Js.num(r.cab("x-ratelimit-reset")) - ahora() / 1000.0 else 0.0
                if (github) pausa = ahora() + (Math.min(3600.0, Math.max(60.0, if (s.isNaN()) 0.0 else s)) * 1000).toLong()
                return conCopia(if (github) textos.limiteGithub() else textos.noConsulta())
            }
            val datos = if (r.codigo == 200) lee(r.texto) else emptyList()
            anota(k, Copia(ahora(), r.cab("etag").take(200), datos)); return Resultado(datos)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { return conCopia(textos.noConsulta()) }
    }

    private fun publicaciones(t: String): List<Dato> {
        val l = Json.lee(t) as? List<*> ?: throw JsonMalo("formato")
        fun cad(v: Any?, n: Int) = if (v is String) v.take(n) else ""
        return l.filter { r -> r is Map<*, *> && r["draft"] != true && r["tag_name"] is String }.take(30).map { r ->
            r as Map<*, *>
            Dato(etiqueta = cad(r["tag_name"], 120), nombre = Js.texto(r["name"], 120), previa = r["prerelease"] == true, fecha = Js.fecha(r["published_at"] as? String),
                texto = Cambios.mdATexto(cad(r["body"], 20000)),
                ipks = ((r["assets"] as? List<*>) ?: emptyList<Any?>()).map { a -> cad(Js.prop(a, "name"), 200).lowercase() }.filter { it.endsWith(".ipk") }.take(40))
        }
    }

    suspend fun novedades(id: String, o: OrigenCat, vecinas: List<VecinaIpk>, instalada: String): Novedades {
        fun acaba(l: List<Dato>, aviso: String?): Novedades {
            val orden = l.sortedWith { a, b -> val c = Catalogo.compara(b.version, a.version); if (c != 0) c else b.fecha.compareTo(a.fecha) }
            return Novedades(orden.take(Cambios.MAX_VERSIONES).map { Novedad(Js.texto(it.version, 40), it.fecha, it.texto, instalada.isNotEmpty() && Catalogo.compara(it.version, instalada) > 0) }, aviso ?: "")
        }
        var aviso = ""; val pre = textos.preliminar()
        try {
            val deIpk = if (Cambios.etiquetaDe(o.ipk).isNotEmpty()) Cambios.repoDe(o.ipk) else null
            val candidatos = listOfNotNull(deIpk, Cambios.repoDe(o.fuente), Cambios.repoDe(o.cambios), Cambios.repoDe(o.ipk)).distinct().take(2)
            var mudas: List<Dato>? = null
            for (g in candidatos) {
                val k = "gh:" + g.lowercase(); val c = copia(k)
                val falta = c != null && c.datos.isNotEmpty() && !Cambios.deLaApp(c.datos, id, o.ipk, o.version, emptyList(), pre).any { Catalogo.compara(it.version, o.version) >= 0 }
                val r = trae(k, "$api/repos/$g/releases?per_page=30", ::publicaciones, falta, true); aviso = r.aviso ?: aviso
                val propia = Cambios.sinVersion(Cambios.archivo(o.ipk))
                val otras = vecinas.filter { (Cambios.repoDe(it.ipk) ?: "").lowercase() == g.lowercase() }.map { Vecina(it.id, Cambios.sinVersion(Cambios.archivo(it.ipk))) }.filter { it.familia != propia }
                val l = Cambios.deLaApp(r.datos, id, o.ipk, o.version, otras, pre).filter { !(it.previa && Catalogo.compara(it.version, o.version) > 0) }
                if (l.any { it.texto.isNotEmpty() }) return acaba(l, r.aviso)
                if (l.isNotEmpty() && mudas == null) mudas = l
            }
            if (o.cambios.isNotEmpty()) {
                val m = BLOB.find(o.cambios); val url = if (m != null) "https://raw.githubusercontent.com/${m.groupValues[1]}/${m.groupValues[2]}" else o.cambios
                if (m != null || Cambios.repoDe(url) == null) {
                    val r = trae("cl:$url", url, { Cambios.deCambios(it, o.version) }, false, false); aviso = r.aviso ?: aviso
                    if (r.datos.isNotEmpty()) return acaba(r.datos, r.aviso)
                }
            }
            if (mudas != null) return acaba(mudas, aviso.ifEmpty { textos.sinNotas() })
        } catch (e: CancellationException) { throw e } catch (e: Exception) { aviso = textos.noConsulta() }
        return acaba(emptyList(), aviso.ifEmpty { textos.sinNovedades() })
    }
    private val BLOB = Regex("^https://github\\.com/([^/]+/[^/]+)/(?:blob|raw)/(${Js.PUNTO}+)\\z")
}

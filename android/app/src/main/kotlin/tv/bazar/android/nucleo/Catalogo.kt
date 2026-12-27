package tv.bazar.android.nucleo

import java.security.MessageDigest
import tv.bazar.android.tienda.Categoria
import tv.bazar.android.tienda.Nivel

/** Paso a Kotlin de fuente/servicio/catalogo.js: limpia, une y elige. Todo lo que llega de fuera se trata como no fiable. */
internal object Catalogo {
    /** Solo para pruebas: admite http hacia 127.0.0.1 (el `permiteLocal` de catalogo.js). */
    @Volatile var local = false

    val ID = Regex("[A-Za-z0-9][A-Za-z0-9.+\\-]{1,127}")
    private val DATA_IMG = Regex("^data:image/(png|jpeg|webp|gif);base64,")
    private val DATA_RESTO = Regex("^data:${Js.PUNTO}*")
    private val SHA = Regex("[0-9a-fA-F]{64}")

    const val MAX_ENLACE = 2000
    fun corto(s: String): String = MessageDigest.getInstance("SHA-1").digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }.take(12)

    private fun segura(u: Url) = (u.esquema == "https" || (local && u.esquema == "http" && u.hostname == "127.0.0.1")) && !(Destinos.privada(u.hostname) && !(local && u.hostname == "127.0.0.1")) // ni IPs de casa, de loopback ni reservadas: los nombres se comprueban al conectar (Destinos.Sockets)
    /** Dirección absoluta y segura, o vacía. Admite imágenes incrustadas. */
    fun enlace(v: Any?, base: String? = null): String {
        if (v !is String || v.isEmpty()) return ""
        if (DATA_IMG.containsMatchIn(v)) return if (v.length < 60000) v else ""
        if (v.length > MAX_ENLACE) return "" // un repositorio no puede llenar la memoria con direcciones enormes
        val b = if (base != null) (Url.parse(base) ?: return "") else null
        val u = Url.parse(v, b) ?: return ""
        return if (segura(u)) u.href else ""
    }
    private fun sinData(s: String) = if (s.startsWith("data:")) DATA_RESTO.replaceFirst(s, "") else s

    fun compara(a: String?, b: String?): Int {
        fun p(v: String?): List<Double> {
            val s = if (v.isNullOrEmpty()) "0" else v
            val t = if (s.isNotEmpty() && (s[0] == 'v' || s[0] == 'V')) s.substring(1) else s
            val corte = t.indexOfFirst { it == '-' || it == '+' }
            return (if (corte < 0) t else t.substring(0, corte)).split('.').map { Js.parseInt10(it) ?: 0.0 }
        }
        val x = p(a); val y = p(b)
        for (i in 0 until maxOf(x.size, y.size)) { val u = x.getOrElse(i) { 0.0 }; val w = y.getOrElse(i) { 0.0 }; if (u != w) return if (u > w) 1 else -1 }
        return 0
    }

    private val SEPARA_REGLA = Regex("[${Js.WS}]+(?=[<>=])")
    private val TERMINO = Regex("^(>=|<=|>|<|=)?[${Js.WS}]*v?([0-9]+(?:\\.[0-9]+)*)")
    /** true / false, o null si no se puede saber. */
    fun compatible(regla: String?, version: String?): Boolean? {
        if (regla.isNullOrEmpty() || version.isNullOrEmpty()) return null
        var visto = false
        val t = Js.trim(regla); val trozos = ArrayList<String>(); var ini = 0
        for (m in SEPARA_REGLA.findAll(t)) { trozos.add(t.substring(ini, m.range.first)); ini = m.range.last + 1 }
        trozos.add(t.substring(ini))
        for (tr in trozos) {
            val m = TERMINO.find(tr) ?: continue
            visto = true
            val n = m.groupValues[2].split('.').size
            val c = compara(version.split('.').take(n).joinToString("."), m.groupValues[2])
            val ok = when (m.groupValues[1].ifEmpty { "=" }) { ">=" -> c >= 0; "<=" -> c <= 0; ">" -> c > 0; "<" -> c < 0; else -> c == 0 }
            if (!ok) return false
        }
        return if (visto) true else null
    }

    // ---- HTML a texto. Expresiones sin retroceso cuadrático: un texto hostil no debe poder bloquear nada
    private val SCRIPT_ESTILO = Regex("(<" + "/?" + "(?:" + Js.ci("script") + "|" + Js.ci("style") + ")" + Js.SIN_PALABRA_DESPUES + "[^<>]*>)")
    private val LI = Regex("<" + Js.ci("li") + Js.SIN_PALABRA_DESPUES + "[^<>]*>")
    private val SALTO = Regex("<(?:" + Js.ci("br") + "|/" + Js.ci("p") + "|/" + Js.ci("h") + "[0-9]|/" + Js.ci("div") + "|/" + Js.ci("ul") + ")" + Js.SIN_PALABRA_DESPUES + "[^<>]*>")
    private val ETIQUETA = Regex("<[a-zA-Z!/][^<>]*>")
    private val ESPACIOS = Regex("[ \\t]+"); private val ANTES_DESPUES = Regex(" *\\n *"); private val SALTOS = Regex("\\n{3,}")
    private val BLANCOS = Regex("[ \\n\\t]+")
    /** Los resúmenes salen en una línea: sin las etiquetas ni los saltos que algunos autores ponen. */
    fun unaLinea(v: Any?): String = if (v is String) Js.texto(sinHtml(v).replace(BLANCOS, " "), 240) else ""
    fun sinHtml(h: String): String {
        val s = if (h.length > 200000) h.substring(0, 200000) else h
        val sb = StringBuilder(); var dentro = false; var ini = 0
        for (m in SCRIPT_ESTILO.findAll(s)) { if (!dentro) sb.append(s, ini, m.range.first); dentro = s[m.range.first + 1] != '/'; ini = m.range.last + 1 }
        if (!dentro) sb.append(s, ini, s.length)
        var t = sb.toString()
        t = LI.replace(t, "\n• ").let { SALTO.replace(it, "\n") }.let { ETIQUETA.replace(it, "") }
        t = t.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace(Regex("&#0?39;|&apos;"), "'").replace("&amp;", "&")
        t = ESPACIOS.replace(t, " "); t = ANTES_DESPUES.replace(t, "\n"); t = SALTOS.replace(t, "\n\n")
        return Js.texto(t, 6000)
    }

    private val CATS: Map<String, Categoria> = mapOf("game" to Categoria.JUEGOS, "multimedia" to Categoria.MULTIMEDIA, "homemedia" to Categoria.SERVIDOR, "streaming" to Categoria.STREAMING, "entertainment" to Categoria.STREAMING,
        "utility" to Categoria.HERRAMIENTAS, "internet" to Categoria.HERRAMIENTAS, "system" to Categoria.SISTEMA, "launcher" to Categoria.LANZADORES, "amblight" to Categoria.PERSONALIZACION, "screensaver" to Categoria.PERSONALIZACION)

    /** Una entrada de repositorio → ficha limpia con un solo origen, o null si no sirve. [base] resuelve lo del manifiesto; [pagina], lo de la entrada. */
    fun limpia(p: Any?, m: Any?, repo: RepoDef, base: String, pagina: String = repo.url): AppCat? {
        val pag = pagina.ifEmpty { repo.url }
        if (!Js.truthy(p) || !Js.truthy(m)) return null
        val id = Js.prop(m, "id"); if (id !is String || !ID.matches(id)) return null
        val ipk = enlace(Js.prop(m, "ipkUrl"), base); if (ipk.isEmpty() || ipk.startsWith("data:")) return null
        val h = Js.prop(m, "ipkHash"); val hs = if (Js.truthy(h)) Js.prop(h, "sha256") else null
        val sha = if (hs is String && SHA.matches(hs)) hs.lowercase() else ""
        val req = Js.o(Js.prop(p, "requirements"), null)
        val rootV = Js.prop(m, "rootRequired")
        val root: Boolean? = if (rootV == true || rootV == "true") true else if (rootV == false) false else null
        val minWebos = Js.prop(m, "minWebOSVersion")
        val webos = Js.texto(Js.o(Js.prop(req, "webosRelease"), ""), 40).ifEmpty { if (Js.truthy(minWebos)) ">=" + Js.texto(Js.str(minWebos), 12) else "" }
        val soc = Js.prop(req, "deviceSoC").let { if (it is List<*>) it.joinToString(", ") { s -> Js.texto(s, 20) } else "" }
        val capt = (Js.prop(p, "screenshots") as? List<*> ?: emptyList<Any?>()).map { s ->
            enlace(if (s is String) s else if (Js.truthy(s)) Js.o(Js.o(Js.prop(s, "url"), Js.prop(s, "uri")), Js.prop(s, "src")) else s, pag)
        }.filter { it.isNotEmpty() && (local || !it.startsWith("data:")) }.take(8)
        val stats = Js.prop(p, "stats")
        val origen = OrigenCat(
            clave = corto(repo.url + "\n" + ipk), repo = repo.url, repoNombre = repo.nombre, nivel = repo.nivel, version = Js.texto(Js.str(Js.o(Js.prop(m, "version"), "0")), 30), ipk = ipk, sha = sha,
            tam = Js.numero(Js.prop(m, "ipkSize")), root = root, compatible = null, webos = webos, soc = soc,
            cambios = sinData(enlace(Js.o(Js.prop(p, "changelogUrl"), Js.prop(m, "changelogUrl")), pag)), fuente = sinData(enlace(Js.prop(m, "sourceUrl"), base)),
        )
        val clave = Js.str(Js.prop(p, "category"))
        return AppCat(
            id = id, titulo = Js.texto(Js.o(Js.prop(p, "title"), Js.prop(m, "title")), 80).ifEmpty { id },
            resumen = unaLinea(Js.o(Js.prop(p, "shortDescription"), Js.prop(m, "appDescription"))),
            icono = enlace(Js.prop(p, "iconUri"), pag).ifEmpty { enlace(Js.prop(m, "iconUri"), base) }, cat = CATS[clave] ?: Categoria.OTRAS, capturas = capt,
            descargas = (if (Js.truthy(stats)) Js.numero(Js.prop(stats, "downloads")) else 0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            larga = sinData(enlace(Js.prop(p, "fullDescriptionUrl"), pag)), larga2 = sinHtml(Js.str(Js.o(Js.o(Js.prop(m, "longDescription"), Js.prop(p, "description")), ""))),
            origenes = listOf(origen),
        )
    }

    /** Rescata los paquetes completos de un repositorio con el JSON mal formado. Una sola pasada. */
    fun rescata(t: String): List<Any?> {
        class Nodo(val ini: Int) { var id = false; var title = false; var manifiesto = false; var hijo = false }
        val pila = ArrayList<Nodo>(); val sal = ArrayList<Any?>()
        var i = 0
        while (i < t.length && sal.size < 1000) {
            val c = t[i].code
            if (c == 34) { // cadena; un salto de línea sin escapar significa que le falta la comilla
                val ini = i + 1; i++
                while (i < t.length) { val d = t[i].code; if (d == 92) i++ else if (d == 34 || d == 10) break; i++ }
                val o = pila.lastOrNull(); val n = i - ini
                if (o != null && n in 2..11) {
                    var k = i + 1; while (k < t.length && Js.esEspacio(t[k])) k++
                    if (k < t.length && t[k] == ':') { val q = t.substring(ini, minOf(i, t.length)); if (q == "id") o.id = true else if (q == "title") o.title = true else if (q == "manifest" || q == "manifestUrl") o.manifiesto = true }
                }
            } else if (c == 123) { if (pila.size >= 200) break; pila.add(Nodo(i)) }
            else if (c == 125 && pila.isNotEmpty()) {
                val o = pila.removeAt(pila.size - 1); val sirve = o.id && o.title && o.manifiesto
                if (sirve && !o.hijo) try { sal.add(Json.lee(t.substring(o.ini, i + 1))) } catch (e: JsonMalo) {}
                if ((sirve || o.hijo) && pila.isNotEmpty()) pila[pila.size - 1].hijo = true
            }
            i++
        }
        return sal
    }

    private val ADULTAS = setOf("org.malagueta.app", "io.github.pustal.stashwebos", "com.lust.webos")
    private val DE_ADULTOS = run {
        val ni = Js.SIN_PALABRA_ANTES; val nd = Js.SIN_PALABRA_DESPUES; val sp = "[${Js.WS}]"
        Regex("$ni${Js.ci("porn")}|$ni${Js.ci("nsfw")}$nd|$ni${Js.ci("hentai")}$nd|$ni${Js.ci("xxx")}$nd|$ni${Js.ci("adult")}${Js.ci("s")}?[ -]${Js.ci("only")}" +
            "|$ni${Js.ci("adult")} (?:${Js.ci("web")} ?${Js.ci("site")}${Js.ci("s")}?|${Js.ci("video")}${Js.ci("s")}?|${Js.ci("content")}|${Js.ci("tube")}|${Js.ci("movie")}${Js.ci("s")}?|${Js.ci("stream")}${Js.ci("s")}?)" +
            "|(?:^|[^A-Za-z0-9_+])(?:18$sp?\\+|\\+18)(?![A-Za-z0-9_])|${Js.ci("para adultos")}|${Js.ci("per adulti")}|${Js.ci("pour adultes")}")
    }
    /** Apps para adultos: por su id o por lo que dicen el título y el resumen (la descripción larga daría falsos avisos). */
    fun esAdulta(a: AppCat) = a.id in ADULTAS || DE_ADULTOS.containsMatchIn(a.titulo + " " + a.resumen)

    /** tv.bazar.app y sus servicios: ningún paquete ajeno puede llamarse así. */
    fun esMio(id: String): Boolean { val l = id.lowercase(); return l == YO || l.startsWith("$YO.") }
    const val YO = "tv.bazar.app"

    private class Acum(val a: AppCat) {
        var icono = a.icono; var capturas = a.capturas; var resumen = a.resumen; var larga = a.larga; var larga2 = a.larga2; var cat = a.cat; var descargas = a.descargas
        val origenes = ArrayList<OrigenCat>()
    }
    private val GH = Regex("^https://(?:github\\.com|raw\\.githubusercontent\\.com)/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)", RegexOption.IGNORE_CASE)
    /** «dueño/nombre» del proyecto de GitHub de donde sale un origen (por su IPK o su código), o vacío. */
    fun proyectoDe(o: OrigenCat): String {
        for (u in listOf(o.ipk, o.fuente)) { val m = GH.find(u) ?: continue; return m.groupValues[1] + "/" + m.groupValues[2].replace(Regex("\\.git$", RegexOption.IGNORE_CASE), "") }
        return ""
    }
    /** Rango de la fuente: autor > oficial > comunidad y propios (los que añade la persona no suplantan). */
    private fun rango(o: OrigenCat) = when (o.nivel) { Nivel.AUTOR -> 0; Nivel.OFICIAL -> 1; else -> 2 }
    /** [lecturas] en orden de prioridad. Cada ficha trae un solo origen. [datos]: lo del robot diario, o null. */
    fun une(lecturas: List<Pair<RepoDef, List<AppCat>>>, webos: String?, datos: DatosRobot? = null): List<AppCat> {
        val mapa = LinkedHashMap<String, Acum>()
        for ((repo, fichas) in lecturas) for (f in fichas) {
            val a = mapa.getOrPut(f.id) { Acum(f) }
            if (a.icono.isEmpty()) a.icono = f.icono
            if (a.capturas.isEmpty()) a.capturas = f.capturas
            if (a.resumen.isEmpty()) a.resumen = f.resumen
            if (a.larga.isEmpty() && a.larga2.isEmpty()) { a.larga = f.larga; a.larga2 = f.larga2 }
            if (a.cat == Categoria.OTRAS) a.cat = f.cat
            a.descargas = maxOf(a.descargas, f.descargas)
            val o = f.origenes[0].copy(nivel = repo.nivel, compatible = compatible(f.origenes[0].webos, webos))
            // solo dentro del mismo repositorio: otro con más prioridad no puede esconder el origen de quien sigue la persona
            if (a.origenes.none { it.repo == o.repo && (it.clave == o.clave || (o.sha.isNotEmpty() && it.sha == o.sha)) }) a.origenes.add(o)
        }
        return mapa.values.map { a ->
            val x = datos?.apps?.get(a.a.id); var origenes: List<OrigenCat> = a.origenes.toList()
            val proy = x?.proy?.takeIf { it.isNotEmpty() } ?: proyectoDe(origenes[0])
            var res = a.a.copy(icono = a.icono, capturas = a.capturas, resumen = a.resumen, larga = a.larga, larga2 = a.larga2, cat = a.cat, descargas = a.descargas, autor = if (proy.isNotEmpty()) proy.substringBefore('/') else "")
            if (datos != null) {
                origenes = origenes.map { o -> val p = proyectoDe(o); if (p.isNotEmpty() && datos.forks.containsKey(p.lowercase())) o.copy(deFork = p) else o }
                val vivos = origenes.filter { it.ipk !in datos.rotos }
                res = res.copy(rota = vivos.isEmpty()); if (vivos.isNotEmpty()) origenes = vivos
            }
            if (x != null) res = res.copy(
                descargas = if (x.d > 0) x.d.coerceAtMost(Int.MAX_VALUE.toLong()).toInt() else res.descargas, descargasVersion = x.dv.mapValues { it.value.coerceAtMost(Int.MAX_VALUE.toLong()).toInt() },
                estrellas = x.e.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), actividad = x.u, archivada = x.arch, matriz = x.matriz, matrizUrl = x.matrizUrl,
                forks = x.forks.filter { it in mapa },
            )
            res.copy(origenes = origenes)
        }
    }

    private fun usable(o: OrigenCat) = o.compatible != false && o.root != true
    private fun mejorVersion(l: List<OrigenCat>) = l.sortedWith { x, y -> compara(y.version, x.version) }[0]
    /** Fuente de una versión: con huella antes que sin ella y, dentro, autor > oficial > comunidad; a igualdad, el de más prioridad. */
    private fun fuenteDe(l: List<OrigenCat>) = l.sortedWith(compareBy<OrigenCat>({ if (it.sha.isEmpty()) 1 else 0 }, { rango(it) }))[0]
    /**
     * Mejor versión del repositorio seguido o, si no hay, la más nueva de autor u oficial (comunidad solo si no hay de otra). Una app instalada
     * sigue en su origen: cambiar pide permiso (A1). Igual que `elige` de catalogo.js.
     */
    fun elige(a: AppCat, repoSeguido: String?): OrigenCat {
        val delSeguido = a.origenes.filter { it.repo == repoSeguido && it.compatible != false }; val seguidos = delSeguido.filter { usable(it) }
        if (seguidos.isNotEmpty()) return mejorVersion(seguidos)
        if (delSeguido.isNotEmpty()) return mejorVersion(delSeguido) // solo pide root: se sigue ofreciendo desde el mismo repositorio
        val buenos = a.origenes.filter { usable(it) }; val propios = buenos.filter { rango(it) < 2 }; val pool = propios.ifEmpty { buenos }
        if (pool.isNotEmpty()) { val v = mejorVersion(pool); return fuenteDe(pool.filter { compara(it.version, v.version) == 0 }) }
        val sinRoot = a.origenes.filter { it.compatible != false }; val resto = sinRoot.ifEmpty { a.origenes }
        val p2 = resto.filter { rango(it) < 2 }.ifEmpty { resto }; val v = mejorVersion(p2)
        return fuenteDe(p2.filter { compara(it.version, v.version) == 0 })
    }
    /** La lista de la ficha: un origen por VERSIÓN (la mejor fuente de cada una), la más nueva primero. [elegido] siempre está. */
    fun porVersion(a: AppCat, elegido: OrigenCat?): List<OrigenCat> {
        val grupos = ArrayList<ArrayList<OrigenCat>>()
        for (o in a.origenes) { val g = grupos.firstOrNull { compara(it[0].version, o.version) == 0 }; if (g != null) g.add(o) else grupos.add(arrayListOf(o)) }
        val sal = grupos.map { g -> if (elegido != null && g.any { it.clave == elegido.clave && it.repo == elegido.repo }) elegido else fuenteDe(g.filter { usable(it) }.ifEmpty { g }) }
        return sal.sortedWith { x, y -> compara(y.version, x.version) }
    }
    /** Otros orígenes del mismo archivo (misma huella), por si [o] está caído. Sin huella no hay respaldo. */
    fun respaldos(a: AppCat, o: OrigenCat): List<OrigenCat> =
        if (o.sha.isEmpty()) emptyList() else a.origenes.filter { it !== o && it.sha == o.sha && it.ipk != o.ipk }.sortedBy { rango(it) }
}

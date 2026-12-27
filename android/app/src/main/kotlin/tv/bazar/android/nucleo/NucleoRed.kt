package tv.bazar.android.nucleo

import android.content.Context
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import tv.bazar.android.tienda.ArchivoIpk
import tv.bazar.android.tienda.Categoria
import tv.bazar.android.tienda.Nivel
import tv.bazar.android.tienda.Novedades

/*
 * El núcleo de la tienda en el móvil: lee los repositorios por internet y los une igual que Bazar TV en la tele.
 *
 * CÓMO SE CONSTRUYE (para TiendaMovil, que solo ve la interfaz [Nucleo]):
 *     val nucleo: Nucleo = NucleoRed.crea(context)           // lo normal: repositorios y categorías salen de assets/repos.json y assets/categorias.json
 * o, con todo a mano (pruebas):
 *     NucleoRed(repos, propio = urlDeLaTienda, tabla = mapOf(), cache = carpeta, textos = TextosRes(resources), cliente = ClienteUrl())
 * La carpeta de caché guarda los repositorios con su ETag y las novedades; se puede borrar sin perder nada. Los textos de error y los avisos
 * salen en el idioma del móvil (recursos `nuc_`); los fallos son [FalloNucleo], con un [FalloNucleo.Tipo] por si hay que decidir algo.
 *
 * Notas de uso:
 *  - Los repositorios de la persona se pasan a leeRepo con nivel PROPIO: no se les quitan las apps para adultos.
 *  - Para leer los ~200 repositorios basta lanzar leeRepo de todos a la vez: las peticiones tienen un tope común (16) y se pueden cancelar.
 *  - [une] guarda lo que necesita [novedades] (las demás apps del mismo repositorio de GitHub); llámalo antes que [novedades].
 *  - Si [LecturaRepo.aviso] no está vacío el JSON venía roto y se rescató a medias: JS la descarta si trae menos de la mitad de lo que había en la copia.
 *  - [cat] de cada [AppCat] ya viene clasificada (lista revisada, repositorio y reglas); para aplicar la corrección de la persona, [clasifica].
 *  - [cierra] libera las peticiones compartidas; no hace falta si la app muere.
 */
class NucleoRed(
    override val deSerie: List<RepoDef>, private val propio: String, private val tabla: Map<String, String>, cache: File?, private val textos: Textos,
    cliente: Cliente = ClienteUrl(), private val api: String = "https://api.github.com", plazos: Plazos = Plazos(), paralelas: Int = 16, private val ahora: () -> Long = System::currentTimeMillis, private val urlDatos: String = DATOS_URL,
) : Nucleo {
    private val red = Red(cliente, textos, cache?.let { File(it, "red") }, plazos, paralelas)
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val consulta = ConsultaNovedades(api, red::consulta, cache?.let { File(it, "novedades.json") }, textos, ambito, ahora)
    @Volatile private var vecinas: List<VecinaIpk> = emptyList()
    // datos.json del robot: en disco con su ETag; si falta o está dañado, todo sigue igual y en silencio
    private val archivoDatos = cache?.let { File(it, "datos.json") }; private val archivoEtag = cache?.let { File(it, "datos.etag") }
    @Volatile private var datos: DatosRobot? = try { archivoDatos?.takeIf { it.isFile && it.length() <= TOPE_DATOS }?.readText()?.let { DatosRobot.valida(it) } } catch (e: Exception) { null }
    private val largas = ConcurrentHashMap<String, String>()

    /** Solo para pruebas: admite http hacia 127.0.0.1. */
    internal fun permiteHttpLocal(si: Boolean) { Catalogo.local = si }
    fun cierra() { ambito.cancel() }

    /** Lo que se ha leído de un repositorio entre índice y manifiestos: pasarse de [MAX_REPO] es un fallo (se conserva la copia anterior). */
    private inner class Presupuesto { private val n = java.util.concurrent.atomic.AtomicLong(); @Volatile var excedido = false; fun cuenta(k: Int) { if (n.addAndGet(k.toLong()) > MAX_REPO) { excedido = true; throw red.fallo(FalloNucleo.Tipo.DEMASIADO_GRANDE) } } }
    private val HTTP = Regex("^https?:")

    override suspend fun leeDatos() {
        try {
            val etag = if (datos != null) try { archivoEtag?.takeIf { it.isFile }?.readText()?.trim().orEmpty().take(200) } catch (e: Exception) { "" } else ""
            val (cuerpo, et) = red.pide(urlDatos, red.plazos.texto, if (etag.isNotEmpty()) mapOf("If-None-Match" to etag) else emptyMap(), setOf(304, 404, 410)) { r ->
                if (r.codigo != 200) null to "" else red.lee(r, TOPE_DATOS) to r.cab("etag").take(200)
            }
            if (cuerpo == null) return
            val t = String(cuerpo, Charsets.UTF_8).removePrefix("\uFEFF"); val nuevo = DatosRobot.valida(t) ?: return // dañado: se conserva la última copia buena
            datos = nuevo
            try { archivoDatos?.let { f -> f.parentFile?.mkdirs(); f.writeText(t); archivoEtag?.writeText(if (et.contains('\n')) "" else et) } } catch (e: java.io.IOException) {}
        } catch (e: CancellationException) { throw e } catch (e: Exception) { /* sin red o sin archivo: se sigue con lo que haya */ }
    }
    /** Un manifiesto que da 404/410 ya no existe (se descarta); cualquier otro fallo de red (límite de peticiones, corte, 5xx) es pasajero. */
    private fun definitivo(e: FalloNucleo) = e.tipo == FalloNucleo.Tipo.HTTP && (e.detalle == "404" || e.detalle == "410")

    override suspend fun leeRepo(repo: RepoDef): LecturaRepo = leeRepo(repo, null)
    override suspend fun leeRepo(repo: RepoDef, previa: LecturaRepo?): LecturaRepo {
        if (Catalogo.enlace(repo.url).isEmpty()) throw red.fallo(FalloNucleo.Tipo.ENLACE_NO_SEGURO)
        val gasto = Presupuesto(); val vistos = LinkedHashSet<String>(); var url = Catalogo.enlace(repo.url); val paquetes = ArrayList<Pair<Any?, String>>(); var aviso = ""
        while (url.isNotEmpty() && url !in vistos && vistos.size < 10) {
            vistos.add(url)
            val t = red.texto(url, 4_000_000, red.plazos.texto); gasto.cuenta(t.length)
            val d: Any? = try { Json.lee(t) } catch (e: JsonMalo) {
                val r = Catalogo.rescata(t); if (r.isEmpty()) throw red.fallo(FalloNucleo.Tipo.JSON_ROTO)
                aviso = textos.avisoRescate(r.size); mapOf("packages" to r)
            }
            val pk = Js.prop(d, "packages") as? List<*> ?: throw red.fallo(FalloNucleo.Tipo.SIN_FORMATO)
            for (p in pk.take(maxOf(0, 1000 - paquetes.size))) paquetes.add(p to url)
            val sig = Js.prop(Js.prop(d, "paging"), "nextUrl")
            url = if (Js.truthy(sig) && paquetes.size < 1000) Catalogo.enlace(sig, url) else ""
        }
        val sem = Semaphore(6); val incompleta = java.util.concurrent.atomic.AtomicBoolean(false); val antes = previa?.apps?.associateBy { it.id }.orEmpty()
        val fichas = coroutineScope { paquetes.map { (p, pagina) -> async { sem.withPermit { ficha(p, pagina, repo, gasto, antes, incompleta) } } }.awaitAll() }.filterNotNull()
        if (paquetes.isNotEmpty() && fichas.isEmpty()) throw red.fallo(FalloNucleo.Tipo.NINGUNA_APP)
        return LecturaRepo(fichas, aviso, incompleta.get())
    }
    /** Una entrada rota no puede llevarse por delante al resto. */
    private suspend fun ficha(p: Any?, pagina: String, repo: RepoDef, gasto: Presupuesto, antes: Map<String, AppCat>, incompleta: java.util.concurrent.atomic.AtomicBoolean): AppCat? { var falloRed = false; return try {
        var m = Js.prop(p, "manifest"); var base = pagina; val mu = Js.prop(p, "manifestUrl")
        if (Js.truthy(p) && !Js.truthy(m) && Js.truthy(mu)) {
            base = Catalogo.enlace(mu, pagina); if (base.isEmpty()) return null
            val txt = try { red.texto(base, 300_000, red.plazos.texto) } catch (e: FalloNucleo) { falloRed = !definitivo(e); throw e }
            gasto.cuenta(txt.length); m = Json.lee(txt)
        } else if (Js.truthy(m) && Js.truthy(mu) && !HTTP.containsMatchIn(Js.str(Js.o(Js.prop(m, "ipkUrl"), "")))) base = Catalogo.enlace(mu, pagina).ifEmpty { base }
        Catalogo.limpia(p, m, repo, base, pagina)?.let { a ->
            // la firma solo cuenta en la propia Bazar TV y desde su repositorio; en lo demás va vacía
            if (a.id == Catalogo.YO && esPropio(repo.url)) a.copy(origenes = a.origenes.map { it.copy(firma = Js.texto(Js.prop(m, "firma"), 200)) }) else a
        }
    } catch (e: CancellationException) { throw e } catch (e: Exception) {
        if (gasto.excedido) throw e
        if (!falloRed) null else { incompleta.set(true); (Js.prop(p, "id") as? String)?.let { antes[it] } } // fallo pasajero: se conserva la ficha anterior
    } }

    /** La dirección es el índice de Bazar TV de alguno de sus canales (moderno, webos5, webos4). */
    private fun esPropio(url: String) = tv.bazar.android.tele.CompatWebos.esIndiceDeLaTienda(propio, url)

    override fun une(lecturas: List<Pair<RepoDef, LecturaRepo>>, webos: String): List<AppCat> {
        // La tienda solo se actualiza desde su repositorio y con huella; las apps para adultos, solo si la persona añade un repositorio que las traiga
        fun pasa(r: RepoDef, f: AppCat) = (!Catalogo.esMio(f.id) || (esPropio(r.url) && f.origenes[0].sha.isNotEmpty())) && (r.nivel == Nivel.PROPIO || !Catalogo.esAdulta(f))
        val apps = Catalogo.une(lecturas.map { (r, l) -> r to l.apps.filter { pasa(r, it) } }, webos, datos).map { it.copy(cat = Categorias.clasifica(it, null, tabla)) }
        vecinas = apps.flatMap { a -> a.origenes.map { VecinaIpk(a.id, it.ipk) } }
        largas.clear()
        return apps
    }
    /** La categoría de [app] con la corrección de la persona (si la hay) por delante de todo. [AppCat.cat] la trae ya sin corrección. */
    fun clasifica(app: AppCat, correccion: Categoria?): Categoria = Categorias.clasifica(app, correccion, tabla)

    override fun elige(app: AppCat, repoSeguido: String?): OrigenCat = Catalogo.elige(app, repoSeguido)
    override fun compara(a: String, b: String): Int = Catalogo.compara(a, b)

    override suspend fun descripcion(app: AppCat): String {
        largas[app.id]?.let { return it }
        var t = app.larga2
        if (app.larga.isNotEmpty()) try {
            t = Catalogo.sinHtml(red.texto(app.larga, 300_000, red.plazos.descripcion)).ifEmpty { t }; largas[app.id] = t
        } catch (e: CancellationException) { throw e } catch (e: Exception) { /* se reintentará */ }
        return t
    }

    override suspend fun novedades(app: AppCat, origen: OrigenCat, instalada: String): Novedades = consulta.novedades(app.id, origen, vecinas.filter { it.id != app.id }, instalada)

    override suspend fun ipkDeEnlace(url: String): List<ArchivoIpk> {
        val u = Js.trim(url).let { if (it.length > 1000) "" else Catalogo.enlace(it) }
        if (u.isEmpty() || u.startsWith("data:")) throw red.fallo(FalloNucleo.Tipo.ENLACE_NO_SEGURO)
        val l = try { Manual.resuelve(u, { x, tope, ms -> red.texto(x, tope.toLong(), ms, conCache = false) }, api) }
            catch (e: CancellationException) { throw e } catch (e: FalloNucleo) { throw red.fallo(FalloNucleo.Tipo.NO_LEIDO, e.message.orEmpty()) } catch (e: Exception) { throw red.fallo(FalloNucleo.Tipo.NO_LEIDO, textos.fallo(FalloNucleo.Tipo.JSON_ROTO)) }
        if (l.isEmpty()) throw red.fallo(FalloNucleo.Tipo.SIN_IPK)
        val sal = l.mapNotNull { a -> val d = Catalogo.enlace(a.url); if (d.isEmpty() || d.startsWith("data:")) null else ArchivoIpk(Manual.nombre(a.nombre ?: d), d, a.tam.coerceAtLeast(0)) }
        if (sal.isEmpty()) throw red.fallo(FalloNucleo.Tipo.ENLACE_NO_SEGURO)
        return sal
    }

    override suspend fun baja(url: String, destino: File, tope: Long, avisa: (hecho: Long, total: Long) -> Unit): String = red.baja(url, destino, tope, avisa)
    override fun idDelIpk(ipk: File): String? = Ipk.idDelIpk(ipk)?.takeIf { it.isNotEmpty() && Ipk.coincide(ipk, it) }
    override fun ocupara(ipk: File): Long? = Ipk.ocupaArchivo(ipk)

    companion object {
        const val MAX_REPO = 8L * 1024 * 1024
        const val TOPE_DATOS = 4L * 1024 * 1024
        const val DATOS_URL = "https://raw.githubusercontent.com/JoseKill09/bazar-tv-webos/index/datos.json"
        fun crea(contexto: Context): NucleoRed {
            val c = contexto.applicationContext
            val (repos, propio) = leeRepos(c.assets.open("repos.json").use { String(it.readBytes(), Charsets.UTF_8) })
            val tabla = c.assets.open("categorias.json").use { leeTabla(String(it.readBytes(), Charsets.UTF_8)) }
            return NucleoRed(repos, propio, tabla, File(c.cacheDir, "nucleo"), TextosRes(c.resources))
        }
        /** assets/repos.json: `{"propio": url, "repos": [{"nombre", "url", "nivel"}]}` en orden de prioridad. */
        internal fun leeRepos(json: String): Pair<List<RepoDef>, String> {
            val d = Json.lee(json) as Map<*, *>
            val l = (d["repos"] as List<*>).map { r -> r as Map<*, *>; RepoDef(r["nombre"] as String, r["url"] as String, Nivel.values().first { it.clave == r["nivel"] }) }
            return l to (d["propio"] as String)
        }
        internal fun leeTabla(json: String): Map<String, String> = (Json.lee(json) as Map<*, *>).entries.filter { it.key is String && it.value is String }.associate { it.key as String to it.value as String }
    }
}

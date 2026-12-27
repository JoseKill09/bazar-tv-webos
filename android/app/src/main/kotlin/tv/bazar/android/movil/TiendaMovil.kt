package tv.bazar.android.movil

import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import tv.bazar.android.R
import tv.bazar.android.nucleo.AppCat
import tv.bazar.android.nucleo.FalloNucleo
import tv.bazar.android.nucleo.LecturaRepo
import tv.bazar.android.nucleo.Nucleo
import tv.bazar.android.nucleo.OrigenCat
import tv.bazar.android.nucleo.RepoDef
import tv.bazar.android.tele.AppTele
import tv.bazar.android.tele.Compat
import tv.bazar.android.tele.CompatWebos
import tv.bazar.android.tele.DatosTele
import tv.bazar.android.tele.ID_APP
import tv.bazar.android.tele.Mando
import tv.bazar.android.tienda.*
import java.io.File
import java.io.InputStream
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom

const val URL_TIENDA = "https://raw.githubusercontent.com/JoseKill09/bazar-tv-webos/main/docs/r.json"
private const val TOPE = 400_000_000L
/** Fallos de red que justifican probar otro origen con la misma huella. */
private val CAIDO = setOf(FalloNucleo.Tipo.SIN_CONEXION, FalloNucleo.Tipo.HTTP, FalloNucleo.Tipo.TIEMPO, FalloNucleo.Tipo.REDIRECCION_INSEGURA, FalloNucleo.Tipo.REDIRECCIONES)
private const val MARGEN = 5_000_000L

/** El móvil lee los repositorios y manda los IPK a la tele por SSH ([Mando]). Mismas reglas que service.js de Bazar TV. */
interface LectorArchivo {
    class Entrada(val flujo: InputStream, val tam: Long, val nombre: String)
    fun abre(uri: Uri): Entrada
}

/** Para que una instalación siga con la pantalla apagada o la app en segundo plano (ver ServicioInstalacion). */
interface SegundoPlano {
    fun enMarcha(tienda: Tienda)
    fun parado()
    object Ninguno : SegundoPlano { override fun enMarcha(tienda: Tienda) = Unit; override fun parado() = Unit }
}

data class TiemposMovil(val sondeo: Long = 20_000, val sondeoMaximo: Long = 120_000, val repos: Long = 6 * 3600_000L, val lecturaRepo: Long = 40_000)

class TiendaMovil(
    private val carpeta: File, private val descargas: File, private val nucleo: Nucleo, private val mando: Mando, private val textos: Textos, private val lector: LectorArchivo,
    /** Comprueba la firma de Bazar TV (`tv.bazar.app`) antes de ofrecerla o instalarla. Sin valor por defecto: falla cerrado. */ private val firmaValida: tv.bazar.android.tele.VerificaFirma,
    private val plano: SegundoPlano = SegundoPlano.Ninguno, private val ambito: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val tiempos: TiemposMovil = TiemposMovil(), private val reloj: () -> Long = System::currentTimeMillis, private val urlTienda: String = URL_TIENDA,
) : Tienda {
    override val estado = MutableStateFlow(EstadoTienda(modo = Modo.MOVIL))
    override val acabadas = MutableSharedFlow<Tarea>(extraBufferCapacity = 32)

    private class Fuente(val clave: String, val ipk: String, val sha: String, val tam: Long, val repo: String, val version: String, val archivo: File? = null)
    private class T(val n: Int, var id: String, var titulo: String, val quita: Boolean, val fuente: Fuente?, val manual: Boolean, val fija: Boolean) {
        @Volatile var fase = Fase.ESPERA; @Volatile var pct = 0; @Volatile var error = ""; @Volatile var cancelada = false; @Volatile var job: Job? = null
        val fin get() = fase >= Fase.HECHA
        fun tarea() = Tarea(n, id, titulo, fase, pct, quita, error)
    }
    private class Previa(val version: String, val ipk: String, val sha: String, val tam: Long, val repo: String, val repoNombre: String)
    private class Ajustes {
        var apagados = mutableListOf<String>(); var propios = mutableListOf<Pair<String, String>>(); val seguidos = HashMap<String, String>(); var ocultas = mutableListOf<String>(); var fijadas = mutableListOf<String>()
        val categorias = HashMap<String, String>(); var ultima = 0L; var serie = ""; var visitaUltima = 0L; var visitaAnterior = 0L
    }

    private val candado = Any()
    private inline fun <R> est(f: () -> R): R = synchronized(candado, f)
    private val disco = Disco(carpeta)
    private val azar = SecureRandom()

    private var ajustes = Ajustes()
    private val cacheRepos = LinkedHashMap<String, LecturaRepo>()
    private val estadoRepos = HashMap<String, Pair<Boolean, String>>()
    private var apps: List<AppCat> = emptyList()
    private val larga = HashMap<String, String>()
    private val vistos = HashMap<String, Long>()
    private val historial = HashMap<String, List<Previa>>()
    private val medidas = HashMap<String, Pair<String, Long>>()
    private var copia = mutableListOf<JSONObject>()
    private var datos: DatosTele? = null
    private var datosEn = 0L
    private var instaladas: List<AppTele> = emptyList()
    private var instaladasLeidas = false
    private var espacio: Espacio? = null
    private var conexion = Conexion.CONECTANDO
    private var leyendo = false
    /** La última lectura no trajo nada (sin internet o GitHub limita): se enseña lo guardado. */
    private var catalogoViejo = false
    /** Hasta cuándo no hace falta reintentar; una lectura incompleta (manifiestos que fallaron por red) se reintenta antes. */
    private var reintentar = 0L
    private val tareas = mutableListOf<T>()
    private var nTarea = 0
    private var trabajando = false
    private var sondeo: Job? = null
    private val inicio = CompletableDeferred<Unit>()

    init {
        ambito.launch(Dispatchers.IO) { try { leeDisco() } finally { inicio.complete(Unit) }; publica() }
        ambito.launch { estado.map { it.tareas.isNotEmpty() }.distinctUntilChanged().collect { hay -> runCatching { if (hay) plano.enMarcha(this@TiendaMovil) else plano.parado() } } }
    }

    // ---------- Disco
    private fun leeDisco() {
        val a = disco.objeto("ajustes.json"); val v = a.hijo("visita")
        ajustes = Ajustes().apply {
            apagados = a.lista("apagados").toMutableList(); fijadas = a.lista("fijadas").filter { ID_APP.matches(it) }.toMutableList(); ocultas = a.lista("ocultas").filter { ID_APP.matches(it) }.toMutableList()
            propios = a.objetos("propios").mapNotNull { p -> p.texto("url").takeIf { esHttps(it, 500) }?.let { u -> p.texto("nombre", u) to u } }.toMutableList()
            a.hijo("seguidos").let { s -> s.keys().forEach { k -> if (ID_APP.matches(k)) seguidos[k] = s.texto(k) } }
            a.hijo("categorias").let { s -> s.keys().forEach { k -> if (ID_APP.matches(k)) categorias[k] = s.texto(k) } }
            ultima = a.entero("ultima"); serie = a.texto("serie"); visitaUltima = v.entero("ultima"); visitaAnterior = v.entero("anterior")
        }
        disco.objeto("vistos.json").let { o -> o.keys().forEach { k -> if (ID_APP.matches(k)) vistos[k] = o.entero(k) } }
        disco.objeto("historial.json").let { o -> o.keys().forEach { k -> if (ID_APP.matches(k)) historial[k] = o.optJSONArray(k)?.let { l -> (0 until l.length()).mapNotNull { i -> l.optJSONObject(i) } }.orEmpty().map { Previa(it.texto("version"), it.texto("ipk"), it.texto("sha"), it.entero("tam"), it.texto("repo"), it.texto("repoNombre")) }.filter { it.ipk.isNotEmpty() } } }
        disco.objeto("medidas.json").let { o -> o.keys().forEach { k -> if (ID_APP.matches(k)) medidas[k] = o.hijo(k).let { m -> m.texto("v") to m.entero("n") } } }
        registro = disco.objeto("registro.json").objetos("apuntes").map { Apunte(it.entero("c"), it.texto("id"), it.texto("t"), it.texto("v"), it.texto("r"), it.texto("q"), it.opt("x") == true) }.filter { ID_APP.matches(it.id) || it.id.startsWith("ipk:") }.take(200).toMutableList()
        copia = disco.objeto("copia.json").objetos("apps").filter { ID_APP.matches(it.texto("id")) }.toMutableList()
        disco.objeto("catalogo.json").let { o -> o.keys().forEach { u -> o.optJSONObject(u)?.let { cacheRepos[u] = CatalogoDisco.lectura(it) } } }
        disco.objeto("tele.json").let { t ->
            if (t.has("datos")) t.hijo("datos").let { d -> datos = DatosTele(d.texto("modelo"), d.texto("webos"), d.opt("root") == true) }
            instaladas = t.objetos("instaladas").filter { ID_APP.matches(it.texto("id")) }.map { AppTele(it.texto("id"), it.texto("titulo"), it.texto("version"), it.entero("ocupa")) }
            instaladasLeidas = t.has("instaladas")
        }
        monta()
    }

    // ---------- Historial de lo hecho desde este móvil (tope 200, lo más reciente primero)
    private var registro = mutableListOf<Apunte>()
    private fun apuntaHecho(t: T) {
        val i = est { puesta(t.id) }
        val v = if (t.quita) t.fuente?.version.orEmpty() else (i?.version ?: t.fuente?.version.orEmpty())
        val a = Apunte(reloj(), t.id, t.titulo, v, if (t.quita || t.fuente == null) "" else est { nombreRepo(t.fuente.repo).ifEmpty { t.fuente.repo } }, textos.t(R.string.mov_quien), t.quita)
        est { registro.add(0, a); while (registro.size > 200) registro.removeAt(registro.size - 1) }
        est { disco.guarda("registro.json", JSONObject().put("apuntes", JSONArray(registro.map { JSONObject().put("c", it.cuando).put("id", it.id).put("t", it.titulo).put("v", it.version).put("r", it.repo).put("q", it.quien).put("x", it.quita) }))) }
    }
    override suspend fun historial(): List<Apunte> { inicio.await(); return est { registro.toList() } }

    private fun guardaAjustes() = est {
        disco.guarda("ajustes.json", JSONObject().put("apagados", ajustes.apagados.jsonA()).put("fijadas", ajustes.fijadas.jsonA()).put("ocultas", ajustes.ocultas.jsonA())
            .put("propios", JSONArray(ajustes.propios.map { JSONObject().put("nombre", it.first).put("url", it.second) })).put("seguidos", JSONObject(ajustes.seguidos as Map<*, *>)).put("categorias", JSONObject(ajustes.categorias as Map<*, *>))
            .put("ultima", ajustes.ultima).put("serie", ajustes.serie).put("visita", JSONObject().put("ultima", ajustes.visitaUltima).put("anterior", ajustes.visitaAnterior)))
    }
    private fun guardaCopia() = est { disco.guarda("copia.json", JSONObject().put("apps", JSONArray(copia))) }
    private fun guardaTele() = est { disco.guarda("tele.json", JSONObject().apply { datos?.let { put("datos", JSONObject().put("modelo", it.modelo).put("webos", it.webos).put("root", it.root)) }
        if (instaladasLeidas) put("instaladas", JSONArray(instaladas.map { JSONObject().put("id", it.id).put("titulo", it.titulo).put("version", it.version).put("ocupa", it.ocupa) })) }) }
    private fun guardaCatalogo() = est { disco.guarda("catalogo.json", JSONObject().also { o -> cacheRepos.forEach { (u, l) -> o.put(u, CatalogoDisco.a(l)) } }) }
    private fun guardaMedidas() = est { disco.guarda("medidas.json", JSONObject().also { o -> medidas.forEach { (k, v) -> o.put(k, JSONObject().put("v", v.first).put("n", v.second)) } }) }
    private fun guardaHistorial() = est { disco.guarda("historial.json", JSONObject().also { o -> historial.forEach { (k, l) -> o.put(k, JSONArray(l.map { JSONObject().put("version", it.version).put("ipk", it.ipk).put("sha", it.sha).put("tam", it.tam).put("repo", it.repo).put("repoNombre", it.repoNombre) })) } }) }

    // ---------- Repositorios y catálogo
    /** El paquete de Bazar TV que toca a la tele conectada; con la versión ilegible, el moderno. */
    private fun paqueteActual() = CompatWebos.evalua(est { datos?.webos }).paquete ?: CompatWebos.PREDETERMINADO
    private fun canalActual() = paqueteActual().canal
    /** Índice de Bazar TV de su canal; cada tele lee el suyo y nada de lo leído para otra se reutiliza. */
    private fun urlActual() = CompatWebos.indiceDe(urlTienda, paqueteActual())
    private fun esMio(id: String) = id.lowercase().let { it == TIENDA || it.startsWith("$TIENDA.") }
    private fun repos(): List<Triple<RepoDef, Boolean, Boolean>> = est {
        // Bazar TV se lee del índice de SU canal (el de la tele conectada): en la serie, el moderno se cambia por el que toca
        val serie = nucleo.deSerie.map { r -> (if (r.url == urlTienda) r.copy(url = urlActual()) else r).let { Triple(it, !ajustes.apagados.contains(it.url), true) } }
        serie + ajustes.propios.filter { p -> serie.none { it.first.url == p.second } }.map { Triple(RepoDef(it.first, it.second, Nivel.PROPIO), !ajustes.apagados.contains(it.second), false) }
    }

    /** Une lo leído. La tienda ([TIENDA] y sus servicios) solo se acepta de su repositorio, como en la tele. */
    private fun monta(medio: Boolean = false) = est {
        val l = repos().filter { it.second }.mapNotNull { (r, _, _) -> cacheRepos[r.url]?.let { c -> r to LecturaRepo(c.apps.filter { a -> r.url == urlActual() || !esMio(a.id) }, c.aviso) } }
        // sin ningún origen vivo (todos en la lista de rotos) y sin instalar, no sale en el catálogo
        apps = nucleo.une(l, datos?.webos.orEmpty()).filter { !it.rota || instaladas.any { i -> i.id == it.id } }.mapNotNull { soloFirmadas(it) }.map { sinTiendaAntigua(it) }; larga.clear()
        if (!medio) estrena()
    }

    /** De Bazar TV solo quedan los orígenes con firma válida; sin ninguno, no sale. Las demás apps no llevan firma. */
    private fun soloFirmadas(a: AppCat): AppCat? {
        if (a.id.lowercase() != TIENDA) return a
        val o = a.origenes.filter { it.repo == urlActual() && it.sha.isNotEmpty() && firmaValida(it.version, it.sha, it.firma, canalActual()) }
        return if (o.isEmpty()) null else a.copy(origenes = o)
    }

    /**
     * Bazar TV no se ofrece (ni cuenta como actualización, ni entra en «Actualizar todo», ni se avisa) si la tele tiene webOS 3 o anterior, ni si ya está puesta y no se
     * puede leer la versión de webOS (no se sabe cuál es su canal). Sus orígenes pasan a «no compatible». Con la versión ilegible y sin Bazar TV puesta, nada cambia.
     */
    private fun sinTiendaAntigua(a: AppCat): AppCat =
        if (a.id.lowercase() == TIENDA && bloqueaTienda() != null) a.copy(origenes = a.origenes.map { it.copy(compatible = false) }) else a

    /** Por qué no se puede instalar o actualizar Bazar TV en esta tele; null si se puede. */
    private fun bloqueaTienda(): Int? = CompatWebos.evalua(est { datos?.webos }).compat.let { c -> if (c == Compat.ANTIGUA) R.string.mov_tele_antigua else if (c == Compat.ILEGIBLE && est { puesta(TIENDA) } != null) R.string.mov_tele_sin_version else null }

    private fun estrena() {
        val primera = vistos.isEmpty(); val ahora = if (primera) 1L else reloj(); var hay = false
        for (a in apps) if (a.id !in vistos) { vistos[a.id] = ahora; hay = true }
        if (hay) disco.guarda("vistos.json", JSONObject(vistos as Map<*, *>))
    }

    private fun seguido(id: String) = ajustes.seguidos[id]?.ifEmpty { null }
    private fun elige(a: AppCat) = nucleo.elige(a, seguido(a.id))
    private fun puesta(id: String) = instaladas.firstOrNull { it.id == id }
    private fun ocupaDe(id: String): Long = puesta(id)?.let { i -> if (i.ocupa > 0) i.ocupa else medidas[id]?.takeIf { it.first.isEmpty() || it.first == i.version }?.second ?: 0L } ?: 0L

    /**
     * Lo elegido no viene del repositorio de donde se instaló (o la app se puso sin saber de dónde): puede ser otra persona.
     * Es el mismo archivo si algún origen del repositorio seguido tiene su misma huella.
     */
    private fun cambiaDeOrigen(a: AppCat, o: OrigenCat, i: AppTele?, seguido: String?): Boolean {
        if (i == null) return false
        if (a.id.lowercase() == TIENDA) return false // Bazar TV solo viene de su repositorio y firmada: no hay «otro origen» (así la beta 1 de webOS 4, sin origen anotado, también se actualiza)
        if (seguido != null && o.sha.isNotEmpty() && a.origenes.any { it.repo == seguido && it.sha == o.sha }) return false
        return if (seguido != null) o.repo != seguido else nucleo.compara(o.version, i.version) > 0
    }
    private fun nombreRepo(url: String) = repos().firstOrNull { it.first.url == url }?.first?.nombre ?: ""

    private fun resumen(a: AppCat): App {
        val o = elige(a); val i = puesta(a.id)
        val cambia = cambiaDeOrigen(a, o, i, seguido(a.id)) && i != null && nucleo.compara(o.version, i.version) > 0
        val actualiza = i != null && !cambia && a.id !in ajustes.fijadas && o.root != true && o.compatible != false && nucleo.compara(o.version, i.version) > 0
        return App(a.id, a.titulo, a.resumen, a.icono, ajustes.categorias[a.id]?.let { CatalogoDisco.categoria(it) } ?: a.cat, o.repoNombre, o.nivel, o.version, i?.version.orEmpty(), actualiza, a.descargas, o.tam, ocupaDe(a.id),
            o.root == true, o.compatible != false, o.sha.isEmpty(), a.id in ajustes.ocultas, a.id in ajustes.fijadas, ajustes.visitaAnterior != 0L && (vistos[a.id] ?: 0L) > ajustes.visitaAnterior,
            cambia, if (cambia) seguido(a.id)?.let { nombreRepo(it).ifEmpty { it } }.orEmpty() else "",
            a.autor, a.estrellas, a.actividad, a.archivada, a.matriz, a.matrizUrl, a.forks)
    }

    private fun faltan() = copia.filter { c -> instaladas.none { it.id == c.texto("id") } }.map { c ->
        val id = c.texto("id"); val a = apps.firstOrNull { it.id == id }; val sig = ajustes.seguidos[id]?.ifEmpty { null } ?: c.texto("repo").ifEmpty { null }; val o = a?.let { nucleo.elige(it, sig) }
        // Si ya solo la trae otro repositorio, no se restaura sola: se instala desde su ficha, donde se avisa
        val otro = o != null && a != null && sig != null && o.repo != sig && !(o.sha.isNotEmpty() && a.origenes.any { it.repo == sig && it.sha == o.sha })
        DeCopia(id, c.texto("titulo", id), when { o == null -> Motivo.SIN_CATALOGO; otro -> Motivo.ORIGEN; o.compatible == false -> Motivo.INCOMPATIBLE; o.sha.isEmpty() -> Motivo.SIN_HUELLA; o.root == true -> Motivo.ROOT; else -> null })
    }

    private fun panelRepos() = repos().map { (r, activo, serie) ->
        val e = estadoRepos[r.url]
        Repo(r.nombre, r.url, r.nivel, activo, serie, cacheRepos[r.url]?.apps?.size ?: 0, e?.first, e?.second.orEmpty())
    }

    private fun publica() = est {
        if (!inicio.isCompleted) return@est
        val resumenes = apps.map { resumen(it) }
        estado.value = EstadoTienda(
            Modo.MOVIL, datos?.root == true, conexion, datos?.modelo.orEmpty(), "", leyendo, espacio, resumenes,
            instaladas.filter { i -> apps.none { it.id == i.id } }.map { Suelta(it.id, it.titulo, it.version, ocupaDe(it.id)) }, tareas.filter { !it.fin }.map { it.tarea() }, faltan(), panelRepos(),
            ajustes.ultima, catalogoViejo,
        )
    }

    private fun publicaTareas() = est { if (inicio.isCompleted) estado.value = estado.value.copy(tareas = tareas.filter { !it.fin }.map { it.tarea() }) }

    @Volatile private var incompleta = false
    private suspend fun cargaRepo(r: RepoDef): Boolean {
        var mal = ""; var l: LecturaRepo? = null
        val previa = est { cacheRepos[r.url] }
        try { l = withTimeout(tiempos.lecturaRepo) { nucleo.leeRepo(r, previa) } } catch (e: CancellationException) { if (currentCoroutineContext()[Job]?.isCancelled == true) throw e; mal = textos.t(R.string.mov_tarda) } catch (e: Exception) { mal = corto(e.message) }
        return est {
            if (repos().none { it.first.url == r.url }) return@est false // lo quitaron mientras se leía
            val antes = cacheRepos[r.url]?.apps?.size ?: 0
            if (l != null && l.aviso.isNotEmpty() && l.apps.size < antes / 2) { l = null; mal = textos.t(R.string.mov_repo_danado) }
            if (l != null) { cacheRepos[r.url] = l!!; estadoRepos[r.url] = true to l!!.aviso; if (l!!.incompleta) incompleta = true } else estadoRepos[r.url] = false to mal
            l != null
        }
    }

    /** Si mientras se leía cambió el canal de Bazar TV (llegaron los datos de la tele), se vuelve a leer con el índice que toca. */
    private suspend fun leeTodos() { repeat(2) { val u = est { urlActual() }; leeUna(); if (est { urlActual() } == u) return } }

    private suspend fun leeUna() {
        if (!est { if (leyendo) false else { leyendo = true; true } }) return
        publica()
        try {
            incompleta = false; nucleo.leeDatos()
            val activos = repos().filter { it.second }.map { it.first }
            val primeros = if (est { apps.isEmpty() }) activos.filter { it.nivel == Nivel.OFICIAL } else emptyList()
            val cupo = Semaphore(8)
            suspend fun lee(l: List<RepoDef>) = coroutineScope { l.map { r -> async { cupo.withPermit { cargaRepo(r) } } }.awaitAll() }
            val bien = lee(primeros).toMutableList(); if (bien.any { it }) { monta(true); publica() }
            bien += lee(activos - primeros.toSet())
            est { val hay = repos().map { it.first.url }.toSet(); cacheRepos.keys.retainAll(hay); if (bien.any { it }) { ajustes.ultima = reloj(); ajustes.serie = serie() }; catalogoViejo = bien.none { it }; reintentar = if (incompleta) reloj() + 30 * 60_000L else 0L }
            guardaCatalogo(); guardaAjustes(); monta(); recuerdaVersiones()
        } finally { est { leyendo = false }; publica() }
    }

    private fun serie() = MessageDigest.getInstance("SHA-256").digest((nucleo.deSerie.joinToString("\n") { it.url } + "\n" + urlActual()).toByteArray()).joinToString("") { "%02x".format(it) }.take(16)
    private fun toca() = est { apps.isEmpty() || ajustes.serie != serie() || Math.abs(reloj() - ajustes.ultima) > tiempos.repos || (reintentar > 0 && reloj() > reintentar) }

    // ---------- La tele
    private fun anotaFallo(e: Throwable) = est {
        if (e is FalloTienda) when (e.tipo) { FalloTienda.Tipo.CLAVE -> conexion = Conexion.DESEMPAREJADA; FalloTienda.Tipo.SIN_CONEXION -> conexion = Conexion.SIN_CONEXION; else -> Unit }
        else conexion = Conexion.SIN_CONEXION
    }

    /** Pregunta a la tele lo que cambia: apps, datos y espacio. true si contestó. Lo que ya se sabía se conserva si falla. */
    private suspend fun miraTele(): Boolean {
        try {
            val l = mando.apps()
            val nuevo = est { val cambia = l != instaladas || !instaladasLeidas; instaladas = l; instaladasLeidas = true; conexion = Conexion.CONECTADA; cambia }
            if (nuevo) guardaTele()
            apunta(); recuerdaVersiones()
            if (est { datos == null || reloj() - datosEn > tiempos.repos }) miraDatos() // cada 6 h se vuelve a preguntar: la tele de esa dirección puede ser otra
            try { val (libre, total) = mando.espacio(); est { espacio = Espacio(libre, total) } } catch (e: CancellationException) { throw e } catch (e: Exception) { est { espacio = null } }
            publica(); return true
        } catch (e: CancellationException) { throw e } catch (e: Exception) { anotaFallo(e); publica(); return false }
    }

    private suspend fun miraDatos() {
        try { val antes = est { urlActual() }; val d = mando.datos(); val cambia = est { datosEn = reloj(); (datos != d).also { datos = d } }; if (cambia) { guardaTele(); monta(); if (est { urlActual() } != antes) leeTodos() } } catch (e: CancellationException) { throw e } catch (e: Exception) { /* se reintenta en el próximo sondeo */ }
    }

    /** Lo que se ha visto instalado se anota; nunca se quita aquí. Una lista vacía o un fallo de lectura no tocan la copia. */
    private fun apunta() = est {
        var cambia = false
        for (i in instaladas) {
            val vieja = copia.firstOrNull { it.texto("id") == i.id }
            val n = JSONObject().put("id", i.id).put("titulo", i.titulo).put("version", i.version).put("repo", ajustes.seguidos[i.id] ?: vieja?.texto("repo").orEmpty())
            if (vieja == null) { copia.add(n); cambia = true } else if (vieja.toString() != n.toString()) { copia[copia.indexOf(vieja)] = n; cambia = true }
        }
        if (cambia) guardaCopia()
    }
    private fun olvidaDeCopia(vale: (String) -> Boolean) = est { if (copia.removeAll { vale(it.texto("id")) }) guardaCopia() }

    private fun recuerdaVersiones() = est {
        var hay = false
        for (i in instaladas) {
            val a = apps.firstOrNull { it.id == i.id } ?: continue
            val de = a.origenes.filter { it.sha.isNotEmpty() && nucleo.compara(it.version, i.version) == 0 }
            val o = de.firstOrNull { it.repo == ajustes.seguidos[i.id] } ?: de.firstOrNull() ?: continue
            val l = historial[i.id].orEmpty()
            if (l.firstOrNull()?.version == o.version) continue
            historial[i.id] = (listOf(Previa(o.version, o.ipk, o.sha, o.tam, o.repo, o.repoNombre)) + l.filter { it.version != o.version }).take(3); hay = true
        }
        if (hay) guardaHistorial()
    }
    private fun anterior(id: String): Previa? = est { val i = puesta(id); i?.let { historial[id].orEmpty().firstOrNull { p -> esHttps(p.ipk, 2000) && p.sha.isNotEmpty() && nucleo.compara(p.version, i.version) < 0 } } }

    override fun empieza() {
        est { if (sondeo?.isActive == true) return }
        sondeo = ambito.launch {
            inicio.await(); visita()
            var espera = tiempos.sondeo
            while (true) {
                val bien = miraTele()
                if (toca()) launch { leeTodos() }
                espera = if (bien) tiempos.sondeo else (espera * 2).coerceAtMost(tiempos.sondeoMaximo)
                delay(espera)
            }
        }
    }
    override fun para() { sondeo?.cancel(); sondeo = null }
    /** Para todo, también la cola. Solo al cerrar la sesión con la tele. */
    fun libera() { descarta(); ambito.coroutineContext[Job]?.cancel(); mando.cierra() }

    private fun visita() {
        val ahora = reloj(); est { if (ajustes.visitaUltima == 0L) ajustes.visitaAnterior = ahora else if (ahora - ajustes.visitaUltima > 30 * 60_000) ajustes.visitaAnterior = ajustes.visitaUltima; ajustes.visitaUltima = ahora }
        guardaAjustes(); publica()
    }

    override suspend fun refresca() { inicio.await(); coroutineScope { listOf(async { miraTele() }, async { leeTodos() }).awaitAll() } }
    override suspend fun leeRepos() { inicio.await(); leeTodos() }

    // ---------- Cola
    private fun fallo(id: Int, vararg a: Any, tipo: FalloTienda.Tipo = FalloTienda.Tipo.OTRO) = FalloTienda(textos.t(id, *a), tipo)
    private fun corto(m: String?) = (m ?: "").replace(Regex("[\\u0000-\\u001f\\u202a-\\u202e\\u2066-\\u2069]"), " ").trim().take(150)
    private fun hex(n: Int) = ByteArray(n).also { azar.nextBytes(it) }.joinToString("") { "%02x".format(it) }

    private fun encola(t: T): T {
        est {
            if (tareas.any { it.id == t.id && !it.fin }) throw fallo(R.string.mov_ya_en_marcha)
            tareas.add(t); while (tareas.size > 30 && tareas[0].fin) tareas.removeAt(0)
        }
        publicaTareas(); despierta(); return t
    }
    private fun nueva(id: String, titulo: String, quita: Boolean, f: Fuente?, manual: Boolean = false, fija: Boolean = false) = T(est { ++nTarea }, id, titulo, quita, f, manual, fija)

    private fun despierta() = est {
        if (trabajando) return@est
        trabajando = true
        ambito.launch(Dispatchers.IO) {
            while (true) {
                val t = est { tareas.firstOrNull { !it.fin }.also { if (it == null) trabajando = false } } ?: return@launch
                val j = launch(start = kotlinx.coroutines.CoroutineStart.LAZY) { ejecuta(t) }
                t.job = j; j.start(); j.join()
                if (!t.fin) { t.fase = if (t.cancelada) Fase.CANCELADA else Fase.ERROR; if (t.fase == Fase.ERROR && t.error.isEmpty()) t.error = textos.t(R.string.mov_error_generico) }
                acaba(t)
            }
        }
    }

    private suspend fun acaba(t: T) {
        t.fuente?.archivo?.delete()
        publica(); acabadas.emit(t.tarea())
    }

    private suspend fun ejecuta(t: T) {
        try {
            if (t.quita) hazQuita(t) else hazInstala(t)
            t.pct = 100; t.fase = Fase.HECHA
        } catch (e: CancellationException) {
            if (t.cancelada) t.fase = Fase.CANCELADA else { t.fase = Fase.CANCELADA; throw e }
        } catch (e: Exception) {
            anotaFallo(e)
            t.error = when { e is FalloTienda -> e.message.orEmpty(); else -> textos.t(R.string.mov_error, corto(e.message).ifEmpty { e.javaClass.simpleName }) }
            t.fase = Fase.ERROR
        } finally { if (!t.quita && t.fuente?.archivo == null) File(descargas, "bazar-${t.n}.ipk").delete() }
        // Antes de darla por acabada, para que la interfaz ya vea la lista nueva
        runCatching { miraTele() }
        if (t.fase == Fase.HECHA) runCatching { apuntaHecho(t) }
    }

    private suspend fun hazQuita(t: T) {
        t.fase = Fase.QUITANDO; publicaTareas()
        mando.desinstala(t.id)
        est { ajustes.seguidos.remove(t.id) }; guardaAjustes(); olvidaDeCopia { it == t.id }
    }

    private fun corta(t: T) { if (t.cancelada) throw CancellationException("cancelada") }

    private suspend fun hazInstala(t: T) {
        val o = t.fuente!!; val f = o.archivo ?: File(descargas, "bazar-${t.n}.ipk").also { descargas.mkdirs() }
        val sha: String
        if (o.archivo == null) {
            corta(t); t.fase = Fase.DESCARGANDO; publicaTareas()
            if (o.tam > TOPE) throw fallo(R.string.mov_grande)
            if (!t.manual) compruebaTam(o, t.id)
            val hace = (if (o.tam > 0) o.tam else 50_000_000L) + MARGEN
            if (descargas.usableSpace < hace) throw fallo(R.string.mov_sin_sitio_movil)
            var ultimo = -1
            // Si el origen no responde, se prueba otro SOLO si es el mismo archivo (misma huella)
            val otros = est { apps.firstOrNull { it.id == t.id } }?.let { a -> a.origenes.firstOrNull { it.clave == o.clave && it.repo == o.repo }?.let { nucleo.respaldos(a, it) } }.orEmpty().map { it.ipk }
            var bajado: String? = null; var ultimoFallo: FalloNucleo? = null
            for (x in listOf(o.ipk) + otros) {
                try { bajado = nucleo.baja(x, f, TOPE) { hecho, total -> val p = if (total > 0) minOf(99L, hecho * 100 / total).toInt() else 0; if (p != ultimo) { ultimo = p; t.pct = p; publicaTareas() } }; break }
                catch (e: FalloNucleo) { if (e.tipo !in CAIDO) throw e; ultimoFallo = e; corta(t) }
            }
            sha = bajado ?: throw ultimoFallo!!
            val llego = f.length()
            corta(t)
            if (o.sha.isNotEmpty() && sha != o.sha) throw if (o.tam > 0 && Math.abs(llego - o.tam) > o.tam / 20) fallo(R.string.mov_ficha_mala, mb(o.tam), mb(llego)) else fallo(R.string.mov_huella_no_coincide)
        } else sha = huella(f)
        t.fase = Fase.COMPROBANDO; publicaTareas()
        val real = nucleo.idDelIpk(f) ?: throw fallo(R.string.mov_ipk_invalido)
        if (t.manual) {
            if (!ID_APP.matches(real)) throw fallo(R.string.mov_ipk_invalido)
            if (esMio(real) && real.lowercase() != TIENDA) throw fallo(R.string.mov_ipk_invalido)
            if (real.lowercase() == TIENDA) compruebaTienda(sha)
            if (est { tareas.any { it !== t && it.id == real && !it.fin } }) throw fallo(R.string.mov_ya_en_marcha)
            est { t.id = real; t.titulo = apps.firstOrNull { it.id == real }?.titulo ?: real }
        } else if (real != t.id) throw fallo(R.string.mov_paquete_distinto, corto(real).take(60))
        val ocupa = nucleo.ocupara(f)
        val libre = est { espacio?.libre }
        if (ocupa != null && libre != null && ocupa + MARGEN > libre + ocupaDe(t.id)) throw fallo(R.string.mov_no_cabe_ahora, mb(ocupa), mb(libre))
        corta(t); t.fase = Fase.INSTALANDO; publicaTareas()
        mando.instala(t.id, f, sha) { }
        est {
            if (t.manual) ajustes.seguidos.remove(t.id) else ajustes.seguidos[t.id] = o.repo
            if (t.fija && t.id !in ajustes.fijadas) ajustes.fijadas.add(t.id)
            if (ocupa != null && ocupa > 0) medidas[t.id] = (if (t.manual) "" else o.version) to ocupa
        }
        guardaAjustes(); guardaMedidas(); f.delete()
    }

    /** Bazar TV no se instala ni se actualiza en una tele con webOS 3 o anterior; con la versión ilegible solo se instala si no estaba puesta. */
    private fun compruebaWebos() { val m = bloqueaTienda() ?: return; throw if (m == R.string.mov_tele_antigua) fallo(m, CompatWebos.evalua(est { datos?.webos }).sdk) else fallo(m) }

    /** Bazar TV suelta solo vale si es el archivo que publica su repositorio propio y es más nueva que la puesta. */
    private fun compruebaTienda(sha: String) = est {
        compruebaWebos()
        val o = apps.firstOrNull { it.id == TIENDA }?.origenes?.firstOrNull { it.repo == urlActual() && it.sha.isNotEmpty() && it.sha == sha } ?: throw fallo(R.string.mov_tienda_suelta)
        puesta(TIENDA)?.let { if (nucleo.compara(o.version, it.version) <= 0) throw fallo(R.string.mov_ya_tienes) }
    }

    private fun huella(f: File): String { val d = MessageDigest.getInstance("SHA-256"); f.inputStream().use { e -> val b = ByteArray(65536); while (true) { val n = e.read(b); if (n < 0) break; d.update(b, 0, n) } }; return d.digest().joinToString("") { "%02x".format(it) } }
    private fun mb(b: Long) = if (b >= 1_000_000) "%.1f MB".format(b / 1e6) else "${(b + 999) / 1000} kB"

    /** Lo que salta a la vista: la descarga no cabe ni aprovechando lo que libera la versión instalada. */
    private suspend fun compruebaTam(o: Fuente, id: String) {
        val e = est { espacio } ?: runCatching { mando.espacio().let { Espacio(it.first, it.second) } }.getOrNull()?.also { x -> est { espacio = x } } ?: return
        if (o.tam > 0 && o.tam > e.libre + est { ocupaDe(id) }) throw fallo(R.string.mov_sin_espacio_tele, mb(o.tam), mb(e.libre))
    }

    // ---------- Acciones
    private fun enCatalogo(id: String) = est { apps.firstOrNull { it.id == id } } ?: throw fallo(R.string.mov_no_existe)
    private fun origenDe(a: AppCat, clave: String?) = if (clave == null) elige(a) else a.origenes.firstOrNull { it.clave == clave } ?: throw fallo(R.string.mov_version_fuera)
    private fun fuente(o: OrigenCat) = Fuente(o.clave, o.ipk, o.sha, o.tam, o.repo, o.version)

    override suspend fun instala(id: String, origen: String?, sinHuella: Boolean, conRoot: Boolean, otroOrigen: Boolean) {
        inicio.await()
        val a = enCatalogo(id); val o = origenDe(a, origen); val i = est { puesta(id) }; val rootTele = est { datos?.root == true }
        if (id == TIENDA && (o.repo != urlActual() || o.sha.isEmpty())) throw fallo(R.string.mov_solo_propio)
        if (id == TIENDA) compruebaWebos()
        if (i != null && ((i.version == o.version && origen == null) || (id == TIENDA && nucleo.compara(o.version, i.version) <= 0))) throw fallo(R.string.mov_ya_tienes)
        if (o.compatible == false) throw fallo(R.string.mov_incompatible)
        if (!otroOrigen && cambiaDeOrigen(a, o, i, est { seguido(id) })) throw fallo(R.string.mov_otro_origen, est { seguido(id) }?.let { nombreRepo(it).ifEmpty { it } } ?: "?", o.repoNombre, tipo = FalloTienda.Tipo.ORIGEN)
        if (o.root == true && i == null && !rootTele && !conRoot) throw fallo(R.string.mov_root, tipo = FalloTienda.Tipo.ROOT)
        if (o.sha.isEmpty() && !sinHuella) throw fallo(R.string.mov_sin_huella, tipo = FalloTienda.Tipo.SIN_HUELLA)
        val e = est { espacio }; if (e != null && o.tam > 0 && o.tam > e.libre + est { ocupaDe(id) }) throw fallo(R.string.mov_sin_espacio_corto)
        encola(nueva(id, a.titulo, false, fuente(o)))
    }

    override suspend fun desinstala(id: String) {
        inicio.await()
        val i = est { puesta(id) } ?: throw fallo(R.string.mov_no_instalada)
        encola(nueva(i.id, i.titulo, true, null))
    }

    override suspend fun abre(id: String) {
        inicio.await()
        if (est { puesta(id) } == null) throw fallo(R.string.mov_no_instalada)
        try { mando.abre(id) } catch (e: CancellationException) { throw e } catch (e: Exception) { anotaFallo(e); publica(); throw e as? FalloTienda ?: fallo(R.string.mov_error, corto(e.message)) }
    }

    override suspend fun cancela(n: Int) {
        val t = est { tareas.firstOrNull { it.n == n && !it.fin } } ?: return
        when {
            t.fase == Fase.ESPERA -> { est { t.cancelada = true; t.fase = Fase.CANCELADA }; t.fuente?.archivo?.delete(); publica(); acabadas.emit(t.tarea()) }
            t.cancelable -> { t.cancelada = true; t.job?.cancel() }
        }
    }
    private val T.cancelable get() = tarea().cancelable

    override suspend fun ficha(id: String): Ficha {
        inicio.await()
        val a = enCatalogo(id); val o = elige(a); val r = est { resumen(a) }
        val texto = est { larga[id] } ?: nucleo.descripcion(a).also { d -> est { larga[id] = d } }
        val i = est { puesta(id) }; val e = est { espacio }
        val cabe = if (i?.version == o.version || e == null || o.tam <= 0) null else if (o.tam > e.libre + est { ocupaDe(id) }) NoCabe(o.clave, 0, o.tam, e.libre) else null
        return Ficha(r, texto, a.capturas, nucleo.porVersion(a, o).map { Origen(it.clave, it.repoNombre, it.version, it.tam, it.root == true, it.compatible != false, it.sha.isNotEmpty(), it.nivel, it.fuente, it.deFork) }, o.clave, anterior(id)?.version.orEmpty(), cabe, a.descargasVersion[o.version] ?: 0)
    }

    override suspend fun novedades(id: String, origen: String): Novedades {
        inicio.await(); val a = enCatalogo(id); return nucleo.novedades(a, origenDe(a, origen), est { puesta(id)?.version.orEmpty() })
    }

    override suspend fun vuelveALaAnterior(id: String) {
        inicio.await(); val a = enCatalogo(id); val p = (if (id == TIENDA) null else anterior(id)) ?: throw fallo(R.string.mov_sin_anterior)
        encola(nueva(id, a.titulo, false, Fuente("anterior", p.ipk, p.sha, p.tam, p.repo, p.version), fija = true))
    }

    private fun marcable(id: String) { if (!ID_APP.matches(id) || est { apps.none { it.id == id } && puesta(id) == null && id !in ajustes.ocultas && id !in ajustes.fijadas }) throw fallo(R.string.mov_no_existe) }
    private fun marca(id: String, si: Boolean, lista: () -> MutableList<String>) { marcable(id); est { val l = lista(); l.remove(id); if (si) { if (l.size >= 500) throw fallo(R.string.mov_demasiadas); l.add(id) } }; guardaAjustes(); publica() }
    override suspend fun fija(id: String, si: Boolean) { inicio.await(); marca(id, si) { ajustes.fijadas } }
    override suspend fun oculta(id: String, si: Boolean) { inicio.await(); marca(id, si) { ajustes.ocultas } }
    override suspend fun categoria(id: String, cat: Categoria) { inicio.await(); enCatalogo(id); est { ajustes.categorias[id] = cat.clave }; guardaAjustes(); publica() }

    override suspend fun restaura(): Pair<Int, Int> {
        inicio.await()
        if (est { leyendo }) throw fallo(R.string.mov_leyendo)
        var puestas = 0; var fuera = 0
        for (x in est { faltan() }) {
            if (x.motivo != null && x.motivo != Motivo.ROOT) { fuera++; continue }
            if (est { tareas.any { it.id == x.id && !it.fin } }) continue
            val a = enCatalogo(x.id); val c = est { copia.firstOrNull { it.texto("id") == x.id }?.texto("repo").orEmpty() }
            if (c.isNotEmpty()) est { ajustes.seguidos[x.id] = c }
            val o = elige(a)
            try { encola(nueva(x.id, a.titulo, false, fuente(o))); puestas++ } catch (e: FalloTienda) { fuera++ }
        }
        guardaAjustes(); return puestas to fuera
    }

    override suspend fun ignoraDeCopia(ids: List<String>) { inicio.await(); val faltan = est { faltan().map { it.id }.toSet() }; olvidaDeCopia { it in faltan && it in ids }; publica() }

    // ---------- Repositorios propios
    private fun esHttps(u: String, max: Int) = u.length <= max && u.startsWith("https://", ignoreCase = true) && runCatching { URI(u).host?.isNotEmpty() == true }.getOrDefault(false)

    override suspend fun anadeRepo(url: String): Int {
        inicio.await()
        val u = url.trim(); if (!esHttps(u, 500)) throw fallo(R.string.mov_https)
        fun cabe() = est { if (repos().any { it.first.url == u }) throw fallo(R.string.mov_repo_ya); if (ajustes.propios.size >= 40) throw fallo(R.string.mov_repo_demasiados) }
        cabe()
        val host = URI(u).host; val nombre = if (host == "raw.githubusercontent.com") u.split('/').drop(3).take(2).joinToString("/").ifEmpty { host } else host
        val r = RepoDef(nombre, u, Nivel.PROPIO)
        val l = try { withTimeout(tiempos.lecturaRepo) { nucleo.leeRepo(r) } } catch (e: CancellationException) { throw e } catch (e: Exception) { throw fallo(R.string.mov_repo_no_leyo, corto(e.message)) }
        cabe()
        est { cacheRepos[u] = l; estadoRepos[u] = true to l.aviso; ajustes.propios.add(nombre to u) }
        guardaAjustes(); guardaCatalogo(); monta(); publica(); return l.apps.size
    }

    override suspend fun quitaRepo(url: String) {
        inicio.await()
        est { if (ajustes.propios.none { it.second == url }) throw fallo(R.string.mov_repo_solo_propios); ajustes.propios.removeAll { it.second == url }; ajustes.apagados.remove(url); cacheRepos.remove(url); estadoRepos.remove(url) }
        guardaAjustes(); guardaCatalogo(); monta(); publica()
    }

    override suspend fun activaRepo(url: String, si: Boolean) {
        inicio.await()
        val r = est { repos().firstOrNull { it.first.url == url } } ?: throw fallo(R.string.mov_repo_desconocido)
        est { ajustes.apagados.remove(url); if (!si) ajustes.apagados.add(url) }
        guardaAjustes(); monta(); publica()
        if (si && est { cacheRepos[url] } == null) ambito.launch { if (cargaRepo(r.first)) { guardaCatalogo(); monta(); publica() } else publica() }
    }

    // ---------- IPK sueltos
    override suspend fun ipkDeEnlace(url: String): Enlace {
        inicio.await()
        val u = url.trim(); if (!esHttps(u, 1000)) throw fallo(R.string.mov_https)
        val l = try { nucleo.ipkDeEnlace(u) } catch (e: CancellationException) { throw e } catch (e: Exception) { throw fallo(R.string.mov_no_leyo, corto(e.message)) }
        if (l.isEmpty()) throw fallo(R.string.mov_sin_ipk)
        if (l.size > 1) return Enlace.Elegir(l)
        val dest = l[0].url; if (!esHttps(dest, 2000)) throw fallo(R.string.mov_https)
        val nombre = nombreLimpio(l[0].nombre.ifEmpty { dest })
        val n = nueva("ipk:" + (est { nTarea } + 1), nombre, false, Fuente("", dest, "", l[0].tam, "", ""), manual = true)
        encola(n); return Enlace.EnCola(nombre)
    }

    private class Preparado(val archivo: File, val id: String?, val nombre: String)
    private var preparado: Pair<String, Preparado>? = null

    private suspend fun copia(archivo: Uri, avisa: (Float) -> Unit): Preparado = withContext(Dispatchers.IO) {
        descargas.mkdirs(); val f = File(descargas, "movil-" + hex(6) + ".ipk")
        try {
            val e = lector.abre(archivo)
            if (e.tam > TOPE) throw fallo(R.string.mov_grande)
            if (e.tam > 0 && e.tam + MARGEN > descargas.usableSpace) throw fallo(R.string.mov_sin_sitio_movil)
            e.flujo.use { s -> f.outputStream().use { o -> val b = ByteArray(64 * 1024); var van = 0L; while (true) {
                ensureActive(); val n = s.read(b); if (n < 0) break
                van += n; if (van > TOPE) throw fallo(R.string.mov_grande)
                o.write(b, 0, n); if (e.tam > 0) avisa((van.toFloat() / e.tam).coerceAtMost(1f))
            } } }
            avisa(1f)
            Preparado(f, if (f.length() == 0L) null else nucleo.idDelIpk(f)?.takeIf { ID_APP.matches(it) }, nombreLimpio(e.nombre))
        } catch (e: Throwable) { f.delete(); throw e }
    }

    /**
     * Copia el archivo a la caché privada y lee el id que lleva dentro, para enseñarlo antes de confirmar. null si no es un IPK válido.
     * Esa misma copia es la que instala [ipkDeArchivo] después: lo que se confirma es lo que se instala.
     */
    suspend fun idDeArchivo(archivo: Uri, avisa: (Float) -> Unit = {}): String? {
        inicio.await(); descarta()
        val p = copia(archivo, avisa)
        if (p.id == null) { p.archivo.delete(); return null }
        est { preparado = archivo.toString() to p }; return p.id
    }
    private fun descarta() { est { preparado?.second?.archivo?.delete(); preparado = null } }

    override suspend fun ipkDeArchivo(archivo: Uri, avisa: (Float) -> Unit): String {
        inicio.await()
        val p = est { preparado?.takeIf { it.first == archivo.toString() }?.second.also { if (it != null) preparado = null } } ?: copia(archivo, avisa).also { if (it.id == null) { it.archivo.delete(); throw fallo(R.string.mov_ipk_invalido) } }
        try {
            val id = p.id!!
            if (esMio(id) && id.lowercase() != TIENDA) throw fallo(R.string.mov_ipk_invalido)
            if (id.lowercase() == TIENDA) compruebaTienda(huella(p.archivo))
            avisa(1f)
            encola(nueva(id, id, false, Fuente("", "", "", p.archivo.length(), "", "", p.archivo), manual = true))
        } catch (e: Throwable) { p.archivo.delete(); throw e }
        return p.nombre
    }

    private fun nombreLimpio(v: String) = runCatching { java.net.URLDecoder.decode(v.replace("+", "%2B"), "UTF-8") }.getOrDefault(v).split(Regex("[?#]"))[0].split(Regex("[\\\\/]")).last()
        .replace(Regex("[\\u0000-\\u001f<>]"), "").take(80).ifEmpty { "archivo.ipk" }
}

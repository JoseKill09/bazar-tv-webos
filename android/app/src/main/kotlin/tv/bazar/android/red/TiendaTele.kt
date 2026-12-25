package tv.bazar.android.red

import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import tv.bazar.android.R
import tv.bazar.android.gestion.baseValida
import tv.bazar.android.tienda.Apunte
import tv.bazar.android.tienda.App
import tv.bazar.android.tienda.Categoria
import tv.bazar.android.tienda.Conexion
import tv.bazar.android.tienda.Enlace
import tv.bazar.android.tienda.EstadoTienda
import tv.bazar.android.tienda.FalloTienda
import tv.bazar.android.tienda.Ficha
import tv.bazar.android.tienda.Modo
import tv.bazar.android.tienda.Novedades
import tv.bazar.android.tienda.Tarea
import tv.bazar.android.tienda.Tienda

/** Los tiempos del sondeo. Se cambian solo en las pruebas. */
data class Ritmo(val conTareas: Long = 1_200, val sinTareas: Long = 5_000, val maxEspera: Long = 15_000, val fallosParaCaida: Int = 3, val rondasParaRescate: Int = 3, val esperaRescate: Int = 1_200)

/** Un .ipk del móvil, abierto para leerlo de un tirón. */
class Abierto(val nombre: String, val tam: Long, val flujo: java.io.InputStream)
fun interface Archivos { fun abre(uri: Uri): Abierto? }

/**
 * La tienda cuando Bazar TV está en la tele: habla con el servicio que ella sirve en su red de casa.
 * [puertos] son los que prueba si la tele cambia de puerto; [alCambiarBase] avisa para guardarlo. El token no sale de aquí.
 */
class TiendaTele(
    private val textos: Textos, base: String, private val token: String, private val archivos: Archivos,
    private val valida: (String) -> Boolean = ::baseValida, private val alCambiarBase: (String) -> Unit = {},
    private val ritmo: Ritmo = Ritmo(), private val puertos: Iterable<Int> = 8788..8797,
    private val ambito: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : Tienda, Liberable {
    private val msgs = Mensajes(textos)
    @Volatile private var cliente = Cliente(base, token, msgs, valida)
    override fun toString() = "TiendaTele(${cliente.base})"

    private val _estado = MutableStateFlow(EstadoTienda(modo = Modo.TELE))
    override val estado: StateFlow<EstadoTienda> = _estado
    private val _acabadas = MutableSharedFlow<Tarea>(extraBufferCapacity = 64)
    override val acabadas: SharedFlow<Tarea> = _acabadas

    private var bucle: Job? = null
    private val despierta = Channel<Unit>(Channel.CONFLATED)
    @Volatile private var suelta = false

    // Solo los toca el bucle
    private var selloCatalogo = -1L; private var selloRepos = -1L; private var selloCopia = -1L; private var faltanVistas = -1; private var leyendoAntes = false
    private var vistas = HashSet<String>(); private var enCurso = emptySet<String>(); private var primera = true; private var mayorN = 0
    private var fallos = 0; private var rondas = 0; private var fallosSecundarios = 0

    override fun empieza() {
        if (suelta || bucle?.isActive == true) return
        primera = true; cliente.invalida(); bucle = ambito.launch { sondea() }
    }

    /** La red ha cambiado (o puede haberlo hecho): antes de volver a mandar el token se comprueba otra vez que contesta la tele. */
    fun redCambiada() { cliente.invalida(); despierta.trySend(Unit) }

    override fun para() { bucle?.cancel(); bucle = null }

    override fun libera() { suelta = true; para(); ambito.cancel() }

    // ---- sondeo
    private suspend fun sondea() {
        while (ambito.isActive) {
            val bien = ronda()
            val espera = when {
                _estado.value.conexion == Conexion.DESEMPAREJADA -> return
                !bien || fallosSecundarios > 0 -> minOf(ritmo.maxEspera, ritmo.conTareas shl minOf(maxOf(fallos, fallosSecundarios), 4))
                _estado.value.tareas.isNotEmpty() -> ritmo.conTareas
                else -> ritmo.sinTareas
            }
            withTimeoutOrNull(espera) { despierta.receive() }
        }
    }

    /** true si la tele contestó al estado. Una lectura suelta que falla no cambia lo que se ve. */
    private suspend fun ronda(): Boolean {
        val e = try { cliente.obtiene("estado") } catch (f: FalloTienda) { return cae(f) }
        fallos = 0; rondas = 0
        aplica(e)
        return try { secundarias(e); fallosSecundarios = 0; true } catch (f: FalloTienda) { if (f.tipo == FalloTienda.Tipo.DESEMPAREJADA) cae(f) else fallosSecundarios++; true }
    }

    private suspend fun cae(f: FalloTienda): Boolean {
        if (f.tipo == FalloTienda.Tipo.DESEMPAREJADA) { _estado.update { it.copy(conexion = Conexion.DESEMPAREJADA) }; return false }
        fallos++; cliente.invalida() // si ha cambiado la red, quien conteste ahora tiene que volver a demostrar que es la tele
        if (fallos >= ritmo.fallosParaCaida) {
            _estado.update { it.copy(conexion = Conexion.SIN_CONEXION) }
            if ((fallos - ritmo.fallosParaCaida) % ritmo.rondasParaRescate == 0) rescata()
        }
        return false
    }

    /** La tele puede haber vuelto a arrancar en otro puerto de su rango: se acepta solo si responde al token ya emparejado, en la misma IP. */
    private suspend fun rescata() {
        val actual = cliente.base; val ip = actual.substringBeforeLast(':')
        for (p in puertos) {
            val otra = "$ip:$p"; if (otra == actual || !valida(otra)) continue
            val c = Cliente(otra, token, msgs, valida, espera = ritmo.esperaRescate, conexion = ritmo.esperaRescate)
            val ok = try { c.obtiene("estado").has("sello") } catch (f: FalloTienda) { false }
            if (ok) { cliente = c; fallos = 0; alCambiarBase(otra); despierta.trySend(Unit); return }
        }
    }

    private fun aplica(e: JSONObject) {
        val todas = e.optJSONArray("tareas")?.let { a -> (0 until minOf(a.length(), 60)).mapNotNull { a.optJSONObject(it) } }.orEmpty()
        val tareas = todas.map { leeTarea(it, msgs) to it }
        // Si el servicio se reinició, la cuenta de tareas vuelve a empezar y lo visto ya no vale
        val mayor = tareas.maxOfOrNull { it.first.n } ?: 0
        if (mayor < mayorN) vistas.clear(); mayorN = mayor
        val nuevas = ArrayList<Tarea>()
        for ((t, _) in tareas) if (t.fin) { val k = "${t.n}:${t.id}"; if (vistas.add(k) && (!primera || k in enCurso)) nuevas += t }
        enCurso = tareas.filter { !it.first.fin }.map { "${it.first.n}:${it.first.id}" }.toSet(); primera = false
        val info = e.optJSONObject("info")
        val leyendo = e.optBoolean("cargando")
        _estado.update {
            it.copy(
                conexion = Conexion.CONECTADA, modelo = info?.optString("modelName").orEmpty().take(80), version = e.optString("version").take(40), leyendo = leyendo, espacio = leeEspacio(e.optJSONObject("espacio")),
                conRoot = e.optBoolean("conRoot", false), catalogoDe = e.optLong("catalogoDe", 0).coerceAtLeast(0), catalogoViejo = e.optBoolean("catalogoViejo", false), tareas = tareas.map { p -> p.first }.filter { t -> !t.fin }.sortedBy { t -> t.n },
            )
        }
        nuevas.sortedBy { it.n }.forEach { _acabadas.tryEmit(it) }
    }

    /** Catálogo, repositorios y copia: solo cuando cambia el sello (o acaba la lectura de repositorios, o cambian las que faltan). */
    private suspend fun secundarias(e: JSONObject) {
        val sello = e.optLong("sello", 0); val leyendo = e.optBoolean("cargando"); val faltan = e.optInt("faltan", 0)
        val acabaDeLeer = leyendoAntes && !leyendo
        if (sello != selloCatalogo) {
            val (apps, sueltas) = appsDe(cliente.obtiene("catalogo", TOPE_CATALOGO))
            _estado.update { it.copy(apps = apps, sueltas = sueltas) }; selloCatalogo = sello
        }
        if (sello != selloRepos || acabaDeLeer) { val r = reposDe(cliente.obtiene("repos")); _estado.update { it.copy(repos = r) }; selloRepos = sello }
        if (sello != selloCopia || faltan != faltanVistas || acabaDeLeer) { val f = copiaDe(cliente.obtiene("copia")); _estado.update { it.copy(faltan = f) }; selloCopia = sello; faltanVistas = faltan }
        leyendoAntes = leyendo
    }

    // ---- acciones
    private suspend fun <T> haz(bloque: suspend () -> T): T {
        try { return bloque() }
        catch (f: FalloTienda) { if (f.tipo == FalloTienda.Tipo.DESEMPAREJADA) _estado.update { it.copy(conexion = Conexion.DESEMPAREJADA) }; throw f }
        finally { despierta.trySend(Unit) }
    }
    private suspend fun post(ruta: String, vararg c: Pair<String, Any?>): JSONObject = haz { cliente.manda(ruta, JSONObject().also { j -> c.forEach { (k, v) -> j.put(k, v ?: JSONObject.NULL) } }) }

    override suspend fun instala(id: String, origen: String?, sinHuella: Boolean, conRoot: Boolean, otroOrigen: Boolean) {
        val c = JSONObject().put("id", id); origen?.let { c.put("origen", it) }; if (sinHuella) c.put("sinHuella", true); if (conRoot) c.put("conRoot", true); if (otroOrigen) c.put("otroOrigen", true)
        haz { cliente.manda("instalar", c) }
    }
    override suspend fun desinstala(id: String) { post("desinstalar", "id" to id) }
    override suspend fun abre(id: String) { post("abrir", "id" to id) }
    override suspend fun cancela(n: Int) { post("cancelar", "n" to n) } // {ok:false}: ya iba por delante de lo cancelable; no es un fallo
    override suspend fun refresca() { post("refrescar") }
    override suspend fun ficha(id: String): Ficha = leeFicha(haz { cliente.obtiene("app?id=${Cliente.cod(id)}") })
    override suspend fun novedades(id: String, origen: String): Novedades = leeNovedades(haz { cliente.obtiene("novedades?id=${Cliente.cod(id)}&origen=${Cliente.cod(origen)}") })
    override suspend fun vuelveALaAnterior(id: String) { post("volver", "id" to id) }
    override suspend fun fija(id: String, si: Boolean) { post("marca", "id" to id, "fijada" to si) }
    override suspend fun oculta(id: String, si: Boolean) { post("marca", "id" to id, "oculta" to si) }
    override suspend fun categoria(id: String, cat: Categoria) { post("categoria", "id" to id, "cat" to cat.clave) }
    override suspend fun restaura(): Pair<Int, Int> { val r = post("restaurar"); return r.optInt("puestas", 0) to (r.optJSONArray("omitidas")?.length() ?: 0) }
    override suspend fun ignoraDeCopia(ids: List<String>) { post("olvidar", "ids" to org.json.JSONArray(ids)) }
    override suspend fun historial(): List<Apunte> =
        haz { cliente.obtiene("historial") }.optJSONArray("apuntes").let { a ->
            if (a == null) emptyList() else (0 until minOf(a.length(), 200)).mapNotNull { a.optJSONObject(it) }.filter { !it.isNull("id") && it.optString("id").isNotEmpty() }.map {
                Apunte(it.optLong("cuando", 0).coerceAtLeast(0), it.optString("id").take(200), it.optString("titulo").take(200).ifEmpty { it.optString("id").take(200) }, it.optString("version").take(60),
                    if (it.isNull("repo")) "" else it.optString("repo").take(200), if (it.isNull("quien")) "" else it.optString("quien").take(80), it.optBoolean("quita", false))
            }.sortedByDescending { it.cuando }
        }

    override suspend fun leeRepos() {
        val r = reposDe(haz { cliente.obtiene("repos") }); _estado.update { it.copy(repos = r) }
    }
    override suspend fun anadeRepo(url: String): Int = post("repo", "accion" to "anadir", "url" to url).optInt("n", 0)
    override suspend fun quitaRepo(url: String) { post("repo", "accion" to "quitar", "url" to url) }
    override suspend fun activaRepo(url: String, si: Boolean) { post("repo", "accion" to if (si) "activar" else "apagar", "url" to url) }
    override suspend fun ipkDeEnlace(url: String): Enlace {
        val r = post("ipk/enlace", "url" to url)
        val o = leeOpciones(r)
        return if (o.isNotEmpty()) Enlace.Elegir(o) else Enlace.EnCola(r.optString("nombre").take(200))
    }

    override suspend fun ipkDeArchivo(archivo: Uri, avisa: (Float) -> Unit): String {
        val a = try { archivos.abre(archivo) } catch (e: Exception) { if (e is CancellationException) throw e; null } ?: throw FalloTienda(textos.cadena(R.string.red_archivo_no_abre))
        a.flujo.use { flujo ->
            if (a.tam <= 0) throw FalloTienda(textos.cadena(if (a.tam == 0L) R.string.red_archivo_vacio else R.string.red_archivo_sin_tam))
            if (a.tam > TOPE_IPK) throw FalloTienda(textos.cadena(R.string.red_archivo_grande))
            var ultimo = -1
            avisa(0f)
            val r = try { haz { cliente.sube("ipk/archivo?nombre=${Cliente.cod(a.nombre.take(120))}", flujo, a.tam) { n -> val p = (n * 100 / a.tam).toInt(); if (p != ultimo) { ultimo = p; avisa(p / 100f) } } } }
            catch (f: FalloTienda) {
                // La tele corta la subida cuando la rechaza (sin sitio, demasiado grande) y a veces el móvil solo ve el corte: si ella sigue ahí, es que lo rechazó
                if (f.tipo != FalloTienda.Tipo.SIN_CONEXION) throw f
                val viva = try { cliente.obtiene("estado"); true } catch (e: FalloTienda) { e.tipo != FalloTienda.Tipo.SIN_CONEXION }
                throw if (viva) FalloTienda(textos.cadena(R.string.red_archivo_rechazado)) else f
            }
            avisa(1f)
            return r.optString("nombre").ifEmpty { a.nombre }.take(200)
        }
    }
}

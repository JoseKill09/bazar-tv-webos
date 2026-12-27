package tv.bazar.android.asistente

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch
import tv.bazar.android.tele.Avance
import tv.bazar.android.tele.Fallo
import tv.bazar.android.tele.Fase
import tv.bazar.android.tele.Instalador
import tv.bazar.android.tele.VeredictoWebos
import tv.bazar.android.tienda.FalloTienda

enum class Paso { TIENES_BAZAR, TIENES_MODO, CUENTA, TIENDA, ACTIVAR, VOLVER, KEY_SERVER, CLAVE, ELEGIR, INSTALANDO, LISTO }

/** Qué hace la clave al darla: ELEGIR pregunta (primer uso); los otros dos vienen de «Más», con la tele ya conocida, y no preguntan. */
enum class Objetivo { ELEGIR, SOLO_MOVIL, CON_BAZAR }

const val LARGO_CLAVE = 6
private const val TARDA_MS = 20_000L
private const val ENTRE_BUSQUEDAS_MS = 3_000L
private const val VER_ENCONTRADA_MS = 1_500L
/** Con la tele ya vista (SSH sí, Key Server aún no): se le pregunta solo a ella, cada segundo y con tiempos cortos; la red entera se recorre cada [SONDEOS_POR_BUSQUEDA] preguntas. */
private const val ENTRE_SONDEOS_MS = 1_000L
private const val ESPERA_SONDEO_MS = 1_000
private const val SONDEOS_POR_BUSQUEDA = 3

/** Lo que se ve en cada momento. Cada una lleva sus datos para que la pantalla que se va no cambie mientras sale. */
sealed interface Vista {
    val paso: Paso
    data class Normal(override val paso: Paso) : Vista
    data object NoAparece : Vista { override val paso = Paso.KEY_SERVER }
    data object Varias : Vista { override val paso = Paso.KEY_SERVER }
    data object AMano : Vista { override val paso = Paso.KEY_SERVER }
    data class Error(val fallo: Fallo, val detalle: String) : Vista { override val paso = Paso.INSTALANDO }
    /** [mensaje] ya viene en el idioma del móvil. */
    data class ErrorTienda(val mensaje: String, val tipo: FalloTienda.Tipo) : Vista { override val paso = Paso.ELEGIR }
}

enum class ErrorIp { MAL_ESCRITA, FUERA_DE_CASA, NO_RESPONDE }

/** Vive más que la actividad: por eso girar la pantalla no corta la búsqueda ni la instalación. */
class Modelo(private val instalador: Instalador, private val memoria: SharedPreferences) : ViewModel() {
    var paso by mutableStateOf(recordado()); private set
    /** Si se ha pasado por los pasos 3 a 6; decide adónde vuelve el botón atrás desde Key Server. */
    private var largo = memoria.getBoolean(LARGO, false)

    // Paso 7
    var teles by mutableStateOf(emptyList<String>()); private set
    var encontrada by mutableStateOf<String?>(null); private set
    /** Teles que ya se ven pero tienen Key Server apagado: solo falta ese interruptor. */
    var dormidas by mutableStateOf(emptyList<String>()); private set
    /** Se ha vuelto atrás desde la clave: se enseña la tele, pero no se avanza sin preguntar. */
    var espera by mutableStateOf(false); private set
    private var tarda by mutableStateOf(false)
    private var varias by mutableStateOf(false)
    private var aMano by mutableStateOf(false)
    var ip by mutableStateOf(""); private set
    var errorIp by mutableStateOf<ErrorIp?>(null); private set
    var probando by mutableStateOf(false); private set

    /** Solo en memoria: no se guarda nunca, tampoco en el estado de la actividad. */
    var clave by mutableStateOf(""); private set

    // Paso 9
    var avance by mutableStateOf<Avance.Paso?>(null); private set
    var completa by mutableStateOf(false); private set
    /** Aviso de la versión de webOS (sin probar o ilegible); null si no hay nada que decir. */
    var nota by mutableStateOf<VeredictoWebos?>(null); private set
    var pideParar by mutableStateOf(false); private set
    private var error by mutableStateOf<Vista?>(null)

    // Elegir cómo se usa
    /** Lo que hace «conectar solo con el móvil»: lo pone quien monta la pantalla, porque la tele de verdad vive fuera. */
    var conecta: suspend (ip: String, clave: String) -> Unit = { _, _ -> }
    var objetivo by mutableStateOf(Objetivo.ELEGIR); private set
    private var ipFija: String? = null
    var conectando by mutableStateOf(false); private set
    /** Se pidió atrás desde la clave en un recorrido corto: quien lo pintó debe salir. */
    var sale by mutableStateOf(false); private set
    /** Se ha conectado solo con el móvil y se enseña el final. */
    var soloListo by mutableStateOf(false); private set
    private var trabajo: Job? = null

    val vista: Vista
        get() = error ?: when {
            paso != Paso.KEY_SERVER -> Vista.Normal(paso)
            aMano -> Vista.AMano
            encontrada != null -> Vista.Normal(paso)
            varias && teles.isNotEmpty() -> Vista.Varias
            tarda && dormidas.isEmpty() -> Vista.NoAparece
            else -> Vista.Normal(paso)
        }
    val buscando get() = paso == Paso.KEY_SERVER && !aMano
    val puedeVolver get() = paso != Paso.TIENES_BAZAR && paso != Paso.LISTO

    // El final no se reanuda: al volver de recientes, la clave ya está usada y no se pide otra vez
    private fun recordado() = Paso.entries.firstOrNull { it.name == memoria.getString(PASO, null) && it != Paso.LISTO } ?: Paso.TIENES_BAZAR

    private fun ve(nuevo: Paso) {
        error = null
        if (nuevo == Paso.KEY_SERVER) { teles = emptyList(); dormidas = emptyList(); encontrada = null; tarda = false; varias = false; aMano = false; espera = false }
        paso = nuevo
        // La clave no se guarda y una instalación no se reanuda: desde ahí se vuelve a buscar la tele
        val guardado = if (nuevo == Paso.CLAVE || nuevo == Paso.ELEGIR || nuevo == Paso.INSTALANDO) Paso.KEY_SERVER else nuevo
        memoria.edit().putString(PASO, guardado.name).putBoolean(LARGO, largo).apply()
    }

    fun sigue() { if (paso < Paso.KEY_SERVER) ve(Paso.entries[paso.ordinal + 1]) }

    fun tieneModo(si: Boolean) { largo = !si; ve(if (si) Paso.KEY_SERVER else Paso.CUENTA) }

    /** El asistente ha terminado: la próxima vez empieza por el principio. */
    fun termina() { largo = false; nota = null; clave = ""; objetivo = Objetivo.ELEGIR; ipFija = null; conectando = false; sale = false; soloListo = false; trabajo?.cancel(); encontrada = null; ve(Paso.TIENES_BAZAR) }

    /** Recorrido corto desde «Más»: la tele ya se conoce, solo falta la clave. Sin efecto si ya está así. */
    fun prepara(nuevo: Objetivo, ip: String?) {
        sale = false; soloListo = false
        if (nuevo == objetivo && ip == ipFija) return
        objetivo = nuevo; ipFija = ip; clave = ""; conectando = false; trabajo?.cancel()
        if (ip != null) { encontrada = ip; ve(Paso.CLAVE) }
    }

    fun atras() {
        when {
            error != null -> ve(Paso.CLAVE)
            paso == Paso.INSTALANDO -> pideParar = true
            paso == Paso.ELEGIR -> { trabajo?.cancel(); conectando = false; ve(Paso.CLAVE) }
            paso == Paso.CLAVE && objetivo != Objetivo.ELEGIR -> sale = true
            paso == Paso.CLAVE -> { ve(Paso.KEY_SERVER); espera = true }
            paso == Paso.KEY_SERVER && aMano -> { trabajo?.cancel(); probando = false; aMano = false }
            paso == Paso.KEY_SERVER -> ve(if (largo) Paso.VOLVER else Paso.TIENES_MODO)
            puedeVolver -> ve(Paso.entries[paso.ordinal - 1])
        }
    }

    /** Busca sin parar mientras la pantalla está a la vista; quien la llama la cancela al salir. Las preguntas van de una en una: nunca se solapan. */
    suspend fun busca(): Unit = coroutineScope {
        encontrada = null
        if (!tarda) launch { delay(TARDA_MS); tarda = true }
        var sondeos = 0
        while (true) {
            val rapido = dormidas.isNotEmpty() && sondeos < SONDEOS_POR_BUSQUEDA
            val lista = if (rapido) { sondeos++; dormidas.filter { responde(it) } } else { sondeos = 0; intenta { instalador.busca() } }
            if (rapido && lista.isEmpty()) { delay(ENTRE_SONDEOS_MS); continue }
            teles = lista
            if (lista.size > 1) varias = true
            if (lista.isEmpty()) espera = false
            // Con varias elige siempre la persona: si una falla en una pasada, la otra no tiene por qué ser la suya
            encontrada = lista.singleOrNull()?.takeIf { !varias }
            if (encontrada != null && !espera) { delay(VER_ENCONTRADA_MS); ve(Paso.CLAVE); break }
            dormidas = if (lista.isEmpty()) intenta { instalador.sinKeyServer() } else emptyList()
            delay(if (dormidas.isNotEmpty()) ENTRE_SONDEOS_MS else ENTRE_BUSQUEDAS_MS)
        }
    }

    private suspend fun responde(ip: String) = try { instalador.keyServerEncendido(ip, ESPERA_SONDEO_MS) } catch (e: CancellationException) { throw e } catch (_: Exception) { false }

    private suspend fun intenta(haz: suspend () -> List<String>) = try { haz().distinct() } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }

    fun elige(tele: String) { encontrada = tele; ve(Paso.CLAVE) }

    fun escribeAMano() { errorIp = null; aMano = true }

    // Algunos teclados numéricos solo tienen coma, y otros solo espacio
    fun cambiaIp(texto: String) { ip = texto.replace(',', '.').replace(' ', '.').filter { it in '0'..'9' || it == '.' }.take(15); errorIp = null }

    fun conectaIp() {
        if (probando) return
        errorIp = revisaIp(ip)
        if (errorIp != null) return
        probando = true
        trabajo = viewModelScope.launch {
            val responde = try { instalador.keyServerEncendido(ip) } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
            probando = false
            if (responde) elige(ip) else errorIp = ErrorIp.NO_RESPONDE
        }
    }

    fun cambiaClave(texto: String) { clave = limpiaClave(texto).take(LARGO_CLAVE) }

    /** La clave está escrita: o se pregunta cómo usarlo o se hace lo que se pidió desde «Más». */
    fun continuaClave() {
        if (clave.length != LARGO_CLAVE || conectando) return
        when (objetivo) { Objetivo.ELEGIR -> ve(Paso.ELEGIR); Objetivo.SOLO_MOVIL -> soloMovil(); Objetivo.CON_BAZAR -> instala() }
    }

    /** «Solo el móvil»: no se instala nada en la tele; se guarda la llave y listo. */
    fun soloMovil() {
        val tele = encontrada ?: return ve(Paso.KEY_SERVER)
        val secreto = clave
        if (secreto.length != LARGO_CLAVE) return ve(Paso.CLAVE)
        if (conectando) return
        conectando = true; error = null
        trabajo = viewModelScope.launch {
            try { conecta(tele, secreto); conectando = false; clave = ""; soloListo = true; ve(Paso.LISTO) }
            catch (e: CancellationException) { conectando = false; throw e }
            catch (e: FalloTienda) { conectando = false; error = Vista.ErrorTienda((e.message ?: "").replace(secreto, "••••••"), e.tipo) }
            catch (e: Exception) { conectando = false; error = Vista.ErrorTienda("${e.javaClass.simpleName}: ${e.message}".replace(secreto, "••••••"), FalloTienda.Tipo.OTRO) }
        }
    }

    fun instala() {
        val tele = encontrada ?: return ve(Paso.KEY_SERVER)
        val secreto = clave
        if (secreto.length != LARGO_CLAVE) return ve(Paso.CLAVE)
        if (paso == Paso.INSTALANDO && error == null) return
        avance = null; completa = false; pideParar = false; nota = null
        ve(Paso.INSTALANDO)
        trabajo?.cancel()
        trabajo = viewModelScope.launch {
            var fin: Avance = Avance.Error(Fallo.ENVIO)
            try {
                instalador.instala(tele, secreto).transformWhile { emit(it); it is Avance.Paso || it is Avance.Nota }.collect { when (it) { is Avance.Paso -> avance = it; is Avance.Nota -> nota = it.veredicto; else -> fin = it } }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { fin = Avance.Error(Fallo.ENVIO, "${e.javaClass.simpleName}: ${e.message}") }
            pideParar = false
            when (val f = fin) {
                is Avance.Error -> error = Vista.Error(f.fallo, f.detalle.replace(secreto, "••••••"))
                else -> { completa = true; delay(900); clave = ""; ve(Paso.LISTO) }
            }
        }
    }

    fun sigueInstalando() { pideParar = false }
    fun para() { pideParar = false; if (completa) return; trabajo?.cancel(); ve(if (objetivo == Objetivo.ELEGIR) Paso.ELEGIR else Paso.CLAVE) }

    /** Del error al paso que lo arregla, sin empezar de cero. */
    fun arregla(fallo: Fallo) = when (fallo) {
        Fallo.CLAVE_INCORRECTA -> ve(Paso.CLAVE)
        Fallo.SIN_INTERNET, Fallo.SERVIDOR, Fallo.HUELLA -> instala()
        Fallo.SIN_RESPUESTA, Fallo.ENVIO, Fallo.RECHAZADA -> ve(Paso.KEY_SERVER)
        Fallo.TELE_ANTIGUA, Fallo.SIN_VERSION -> soloMovil()
    }

    companion object { const val PASO = "paso"; const val LARGO = "largo"; const val MEMORIA = "asistente" }
}

/** Fuera espacios y saltos de línea que se cuelan al pegar, y todo en mayúsculas, como sale en la tele. */
fun limpiaClave(texto: String) = texto.filter { it.code in 33..126 }.uppercase(java.util.Locale.ROOT)

/** null si es una dirección de red doméstica bien escrita. Solo esas: la clave no debe salir de casa. */
fun revisaIp(texto: String): ErrorIp? {
    val partes = texto.split('.')
    val n = partes.mapNotNull { p -> p.takeIf { it.length in 1..3 && (it == "0" || !it.startsWith('0')) }?.toIntOrNull()?.takeIf { it in 0..255 } }
    if (partes.size != 4 || n.size != 4) return ErrorIp.MAL_ESCRITA
    val deCasa = n[0] == 10 || (n[0] == 172 && n[1] in 16..31) || (n[0] == 192 && n[1] == 168) || (n[0] == 169 && n[1] == 254)
    return if (deCasa) null else ErrorIp.FUERA_DE_CASA
}

enum class EstadoFase { HECHA, EN_CURSO, PENDIENTE }
fun estadoDe(fase: Fase, actual: Fase?, completa: Boolean) = when {
    completa || (actual != null && fase < actual) -> EstadoFase.HECHA
    fase == (actual ?: Fase.CLAVE) -> EstadoFase.EN_CURSO
    else -> EstadoFase.PENDIENTE
}

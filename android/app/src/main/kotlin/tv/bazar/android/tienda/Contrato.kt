package tv.bazar.android.tienda

import android.net.Uri
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.StateFlow

/*
 * Lo que las pantallas saben de la tele. Nadie más habla con ella: las pantallas leen [Tienda.estado] y llaman a sus acciones.
 * Todo lo que llega de los repositorios es texto ajeno: se muestra tal cual, nunca se interpreta.
 */

enum class Conexion { CONECTANDO, CONECTADA, SIN_CONEXION, /** La tele ya no reconoce este móvil: hay que emparejar otra vez. */ DESEMPAREJADA }
enum class Categoria(val clave: String) { HERRAMIENTAS("herramientas"), MULTIMEDIA("multimedia"), STREAMING("streaming"), JUEGOS("juegos"), SERVIDOR("servidor"), LANZADORES("lanzadores"), PERSONALIZACION("personalizacion"), SISTEMA("sistema"), OTRAS("otras") }
enum class Nivel(val clave: String) { PROPIO("propio"), OFICIAL("oficial"), AUTOR("autor"), COMUNIDAD("comunidad") }
enum class Fase { ESPERA, DESCARGANDO, COMPROBANDO, INSTALANDO, QUITANDO, HECHA, ERROR, CANCELADA }

/** [icono] es una dirección https o data:image/…; vacía si no hay. [instalada] es la versión puesta, vacía si no lo está. Tamaños en bytes; 0 = no se sabe. */
@Immutable data class App(
    val id: String, val titulo: String, val resumen: String = "", val icono: String = "", val cat: Categoria = Categoria.OTRAS, val repo: String = "", val nivel: Nivel? = null,
    val version: String = "", val instalada: String = "", val actualiza: Boolean = false, val descargas: Int = 0, val tam: Long = 0, val ocupa: Long = 0,
    val root: Boolean = false, val compatible: Boolean = true, val sinHuella: Boolean = false, val oculta: Boolean = false, val fijada: Boolean = false, val nueva: Boolean = false,
    /** Hay versión posterior, pero de otro repositorio que el que se instaló: no cuenta como [actualiza] y pide permiso (Tipo.ORIGEN). */ val cambiaOrigen: Boolean = false, /** De dónde se instaló; vacío si no se sabe. */ val origenAnterior: String = "",
    /** Quién la publica (dueño del proyecto), o vacío. */ val autor: String = "",
    /** Del robot diario (datos.json); 0, vacío o false = no se sabe. [descargas] sale también de ahí cuando lo hay. */
    val estrellas: Int = 0, /** Última señal de vida del proyecto, en milisegundos. */ val actividad: Long = 0, val archivada: Boolean = false,
    /** Es un fork: id de la original si está en el catálogo; si no, solo [matrizUrl] (https). */ val matriz: String = "", val matrizUrl: String = "", /** Ids de sus forks que están en el catálogo. */ val forks: List<String> = emptyList(),
) { /** [root] no lo impide: se avisa de que podría no funcionar (ver [EstadoTienda.avisaRoot]) y se deja instalar. */ val sePuede get() = compatible
    /** Archivada, o más de dos años sin señales de vida. Sin dato, false. */ fun sinMantener(ahora: Long = System.currentTimeMillis()) = archivada || actividad > 0 && ahora - actividad > DOS_ANOS }
private const val DOS_ANOS = 730L * 86_400_000
/** Instalada en la tele, pero en ningún repositorio: solo se puede abrir o desinstalar. */
@Immutable data class Suelta(val id: String, val titulo: String, val version: String, val ocupa: Long = 0)
/** [pct] solo vale en DESCARGANDO; 0 si la tele no sabe el tamaño. */
@Immutable data class Tarea(val n: Int, val id: String, val titulo: String, val fase: Fase, val pct: Int = 0, val quita: Boolean = false, val error: String = "") {
    val fin get() = fase >= Fase.HECHA
    val cancelable get() = !quita && (fase == Fase.ESPERA || fase == Fase.DESCARGANDO)
}
@Immutable data class Espacio(val libre: Long, val total: Long)
enum class Motivo { SIN_CATALOGO, ROOT, INCOMPATIBLE, SIN_HUELLA, /** Ya solo está en otro repositorio: se instala desde su ficha. */ ORIGEN }
/** App de la copia que no está instalada. [motivo] dice por qué no se puede restaurar sola; null si se puede. ROOT es solo un aviso: se restaura igual. */
@Immutable data class DeCopia(val id: String, val titulo: String, val motivo: Motivo? = null)
@Immutable data class Repo(val nombre: String, val url: String, val nivel: Nivel?, val activo: Boolean, val deSerie: Boolean, val apps: Int, /** null = aún no se ha leído. */ val bien: Boolean?, val error: String = "")

/** TELE: Bazar TV está instalada en la tele y hace el trabajo. MOVIL: no hay nada en la tele; el móvil lee los repositorios e instala por SSH. */
enum class Modo { TELE, MOVIL }

@Immutable data class EstadoTienda(
    val modo: Modo = Modo.TELE, /** La tele tiene root de verdad. Si no se puede saber, false. */ val conRoot: Boolean = false,
    val conexion: Conexion = Conexion.CONECTANDO, val modelo: String = "", val version: String = "", /** La tele está releyendo los repositorios. */ val leyendo: Boolean = false, val espacio: Espacio? = null,
    val apps: List<App> = emptyList(), val sueltas: List<Suelta> = emptyList(), /** Solo las que no han acabado, en orden; la primera que no esté en ESPERA es la que se está haciendo. */ val tareas: List<Tarea> = emptyList(),
    val faltan: List<DeCopia> = emptyList(), val repos: List<Repo> = emptyList(),
    /** Cuándo se leyó de verdad el catálogo que se enseña, en milisegundos; 0 si no se sabe. */ val catalogoDe: Long = 0, /** La última lectura falló (sin internet o GitHub limita): se enseña lo guardado y se avisa. */ val catalogoViejo: Boolean = false,
) {
    /** La propia tienda no sale en el catálogo ni en Mis apps, pero sí en Actualizar, y la última: al instalarse se cierra. */
    val porActualizar get() = apps.filter { it.actualiza }.sortedBy { it.id == TIENDA }
    val instaladas get() = apps.filter { it.instalada.isNotEmpty() && it.id != TIENDA }
    /** Hay que avisar de que podría no funcionar: pide root y la tele no lo tiene. */
    fun avisaRoot(root: Boolean) = root && !conRoot
    fun tarea(id: String) = tareas.firstOrNull { it.id == id }
}
const val TIENDA = "tv.bazar.app"

@Immutable data class Origen(val clave: String, val nombre: String, val version: String, val tam: Long, val root: Boolean, val compatible: Boolean, val verificable: Boolean, val nivel: Nivel?, val fuente: String = "", /** El archivo sale de un fork del proyecto original: «dueño/nombre» del fork, o vacío. */ val deFork: String = "") { val sePuede get() = compatible }
/** No cabe si se instala desde [clave]. [ocupa] es lo que ocupará instalada; 0 si solo se sabe la [descarga]. */
@Immutable data class NoCabe(val clave: String, val ocupa: Long, val descarga: Long, val libre: Long)
/** [origenes]: uno por VERSIÓN, la más nueva primero, ya elegida la mejor fuente de cada una (nunca dos veces la misma versión). */
@Immutable data class Ficha(val app: App, val larga: String, val capturas: List<String>, val origenes: List<Origen>, val elegido: String, /** Versión a la que se puede volver, o vacía. */ val anterior: String = "", val noCabe: NoCabe? = null, /** Descargas de la versión elegida; 0 si no se sabe. */ val descargasVersion: Int = 0)
/** [fecha] en milisegundos; 0 si no se sabe. [nueva]: posterior a la instalada. */
@Immutable data class Novedad(val version: String, val fecha: Long, val texto: String, val nueva: Boolean)
@Immutable data class Novedades(val versiones: List<Novedad>, val aviso: String = "")
@Immutable data class ArchivoIpk(val nombre: String, val url: String, val tam: Long)
/** Una línea del historial: lo que se puso o se quitó. [quien]: el móvil o la tele que lo pidió, o vacío. [cuando] en milisegundos. */
@Immutable data class Apunte(val cuando: Long, val id: String, val titulo: String, val version: String, val repo: String, val quien: String, val quita: Boolean)
sealed interface Enlace { /** Ya está en la cola. */ data class EnCola(val nombre: String) : Enlace; data class Elegir(val archivos: List<ArchivoIpk>) : Enlace }

/** [message] ya viene en el idioma del móvil y listo para enseñarse. */
class FalloTienda(mensaje: String, val tipo: Tipo = Tipo.OTRO) : Exception(mensaje) { enum class Tipo { SIN_CONEXION, SIN_HUELLA, /** Pide root y la tele no lo tiene: avisar y repetir con conRoot = true. */ ROOT, /** Viene de otro repositorio que el que se instaló: puede ser otra persona. Avisar y repetir con otroOrigen = true. */ ORIGEN, DESEMPAREJADA, /** Solo en Modo.MOVIL: la clave guardada ya no abre la tele; hay que escribir la passphrase otra vez. */ CLAVE, OTRO } }

/** Todas las acciones vuelven en cuanto la tele las acepta y lanzan [FalloTienda] si no. El avance se ve en [estado]. */
interface Tienda {
    val estado: StateFlow<EstadoTienda>
    /** Tareas que acaban (HECHA, ERROR o CANCELADA) mientras la app está abierta, una vez cada una. */
    val acabadas: kotlinx.coroutines.flow.SharedFlow<Tarea>

    /** Lanza ORIGEN, ROOT o SIN_HUELLA si hay que pedir permiso (de uno en uno, en ese orden); entonces se repite con [otroOrigen], [conRoot] o [sinHuella] = true, acumulando los ya dados. Actualizar una app ya instalada no vuelve a preguntar por root. */
    suspend fun instala(id: String, origen: String? = null, sinHuella: Boolean = false, conRoot: Boolean = false, otroOrigen: Boolean = false)
    suspend fun desinstala(id: String)
    suspend fun abre(id: String)
    suspend fun cancela(n: Int)
    suspend fun refresca()
    suspend fun ficha(id: String): Ficha
    suspend fun novedades(id: String, origen: String): Novedades
    suspend fun vuelveALaAnterior(id: String)
    suspend fun fija(id: String, si: Boolean)
    suspend fun oculta(id: String, si: Boolean)
    suspend fun categoria(id: String, cat: Categoria)
    /** Cuántas se ponen en cola y cuántas se quedan fuera. */
    suspend fun restaura(): Pair<Int, Int>
    /** Saca de la copia apps que faltan, para no restaurarlas. Si la Bazar TV de la tele no sabe hacerlo, lanza [FalloTienda] pidiendo actualizarla. */
    suspend fun ignoraDeCopia(ids: List<String>)
    /** Lo más reciente primero, con un tope de unos 200. */
    suspend fun historial(): List<Apunte>
    suspend fun leeRepos()
    /** Cuántas apps trae. */
    suspend fun anadeRepo(url: String): Int
    suspend fun quitaRepo(url: String)
    suspend fun activaRepo(url: String, si: Boolean)
    suspend fun ipkDeEnlace(url: String): Enlace
    /** Envía un .ipk del móvil; [avisa] va de 0 a 1. Devuelve el nombre. Cancelar la corrutina corta el envío. */
    suspend fun ipkDeArchivo(archivo: Uri, avisa: (Float) -> Unit): String
    /** Sin efecto si ya está en marcha. La pantalla la llama al verse y [para] al dejar de verse; una instalación en curso no se corta. */
    fun empieza()
    fun para()
}

/** La tele con la que trabaja la app. Sin secretos: el token y la llave SSH los guarda [Teles] cifrados y no salen de ahí. */
@Immutable data class TeleGuardada(val ip: String, val nombre: String, val modo: Modo)

interface Teles {
    /** null: aún no hay ninguna. */
    val actual: StateFlow<TeleGuardada?>
    /** La tienda de [actual], siempre la misma mientras no cambie. */
    val tienda: StateFlow<Tienda?>
    /** Empareja con la Bazar TV de la tele. [base] es «http://IP:puerto»; [codigo] viene del QR; [pin] lo escribe la persona. Exactamente uno de los dos. */
    suspend fun vincula(base: String, codigo: String? = null, pin: String? = null)
    /** Modo.MOVIL: pide la llave a Key Server, comprueba que abre la tele y la guarda cifrada. */
    suspend fun conectaPorClave(ip: String, clave: String)
    /** Olvida la tele en este móvil. No toca nada en ella. */
    fun olvida()
}

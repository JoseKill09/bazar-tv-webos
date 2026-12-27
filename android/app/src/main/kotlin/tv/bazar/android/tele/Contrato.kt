package tv.bazar.android.tele

import kotlinx.coroutines.flow.Flow

/** Lo que el asistente necesita de la tele. Nadie más abre conexiones con ella para instalar. */
interface Instalador {
    /** IP de las teles de esta red con Key Server encendido (puerto 9991). Vacía si no hay ninguna. */
    suspend fun busca(): List<String>
    /** IP de las teles con el modo desarrollador activo (puerto 9922), aunque tengan Key Server apagado. */
    suspend fun sinKeyServer(): List<String>
    suspend fun keyServerEncendido(ip: String): Boolean
    /** Lo mismo con tiempos cortos ([esperaMs] de conexión y de lectura): para preguntar cada segundo a una tele ya conocida, sin recorrer la red. */
    suspend fun keyServerEncendido(ip: String, esperaMs: Int): Boolean = keyServerEncendido(ip)
    /** Baja la última versión, comprueba su huella, la envía, la instala y la abre. Acaba en Listo o en Error. */
    fun instala(ip: String, clave: String): Flow<Avance>
}

enum class Fase { CLAVE, DESCARGAR, ENVIAR, INSTALAR }
/** SIN_VERSION: el índice de su canal no existe (404): aún no hay Bazar TV para esa tele. TELE_ANTIGUA: la tele tiene webOS 3 o anterior; no se instala nada ([Avance.Error.detalle] trae su número interno ya validado). */
enum class Fallo { SIN_RESPUESTA, CLAVE_INCORRECTA, SIN_INTERNET, SERVIDOR, HUELLA, ENVIO, RECHAZADA, TELE_ANTIGUA, SIN_VERSION }

sealed interface Avance {
    /** [parte] va de 0 a 1, o null si no se sabe. */
    data class Paso(val fase: Fase, val parte: Float? = null) : Avance
    /** Aviso que no frena la instalación (webOS aún sin probar, o versión ilegible). Va una vez, antes de descargar. */
    data class Nota(val veredicto: VeredictoWebos) : Avance
    data object Listo : Avance
    data class Error(val fallo: Fallo, val detalle: String = "") : Avance
}

/** Teles de esta red con la web de Bazar TV abierta (puerto 8788), como «http://192.168.1.50:8788». */
interface Buscador { suspend fun bazares(): List<String> }

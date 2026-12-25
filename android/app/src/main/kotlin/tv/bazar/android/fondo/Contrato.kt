package tv.bazar.android.fondo

import androidx.compose.runtime.Immutable
import tv.bazar.android.tienda.App

/*
 * Avisos y renovación de la sesión de desarrollador, todo en segundo plano. Este paquete no habla con la tele ni con el catálogo:
 * usa [AccesoTele] y [Catalogo], que el director conecta con lo de los demás agentes (ver Montaje.kt).
 */

/** Una app instalada en la tele (de terceros, sin las del sistema). */
@Immutable data class AppTele(val id: String, val version: String = "")

enum class MotivoAcceso { /** Falta la passphrase de la llave SSH: hay que pedirla. */ SIN_CLAVE, CLAVE_INCORRECTA, SIN_RESPUESTA, /** El archivo no existe o no tiene la forma esperada. */ SIN_CODIGO }
/** Sin texto: lo que diga el SSH puede llevar rutas o datos que no deben acabar en un mensaje. */
class FalloAcceso(val motivo: MotivoAcceso) : Exception(motivo.name)

/** Lo que este paquete necesita de la tele. Nunca debe despertarla ni conectar por Wake-on-LAN. */
interface AccesoTele {
    /** El código de sesión: contenido de /var/luna/preferences/devmode_enabled, por SSH. [clave] es la passphrase si hace falta escribirla ahora (no se guarda aquí). Lanza [FalloAcceso]. */
    suspend fun leeSesion(ip: String, clave: String? = null): String
    /** Apps de terceros instaladas. Lanza [FalloAcceso] o IOException si no se pudo leer; nunca devuelve vacía por error de lectura. */
    suspend fun apps(ip: String): List<AppTele>
    /** true/false solo si la tele ha contestado de verdad; null si no se sabe (apagada, sin red, fallo de lectura). */
    suspend fun modoDesarrollador(ip: String): Boolean?
}

/** El catálogo y las apps instaladas conocidas, ya cruzados, desde la lista guardada (sin la tele). null si todavía no hay lista. */
fun interface Catalogo { suspend fun apps(): List<App>? }
fun interface Reloj { fun ahora(): Long }
/** ¿El móvil está en una wifi y la tele en su misma subred? */
fun interface RedCasa { fun enCasa(ip: String): Boolean }

enum class Canal(val clave: String, val id: Int) { SESION("fon_sesion", 7101), NOVEDADES("fon_novedades", 7102), BORRADAS("fon_borradas", 7103) }
/** Adónde lleva tocar un aviso. Principal lee el extra [EXTRA_DESTINO] (el mismo que EXTRA_PESTANA) y marco/ lo reconoce por DESTINOS. */
const val EXTRA_DESTINO = tv.bazar.android.EXTRA_PESTANA
object Destino { const val ACTUALIZAR = "actualizar"; const val MIS_APPS = "misapps"; const val AVISOS = "avisos" }

enum class TipoAviso(val canal: Canal, val destino: String) {
    SESION_FALLA(Canal.SESION, Destino.AVISOS), SESION_RECHAZADA(Canal.SESION, Destino.AVISOS), SESION_POCA(Canal.SESION, Destino.AVISOS),
    ACTUALIZAR(Canal.NOVEDADES, Destino.ACTUALIZAR), BORRADAS_MODO(Canal.BORRADAS, Destino.MIS_APPS), BORRADAS_APPS(Canal.BORRADAS, Destino.MIS_APPS),
}
/** [n]: días que quedan (SESION_POCA) o cuántas apps (ACTUALIZAR). [nombres]: títulos ajenos, solo para ACTUALIZAR; se tratan como texto sin más. */
data class Aviso(val tipo: TipoAviso, val n: Int = 0, val nombres: List<String> = emptyList())
/** Pone el texto (en el idioma del móvil) y lo muestra. Si no hay permiso, no hace nada. En la pantalla de bloqueo solo sale algo genérico. */
interface Avisador { fun avisa(aviso: Aviso); fun quita(canal: Canal) }

enum class Funcion { SESION, NOVEDADES, BORRADAS }

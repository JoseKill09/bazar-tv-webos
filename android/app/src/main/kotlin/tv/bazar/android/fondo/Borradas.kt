package tv.bazar.android.fondo

/** Entre las dos comprobaciones seguidas tiene que pasar al menos esto, y no más que [CADUCA]: así un apagón o un reinicio de la tele no cuentan. */
const val SEPARACION_MS = 6 * 3_600_000L
const val CADUCA_MS = 48 * 3_600_000L
/** Con una sola app en la copia, perderla se parece demasiado a desinstalarla a propósito. */
const val MINIMO_COPIA = 2

/**
 * Detecta que la tele ha perdido el modo desarrollador o todas las apps. Cada comprobación que no sea clara
 * (otra wifi, tele apagada, fallo de lectura, otra IP) no cambia nada. Hace falta ver lo mismo dos veces, separadas.
 */
class AvisoBorradas(private val ajustes: Ajustes, private val acceso: AccesoTele, private val red: RedCasa, private val reloj: Reloj, private val avisador: Avisador) {
    enum class Vista { OMITIDA, NORMAL, SOSPECHA, AVISADA }

    suspend fun comprueba(ip: String?): Vista {
        if (ip == null || !red.enCasa(ip)) return Vista.OMITIDA
        val ahora = reloj.ahora()
        val modo = try { acceso.modoDesarrollador(ip) } catch (e: Exception) { null } ?: return Vista.OMITIDA
        ajustes.anotaBorradas(ahora)
        val copia = ajustes.copia(ip)
        if (!modo) {
            // El modo apagado no depende de la lista de apps
            return sospecha("modo", ahora)
        }
        val vistas = try { acceso.apps(ip) } catch (e: Exception) { return Vista.OMITIDA }.map { it.id }.toSet()
        // Una lista vacía no cuenta como lectura buena: puede ser un fallo, y nunca sustituye a la copia
        if (vistas.isEmpty()) return if (copia.size >= MINIMO_COPIA) sospecha("apps", ahora) else Vista.OMITIDA
        return if (copia.isNotEmpty() && copia.size >= MINIMO_COPIA && vistas.none { it in copia }) sospecha("apps", ahora)
        else { normal(ip, vistas); Vista.NORMAL }
    }

    private fun normal(ip: String, vistas: Set<String>) {
        ajustes.guardaCopia(ip, vistas); ajustes.anotaSospecha(null, 0); ajustes.avisa("borradas", null); avisador.quita(Canal.BORRADAS)
    }

    private fun sospecha(tipo: String, ahora: Long): Vista {
        val antes = ajustes.sospecha()
        if (antes == null || antes.first != tipo || ahora - antes.second > CADUCA_MS) { ajustes.anotaSospecha(tipo, ahora); return Vista.SOSPECHA }
        if (ahora - antes.second < SEPARACION_MS) return Vista.SOSPECHA     // demasiado pronto: sigue valiendo la primera
        if (ajustes.avisado("borradas") == tipo) return Vista.AVISADA
        ajustes.avisa("borradas", tipo)
        avisador.avisa(Aviso(if (tipo == "modo") TipoAviso.BORRADAS_MODO else TipoAviso.BORRADAS_APPS))
        return Vista.AVISADA
    }

    /** Lo que la persona hace desde la app (desinstalar) no es una pérdida: se saca de la copia. */
    fun quitadas(ip: String, ids: Collection<String>) { ajustes.guardaCopia(ip, ajustes.copia(ip) - ids.toSet()) }
    /** La lista de apps que ve la app con la tele conectada: lo mismo que una lectura normal, pero una lista vacía se ignora. */
    fun vistas(ip: String, ids: Collection<String>) { if (ids.isNotEmpty()) normal(ip, ids.toSet()) }
}

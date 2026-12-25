package tv.bazar.android.fondo

import tv.bazar.android.tienda.App
import tv.bazar.android.tienda.TIENDA

/** Aviso diario de actualizaciones. No instala nada. */
class AvisoActualizaciones(private val ajustes: Ajustes, private val catalogo: Catalogo, private val reloj: Reloj, private val avisador: Avisador) {
    /** Respeta fijadas, ocultas e incompatibles. */
    private fun pendientes(l: List<App>) = l.filter { it.instalada.isNotEmpty() && it.actualiza && !it.fijada && !it.oculta && it.sePuede && it.id != TIENDA }.sortedBy { it.id }

    suspend fun comprueba() {
        val lista = catalogo.apps() ?: return                      // aún sin lista: nada que decir
        val pen = pendientes(lista)
        val claves = pen.map { it.id + "@" + it.version }.toSet()
        val ya = ajustes.yaAvisadas()
        val nuevas = pen.filter { it.id + "@" + it.version !in ya }
        ajustes.anotaNovedades(reloj.ahora())
        if (nuevas.isNotEmpty()) avisador.avisa(Aviso(TipoAviso.ACTUALIZAR, pen.size, pen.take(3).map { limpia(it.titulo) }))
        else if (pen.isEmpty()) avisador.quita(Canal.NOVEDADES)
        // Se recuerda solo lo que sigue pendiente: si se actualiza y vuelve a salir otra versión, se avisa de nuevo
        ajustes.guardaAvisadas(claves)
    }
    private fun limpia(t: String) = t.filter { !it.isISOControl() }.trim().take(40)
}

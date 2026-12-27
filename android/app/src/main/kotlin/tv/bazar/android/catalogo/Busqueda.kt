package tv.bazar.android.catalogo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import tv.bazar.android.tienda.App
import tv.bazar.android.tienda.TIENDA
import java.text.Collator
import tv.bazar.android.nucleo.Relevancia
import java.util.Locale

enum class Orden { DESCARGAS, NUEVAS, NOMBRE }
internal const val TODAS = ""; internal const val NUEVAS = "nuevas"

internal data class Criterio(
    val texto: String = "", val cat: String = TODAS, val orden: Orden = Orden.DESCARGAS, val instaladas: Boolean = false, val ocultas: Boolean = false,
    /** Solo las que no piden root. */ val sinRoot: Boolean = false, /** Esconde las que no se mantienen (apagado de serie: una app terminada también puede funcionar). */ val mantenidas: Boolean = false,
) {
    val hayFiltro get() = texto.isNotBlank() || cat != TODAS || instaladas || ocultas || sinRoot || mantenidas
}

/** Filtra y ordena. Sin texto, el orden «Populares» sale del núcleo; con texto, solo las que coinciden y por relevancia (la elección de Nombre o Nuevas reordena después ese mismo conjunto). */
internal fun filtra(apps: List<App>, c: Criterio, conRoot: Boolean, ahora: Long = System.currentTimeMillis()): List<App> {
    val base = apps.filter { a ->
        a.id != TIENDA && a.oculta == c.ocultas && (!c.instaladas || a.instalada.isNotEmpty()) && (!c.sinRoot || !a.root) && (!c.mantenidas || !a.sinMantener(ahora)) &&
            (c.cat == TODAS || (if (c.cat == NUEVAS) a.nueva else a.cat.clave == c.cat))
    }
    val l = Relevancia.ordena(base, c.texto.trim(), conRoot, ahora)
    val nombre = Collator.getInstance(Locale.getDefault()).let { co -> Comparator<App> { x, y -> co.compare(x.titulo, y.titulo) } }
    return when (c.orden) { Orden.DESCARGAS -> l; Orden.NOMBRE -> l.sortedWith(nombre); Orden.NUEVAS -> l.sortedWith(compareByDescending<App> { it.nueva }) }
}

/** Las categorías que tienen alguna app a la vista, en el orden de siempre. */
internal fun categoriasConApps(apps: List<App>) = apps.filter { !it.oculta && it.id != TIENDA }.map { it.cat }.toSet().let { s -> tv.bazar.android.tienda.Categoria.entries.filter { it in s } }

/** Lo que la persona dejó en el catálogo. Sobrevive a abrir una ficha (se guarda aquí), a girar y a la muerte del proceso (listSaver). */
internal class Vista(texto: String = "", cat: String = TODAS, orden: Orden = Orden.DESCARGAS, instaladas: Boolean = false, ocultas: Boolean = false, var indice: Int = 0, var desfase: Int = 0, sinRoot: Boolean = false, mantenidas: Boolean = false) {
    var texto by mutableStateOf(texto); var cat by mutableStateOf(cat); var orden by mutableStateOf(orden); var instaladas by mutableStateOf(instaladas); var ocultas by mutableStateOf(ocultas); var sinRoot by mutableStateOf(sinRoot); var mantenidas by mutableStateOf(mantenidas)
    /** La entrada animada de «Nuevo desde tu última visita» solo se hace una vez. */
    var entrada = false
    /** App cuyo icono salió de la tarjeta destacada (y no de la lista), para que solo uno lleve el icono compartido. */
    var desdeNuevo by mutableStateOf<String?>(null)
    val criterio get() = Criterio(texto, cat, orden, instaladas, ocultas, sinRoot, mantenidas)
    /** Atrás con búsqueda escrita: la borra y deja el catálogo completo (los filtros no cuentan). Sin búsqueda devuelve false y no hace nada. */
    fun atras(): Boolean { if (texto.isEmpty()) return false; texto = ""; return true }
    fun quitaFiltros() { texto = ""; cat = TODAS; instaladas = false; ocultas = false; sinRoot = false; mantenidas = false }
    companion object {
        val Guarda = listSaver<Vista, Any>(
            save = { listOf(it.texto, it.cat, it.orden.name, it.instaladas, it.ocultas, it.indice, it.desfase, it.sinRoot, it.mantenidas) },
            restore = { Vista(it[0] as String, it[1] as String, Orden.valueOf(it[2] as String), it[3] as Boolean, it[4] as Boolean, it[5] as Int, it[6] as Int, it[7] as Boolean, it[8] as Boolean) },
        )
    }
}

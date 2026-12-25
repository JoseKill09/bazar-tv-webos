package tv.bazar.android.tienda

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.withTimeoutOrNull

/*
 * El icono de la app que se abre vuela de su fila a la ficha, y vuelve al cerrarla. Solo ese: los demás no se mueven.
 * No se usa SharedTransitionLayout a propósito. Empareja por clave, y una app instalada está a la vez en Catálogo y en Mis apps
 * (el icono viajaba de una pestaña a otra); además coloca la pantalla dos veces y eso cerraba la app.
 */

/** Dónde está un icono en este momento. */
internal class Pista(val enFicha: Boolean) {
    var id = ""; var titulo = ""; var icono = ""; var respaldo = ""
    var sitio: LayoutCoordinates? = null

    /** Su recuadro dentro de [raiz], o null si no se ve (otra pestaña, fuera de la pantalla o ya quitado). */
    fun recuadro(raiz: LayoutCoordinates): Rect? {
        val s = sitio ?: return null
        if (!s.isAttached || !raiz.isAttached) return null
        val visible = raiz.localBoundingBoxOf(s, clipBounds = true)
        if (visible.width < 1f || visible.height < 1f) return null
        val r = raiz.localBoundingBoxOf(s, clipBounds = false)
        return r.takeIf { it.center.x in 0f..raiz.size.width.toFloat() && it.bottom > 0f && it.top < raiz.size.height }
    }
}

internal class Viaje(val id: String, val sale: Pista?, val llega: Pista, desde: Rect) { var ahora by mutableStateOf(desde) }

class Vuelo {
    internal val pistas = ArrayList<Pista>()
    internal var raiz: LayoutCoordinates? = null
    internal var viaje by mutableStateOf<Viaje?>(null)

    private fun busca(id: String, enFicha: Boolean): Pair<Pista, Rect>? {
        val r = raiz ?: return null
        for (p in pistas) if (p.enFicha == enFicha && p.id == id) p.recuadro(r)?.let { return p to it }
        return null
    }

    /** Lleva el icono de [id] a la ficha o de vuelta a su fila. Si uno de los dos extremos no se ve, no vuela nada. */
    suspend fun vuela(id: String, haciaFicha: Boolean) {
        val sale = busca(id, !haciaFicha)
        // Si se cierra con el icono aún en el aire, vuelve desde donde esté
        val desde = viaje?.takeIf { it.id == id }?.ahora ?: sale?.second
        val llega = if (desde == null) null else withTimeoutOrNull(ESPERA) { var p = busca(id, haciaFicha); while (p == null) { withFrameNanos { }; p = busca(id, haciaFicha) }; p }
        if (desde == null || llega == null) { viaje = null; return }
        val v = Viaje(id, sale?.first, llega.first, desde); viaje = v
        var fin = llega.second
        Animatable(0f).animateTo(1f, muelleSuave()) { raiz?.let { r -> v.llega.recuadro(r) }?.let { fin = it }; v.ahora = lerp(desde, fin, value) }
        viaje = null
    }

    private companion object { const val ESPERA = 250L }
}

/** Sin él (pruebas, vistas sueltas) los iconos se quedan quietos. */
val LocalVuelo = staticCompositionLocalOf<Vuelo?> { null }
/** Si los iconos de aquí dentro son los de la ficha o los de una lista. */
val LocalEnFicha = staticCompositionLocalOf { false }

/** Apunta dónde está este icono y lo esconde mientras el suyo va por el aire. */
@Composable
internal fun Modifier.volable(id: String, titulo: String, icono: String, respaldo: String): Modifier {
    val vuelo = LocalVuelo.current; if (vuelo == null || !LocalVuela.current) return this
    val enFicha = LocalEnFicha.current; val pista = remember(vuelo, enFicha) { Pista(enFicha) }
    SideEffect { pista.id = id; pista.titulo = titulo; pista.icono = icono; pista.respaldo = respaldo }
    DisposableEffect(vuelo, pista) { vuelo.pistas += pista; onDispose { vuelo.pistas -= pista } }
    return onPlaced { pista.sitio = it }.graphicsLayer { val v = vuelo.viaje; alpha = if (v != null && (v.sale === pista || v.llega === pista)) 0f else 1f }
}

/** Va encima de la lista y de la ficha, del mismo tamaño. No recibe toques. */
@Composable
fun CapaVuelo(vuelo: Vuelo) = Box(Modifier.fillMaxSize().onPlaced { vuelo.raiz = it }) {
    val v = vuelo.viaje ?: return@Box; val p = v.llega
    Box(Modifier.size(92.dp).graphicsLayer {
        val r = v.ahora; transformOrigin = TransformOrigin(0f, 0f); translationX = r.left; translationY = r.top; scaleX = r.width / size.width; scaleY = r.height / size.height
    }) { CompositionLocalProvider(LocalVuelo provides null) { Icono(p.id, p.titulo, p.icono, Modifier.fillMaxSize(), p.respaldo) } }
}

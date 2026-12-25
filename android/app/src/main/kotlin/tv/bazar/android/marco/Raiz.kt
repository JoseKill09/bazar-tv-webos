package tv.bazar.android.marco

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import tv.bazar.android.R
import tv.bazar.android.asistente.Asistente
import tv.bazar.android.asistente.Objetivo
import tv.bazar.android.gestion.Gestion
import tv.bazar.android.tele.Buscador
import tv.bazar.android.tele.Instalador
import tv.bazar.android.tienda.Teles

/** Por dónde va la persona: la tienda (NADA) o alguna de las pantallas que cambian de tele. */
private enum class Flujo { NADA, ASISTENTE, SOLO_MOVIL, INSTALAR_BAZAR, EMPAREJAR }

/**
 * Elige qué se ve: sin tele, el primer uso; con tele, la tienda; y desde «Más», los recorridos para cambiarla, instalar Bazar TV
 * o quedarse solo con el móvil. Todo depende de [Teles.actual], que es lo único que se guarda en el disco.
 */
@Composable
fun Raiz(teles: Teles, instalador: Instalador, buscador: Buscador, entrante: android.net.Uri? = null, alConsumir: () -> Unit = {},
    avisos: @Composable (PaddingValues) -> Unit = {}, invitacion: @Composable () -> Unit = {}, actualizacion: @Composable () -> Unit = {}, buscarActualizacion: @Composable () -> Unit = {},
    hayActualizacion: Boolean = false, destino: String? = null, alAtendido: () -> Unit = {},
) {
    val actual by teles.actual.collectAsState()
    val tienda by teles.tienda.collectAsState()
    var nombre by rememberSaveable { mutableStateOf(Flujo.NADA.name) }
    val flujo = Flujo.entries.firstOrNull { it.name == nombre } ?: Flujo.NADA
    fun ve(f: Flujo) { nombre = f.name }
    // Mientras se enseña el final del asistente, la tele ya está guardada pero la pantalla aún no debe cambiar
    var retenida by remember { mutableStateOf(false) }
    val guardado = rememberSaveableStateHolder()
    val conecta: suspend (String, String) -> Unit = { ip, clave -> retenida = true; try { teles.conectaPorClave(ip, clave) } catch (e: Exception) { retenida = false; throw e } }
    val ip = actual?.ip
    val vuelve = if (actual != null) { { ve(Flujo.NADA) } } else null

    when {
        flujo == Flujo.EMPAREJAR -> Gestion(buscador, teles, alInstalar = { ve(Flujo.ASISTENTE) }, alVolver = vuelve, alListo = { ve(Flujo.NADA) })
        flujo == Flujo.SOLO_MOVIL && ip != null ->
            Asistente(instalador, conecta, alEmparejar = { ve(Flujo.EMPAREJAR) }, alTerminar = { retenida = false; ve(Flujo.NADA) }, objetivo = Objetivo.SOLO_MOVIL, ip = ip, alSalir = { ve(Flujo.NADA) })
        flujo == Flujo.INSTALAR_BAZAR && ip != null ->
            Asistente(instalador, conecta, alEmparejar = { ve(Flujo.EMPAREJAR) }, alTerminar = { retenida = false; ve(Flujo.NADA) }, objetivo = Objetivo.CON_BAZAR, ip = ip, alSalir = { ve(Flujo.NADA) })
        flujo == Flujo.ASISTENTE || actual == null || retenida ->
            Asistente(instalador, conecta, alEmparejar = { ve(Flujo.EMPAREJAR) }, alTerminar = { retenida = false; ve(Flujo.NADA) }, alSalir = vuelve)
        else -> guardado.SaveableStateProvider("marco") {
            val t = tienda
            if (t != null) Marco(t, teles, { ve(Flujo.ASISTENTE) }, { ve(Flujo.INSTALAR_BAZAR) }, { ve(Flujo.SOLO_MOVIL) }, { ve(Flujo.EMPAREJAR) }, entrante, alConsumir, avisos = avisos, invitacion = invitacion, actualizacion = actualizacion, buscarActualizacion = buscarActualizacion, hayActualizacion = hayActualizacion, destino = destino, alAtendido = alAtendido)
            else Box(Modifier.fillMaxSize().safeDrawingPadding(), Alignment.Center) {
                CircularProgressIndicator()
                Text(stringResource(R.string.mar_cargando), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

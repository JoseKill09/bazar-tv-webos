package tv.bazar.android.marco

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.exp
import kotlinx.coroutines.delay
import tv.bazar.android.R
import tv.bazar.android.asistente.sinAnimaciones
import tv.bazar.android.tema.Aspecto
import tv.bazar.android.tienda.Fase
import tv.bazar.android.tienda.Tarea
import tv.bazar.android.tienda.Tono

/**
 * A dónde debería ir la barra de una tarea. La tele solo da porcentaje al descargar (0 a 60 %); comprobar y, sobre todo, instalar
 * se estiman con una curva que se frena sola, para no prometer lo que no se sabe. [segundos] es el tiempo en la fase actual.
 */
internal fun objetivo(t: Tarea, segundos: Float): Float = when (t.fase) {
    Fase.ESPERA -> 0f
    Fase.DESCARGANDO -> t.pct.coerceIn(0, 100) * .006f
    Fase.COMPROBANDO -> .60f + .05f * (1 - exp(-segundos / 3f))
    Fase.INSTALANDO -> .65f + .30f * (1 - exp(-segundos / 14f))
    Fase.QUITANDO -> .95f * (1 - exp(-segundos / 5f))
    Fase.HECHA -> 1f
    Fase.ERROR, Fase.CANCELADA -> 0f
}

/** Recuerda lo más lejos que llegó cada tarea: una barra que avanza, nunca retrocede ni vaivén, aunque la tele repita o corrija datos. */
internal class ProgresoTareas {
    private class Marca(var max: Float, var fase: Fase, var desde: Long)
    private val marcas = HashMap<Int, Marca>()

    fun valor(t: Tarea, ahoraMs: Long): Float {
        val m = marcas.getOrPut(t.n) { Marca(0f, t.fase, ahoraMs) }
        if (m.fase != t.fase) { m.fase = t.fase; m.desde = ahoraMs }
        m.max = maxOf(m.max, objetivo(t, (ahoraMs - m.desde) / 1000f)).coerceIn(0f, 1f)
        return m.max
    }

    fun olvida(vivas: Collection<Int>) { marcas.keys.retainAll(vivas.toSet()) }
}

@Composable
private fun textoFase(t: Tarea) = stringResource(
    when (t.fase) {
        Fase.ESPERA -> R.string.mar_fase_espera; Fase.DESCARGANDO -> R.string.mar_fase_descargando; Fase.COMPROBANDO -> R.string.mar_fase_comprobando
        Fase.INSTALANDO -> R.string.mar_fase_instalando; Fase.QUITANDO -> R.string.mar_fase_quitando; Fase.HECHA -> if (t.quita) R.string.mar_fase_quitada else R.string.mar_fase_hecha
        Fase.ERROR -> R.string.mar_fase_error; Fase.CANCELADA -> R.string.mar_fase_cancelada
    },
)

/**
 * Lo que la tele está haciendo, sobre la navegación. [fiesta] es la tarea que acaba de terminar bien: se queda un momento al 100 %.
 * Se esconde sola cuando no hay nada.
 */
@Composable
internal fun BarraTarea(tareas: List<Tarea>, fiesta: Tarea?, alCancelar: (Int) -> Unit, modifier: Modifier = Modifier) {
    val enMarcha = tareas.firstOrNull { it.fase != Fase.ESPERA } ?: tareas.firstOrNull()
    val celebra = enMarcha == null && fiesta != null
    val mostrada = enMarcha ?: fiesta
    // Para que al esconderse siga viéndose lo último mientras se encoge
    val retenida = remember { arrayOfNulls<Tarea>(1) }
    if (mostrada != null) retenida[0] = mostrada
    val quieto = sinAnimaciones()
    val modelo = remember { ProgresoTareas() }
    var ahora by remember { mutableLongStateOf(0L) }
    val estima = enMarcha != null && enMarcha.fase in setOf(Fase.COMPROBANDO, Fase.INSTALANDO, Fase.QUITANDO)
    LaunchedEffect(enMarcha?.n, enMarcha?.fase) {
        androidx.compose.runtime.withFrameMillis { ahora = it }
        while (estima) { delay(120); androidx.compose.runtime.withFrameMillis { ahora = it } }
    }
    modelo.olvida(tareas.map { it.n })

    AnimatedVisibility(
        mostrada != null, modifier,
        enter = if (quieto) androidx.compose.animation.EnterTransition.None else expandVertically(tv.bazar.android.tienda.muelleSuave()) + fadeIn(),
        exit = if (quieto) androidx.compose.animation.ExitTransition.None else shrinkVertically(tween(200)) + fadeOut(tween(160)),
    ) {
        val t = retenida[0] ?: return@AnimatedVisibility
        val otras = (tareas.size - 1).coerceAtLeast(0)
        val meta = if (celebra) 1f else modelo.valor(t, ahora)
        key(t.n) {
            val v by animateFloatAsState(meta, tween(if (quieto) 0 else 260, easing = LinearOutSlowInEasing), label = "tarea")
            val fase = textoFase(t)
            val porcentaje = if (t.fase == Fase.DESCARGANDO && t.pct in 1..100) " · ${t.pct} %" else ""
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                        Text(t.titulo, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            fase + porcentaje + if (otras > 0) " · " + pluralStringResource(R.plurals.mar_y_mas, otras, otras) else "",
                            color = if (celebra) Aspecto.paleta.acento else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    when {
                        celebra -> {
                            val k by animateFloatAsState(1f, tv.bazar.android.tienda.muelleSuave(), label = "visto")
                            Icon(Ico.Hecho, null, Modifier.padding(end = 12.dp).size(28.dp).scale(if (quieto) 1f else k), tint = Aspecto.paleta.acento)
                        }
                        t.cancelable -> {
                            val nombre = stringResource(R.string.mar_cancelar_tarea, t.titulo)
                            IconButton({ alCancelar(t.n) }, Modifier.size(48.dp).semantics { contentDescription = nombre }) { Icon(Ico.Cerrar, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        else -> Spacer(Modifier.size(12.dp))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier.fillMaxWidth().padding(end = 12.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Aspecto.paleta.linea).testTag("barra-tarea")
                        .clearAndSetSemantics { progressBarRangeInfo = ProgressBarRangeInfo(v.coerceIn(0f, 1f), 0f..1f); stateDescription = fase },
                ) { Box(Modifier.fillMaxWidth(v.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(Tono.FUERTE.fondo)) }
            }
        }
    }
}

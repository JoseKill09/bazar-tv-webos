package tv.bazar.android.marco

import android.content.res.Resources
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.channels.Channel
import tv.bazar.android.R
import tv.bazar.android.tema.Aspecto
import tv.bazar.android.tienda.Fase
import tv.bazar.android.tienda.Tarea

/** Un aviso con su aspecto; [abrir] es la app que se abre con la acción, si la hay. */
internal class Aviso(override val message: String, val mal: Boolean, val abrir: String? = null, val accion: String? = null) : SnackbarVisuals {
    override val actionLabel get() = accion
    override val withDismissAction get() = false
    override val duration get() = if (accion != null || mal) SnackbarDuration.Long else SnackbarDuration.Short
}

/** La cola de avisos: salen de uno en uno, nunca se pisan. */
internal class ColaAvisos { val canal = Channel<Aviso>(Channel.UNLIMITED); fun di(a: Aviso) { canal.trySend(a) } }

/** Lo que se dice de una tarea que acaba; null si no hace falta decir nada. */
internal fun avisoDe(t: Tarea, r: Resources): Aviso? = when (t.fase) {
    Fase.HECHA -> if (t.quita) Aviso(r.getString(R.string.mar_aviso_quitada, t.titulo), false) else Aviso(r.getString(R.string.mar_aviso_lista, t.titulo), false, t.id, r.getString(R.string.mar_abrir))
    Fase.ERROR -> Aviso(if (t.error.isBlank()) r.getString(R.string.mar_aviso_fallo, t.titulo) else r.getString(R.string.mar_aviso_fallo_con, t.titulo, t.error), true)
    Fase.CANCELADA -> Aviso(r.getString(R.string.mar_aviso_cancelada, t.titulo), false)
    else -> null
}

@Composable
internal fun AvisosHost(cola: ColaAvisos, abre: suspend (String) -> Unit, modifier: Modifier = Modifier) {
    val estado = androidx.compose.runtime.remember { SnackbarHostState() }
    LaunchedEffect(cola) {
        for (a in cola.canal) {
            val r = estado.showSnackbar(a)
            if (r == SnackbarResult.ActionPerformed && a.abrir != null) abre(a.abrir)
        }
    }
    SnackbarHost(estado, modifier.padding(horizontal = 12.dp, vertical = 8.dp)) { datos ->
        val a = datos.visuals as? Aviso
        val mal = a?.mal == true
        Snackbar(
            Modifier.semantics { liveRegion = if (mal) LiveRegionMode.Assertive else LiveRegionMode.Polite },
            action = datos.visuals.actionLabel?.let { texto -> { androidx.compose.material3.TextButton({ datos.performAction() }, Modifier.padding(0.dp)) { androidx.compose.material3.Text(texto, color = Aspecto.paleta.acento, style = MaterialTheme.typography.labelLarge) } } },
            shape = RoundedCornerShape(16.dp), containerColor = if (mal) Aspecto.paleta.peligroSuave else MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = Aspecto.paleta.texto,
        ) { androidx.compose.material3.Text(datos.visuals.message, style = MaterialTheme.typography.bodyLarge) }
    }
}

package tv.bazar.android.asistente

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import tv.bazar.android.R
import tv.bazar.android.tele.Instalador

/**
 * Desde «¿Tienes ya Bazar TV en la tele?» hasta tener la tele conectada. [alEmparejar] pasa a emparejar con la Bazar TV de la tele (QR o PIN);
 * [conecta] es lo que hace «Solo el móvil», y [alTerminar] se llama cuando ha salido bien. Con [objetivo] distinto de ELEGIR y la [ip] de una tele
 * ya conocida, empieza directamente en la clave. [alSalir] existe si hay algo a lo que volver (la tienda).
 */
@Composable
fun Asistente(
    instalador: Instalador, conecta: suspend (ip: String, clave: String) -> Unit, alEmparejar: () -> Unit, alTerminar: () -> Unit,
    objetivo: Objetivo = Objetivo.ELEGIR, ip: String? = null, alSalir: (() -> Unit)? = null,
) {
    val actividad = LocalContext.current.actividad()
    val m = remember(actividad) {
        val memoria = actividad.applicationContext.getSharedPreferences(Modelo.MEMORIA, Context.MODE_PRIVATE)
        ViewModelProvider(actividad, viewModelFactory { initializer { Modelo(instalador, memoria) } })[Modelo::class.java]
    }
    m.conecta = conecta
    // Antes de pintar: si no, un instante se vería el primer paso
    remember(objetivo, ip) { m.prepara(objetivo, ip) }
    val empareja = { m.termina(); alEmparejar() }
    val sal = { m.termina(); alSalir?.invoke(); Unit }
    LaunchedEffect(m.sale) { if (m.sale) sal() }
    val hecho = { m.termina(); alTerminar() }
    val puedeVolver = m.puedeVolver || alSalir != null
    val quieto = sinAnimaciones()
    val vista = m.vista

    BackHandler(puedeVolver) { if (m.puedeVolver) m.atras() else sal() }
    // Solo se busca con la app a la vista: en segundo plano gastaría batería y podría avanzar sin que nadie lo viera
    LaunchedEffect(m.buscando) { if (m.buscando) actividad.repeatOnLifecycle(Lifecycle.State.STARTED) { if (m.buscando) m.busca() } }
    if (vista == Vista.Normal(Paso.INSTALANDO)) PantallaEncendida()

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Cabecera(vista.paso, puedeVolver) { if (m.puedeVolver) m.atras() else sal() }
        AnimatedContent(vista, Modifier.weight(1f), label = "paso", transitionSpec = {
            // Adelante entra por la derecha y atrás por la izquierda, como quien pasa páginas
            val lado = if (targetState.paso >= initialState.paso) 1 else -1
            if (quieto) ContentTransform(fadeIn(tween(0)), fadeOut(tween(0)))
            else (slideInHorizontally(muelle()) { it / 4 * lado } + fadeIn(tween(220, 70))) togetherWith (slideOutHorizontally(muelle()) { -it / 4 * lado } + fadeOut(tween(110)))
        }) { v ->
            val nombre = stringResource(R.string.as_paso_de, v.paso.ordinal + 1, Paso.entries.size)
            Box(Modifier.fillMaxSize().semantics { paneTitle = nombre }) {
                when (v) {
                    is Vista.Normal -> when (v.paso) {
                        Paso.TIENES_BAZAR -> PantallaBazar(m, empareja)
                        Paso.TIENES_MODO -> PantallaModo(m)
                        Paso.CUENTA -> PantallaCuenta(m)
                        Paso.TIENDA -> PantallaTienda(m)
                        Paso.ACTIVAR -> PantallaActivar(m)
                        Paso.VOLVER -> PantallaVolver(m)
                        Paso.KEY_SERVER -> PantallaKeyServer(m)
                        Paso.CLAVE -> PantallaClave(m)
                        Paso.ELEGIR -> PantallaElegir(m)
                        Paso.INSTALANDO -> PantallaInstalando(m)
                        Paso.LISTO -> if (m.soloListo) PantallaListoMovil(hecho) else PantallaListo(m.nota, empareja)
                    }
                    Vista.NoAparece -> PantallaNoAparece(m)
                    Vista.Varias -> PantallaVarias(m)
                    Vista.AMano -> PantallaIp(m)
                    is Vista.Error -> PantallaFallo(m, v.fallo, v.detalle)
                    is Vista.ErrorTienda -> PantallaFalloTienda(m, v)
                }
            }
        }
    }

    if (m.pideParar) AlertDialog(
        onDismissRequest = m::sigueInstalando, containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = { Text(stringResource(R.string.as_parar_titulo)) }, text = { Text(stringResource(R.string.as_parar_texto)) },
        confirmButton = { TextButton(m::sigueInstalando) { Text(stringResource(R.string.as_parar_seguir)) } },
        dismissButton = { TextButton(m::para) { Text(stringResource(R.string.as_parar_si), color = MaterialTheme.colorScheme.error) } },
    )
}

@Composable
private fun PantallaEncendida() {
    val vista = LocalView.current
    DisposableEffect(vista) { vista.keepScreenOn = true; onDispose { vista.keepScreenOn = false } }
}

private tailrec fun Context.actividad(): ComponentActivity = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.actividad()
    else -> error("El asistente necesita una actividad")
}

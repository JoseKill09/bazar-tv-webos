package tv.bazar.android.catalogo

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import tv.bazar.android.R
import tv.bazar.android.tema.LocalPaleta
import tv.bazar.android.tienda.muelleSuave
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.input.pointer.positionChange
import tv.bazar.android.tienda.cargadorDe

/**
 * Las capturas a pantalla completa: se pasan deslizando, se amplían pellizcando y con doble toque, y se cierran arrastrando hacia arriba o hacia abajo.
 * Al arrastrar, la imagen sigue al dedo, se hace algo más pequeña y el fondo se vuelve transparente: detrás se ve la ficha, que sigue dibujada y en su sitio.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Visor(urls: List<String>, inicial: Int, alCerrar: () -> Unit) = Dialog(alCerrar, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    val pager = rememberPagerState(inicial.coerceIn(0, urls.lastIndex)) { urls.size }; var ampliada by remember { mutableStateOf(false) }
    val c = LocalContext.current; val alcance = rememberCoroutineScope(); val p = LocalPaleta.current
    val animar = remember { android.provider.Settings.Global.getFloat(c.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f }
    // Sin el oscurecido del sistema: el fondo lo pintamos nosotros para poder irlo aclarando
    (LocalView.current.parent as? DialogWindowProvider)?.window?.let { w -> SideEffect { w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND); w.setDimAmount(0f) } }
    var dy by remember { mutableFloatStateOf(0f) }; var alto by remember { mutableFloatStateOf(1f) }; var viaje by remember { mutableStateOf<Job?>(null) }
    val avance = (abs(dy) / (alto * .35f)).coerceIn(0f, 1f)
    fun hasta(destino: Float, fin: () -> Unit = {}) { viaje?.cancel(); viaje = alcance.launch { if (animar) animate(dy, destino, animationSpec = if (destino == 0f) muelleSuave() else tween(180)) { v, _ -> dy = v } else dy = destino; fin() } }
    Box(Modifier.fillMaxSize().onSizeChanged { alto = it.height.toFloat().coerceAtLeast(1f) }.background(Color.Black.copy(alpha = (1f - avance * 1.15f).coerceIn(0f, 1f) * .96f)).cierraArrastrando(!ampliada, { viaje?.cancel() }, { dy += it }, { v ->
        // Pasa el umbral o va rápido (hacia donde vaya): se cierra; si no, vuelve con muelle
        val fuera = abs(dy) > alto * .18f || abs(v) > 1400f
        if (fuera) { val sentido = if (abs(v) > 1400f) sign(v) else sign(dy); hasta(sentido * alto) { alCerrar() } } else hasta(0f)
    })) {
        Box(Modifier.fillMaxSize().graphicsLayer { translationY = dy; val k = 1f - .14f * avance; scaleX = k; scaleY = k }) {
            HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !ampliada, key = { it }) { n -> Pagina(urls[n], urls.size, n, n == pager.currentPage) { ampliada = it } }
        }
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp).graphicsLayer { alpha = (1f - avance * 2.2f).coerceIn(0f, 1f) }, Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("${pager.currentPage + 1} / ${urls.size}", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.labelLarge, color = Color.White)
            BotonIcono(Glifo.CERRAR, stringResource(R.string.cat_cerrar), fondo = Color(0x99000000), tinta = Color.White, diametro = 40, al = alCerrar)
        }
    }
}

/**
 * Un dedo que baja o sube, sin zoom, es de este gesto; uno que va de lado es del pager y con dos dedos o ya ampliada, del zoom.
 * [alSoltar] recibe la velocidad vertical en píxeles por segundo.
 */
private fun Modifier.cierraArrastrando(activo: Boolean, alEmpezar: () -> Unit, alMover: (Float) -> Unit, alSoltar: (Float) -> Unit): Modifier = if (!activo) this else pointerInput(Unit) {
    awaitEachGesture {
        val abajo = awaitFirstDown(requireUnconsumed = false); val v = VelocityTracker(); v.addPosition(abajo.uptimeMillis, abajo.position)
        var total = Offset.Zero; var nuestro = false; var ajeno = false
        do {
            val e = awaitPointerEvent()
            if (e.changes.count { it.pressed } > 1 || e.changes.any { it.isConsumed && !nuestro }) ajeno = true
            val d = e.changes.firstOrNull() ?: break
            if (!ajeno) {
                v.addPosition(d.uptimeMillis, d.position); val paso = d.position - d.previousPosition; total += paso
                if (!nuestro && abs(total.y) > viewConfiguration.touchSlop) { if (abs(total.y) > abs(total.x) * 1.4f) { nuestro = true; alEmpezar() } else ajeno = true }
                if (nuestro) { alMover(paso.y); d.consume() }
            }
        } while (e.changes.any { it.pressed })
        if (nuestro) alSoltar(v.calculateVelocity().y)
    }
}

@Composable
private fun Pagina(url: String, total: Int, n: Int, actual: Boolean, alAmpliar: (Boolean) -> Unit) {
    var escala by remember { mutableFloatStateOf(1f) }; var desp by remember { mutableStateOf(Offset.Zero) }
    val c = LocalContext.current; val descripcion = stringResource(R.string.cat_captura_n, n + 1, total)
    LaunchedEffect(escala, actual) { if (actual) alAmpliar(escala > 1.01f) }
    LaunchedEffect(actual) { if (!actual) { escala = 1f; desp = Offset.Zero } }
    Box(
        Modifier.fillMaxSize().clipToBounds()
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { if (escala > 1.01f) { escala = 1f; desp = Offset.Zero } else escala = 2.5f }) }
            .pointerInput(Unit) {
                // Solo se queda con el gesto si hay dos dedos o ya está ampliada: con uno y sin ampliar, el dedo es del pager
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val e = awaitPointerEvent()
                        if (e.changes.count { it.pressed } > 1 || escala > 1.01f) {
                            val nueva = (escala * e.calculateZoom()).coerceIn(1f, 5f); val p = e.calculatePan()
                            val mx = size.width * (nueva - 1) / 2; val my = size.height * (nueva - 1) / 2
                            desp = if (nueva > 1.01f) Offset((desp.x + p.x).coerceIn(-mx, mx), (desp.y + p.y).coerceIn(-my, my)) else Offset.Zero
                            escala = nueva
                            e.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (e.changes.any { it.pressed })
                }
            }
            .semantics { contentDescription = descripcion },
        Alignment.Center,
    ) {
        AsyncImage(ImageRequest.Builder(c).data(url).size(Size(2048, 2048)).build(), null, cargadorDe(c), Modifier.fillMaxSize().graphicsLayer { scaleX = escala; scaleY = escala; translationX = desp.x; translationY = desp.y }, contentScale = ContentScale.Fit)
    }
}

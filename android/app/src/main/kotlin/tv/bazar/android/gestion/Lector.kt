package tv.bazar.android.gestion

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeView
import com.journeyapps.barcodescanner.CameraPreview
import com.journeyapps.barcodescanner.DefaultDecoderFactory
import kotlinx.coroutines.delay
import tv.bazar.android.R
import tv.bazar.android.tema.Aspecto

private tailrec fun Context.actividad(): Activity? = when (this) { is Activity -> this; is ContextWrapper -> baseContext.actividad(); else -> null }

/** Cámara dentro de la propia app, en vertical. Un QR que no vale se explica sin salir del lector. */
@Composable
internal fun Lector(alLeer: (Lectura.Buena) -> Unit, alPin: () -> Unit, alCerrar: () -> Unit, alFallar: () -> Unit) {
    val contexto = LocalContext.current
    val actividad: Activity? = remember(contexto) { contexto.actividad() }
    var mala by remember { mutableStateOf<Lectura?>(null) }
    var hecho by remember { mutableStateOf(false) }
    val lee by rememberUpdatedState(alLeer)
    val falla by rememberUpdatedState(alFallar)
    val camara = remember {
        BarcodeView(contexto).apply {
            decoderFactory = DefaultDecoderFactory(listOf(BarcodeFormat.QR_CODE))
            addStateListener(object : CameraPreview.StateListener {
                override fun previewSized() {}
                override fun previewStarted() {}
                override fun previewStopped() {}
                override fun cameraClosed() {}
                override fun cameraError(e: Exception) { if (!hecho) { hecho = true; falla() } }
            })
            decodeContinuous { r ->
                if (!hecho) when (val l = leeQr(r.text.orEmpty())) { is Lectura.Buena -> { hecho = true; lee(l) } else -> mala = l }
            }
        }
    }
    // El aviso se quita solo para no tapar el recuadro con letra grande; si se sigue apuntando al mismo código, vuelve
    LaunchedEffect(mala) { if (mala != null) { delay(6000); mala = null } }
    DisposableEffect(actividad) {
        val antes = actividad?.requestedOrientation
        actividad?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        onDispose { if (antes != null) actividad.requestedOrientation = antes }
    }
    val ciclo = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(ciclo) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) camara.resume() else if (e == Lifecycle.Event.ON_PAUSE) camara.pause() }
        ciclo.addObserver(o) // si ya está en marcha, avisa al momento con ON_RESUME
        onDispose { ciclo.removeObserver(o); camara.pause() }
    }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AndroidView({ camara }, Modifier.fillMaxSize())
        VisorQr(mala, alPin, alCerrar)
    }
}

/** Lo que se dibuja sobre la cámara. El recuadro coincide con la zona en la que BarcodeView busca (el 80 % del ancho, centrado). */
@Composable
internal fun VisorQr(mala: Lectura?, alPin: () -> Unit, alCerrar: () -> Unit) {
    val verde = MaterialTheme.colorScheme.primary
    val sombra = Aspecto.paleta.fondo.copy(alpha = .72f)
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val lado = minOf(size.width, size.height) * .8f
            val r = Rect(Offset((size.width - lado) / 2, (size.height - lado) / 2), Size(lado, lado))
            val curva = 28.dp.toPx()
            val marco = Path().apply { addRoundRect(RoundRect(r, CornerRadius(curva))) }
            drawPath(Path().apply { fillType = PathFillType.EvenOdd; addRect(Rect(Offset.Zero, size)); addPath(marco) }, sombra)
            esquinas(r, curva, lado * .2f, verde, 5.dp.toPx())
        }
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            IconButton(alCerrar, Modifier.padding(8.dp).size(48.dp).background(sombra, CircleShape)) { Icon(Iconos.Cerrar, stringResource(R.string.g_cerrar), tint = MaterialTheme.colorScheme.onSurface) }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(sombra).windowInsetsPadding(WindowInsets.safeDrawing).heightIn(max = 300.dp)
                .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val texto = when (mala) { null -> R.string.g_apunta; Lectura.Fuera -> R.string.g_qr_fuera; else -> R.string.g_qr_ajeno }
            Text(
                stringResource(texto), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium,
                color = if (mala == null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
            )
            TextButton(alPin, Modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(16.dp)) { Text(stringResource(R.string.g_pin), textAlign = TextAlign.Center) }
        }
    }
}

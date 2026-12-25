package tv.bazar.android.asistente

import android.provider.Settings
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import tv.bazar.android.R
import tv.bazar.android.tema.Aspecto

/** «Quitar animaciones» de los ajustes de accesibilidad (o la escala a cero de las opciones de desarrollo). */
@Composable
fun sinAnimaciones(): Boolean {
    val contexto = LocalContext.current
    return remember(contexto) { Settings.Global.getFloat(contexto.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}

/** Medida que crece con la letra del sistema, para alinear marcas con la primera línea de un texto. */
@Composable
fun TextUnit.enDp() = with(LocalDensity.current) { toDp() }

fun <T> muelle(): FiniteAnimationSpec<T> = spring(dampingRatio = .82f, stiffness = Spring.StiffnessMediumLow)

/** Encoge la letra lo justo para que la palabra más larga no se parta: con la letra al 200 % «desarrollador» no cabe. */
@Composable
fun TextoEntero(texto: String, estilo: TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified, alinea: TextAlign = TextAlign.Start) = BoxWithConstraints(modifier) {
    val letras = rememberTextMeasurer(); val ancho = constraints.maxWidth
    val medido = remember(texto, estilo, ancho, LocalDensity.current.fontScale) {
        // Se baja poco a poco porque desde Android 14 la letra grande no crece en proporción
        generateSequence(estilo) { it.copy(fontSize = it.fontSize * .95f, lineHeight = it.lineHeight * .95f) }.take(24)
            .run { firstOrNull { e -> texto.split(' ', '\n').all { letras.measure(it, e, softWrap = false).size.width <= ancho } } ?: last() }
    }
    Text(texto, style = medido, color = color, textAlign = alinea)
}

@Composable
fun BotonFuerte(texto: String, activo: Boolean = true, alPulsar: () -> Unit) =
    Button(alPulsar, Modifier.fillMaxWidth().heightIn(min = 58.dp), activo, colors = ButtonDefaults.buttonColors(disabledContainerColor = Aspecto.paleta.bloque, disabledContentColor = Aspecto.paleta.suave), contentPadding = RellenoBoton) { TextoEntero(texto, MaterialTheme.typography.labelLarge, alinea = TextAlign.Center) }

@Composable
fun BotonSuave(texto: String, alPulsar: () -> Unit) =
    FilledTonalButton(alPulsar, Modifier.fillMaxWidth().heightIn(min = 58.dp), colors = ButtonDefaults.filledTonalButtonColors(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer), contentPadding = RellenoBoton) { TextoEntero(texto, MaterialTheme.typography.labelLarge, alinea = TextAlign.Center) }

@Composable
fun BotonTexto(texto: String, modifier: Modifier = Modifier.fillMaxWidth(), alPulsar: () -> Unit) =
    TextButton(alPulsar, modifier.heightIn(min = 48.dp)) { TextoEntero(texto, MaterialTheme.typography.labelLarge, alinea = TextAlign.Center) }

private val RellenoBoton = PaddingValues(horizontal = 20.dp, vertical = 12.dp)

/** Atrás y el camino recorrido: un trazo por paso. */
@Composable
fun Cabecera(paso: Paso, puedeVolver: Boolean, alVolver: () -> Unit) {
    val total = Paso.entries.size; val n = paso.ordinal + 1
    val lleno by animateFloatAsState(n.toFloat(), muelle(), label = "camino")
    val dicho = stringResource(R.string.as_paso_de, n, total)
    val atras = stringResource(R.string.as_atras)
    Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 4.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        if (puedeVolver) IconButton(alVolver, Modifier.size(48.dp).semantics { contentDescription = atras }) {
            Canvas(Modifier.size(24.dp)) {
                val u = size.width / 24
                for (y in listOf(5.5f, 18.5f)) drawLine(Aspecto.paleta.texto, Offset(4.5f * u, 12 * u), Offset(11 * u, y * u), 2.4f * u, StrokeCap.Round)
                drawLine(Aspecto.paleta.texto, Offset(4.5f * u, 12 * u), Offset(20 * u, 12 * u), 2.4f * u, StrokeCap.Round)
            }
        } else Spacer(Modifier.width(16.dp))
        Spacer(Modifier.width(4.dp))
        Canvas(Modifier.weight(1f).height(8.dp).semantics { contentDescription = dicho }) {
            val hueco = 5.dp.toPx(); val w = (size.width - hueco * (total - 1)) / total; val r = CornerRadius(size.height / 2)
            for (i in 0 until total) {
                val x = i * (w + hueco); val parte = (lleno - i).coerceIn(0f, 1f)
                drawRoundRect(Aspecto.paleta.linea, Offset(x, 0f), Size(w, size.height), r)
                if (parte > 0) drawRoundRect(Aspecto.paleta.acento, Offset(x, 0f), Size((w * parte).coerceAtLeast(size.height), size.height), r)
            }
        }
    }
}

/** Difumina el borde de abajo mientras quede algo por ver. */
private fun Modifier.hayMas(rollo: ScrollState) = drawWithContent {
    drawContent()
    // Cuanto menos falta, más flojo: un botón que ya se ve casi entero no debe parecer apagado
    val k = ((rollo.maxValue - rollo.value) / 110.dp.toPx()).coerceIn(0f, 1f)
    if (rollo.canScrollForward) { val h = 40.dp.toPx() * k; drawRect(Brush.verticalGradient(listOf(Aspecto.paleta.fondo.copy(alpha = 0f), Aspecto.paleta.fondo.copy(alpha = k)), size.height - h, size.height), Offset(0f, size.height - h), Size(size.width, h)) }
}

/**
 * La misma composición en todos los pasos: dibujo grande, frase y botones abajo. Si no cabe (letra grande, teclado abierto),
 * se desplaza entera; en horizontal, el dibujo queda fijo a un lado. Con [apretada], si falta alto se quita el texto y encoge
 * el dibujo para que el botón siga a la vista.
 */
@Composable
fun Pagina(titulo: String, texto: String?, dibujo: @Composable (Modifier) -> Unit, medio: (@Composable ColumnScope.() -> Unit)? = null, apretada: Boolean = false, acciones: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val alto = maxHeight; val total = maxWidth; val poco = apretada && alto < 560.dp
        val grande = LocalDensity.current.fontScale >= 1.5f
        val altoDibujo = if (poco) minOf(alto - 312.dp, alto * .42f) else alto * if (grande) .32f else .42f
        val frase: @Composable ColumnScope.() -> Unit = {
            // En un móvil alto sobra sitio: que lo aproveche la frase
            TextoEntero(titulo, if (alto >= 660.dp) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium, Modifier.fillMaxWidth().semantics { heading() })
            if (texto != null && !poco) { Spacer(Modifier.height(8.dp)); Text(texto, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (medio != null) { Spacer(Modifier.height(18.dp)); medio() }
        }
        if (maxWidth > maxHeight * 1.2f && maxWidth >= 520.dp) Row(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            Box(Modifier.weight(1f).height(alto), Alignment.Center) { dibujo(Modifier.fillMaxWidth().height(minOf(alto - 12.dp, total * .5f * ALTO / ANCHO))) }
            Spacer(Modifier.width(24.dp))
            val rollo = rememberScrollState()
            Column(Modifier.weight(1f).hayMas(rollo).verticalScroll(rollo).heightIn(min = alto).padding(vertical = 8.dp), Arrangement.SpaceBetween) {
                Column(content = frase)
                Column(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(10.dp), content = acciones)
            }
        } else Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
            val ancho = minOf(total, 560.dp)
            val rollo = rememberScrollState()
            Column(Modifier.widthIn(max = 560.dp).hayMas(rollo).verticalScroll(rollo).heightIn(min = alto), Arrangement.SpaceBetween) {
                Spacer(Modifier.height(4.dp))
                Column {
                    dibujo(Modifier.fillMaxWidth().padding(horizontal = 6.dp).height(minOf((ancho - 12.dp) * ALTO / ANCHO, altoDibujo).coerceAtLeast(112.dp)))
                    Spacer(Modifier.height(20.dp))
                    Column(Modifier.padding(horizontal = 20.dp), content = frase)
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 20.dp, bottom = 16.dp), Arrangement.spacedBy(10.dp), content = acciones)
            }
        }
    }
}

package tv.bazar.android.asistente

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import tv.bazar.android.R
import tv.bazar.android.tele.Fallo
import tv.bazar.android.tele.Fase
import tv.bazar.android.tema.Aspecto
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import tv.bazar.android.tema.PaletaOled
import androidx.compose.ui.unit.dp
import tv.bazar.android.tema.Exo

// Esquemas de lo que se ve en la tele. Se dibujan en un lienzo de 320 × 206 que se estira a lo que haya.
// Regla: lo que hay que pulsar va en verde y todo lo demás en grises azulados.
const val ANCHO = 320f
const val ALTO = 206f
private val Marco = Color(0xFF1D2738)
private val Ficha = Color(0xFF243044)
private val Tenue = Color(0xFF3A4A63)

/** Vuelta sin fin de 0 a 1; se queda en 0 si el sistema pide quitar animaciones, así que 0 debe entenderse solo. */
@Composable
private fun ciclo(ms: Int): State<Float> {
    if (sinAnimaciones()) return remember { mutableFloatStateOf(0f) }
    return rememberInfiniteTransition(label = "ciclo").animateFloat(0f, 1f, infiniteRepeatable(tween(ms, easing = LinearEasing), RepeatMode.Restart), label = "vuelta")
}

private class Pluma(val d: DrawScope, val letras: TextMeasurer, val icono: ImageBitmap)

@Composable
private fun Lienzo(descripcion: String, modifier: Modifier, dibuja: Pluma.() -> Unit) {
    val letras = rememberTextMeasurer(cacheSize = 24)
    val icono = ImageBitmap.imageResource(R.mipmap.icono)
    Canvas(modifier.then(if (Aspecto.paleta.oscura) Modifier else Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp)).background(PaletaOled.fondo)).semantics { contentDescription = descripcion; role = Role.Image }) {
        val e = minOf(size.width / ANCHO, size.height / ALTO)
        // Una luz muy suave detrás para despegar la tele del fondo
        drawCircle(Brush.radialGradient(listOf(PaletaOled.acento.copy(alpha = .10f), Color.Transparent), center, 190 * e), 190 * e, center)
        withTransform({ translate((size.width - ANCHO * e) / 2, (size.height - ALTO * e) / 2); scale(e, e, Offset.Zero) }) { Pluma(this, letras, icono).dibuja() }
    }
}

// ---------- Trazos ----------
private fun Pluma.caja(x: Float, y: Float, w: Float, h: Float, r: Float, color: Color, borde: Float = 0f) =
    d.drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(r), style = if (borde > 0) Stroke(borde) else androidx.compose.ui.graphics.drawscope.Fill)

/** Texto a tamaño fijo del dibujo (no crece con la letra del sistema: la descripción lo cuenta entero). */
private fun Pluma.texto(t: String, x: Float, y: Float, tam: Float, color: Color = PaletaOled.texto, peso: Int = 650, ancho: Float = 0f, centrado: Boolean = false) {
    var s = tam
    fun mide(k: Float) = letras.measure(t, TextStyle(color = color, fontFamily = Exo, fontSize = k.sp, lineHeight = (k * 1.15f).sp, fontWeight = FontWeight(peso), textAlign = if (centrado) TextAlign.Center else TextAlign.Start), overflow = TextOverflow.Visible, softWrap = '\n' in t, constraints = Constraints(), density = Density(1f))
    var m = mide(s)
    if (ancho > 0 && m.size.width > ancho) { s *= ancho / m.size.width; m = mide(s) }
    d.drawText(m, topLeft = Offset(if (centrado) x - m.size.width / 2f else x, y - m.size.height / 2f))
}

/** El borde verde de «aquí»: fijo, más una onda que sale hacia fuera. */
private fun Pluma.aqui(x: Float, y: Float, w: Float, h: Float, r: Float, t: Float, color: Color = PaletaOled.acento) {
    val onda = 3f + 9f * t
    caja(x - onda, y - onda, w + 2 * onda, h + 2 * onda, r + onda, color.copy(alpha = .45f * (1 - t)), 2f)
    caja(x, y, w, h, r, color, 2.5f)
}

private fun Pluma.interruptor(x: Float, y: Float, on: Float, vivo: Boolean = true) {
    val verde = if (vivo) PaletaOled.acento else Color(0xFF2B7A4C)
    caja(x, y, 38f, 22f, 11f, lerp(Tenue, verde, on))
    d.drawCircle(lerp(PaletaOled.suave, PaletaOled.sobreAcento, on), 8f, Offset(x + 11 + 16 * on, y + 11))
}

private fun Pluma.visto(cx: Float, cy: Float, r: Float, k: Float = 1f) {
    d.drawCircle(PaletaOled.acento, r * k, Offset(cx, cy))
    val p = Path().apply { moveTo(cx - r * .42f * k, cy + r * .04f * k); lineTo(cx - r * .1f * k, cy + r * .36f * k); lineTo(cx + r * .46f * k, cy - r * .32f * k) }
    d.drawPath(p, PaletaOled.sobreAcento, style = Stroke(r * .2f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
}

private fun Pluma.aspa(cx: Float, cy: Float, r: Float) {
    d.drawCircle(PaletaOled.fondo, r + 4, Offset(cx, cy)); d.drawCircle(PaletaOled.peligro, r, Offset(cx, cy))
    val a = r * .36f
    d.drawLine(Color(0xFF3B0A0A), Offset(cx - a, cy - a), Offset(cx + a, cy + a), r * .2f, StrokeCap.Round)
    d.drawLine(Color(0xFF3B0A0A), Offset(cx + a, cy - a), Offset(cx - a, cy + a), r * .2f, StrokeCap.Round)
}

private fun Pluma.bolsa(x: Float, y: Float, lado: Float) = d.clipPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(x, y, x + lado, y + lado, CornerRadius(lado * .21f))) }) { drawImage(icono, dstOffset = IntOffset(x.toInt(), y.toInt()), dstSize = IntSize(lado.toInt(), lado.toInt()), filterQuality = androidx.compose.ui.graphics.FilterQuality.High) }

// ---------- Aparatos ----------
/** Una tele con patas. [pantalla] dibuja con el 0,0 en la esquina de la pantalla y recibe su tamaño. */
private fun Pluma.tele(x: Float, y: Float, w: Float, h: Float, borde: Color = Tenue, pantalla: Pluma.(Float, Float) -> Unit) {
    val m = 5f
    val pata = Path().apply { moveTo(x + w * .24f, y + h); lineTo(x + w * .18f, y + h + 13); moveTo(x + w * .76f, y + h); lineTo(x + w * .82f, y + h + 13) }
    d.drawPath(pata, Tenue, style = Stroke(5f, cap = StrokeCap.Round))
    caja(x, y, w, h, 11f, Marco)
    caja(x + m, y + m, w - 2 * m, h - 2 * m, 7f, Color(0xFF0A101B))
    d.drawRoundRect(Brush.linearGradient(listOf(Color(0xFF162236), Color(0xFF0A101B)), Offset(x, y), Offset(x + w * .7f, y + h)), Offset(x + m, y + m), Size(w - 2 * m, h - 2 * m), CornerRadius(7f))
    d.clipRect(x + m, y + m, x + w - m, y + h - m) { translate(x + m, y + m) { Pluma(this, letras, icono).pantalla(w - 2 * m, h - 2 * m) } }
    caja(x, y, w, h, 11f, borde, if (borde == Tenue) 1.5f else 3f)
}
private fun Pluma.teleGrande(borde: Color = Tenue, pantalla: Pluma.(Float, Float) -> Unit) = tele(8f, 8f, 304f, 176f, borde, pantalla)

private fun Pluma.movil(x: Float, y: Float, w: Float, h: Float, pantalla: Pluma.(Float, Float) -> Unit) {
    caja(x, y, w, h, 11f, Marco); caja(x, y, w, h, 11f, Tenue, 1.5f); caja(x + 4, y + 4, w - 8, h - 8, 8f, Color(0xFF0E1624))
    caja(x + w / 2 - 6, y + 8, 12f, 3f, 1.5f, Tenue)
    d.translate(x + 4, y + 4) { Pluma(this, letras, icono).pantalla(w - 8, h - 8) }
}

/** Un mando de los de rueda, con el botón central marcado. */
private fun Pluma.mando(t: Float) {
    d.rotate(-14f, Offset(278f, 150f)) {
        caja(258f, 98f, 40f, 106f, 20f, PaletaOled.fondo, 8f); caja(258f, 98f, 40f, 106f, 20f, Color(0xFF2A374C)); caja(258f, 98f, 40f, 106f, 20f, Color(0xFF50627E), 1.5f)
        drawCircle(PaletaOled.peligro.copy(alpha = .75f), 3.5f, Offset(278f, 110f))
        drawCircle(Color(0xFF182130), 15f, Offset(278f, 134f))
        drawCircle(PaletaOled.acento.copy(alpha = .5f * (1 - t)), 8f + 10 * t, Offset(278f, 134f)); drawCircle(PaletaOled.acento, 7.5f, Offset(278f, 134f))
        for (f in 0..2) for (c in 0..1) drawCircle(Color(0xFF50627E), 3.2f, Offset(271f + 14 * c, 160f + 12 * f))
    }
}

private fun Pluma.nube(cx: Float, cy: Float, color: Color) {
    val p = Path().apply {
        addOval(Rect(Offset(cx - 15, cy + 2), 11f)); addOval(Rect(Offset(cx - 2, cy - 6), 15f)); addOval(Rect(Offset(cx + 15, cy + 1), 12f))
        addRoundRect(androidx.compose.ui.geometry.RoundRect(cx - 26, cy + 1, cx + 27, cy + 13, CornerRadius(6f)))
    }
    d.drawPath(p, color)
}

private fun Pluma.ondas(cx: Float, cy: Float, r: Float, color: Color, t: Float = 0f) {
    d.drawCircle(color, r * .1f, Offset(cx, cy))
    for (i in 1..3) {
        val a = if (t == 0f) 1f else .35f + .65f * (1 - ((t * 3 - i + 3) % 3) / 3)
        d.drawArc(color.copy(alpha = color.alpha * a), 225f, 90f, false, Offset(cx - r * i / 3, cy - r * i / 3), Size(2 * r * i / 3, 2 * r * i / 3), style = Stroke(r * .11f, cap = StrokeCap.Round))
    }
}

// ---------- Escenas de la tele ----------
private enum class App { BAZAR, MODO }

/** El inicio de la tele, sin copiar el de verdad: una imagen grande y una fila de aplicaciones. */
private fun Pluma.inicio(app: App, w: Float, h: Float, t: Float) {
    d.drawRoundRect(Brush.linearGradient(listOf(Color(0xFF22314A), Color(0xFF131C2B)), Offset(12f, 12f), Offset(w - 12, 70f)), Offset(12f, 12f), Size(w - 24, 52f), CornerRadius(8f))
    caja(24f, 26f, 74f, 7f, 3.5f, Tenue); caja(24f, 40f, 48f, 6f, 3f, Tenue.copy(alpha = .6f))
    val y = 88f; val lado = 44f
    for (i in 0..5) if (i != 2 && i != 3) {
        val x = if (i < 2) 12f + i * 52 else 190f + (i - 4) * 52
        caja(x, y, lado, lado, 10f, Ficha)
        val c = Offset(x + 22, y + 22)
        when (i) { 0 -> d.drawCircle(Tenue, 10f, c); 1 -> caja(x + 12, y + 14, 20f, 16f, 4f, Tenue); 4 -> { caja(x + 12, y + 13, 20f, 5f, 2.5f, Tenue); caja(x + 12, y + 24, 13f, 5f, 2.5f, Tenue) }; else -> d.drawCircle(Tenue, 9f, c, style = Stroke(4f)) }
    }
    val x = 118f; val g = 62f; val yy = y - 9
    if (app == App.BAZAR) bolsa(x, yy, g) else { caja(x, yy, g, g, 13f, PaletaOled.acentoSuave); texto("Developer\nMode", x + g / 2, yy + g / 2, 12f, PaletaOled.acento, 700, centrado = true) }
    aqui(x, yy, g, g, 13f, t)
}

private enum class Fila { MODO, KEY, CLAVE, NINGUNA }

/** La app Developer Mode. Filas grandes con los nombres tal cual salen; el resto se omite a propósito. */
private fun Pluma.modo(w: Float, modo: Float, key: Float, fila: Fila, t: Float, clave: String? = null, mal: Boolean = false) {
    texto("Developer Mode", 18f, 17f, 14f, PaletaOled.suave, 650)
    val alto = 35f
    fun renglon(y: Float, nombre: String, on: Float, viva: Boolean) {
        caja(12f, y, w - 24, alto, 10f, if (viva) PaletaOled.acentoSuave else Ficha.copy(alpha = .55f))
        texto(nombre, 26f, y + alto / 2, 17f, if (viva) PaletaOled.texto else PaletaOled.suave)
        interruptor(w - 62, y + 6.5f, on, viva)
        if (viva) aqui(12f, y, w - 24, alto, 10f, t)
    }
    renglon(31f, "Dev Mode Status", modo, fila == Fila.MODO)
    if (fila != Fila.MODO) renglon(72f, "Key Server", key, fila == Fila.KEY)
    if (clave != null) {
        val viva = fila == Fila.CLAVE; val c = if (mal) PaletaOled.peligro else PaletaOled.acento
        // En la tele va en un renglón con este mismo nombre: es lo que hay que buscar
        caja(12f, 114f, w - 24, 38f, 10f, if (mal) Color(0xFF3A1A20) else PaletaOled.acentoSuave); texto("Passphrase", 22f, 133f, 17f, PaletaOled.texto)
        for (i in 0 until LARGO_CLAVE) {
            val x = w - 176 + i * 26f
            caja(x, 119f, 23f, 28f, 6f, PaletaOled.fondo.copy(alpha = .6f))
            val letra = clave.getOrNull(i)
            if (letra == null) d.drawCircle(c, 3.5f, Offset(x + 11.5f, 133f)) else texto(letra.toString(), x + 11.5f, 133f, 18f, PaletaOled.texto, 700, centrado = true)
        }
        if (viva) aqui(12f, 114f, w - 24, 38f, 10f, t, c)
    }
}

// ---------- Un dibujo por paso ----------
@Composable
fun DibujoBazar(modifier: Modifier) { val t by ciclo(1800); Lienzo(stringResource(R.string.as_bazar_dibujo), modifier) { teleGrande { w, h -> inicio(App.BAZAR, w, h, t) } } }

@Composable
fun DibujoTienesModo(modifier: Modifier) { val t by ciclo(1800); Lienzo(stringResource(R.string.as_modo_dibujo), modifier) { teleGrande { w, _ -> d.translate(0f, 38f) { Pluma(this, letras, icono).modo(w, 1f, 0f, Fila.MODO, t) } } } }

@Composable
fun DibujoCuenta(modifier: Modifier) {
    val t by ciclo(2600)
    Lienzo(stringResource(R.string.as_cuenta_dibujo), modifier) {
        // El mismo par correo y contraseña, en los dos aparatos
        fun Pluma.datos(x: Float, y: Float, w: Float) {
            caja(x, y, w, 24f, 7f, PaletaOled.acentoSuave); caja(x, y, w, 24f, 7f, PaletaOled.acento, 1.5f); texto("@", x + 13, y + 11, 14f, PaletaOled.acento, 700, centrado = true); caja(x + 26, y + 9.5f, w - 36, 5f, 2.5f, PaletaOled.acento.copy(alpha = .55f))
            caja(x, y + 31, w, 24f, 7f, PaletaOled.acentoSuave); caja(x, y + 31, w, 24f, 7f, PaletaOled.acento, 1.5f)
            for (i in 0..5) d.drawCircle(PaletaOled.acento, 2.6f, Offset(x + 13 + i * 9, y + 43))
        }
        val curva = Path().apply { moveTo(98f, 96f); cubicTo(112f, 96f, 112f, 88f, 128f, 88f) }
        tele(126f, 30f, 186f, 116f) { w, _ -> datos(28f, 28f, w - 56) }
        movil(10f, 8f, 88f, 182f) { w, _ ->
            d.drawCircle(Ficha, 15f, Offset(w / 2, 36f)); d.drawCircle(PaletaOled.suave, 5.5f, Offset(w / 2, 32f)); d.drawArc(PaletaOled.suave, 180f, 180f, true, Offset(w / 2 - 9, 39f), Size(18f, 14f))
            datos(6f, 64f, w - 12); caja(6f, 134f, w - 12, 24f, 12f, PaletaOled.acento); caja(w / 2 - 15, 143.5f, 30f, 5f, 2.5f, PaletaOled.sobreAcento)
        }
        d.drawPath(curva, PaletaOled.acento, style = Stroke(2.5f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1f, 7f), -t * 24)))
    }
}

@Composable
fun DibujoTienda(modifier: Modifier) {
    val t by ciclo(1800)
    Lienzo(stringResource(R.string.as_tienda_dibujo), modifier) {
        teleGrande { w, _ ->
            texto("LG Content Store", 16f, 20f, 13f, PaletaOled.suave)
            caja(14f, 36f, w - 28, 30f, 15f, Ficha); d.drawCircle(PaletaOled.suave, 5.5f, Offset(32f, 49.5f), style = Stroke(2.4f)); d.drawLine(PaletaOled.suave, Offset(36f, 54f), Offset(40f, 58f), 2.4f, StrokeCap.Round)
            texto("Developer Mode", 50f, 50.5f, 16f)
            caja(14f, 80f, 68f, 68f, 14f, PaletaOled.acentoSuave); texto("Developer\nMode", 48f, 113f, 12f, PaletaOled.acento, 700, centrado = true)
            texto("Developer Mode", 96f, 92f, 15f)
            // Botón de instalar: una flecha hacia una bandeja, sin inventar el texto de la tienda
            caja(96f, 112f, 92f, 34f, 17f, PaletaOled.acento); val c = 142f
            d.drawLine(PaletaOled.sobreAcento, Offset(c, 120f), Offset(c, 131f), 3f, StrokeCap.Round); d.drawLine(PaletaOled.sobreAcento, Offset(c - 5, 127f), Offset(c, 132f), 3f, StrokeCap.Round); d.drawLine(PaletaOled.sobreAcento, Offset(c + 5, 127f), Offset(c, 132f), 3f, StrokeCap.Round)
            d.drawLine(PaletaOled.sobreAcento, Offset(c - 9, 138f), Offset(c + 9, 138f), 3f, StrokeCap.Round)
            aqui(96f, 112f, 92f, 34f, 17f, t)
        }
        mando(t)
    }
}

/** Encendido casi toda la vuelta, un parpadeo apagado y otra vez encendido: se entiende también parado. */
private fun encendido(t: Float) = when { t < .55f -> 1f; t < .62f -> 1 - (t - .55f) / .07f; t < .85f -> 0f; t < .92f -> (t - .85f) / .07f; else -> 1f }

@Composable
fun DibujoActivar(modifier: Modifier) {
    val t by ciclo(3400)
    Lienzo(stringResource(R.string.as_activar_dibujo), modifier) { teleGrande { w, _ -> d.translate(0f, 1f) { Pluma(this, letras, icono).modo(w, encendido(t), 0f, Fila.MODO, (t * 2) % 1) } }; mando((t * 2) % 1) }
}

@Composable
fun DibujoVolver(modifier: Modifier) { val t by ciclo(1800); Lienzo(stringResource(R.string.as_volver_dibujo), modifier) { teleGrande { w, h -> inicio(App.MODO, w, h, t) }; mando(t) } }

@Composable
fun DibujoKeyServer(encontrada: Boolean, modifier: Modifier) {
    val t by ciclo(3400)
    val k by animateFloatAsState(if (encontrada) 1f else 0f, muelle(), label = "encontrada")
    Lienzo(stringResource(R.string.as_key_dibujo), modifier) {
        teleGrande(if (encontrada) PaletaOled.acento else Tenue) { w, _ -> modo(w, 1f, if (encontrada) 1f else encendido(t), Fila.KEY, if (encontrada) 1f else (t * 2) % 1) }
        if (k > .02f) { d.drawCircle(PaletaOled.fondo, 31f * k, Offset(160f, 164f)); visto(160f, 164f, 26f, k) }
    }
}

@Composable
fun DibujoClave(clave: String, modifier: Modifier) { val t by ciclo(1800); Lienzo(stringResource(R.string.as_clave_dibujo), modifier) { teleGrande { w, _ -> modo(w, 1f, 1f, Fila.CLAVE, t, clave) } } }

@Composable
fun DibujoNoAparece(modifier: Modifier) {
    val t by ciclo(2400)
    Lienzo(stringResource(R.string.as_key_no_dibujo), modifier) {
        movil(22f, 70f, 62f, 122f) { w, h -> ondas(w / 2, h / 2 + 12, 20f, PaletaOled.acento) }
        tele(132f, 76f, 180f, 104f) { w, h -> ondas(w / 2, h / 2 + 16, 30f, PaletaOled.acento) }
        ondas(150f, 60f, 44f, PaletaOled.suave, t)
        d.drawLine(Tenue, Offset(92f, 130f), Offset(124f, 130f), 3f, StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(1f, 8f)))
    }
}

@Composable
fun DibujoVarias(modifier: Modifier) {
    val t by ciclo(1800)
    Lienzo(stringResource(R.string.as_varias_dibujo), modifier) {
        tele(4f, 36f, 128f, 78f) { w, h -> texto("?", w / 2, h / 2, 34f, Tenue, 700, centrado = true) }; tele(188f, 36f, 128f, 78f) { w, h -> texto("?", w / 2, h / 2, 34f, Tenue, 700, centrado = true) }
        caja(66f, 72f, 188f, 116f, 16f, PaletaOled.fondo)
        tele(72f, 76f, 176f, 104f) { w, h -> ondas(w / 2, h / 2 + 17, 34f, PaletaOled.acento) }; aqui(72f, 76f, 176f, 104f, 11f, t)
    }
}

@Composable
fun DibujoElegir(modifier: Modifier) {
    val t by ciclo(2400)
    Lienzo(stringResource(R.string.mar_elegir_dibujo), modifier) {
        movil(22f, 52f, 78f, 142f) { w, h -> bolsa(w / 2 - 22, h / 2 - 22, 44f) }
        tele(150f, 70f, 162f, 96f) { w, h -> ondas(w / 2, h / 2 + 14, 26f, PaletaOled.suave) }
        d.drawLine(PaletaOled.acento, Offset(110f, 122f), Offset(142f, 122f), 3f, StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(1f, 8f), -t * 27))
    }
}

@Composable
fun DibujoIp(modifier: Modifier) {
    val t by ciclo(1800)
    Lienzo(stringResource(R.string.as_ip_dibujo), modifier) {
        teleGrande { w, _ ->
            ondas(36f, 38f, 20f, PaletaOled.suave); caja(64f, 24f, 92f, 8f, 4f, Tenue)
            for (y in listOf(58f, 128f)) { caja(18f, y + 4, 70f, 7f, 3.5f, Tenue); caja(w - 98, y + 4, 80f, 7f, 3.5f, Tenue.copy(alpha = .6f)) }
            caja(12f, 80f, w - 24, 38f, 10f, PaletaOled.acentoSuave); texto("IP", 26f, 99f, 17f, PaletaOled.acento, 700); texto("192.168.1.50", w - 82, 99f, 17f, centrado = true); aqui(12f, 80f, w - 24, 38f, 10f, t)
        }
    }
}

/** De internet al móvil y del móvil a la tele. [fase] ilumina el tramo; [fallo] marca dónde se ha roto. */
@Composable
private fun DibujoViaje(descripcion: String, fase: Fase?, parte: Float?, completa: Boolean, fallo: Fallo?, modifier: Modifier) {
    val t by ciclo(1500)
    val lleno by animateFloatAsState(if (completa) 1f else parte ?: 0f, muelle(), label = "lleno")
    Lienzo(descripcion, modifier) {
        val bajada = Path().apply { moveTo(57f, 56f); lineTo(57f, 78f) }
        val salto = Path().apply { moveTo(92f, 136f); cubicTo(104f, 120f, 116f, 120f, 128f, 132f) }
        fun tramo(p: Path, activo: Boolean, hecho: Boolean) {
            val c = when { fallo != null -> Tenue; activo || hecho -> PaletaOled.acento; else -> Tenue }
            d.drawPath(p, c.copy(alpha = if (hecho && !activo) .6f else 1f), style = Stroke(4f, cap = StrokeCap.Round, pathEffect = if (hecho && !activo) null else PathEffect.dashPathEffect(floatArrayOf(.5f, 8f), if (activo) -t * 17 else 0f)))
        }
        val i = if (completa) 9 else fase?.ordinal ?: 0
        nube(57f, 32f, if (fallo == Fallo.SIN_INTERNET || fallo == Fallo.SERVIDOR) Tenue else if (fallo == null && i == Fase.DESCARGAR.ordinal) PaletaOled.acento else PaletaOled.suave)
        tramo(bajada, fallo == null && i == 1, i > 1)
        tramo(salto, fallo == null && (i == 0 || i == 2), i > 2)
        movil(24f, 84f, 66f, 112f) { w, h -> if (fallo == null && i >= 1 || fallo == Fallo.HUELLA || fallo == Fallo.ENVIO) bolsa(w / 2 - 19, h / 2 - 17, 38f) else ondas(w / 2, h / 2 + 11, 19f, PaletaOled.suave) }
        tele(132f, 60f, 180f, 116f, if (completa) PaletaOled.acento else Tenue) { w, h ->
            when {
                fallo == Fallo.CLAVE_INCORRECTA -> for (n in 0..5) { val x = w / 2 - 74 + n * 25; caja(x, h / 2 - 13, 21f, 26f, 5f, Color(0xFF3A1A20)); d.drawCircle(PaletaOled.peligro, 3.2f, Offset(x + 10.5f, h / 2)) }
                fallo == Fallo.SIN_RESPUESTA -> caja(0f, 0f, w, h, 7f, Color(0xFF070B12))
                fallo == Fallo.RECHAZADA || fallo == Fallo.TELE_ANTIGUA || fallo == Fallo.SIN_VERSION -> bolsa(w / 2 - 25, h / 2 - 25, 50f)
                fallo != null -> ondas(w / 2, h / 2 + 15, 28f, Tenue)
                i >= 3 -> {
                    val c = Offset(w / 2, h / 2); val r = 43f
                    d.drawCircle(Ficha, r, c, style = Stroke(6f))
                    if (parte == null && !completa) d.drawArc(PaletaOled.acento, t * 360 - 90, 100f, false, c - Offset(r, r), Size(2 * r, 2 * r), style = Stroke(6f, cap = StrokeCap.Round))
                    else d.drawArc(PaletaOled.acento, -90f, 360 * lleno, false, c - Offset(r, r), Size(2 * r, 2 * r), style = Stroke(6f, cap = StrokeCap.Round))
                    bolsa(c.x - 24, c.y - 24, 48f)
                }
                else -> { caja(w / 2 - 25, h / 2 - 25, 50f, 50f, 12f, PaletaOled.suave.copy(alpha = .35f), 2f) }
            }
        }
        when (fallo) {
            null -> Unit
            Fallo.SIN_INTERNET, Fallo.SERVIDOR -> aspa(57f, 66f, 12f)
            Fallo.HUELLA -> aspa(82f, 112f, 13f)
            Fallo.ENVIO -> aspa(111f, 125f, 13f)
            Fallo.SIN_RESPUESTA -> aspa(222f, 118f, 20f)
            Fallo.RECHAZADA, Fallo.TELE_ANTIGUA, Fallo.SIN_VERSION -> aspa(250f, 94f, 14f)
            Fallo.CLAVE_INCORRECTA -> aspa(300f, 68f, 14f)
        }
        if (completa) visto(300f, 68f, 14f)
    }
}
@Composable
fun DibujoInstalando(fase: Fase?, parte: Float?, completa: Boolean, modifier: Modifier) = DibujoViaje(stringResource(R.string.as_inst_dibujo), fase, parte, completa, null, modifier)
@Composable
fun DibujoFallo(fallo: Fallo, modifier: Modifier) = DibujoViaje(stringResource(R.string.as_fallo_dibujo), null, null, false, fallo, modifier)

@Composable
fun DibujoListo(modifier: Modifier) {
    val t by ciclo(1800)
    val ajustes = stringResource(R.string.as_listo_ajustes); val tuTele = stringResource(R.string.as_listo_tu_tele); val activo = stringResource(R.string.as_listo_activo)
    Lienzo(stringResource(R.string.as_listo_dibujo), modifier) {
        teleGrande(PaletaOled.acento) { w, _ ->
            bolsa(14f, 9f, 26f); texto("Bazar TV", 47f, 22f, 15f)
            // Tres escalones: cada uno sale del anterior
            fun codo(x: Float, y: Float) { val p = Path().apply { moveTo(x, y); lineTo(x, y + 21); lineTo(x + 10, y + 21) }; d.drawPath(p, Tenue, style = Stroke(2.5f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)) }
            caja(14f, 44f, 116f, 28f, 8f, Ficha); texto(ajustes, 26f, 58f, 15f, ancho = 96f)
            codo(26f, 76f); caja(40f, 81f, 116f, 28f, 8f, Ficha); texto(tuTele, 52f, 95f, 15f, ancho = 96f)
            codo(52f, 113f); caja(66f, 118f, w - 78, 36f, 10f, PaletaOled.acentoSuave); texto(activo, 78f, 136f, 16f, ancho = w - 146); interruptor(w - 58, 125f, 1f); aqui(66f, 118f, w - 78, 36f, 10f, t * .6f)
        }
    }
}

/** Radar pequeño de «buscando». */
@Composable
fun Radar(color: Color, modifier: Modifier) {
    val t by ciclo(1600)
    Canvas(modifier) {
        drawCircle(color, size.minDimension * .12f)
        for (i in 0..1) { val f = (t + i * .5f + .35f) % 1; drawCircle(color.copy(alpha = 1 - f), size.minDimension * (.12f + .38f * f), style = Stroke(size.minDimension * .06f)) }
    }
}

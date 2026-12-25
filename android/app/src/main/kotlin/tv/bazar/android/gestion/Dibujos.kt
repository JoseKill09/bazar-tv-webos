package tv.bazar.android.gestion

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import tv.bazar.android.tema.Aspecto
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import tv.bazar.android.tema.PaletaOled

internal object Iconos {
    /** Trazos de 24 x 24, con el mismo grosor en toda la app. */
    private fun trazo(nombre: String, camino: String) = ImageVector.Builder(nombre, 24.dp, 24.dp, 24f, 24f)
        .addPath(addPathNodes(camino), stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()

    val Tele = trazo("tele", "M5 5h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2zM8 21h8")
    val Mas = trazo("mas", "M12 5v.01M12 12v.01M12 19v.01")
    val Cerrar = trazo("cerrar", "M6 6l12 12M18 6L6 18")
    val Recargar = trazo("recargar", "M20 12a8 8 0 1 1-2.6-5.9M20 3v4.5h-4.5")
    val Bajar = trazo("bajar", "M12 4v11M7.5 10.5L12 15l4.5-4.5M5 20h14")
    val Qr = trazo("qr", "M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h2v2M20 14v2M14 20h2M20 20v-.01")
    val Hecho = trazo("hecho", "M5 12.5l4.5 4.5L19 7.5")
    val Sigue = trazo("sigue", "M9 6l6 6-6 6")
}

internal enum class Escena { CODIGO, BUSCANDO, APAGADA }

/** La tele y el móvil. Es un adorno: lo que cuenta está escrito al lado, así que TalkBack no lo anuncia. */
@Composable
internal fun Dibujo(escena: Escena, modifier: Modifier = Modifier) {
    val verde = MaterialTheme.colorScheme.primary
    val onda = if (escena == Escena.BUSCANDO) {
        val t = rememberInfiniteTransition(label = "ondas")
        t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "onda").value
    } else 0f
    Canvas(modifier.widthIn(max = 420.dp).fillMaxWidth().aspectRatio(1.62f).then(if (Aspecto.paleta.oscura) Modifier else Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp)).background(PaletaOled.fondo))) {
        val u = size.width / 100 // todo se mide en centésimas del ancho
        if (escena != Escena.APAGADA) {
            val c = Offset(46 * u, 28 * u)
            drawCircle(Brush.radialGradient(listOf(verde.copy(alpha = .20f), Color.Transparent), c, 46 * u), 46 * u, c)
        }
        tele(u, escena, verde)
        if (escena == Escena.BUSCANDO) for (i in 0..2) {
            val f = (onda + i / 3f) % 1f
            val r = (6 + 26 * f) * u
            drawArc(verde.copy(alpha = (1 - f) * .9f), 180f, 90f, false, Offset(80 * u - r, 36 * u - r), Size(2 * r, 2 * r), style = Stroke(1.1f * u, cap = StrokeCap.Round))
        }
        movil(u, escena, verde)
    }
}

private fun DrawScope.caja(color: Color, x: Float, y: Float, w: Float, h: Float, r: Float, u: Float) =
    drawRoundRect(color, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(r * u))

private fun DrawScope.tele(u: Float, escena: Escena, verde: Color) {
    // Marco, pantalla y patas
    caja(PaletaOled.linea, 4f, 3f, 80f, 48f, 3.4f, u)
    caja(if (escena == Escena.APAGADA) PaletaOled.fondo else PaletaOled.bloque, 5.4f, 4.4f, 77.2f, 45.2f, 2.4f, u)
    for (x in listOf(20f, 62f)) drawLine(PaletaOled.linea, Offset((x + 2) * u, 51 * u), Offset((if (x < 40) x - 2 else x + 6) * u, 57 * u), 1.6f * u, StrokeCap.Round)
    if (escena == Escena.APAGADA) {
        val c = Offset(43 * u, 27 * u); val r = 7 * u
        drawArc(PaletaOled.suave, -60f, 300f, false, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = Stroke(1.5f * u, cap = StrokeCap.Round))
        drawLine(PaletaOled.suave, Offset(c.x, c.y - 9 * u), Offset(c.x, c.y - 2 * u), 1.5f * u, StrokeCap.Round)
        return
    }
    // Ajustes → Teléfono: el interruptor encendido y el botón «Mostrar código»
    caja(verde, 11f, 11f, 4.6f, 4.6f, 1.2f, u); caja(PaletaOled.suave, 18f, 12f, 17f, 2.4f, 1.2f, u)
    caja(PaletaOled.linea, 11f, 20f, 27f, 8f, 2f, u); caja(PaletaOled.suave, 13.5f, 22.9f, 11f, 2.2f, 1.1f, u)
    caja(verde, 28.5f, 21.9f, 7.4f, 4.2f, 2.1f, u); drawCircle(PaletaOled.sobreAcento, 1.5f * u, Offset(33.8f * u, 24 * u))
    caja(verde, 11f, 31f, 27f, 8f, 2f, u); caja(PaletaOled.sobreAcento, 16f, 33.9f, 17f, 2.2f, 1.1f, u)
    if (escena == Escena.CODIGO) qr(44f, 11f, 28f, u) else { caja(PaletaOled.linea, 44f, 11f, 28f, 13f, 2f, u); caja(PaletaOled.linea, 44f, 26f, 28f, 13f, 2f, u) }
}

// Un dibujo que recuerda a un QR; no contiene ningún dato
private val PUNTOS = listOf("0000000101010000000", "0000000011010000000", "0000000100110000000", "0000000110010000000", "0000000010100000000", "0000000101100000000", "0000000010010000000", "0000000110100000000", "1011010110101101011", "0110101001011010110", "1101011010110010101", "0000000110010110010", "0000000101101011101", "0000000011010110100", "0000000110110100110", "0000000010011011001", "0000000101010110110", "0000000110101001011", "0000000011011010101")

private fun DrawScope.qr(x: Float, y: Float, lado: Float, u: Float) {
    caja(PaletaOled.texto, x, y, lado, lado, 2f, u)
    val m = 2.4f; val p = (lado - 2 * m) / PUNTOS.size
    PUNTOS.forEachIndexed { f, fila -> fila.forEachIndexed { c, v -> if (v == '1') caja(PaletaOled.fondo, x + m + c * p, y + m + f * p, p * 1.04f, p * 1.04f, 0f, u) } }
    for ((c, f) in listOf(0 to 0, 12 to 0, 0 to 12)) {
        val a = x + m + c * p; val b = y + m + f * p
        caja(PaletaOled.fondo, a, b, 7 * p, 7 * p, 1f, u); caja(PaletaOled.texto, a + p, b + p, 5 * p, 5 * p, .7f, u); caja(PaletaOled.fondo, a + 2 * p, b + 2 * p, 3 * p, 3 * p, .4f, u)
    }
}

private fun DrawScope.movil(u: Float, escena: Escena, verde: Color) {
    caja(PaletaOled.fondo, 71f, 20f, 26f, 41f, 5f, u) // separa el móvil de la tele
    caja(PaletaOled.suave, 72.4f, 21.4f, 23.2f, 38.6f, 4f, u)
    caja(PaletaOled.fondo, 73.6f, 22.6f, 20.8f, 36.2f, 3f, u)
    val r = Rect(Offset(77.5f * u, 33 * u), Size(13 * u, 13 * u))
    when (escena) {
        Escena.CODIGO -> { esquinas(r, 2.4f * u, 2.2f * u, verde, 1.2f * u); drawLine(verde, Offset(76 * u, 39.5f * u), Offset(92 * u, 39.5f * u), .9f * u, StrokeCap.Round) }
        Escena.BUSCANDO -> { drawCircle(verde, 3.2f * u, r.center); drawCircle(verde.copy(alpha = .35f), 6 * u, r.center, style = Stroke(1.1f * u)) }
        Escena.APAGADA -> for (i in 0..2) drawCircle(PaletaOled.suave, 1.2f * u, Offset((80 + 4 * i) * u, 39.5f * u))
    }
    caja(PaletaOled.linea, 80.5f, 55.6f, 7f, 1f, .5f, u)
}

/** Las cuatro esquinas de un visor. [largo] es el tramo recto que sigue a la curva. */
internal fun DrawScope.esquinas(r: Rect, curva: Float, largo: Float, color: Color, grosor: Float) {
    val d = Size(2 * curva, 2 * curva); val t = Stroke(grosor, cap = StrokeCap.Round)
    for (izq in listOf(true, false)) for (arriba in listOf(true, false)) {
        val x = if (izq) r.left else r.right; val y = if (arriba) r.top else r.bottom
        val dx = if (izq) 1 else -1; val dy = if (arriba) 1 else -1
        drawArc(color, if (izq && arriba) 180f else if (arriba) 270f else if (izq) 90f else 0f, 90f, false, Offset(if (izq) x else x - d.width, if (arriba) y else y - d.height), d, style = t)
        drawLine(color, Offset(x + dx * curva, y), Offset(x + dx * (curva + largo), y), grosor, StrokeCap.Round)
        drawLine(color, Offset(x, y + dy * curva), Offset(x, y + dy * (curva + largo)), grosor, StrokeCap.Round)
    }
}

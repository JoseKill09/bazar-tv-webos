package tv.bazar.android.catalogo

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Los pocos dibujos de la pantalla, trazados a mano sobre una cuadrícula de 24: así no hace falta ninguna librería de iconos. */
internal enum class Glifo { BUSCAR, CERRAR, ATRAS, MAS, CHECK, BAJAR, SUBIR, ORDEN, PROHIBIDO, GIRAR, GITHUB, CODIGO, FORK, ENLACE, ABAJO }

@Composable
internal fun Glifo(g: Glifo, tinta: Color, modifier: Modifier = Modifier.size(24.dp)) = Canvas(modifier) {
    val u = size.minDimension / 24f; val trazo = Stroke(2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun linea(vararg p: Float) = drawPath(Path().apply { moveTo(p[0] * u, p[1] * u); for (i in 2 until p.size step 2) lineTo(p[i] * u, p[i + 1] * u) }, tinta, style = trazo)
    when (g) {
        Glifo.BUSCAR -> { drawCircle(tinta, 6.5f * u, Offset(10.5f * u, 10.5f * u), style = trazo); linea(15.5f, 15.5f, 20f, 20f) }
        Glifo.CERRAR -> { linea(6f, 6f, 18f, 18f); linea(18f, 6f, 6f, 18f) }
        Glifo.ATRAS -> { linea(19f, 12f, 5f, 12f); linea(11f, 6f, 5f, 12f, 11f, 18f) }
        Glifo.MAS -> for (y in listOf(5f, 12f, 19f)) drawCircle(tinta, 2f * u, Offset(12f * u, y * u))
        Glifo.CHECK -> linea(5f, 12.5f, 10f, 17.5f, 19f, 7f)
        Glifo.BAJAR -> { linea(12f, 4f, 12f, 15f); linea(7f, 11f, 12f, 16f, 17f, 11f); linea(5f, 20f, 19f, 20f) }
        Glifo.SUBIR -> { linea(12f, 19f, 12f, 6f); linea(6.5f, 11.5f, 12f, 6f, 17.5f, 11.5f) }
        Glifo.ORDEN -> { linea(4f, 7f, 20f, 7f); linea(4f, 12f, 15f, 12f); linea(4f, 17f, 10f, 17f) }
        Glifo.GIRAR -> {
            drawArc(tinta, 40f, 280f, false, Offset(4f * u, 4f * u), androidx.compose.ui.geometry.Size(16f * u, 16f * u), style = trazo)
            linea(17.5f, 2.5f, 17.5f, 7.5f, 12.5f, 7.5f)
        }
        Glifo.CODIGO -> { linea(8f, 7f, 3f, 12f, 8f, 17f); linea(16f, 7f, 21f, 12f, 16f, 17f); linea(13.5f, 5f, 10.5f, 19f) }
        Glifo.FORK -> { drawCircle(tinta, 2.4f * u, Offset(6.5f * u, 5.5f * u), style = trazo); drawCircle(tinta, 2.4f * u, Offset(17.5f * u, 5.5f * u), style = trazo); drawCircle(tinta, 2.4f * u, Offset(12f * u, 19f * u), style = trazo); linea(6.5f, 8f, 6.5f, 11f, 12f, 14f, 12f, 16.6f); linea(17.5f, 8f, 17.5f, 11f, 12f, 14f) }
        Glifo.ENLACE -> { linea(9f, 15f, 15f, 9f); linea(10.5f, 6.5f, 13f, 4f, 20f, 11f, 17.5f, 13.5f); linea(13.5f, 17.5f, 11f, 20f, 4f, 13f, 6.5f, 10.5f) }
        Glifo.ABAJO -> linea(6f, 9.5f, 12f, 15.5f, 18f, 9.5f)
        Glifo.GITHUB -> { val k = size.minDimension / 24f; scale(k, k, Offset.Zero) { drawPath(MARCA_GITHUB, tinta) } }
        Glifo.PROHIBIDO -> { drawCircle(tinta, 8f * u, Offset(12f * u, 12f * u), style = trazo); linea(6.5f, 17.5f, 17.5f, 6.5f) }
    }
}

/** La marca oficial de GitHub (primer/octicons), en una cuadrícula de 24. Las cifras de los arcos van separadas: PathParser no entiende la forma abreviada («0 0016»). */
private val MARCA_GITHUB: Path by lazy { PathParser().parsePathString("M10.226 17.284c-2.965-.36-5.054-2.493-5.054-5.256 0-1.123.404-2.336 1.078-3.144-.292-.741-.247-2.314.09-2.965.898-.112 2.111.36 2.83 1.01.853-.269 1.752-.404 2.853-.404 1.1 0 1.999.135 2.807.382.696-.629 1.932-1.1 2.83-.988.315.606.36 2.179.067 2.942.72.854 1.101 2 1.101 3.167 0 2.763-2.089 4.852-5.098 5.234.763.494 1.28 1.572 1.28 2.807v2.336c0 .674.561 1.056 1.235.786 4.066-1.55 7.255-5.615 7.255-10.646C23.5 6.188 18.334 1 11.978 1 5.62 1 .5 6.188.5 12.545c0 4.986 3.167 9.12 7.435 10.669.606.225 1.19-.18 1.19-.786V20.63a2.9 2.9 0 0 1-1.078.224c-1.483 0-2.359-.808-2.987-2.313-.247-.607-.517-.966-1.034-1.033-.27-.023-.359-.135-.359-.27 0-.27.45-.471.898-.471.652 0 1.213.404 1.797 1.235.45.651.921.943 1.483.943.561 0 .92-.202 1.437-.719.382-.381.674-.718.944-.943z").toPath() }

package tv.bazar.android.marco

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Trazos de 24 x 24 con el mismo grosor que los de la gestión. Propios: no hace falta material-icons-extended. */
internal object Ico {
    private fun trazo(nombre: String, camino: String, grosor: Float = 2f) = ImageVector.Builder(nombre, 24.dp, 24.dp, 24f, 24f)
        .addPath(addPathNodes(camino), stroke = SolidColor(Color.Black), strokeLineWidth = grosor, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()

    val Catalogo = trazo("catalogo", "M3.5 9.5L5 4h14l1.5 5.5zM5 9.5V20h14V9.5M10 20v-5h4v5")
    val Actualizar = trazo("actualizar", "M12 4v11M7.5 10.5L12 15l4.5-4.5M5 20h14")
    val MisApps = trazo("misapps", "M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h6v6h-6z")
    val Mas = trazo("mas", "M5 12v.01M12 12v.01M19 12v.01", 3.4f)
    val Atras = trazo("atras", "M19 12H5M11 6l-6 6 6 6")
    val Repos = trazo("repos", "M4 5h16v5H4zM4 14h16v5H4zM7.5 7.5v.01M7.5 16.5v.01", 2.4f)
    val Ipk = trazo("ipk", "M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8zM14 3v5h5M12 18v-6M9.5 14.5L12 12l2.5 2.5")
    val Info = trazo("info", "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 11v5.5M12 7.5v.01", 2.2f)
    val Cambiar = trazo("cambiar", "M7 7h13M16 3l4 4-4 4M17 17H4M8 13l-4 4 4 4")
    val Papelera = trazo("papelera", "M4 7h16M10 11v6M14 11v6M6 7l1 13h10l1-13M9 7V4h6v3")
    val Movil = trazo("movil", "M8 3h8a1 1 0 0 1 1 1v16a1 1 0 0 1-1 1H8a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1zM11 18h2")
    val Tele = trazo("tele", "M5 5h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2zM8 21h8")
    val Fuera = trazo("fuera", "M14 4h6v6M20 4l-9 9M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5")
    val Aviso = trazo("aviso", "M12 4l9 16H3zM12 10v4M12 17v.01")
    val Campana = trazo("campana", "M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9M10.3 21a1.94 1.94 0 0 0 3.4 0")
    val Historial = trazo("historial", "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 7v5l3 2")
    val Cerrar = trazo("cerrar", "M6 6l12 12M18 6L6 18")
    val Hecho = trazo("hecho", "M5 12.5l4.5 4.5L19 7.5")
    val Aspecto = trazo("aspecto", "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 3v18M12 7.5h3M12 12h4M12 16.5h3")
    val Sigue = trazo("sigue", "M9 6l6 6-6 6")
}

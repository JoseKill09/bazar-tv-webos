package tv.bazar.android.tema

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import tv.bazar.android.R

/**
 * Los colores de la app según el Aspecto elegido. Las pantallas usan SIEMPRE [LocalPaleta] (o MaterialTheme.colorScheme), nunca colores sueltos.
 * [bloques]: el contenido va en tarjetas (claro y oscuro); false en OLED, que es plano.
 */
@Immutable data class Paleta(
    val fondo: Color, val bloque: Color, val realce: Color, val linea: Color, val texto: Color, val suave: Color, val acento: Color, val sobreAcento: Color, val acentoSuave: Color,
    val peligro: Color, val peligroSuave: Color, val aviso: Color, val sobreAviso: Color, val avisoSuave: Color, val oscura: Boolean, val bloques: Boolean,
)
val PaletaOled = Paleta(Color(0xFF05070D), Color(0xFF0F1520), Color(0xFF1A2334), Color(0xFF283346), Color(0xFFEEF2F8), Color(0xFFA5B1C4), Color(0xFF4ADE80), Color(0xFF04210F), Color(0xFF0F3322), Color(0xFFFF8A8A), Color(0xFF33191F), Color(0xFFF6B73C), Color(0xFF2A1A00), Color(0xFF33260F), oscura = true, bloques = false)
val LocalPaleta = staticCompositionLocalOf { PaletaOled }

/** ANTIGUO: sigue la paleta vigente para que lo que aún lo usa se vea bien en claro y oscuro. Se retira en cuanto nadie lo use. */
object Color2 {
    val Fondo get() = Aspecto.paleta.fondo; val Panel get() = Aspecto.paleta.bloque; val Linea get() = Aspecto.paleta.linea; val Texto get() = Aspecto.paleta.texto; val Suave get() = Aspecto.paleta.suave
    val Verde get() = Aspecto.paleta.acento; val VerdeOscuro get() = Aspecto.paleta.acentoSuave; val SobreVerde get() = Aspecto.paleta.sobreAcento; val Rojo get() = Aspecto.paleta.peligro
}

@OptIn(ExperimentalTextApi::class)
private fun exo(peso: Int) = Font(R.font.exo2, FontWeight(peso), variationSettings = FontVariation.Settings(FontVariation.weight(peso)))
val Exo = FontFamily(exo(400), exo(500), exo(650), exo(700))

private fun letra(tam: Int, linea: Int, peso: Int) = TextStyle(fontFamily = Exo, fontSize = tam.sp, lineHeight = linea.sp, fontWeight = FontWeight(peso))
private val Letras = Typography(
    displaySmall = letra(34, 40, 700), headlineMedium = letra(28, 34, 700), headlineSmall = letra(24, 30, 650), titleLarge = letra(20, 26, 650), titleMedium = letra(17, 24, 650),
    bodyLarge = letra(17, 26, 400), bodyMedium = letra(15, 22, 400), bodySmall = letra(13, 18, 400), labelLarge = letra(17, 22, 650), labelMedium = letra(13, 18, 500), labelSmall = letra(12, 16, 500),
)

/** El esquema de Material según la paleta: lo que no llevan las piezas propias (diálogos, interruptores…) sale de aquí. */
fun esquemaDe(p: Paleta): ColorScheme = if (p.oscura) darkColorScheme(primary = p.acento, onPrimary = p.sobreAcento, primaryContainer = p.acentoSuave, onPrimaryContainer = p.acento, secondary = p.acento, onSecondary = p.sobreAcento, secondaryContainer = p.acentoSuave, onSecondaryContainer = p.acento,
        tertiary = p.aviso, onTertiary = p.sobreAviso, background = p.fondo, onBackground = p.texto, surface = p.fondo, onSurface = p.texto, surfaceVariant = p.realce, onSurfaceVariant = p.suave,
        surfaceContainerLowest = p.fondo, surfaceContainerLow = p.bloque, surfaceContainer = p.bloque, surfaceContainerHigh = p.realce, surfaceContainerHighest = p.realce,
        outline = p.linea, outlineVariant = p.linea, error = p.peligro, onError = p.fondo, errorContainer = p.peligroSuave, onErrorContainer = p.peligro,) else lightColorScheme(primary = p.acento, onPrimary = p.sobreAcento, primaryContainer = p.acentoSuave, onPrimaryContainer = p.acento, secondary = p.acento, onSecondary = p.sobreAcento, secondaryContainer = p.acentoSuave, onSecondaryContainer = p.acento,
        tertiary = p.aviso, onTertiary = p.sobreAviso, background = p.fondo, onBackground = p.texto, surface = p.fondo, onSurface = p.texto, surfaceVariant = p.realce, onSurfaceVariant = p.suave,
        surfaceContainerLowest = p.fondo, surfaceContainerLow = p.bloque, surfaceContainer = p.bloque, surfaceContainerHigh = p.realce, surfaceContainerHighest = p.realce,
        outline = p.linea, outlineVariant = p.linea, error = p.peligro, onError = p.fondo, errorContainer = p.peligroSuave, onErrorContainer = p.peligro,)

@Composable
fun Tema(contenido: @Composable () -> Unit) {
    val p = Aspecto.paleta
    MaterialTheme(colorScheme = esquemaDe(p), typography = Letras) { CompositionLocalProvider(LocalPaleta provides p, LocalContentColor provides p.texto, content = contenido) }
}

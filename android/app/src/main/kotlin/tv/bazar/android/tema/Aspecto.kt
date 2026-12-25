package tv.bazar.android.tema

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

enum class ModoAspecto { SISTEMA, CLARO, OSCURO }

/** Los colores de acento de la paleta corta; [oscuro] se usa sobre fondos oscuros y [claro] sobre claros. «movil» (Material You) se resuelve aparte. */
enum class Acento(val id: String, val oscuro: Color, val claro: Color) {
    VERDE("verde", Color(0xFF4ADE80), Color(0xFF166534)), AZUL("azul", Color(0xFF7DB4FF), Color(0xFF1D4ED8)), VIOLETA("violeta", Color(0xFFB59CFF), Color(0xFF6D28D9)),
    TURQUESA("turquesa", Color(0xFF3CD6C3), Color(0xFF0F766E)), ROSA("rosa", Color(0xFFF59BC4), Color(0xFFBE185D));
}
const val ACENTO_MOVIL = "movil"

val PaletaClara = Paleta(Color(0xFFEBEFF5), Color(0xFFFFFFFF), Color(0xFFE2E8F1), Color(0xFFC5CEDC), Color(0xFF111827), Color(0xFF475467), Color(0xFF166534), Color(0xFFFFFFFF), Color(0xFFDCF2E3),
    Color(0xFFB42318), Color(0xFFFDE4E1), Color(0xFFF6B73C), Color(0xFF2A1A00), Color(0xFFFFF0CC), oscura = false, bloques = true)
val PaletaOscura = Paleta(Color(0xFF1A1D23), Color(0xFF252932), Color(0xFF313744), Color(0xFF444C5B), Color(0xFFEDF0F5), Color(0xFFB4BCCB), Color(0xFF4ADE80), Color(0xFF04210F), Color(0xFF1E4A33),
    Color(0xFFFF9A9A), Color(0xFF4A2327), Color(0xFFF6B73C), Color(0xFF2A1A00), Color(0xFF33260F), oscura = true, bloques = true)

/** Contraste WCAG entre dos colores opacos. */
fun contraste(a: Color, b: Color): Float { val x = a.luminance(); val y = b.luminance(); return (maxOf(x, y) + .05f) / (minOf(x, y) + .05f) }
private fun Color.luminance(): Float {
    fun c(v: Float) = if (v <= .03928f) v / 12.92f else Math.pow(((v + .055f) / 1.055f).toDouble(), 2.4).toFloat()
    return .2126f * c(red) + .7152f * c(green) + .0722f * c(blue)
}

/** La paleta [base] con el [acento] pedido, empujado hacia el blanco (oscuro) o el negro (claro) hasta que se lea con AA sobre fondo, bloque, realce y su propio tono suave. */
fun paletaConAcento(base: Paleta, acento: Color): Paleta {
    fun suave(a: Color) = lerp(base.bloque, a, if (base.oscura) .24f else .14f)
    val meta = if (base.oscura) Color.White else Color.Black
    var a = acento
    fun sirve(c: Color) = listOf(base.fondo, base.bloque, base.realce, suave(c)).all { contraste(c, it) >= 4.6f }
    var i = 0; while (!sirve(a) && i++ < 40) a = lerp(a, meta, .05f)
    val sobre = if (contraste(Color(0xFF0B0F14), a) >= contraste(Color.White, a)) Color(0xFF0B0F14) else Color.White
    return base.copy(acento = a, sobreAcento = sobre, acentoSuave = suave(a))
}

/**
 * El aspecto elegido, fuera de la composición para poder leerlo antes de pintar el primer cuadro (sin parpadeo al abrir).
 * Peligro y aviso no cambian con el acento. Todo es estado de Compose: al cambiar algo, la app entera se repinta.
 */
object Aspecto {
    var modo by mutableStateOf(ModoAspecto.SISTEMA)
    var oled by mutableStateOf(false)
    var acento by mutableStateOf(Acento.VERDE.id)
    var sistemaOscuro by mutableStateOf(false)
    /** (oscuro, claro) tomados del sistema en Android 12+; null si no hay. */
    var colorMovil by mutableStateOf<Pair<Color, Color>?>(null)

    val oscuro: Boolean get() = when (modo) { ModoAspecto.CLARO -> false; ModoAspecto.OSCURO -> true; ModoAspecto.SISTEMA -> sistemaOscuro }
    val hayColorMovil: Boolean get() = colorMovil != null
    private val calculada = derivedStateOf {
        val base = if (!oscuro) PaletaClara else if (oled) PaletaOled else PaletaOscura
        val delSistema = if (acento == ACENTO_MOVIL) colorMovil?.let { if (base.oscura) it.first else it.second } else null
        val elegido = delSistema ?: (Acento.entries.firstOrNull { it.id == acento } ?: Acento.VERDE).let { if (base.oscura) it.oscuro else it.claro }
        val p = if (elegido == Acento.VERDE.oscuro && base === PaletaOled) base else paletaConAcento(base, elegido)
        p
    }
    val paleta: Paleta get() = calculada.value
    private const val ARCHIVO = "aspecto"
    /** Lee lo guardado y lo del sistema. Es síncrono y barato: se llama en onCreate antes de pintar. */
    fun carga(c: Context) {
        val p = c.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE)
        modo = ModoAspecto.entries.firstOrNull { it.name == p.getString("modo", null) } ?: ModoAspecto.SISTEMA
        oled = p.getBoolean("oled", false); acento = p.getString("acento", null) ?: Acento.VERDE.id
        actualizaSistema(c)
    }
    fun guarda(c: Context) { c.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE).edit().putString("modo", modo.name).putBoolean("oled", oled).putString("acento", acento).apply() }

    /** Lo que cambia por fuera: modo del sistema y colores del móvil. */
    fun actualizaSistema(c: Context) {
        sistemaOscuro = c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        colorMovil = if (Build.VERSION.SDK_INT >= 31) runCatching { Color(c.getColor(android.R.color.system_accent1_200)) to Color(c.getColor(android.R.color.system_accent1_700)) }.getOrNull() else null
    }
}

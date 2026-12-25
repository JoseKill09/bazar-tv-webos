package tv.bazar.android.tienda

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import tv.bazar.android.tema.LocalPaleta

/** Lo que se dice abajo un momento: «En cola en la tele», «Nuvio está lista»… Lo pinta el marco. */
fun interface Avisos { fun di(texto: String, mal: Boolean) }
val LocalAvisos = staticCompositionLocalOf<Avisos> { Avisos { _, _ -> } }

/** El muelle de toda la app: rápido, con un rebote que casi no se nota. */
fun <T> muelleSuave() = spring<T>(dampingRatio = .82f, stiffness = Spring.StiffnessMediumLow)

/** AVISO es el ámbar de «Instalar de todos modos» (root). PELIGRO y AVISO no cambian con el acento. */
enum class Tono { FUERTE, SUAVE, NEUTRO, PELIGRO, TEXTO, AVISO;
    val fondo: Color @Composable get() = LocalPaleta.current.let { when (this) { FUERTE -> it.acento; SUAVE -> it.acentoSuave; NEUTRO -> it.realce; PELIGRO -> it.peligroSuave; TEXTO -> Color.Transparent; AVISO -> it.aviso } }
    val tinta: Color @Composable get() = LocalPaleta.current.let { when (this) { FUERTE -> it.sobreAcento; SUAVE, TEXTO -> it.acento; NEUTRO -> it.texto; PELIGRO -> it.peligro; AVISO -> it.sobreAviso } }
}

/** Todos los botones de la gestión. Se encoge un poco al pulsarlo y vibra lo justo. Llevan un degradado casi invisible y un borde de luz del color de su tono. */
@Composable
fun Boton(texto: String, modifier: Modifier = Modifier, tono: Tono = Tono.NEUTRO, activo: Boolean = true, chico: Boolean = false, al: () -> Unit) {
    val toque = remember { MutableInteractionSource() }; val pulsado by toque.collectIsPressedAsState(); val vista = LocalView.current; val fondo = tono.fondo; val tinta = tono.tinta
    val p = LocalPaleta.current
    val escala by animateFloatAsState(if (pulsado) .96f else 1f, muelleSuave(), label = "pulsado")
    val forma = RoundedCornerShape(if (chico) 14.dp else 18.dp)
    val relleno = if (tono == Tono.TEXTO) null else Brush.verticalGradient(listOf(lerp(fondo, Color.White, if (p.oscura) .09f else .13f), fondo, lerp(fondo, Color.Black, .05f)))
    val borde = when (tono) {
        Tono.TEXTO -> null
        Tono.FUERTE -> Brush.verticalGradient(listOf(Color.White.copy(alpha = if (p.oscura) .42f else .55f), Color.White.copy(alpha = .04f)))
        else -> Brush.verticalGradient(listOf(tinta.copy(alpha = .38f), tinta.copy(alpha = .08f)))
    }
    val m = modifier.graphicsLayer { scaleX = escala; scaleY = escala }.alpha(if (activo) 1f else .5f).clip(forma)
        .let { if (relleno != null) it.background(relleno, forma) else it }
        .let { if (borde != null) it.border(1.dp, borde, forma) else it }
    Row(
        m.clickable(toque, ripple(color = tinta), enabled = activo, role = Role.Button) { vista.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); al() }
            .defaultMinSize(minWidth = 48.dp, minHeight = if (chico) 48.dp else 54.dp).padding(PaddingValues(horizontal = if (chico) 16.dp else 22.dp, vertical = 8.dp)),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) { CompositionLocalProvider(LocalContentColor provides tinta) { ProvideTextStyle(if (chico) MaterialTheme.typography.titleMedium.copy(fontSize = MaterialTheme.typography.bodyMedium.fontSize) else MaterialTheme.typography.labelLarge) { Text(texto, color = tinta, textAlign = TextAlign.Center) } } }
}

/** Fondo de tarjetas y filas. */
@Composable
fun Tarjeta(modifier: Modifier = Modifier, contenido: @Composable () -> Unit) = Box(modifier.clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) { contenido() }

/** Un grupo de cosas que van juntas («Capturas», «Novedades», «Origen»…): tarjeta con su título. En OLED, sin fondo ni borde: solo aire. */
@Composable
fun Bloque(modifier: Modifier = Modifier, titulo: String? = null, contenido: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val p = LocalPaleta.current
    androidx.compose.foundation.layout.Column(
        modifier.fillMaxWidth().then(if (p.bloques) Modifier.clip(RoundedCornerShape(24.dp)).background(p.bloque).padding(16.dp) else Modifier.padding(vertical = 8.dp)), // siempre a todo el ancho, aunque el texto sea corto
        androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
    ) { if (titulo != null) Text(titulo, style = MaterialTheme.typography.titleMedium, color = p.texto); contenido() }
}

/** Cada pantalla de pestaña escucha esto y sube arriba cuando llega su índice (0 Catálogo, 1 Actualizar, 2 Mis apps, 3 Más): es volver a tocar la pestaña abierta. */
val LocalSubir = staticCompositionLocalOf<kotlinx.coroutines.flow.SharedFlow<Int>> { kotlinx.coroutines.flow.MutableSharedFlow() }

/** Campo de texto de toda la app: esquinas como las tarjetas y el mismo tamaño enfocado o no (el borde cambia de color, no de grosor). */
@Composable
fun CampoTexto(valor: String, alCambiar: (String) -> Unit, pista: String, modifier: Modifier = Modifier, alEnviar: (() -> Unit)? = null, error: String? = null,
    teclado: androidx.compose.ui.text.input.KeyboardType = androidx.compose.ui.text.input.KeyboardType.Text, antes: (@Composable () -> Unit)? = null, despues: (@Composable () -> Unit)? = null,
) {
    val p = LocalPaleta.current; val forma = RoundedCornerShape(16.dp)
    val toque = remember { MutableInteractionSource() }; val enfocado by toque.collectIsFocusedAsState()
    val borde = if (error != null) p.peligro else if (enfocado) p.acento else p.linea
    Column(modifier) {
        androidx.compose.foundation.text.BasicTextField(
            valor, alCambiar, Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp).clip(forma).background(if (p.bloques) p.realce else p.bloque).border(2.dp, borde, forma),
            singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = p.texto), cursorBrush = androidx.compose.ui.graphics.SolidColor(p.acento), interactionSource = toque,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = teclado, imeAction = if (alEnviar != null) androidx.compose.ui.text.input.ImeAction.Search else androidx.compose.ui.text.input.ImeAction.Done),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { alEnviar?.invoke() }, onDone = { alEnviar?.invoke() }),
            decorationBox = { campo ->
                Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    if (antes != null) CompositionLocalProvider(LocalContentColor provides p.suave) { antes() }
                    Box(Modifier.weight(1f), Alignment.CenterStart) { if (valor.isEmpty()) Text(pista, color = p.suave, style = MaterialTheme.typography.bodyLarge, maxLines = 1); campo() }
                    if (despues != null) CompositionLocalProvider(LocalContentColor provides p.suave) { despues() }
                }
            },
        )
        if (error != null) Text(error, Modifier.padding(start = 6.dp, top = 4.dp), color = p.peligro, style = MaterialTheme.typography.labelMedium)
    }
}

/** Para las listas: al desplazar con el dedo o tocar fuera, se cierra el teclado y el campo pierde el foco. */
@Composable
fun Modifier.sueltaFoco(): Modifier {
    val foco = androidx.compose.ui.platform.LocalFocusManager.current; val teclado = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val suelta = remember(foco, teclado) { { foco.clearFocus(); teclado?.hide(); Unit } }
    val conexion = remember(suelta) { object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
        override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
            if (source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput && available.y != 0f) suelta(); return androidx.compose.ui.geometry.Offset.Zero
        }
    } }
    return this.nestedScroll(conexion).pointerInput(suelta) { detectTapGestures { suelta() } }
}

package tv.bazar.android.marco

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.bazar.android.R
import tv.bazar.android.tema.Aspecto

internal enum class Pestana(@StringRes val nombre: Int) {
    CATALOGO(R.string.mar_tab_catalogo), ACTUALIZAR(R.string.mar_tab_actualizar), MIS_APPS(R.string.mar_tab_mis_apps), MAS(R.string.mar_tab_mas);
    val icono: ImageVector get() = when (this) { CATALOGO -> Ico.Catalogo; ACTUALIZAR -> Ico.Actualizar; MIS_APPS -> Ico.MisApps; MAS -> Ico.Mas }
}

/** La barra no crece con la letra del sistema más allá de un punto: con el 200 % las cuatro pestañas no cabrían en 320 dp. */
@Composable
private fun LetraAcotada(contenido: @Composable () -> Unit) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, minOf(d.fontScale, 1.3f)), content = contenido)
}

/** Solo el icono, y el nombre únicamente en la pestaña abierta, dentro de una píldora que se abre y se cierra. */
@Composable
internal fun BarraNavegacion(actual: Int, pendientes: Int, quieto: Boolean, alElegir: (Int) -> Unit, modifier: Modifier = Modifier, puntoMas: Boolean = false) = LetraAcotada {
    Row(modifier.fillMaxWidth().background(Aspecto.paleta.bloque).padding(horizontal = 8.dp, vertical = 6.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
        for (p in Pestana.entries) Item(p, p.ordinal == actual, pendientes.takeIf { p == Pestana.ACTUALIZAR } ?: 0, quieto, vertical = false, punto = puntoMas && p == Pestana.MAS) { alElegir(p.ordinal) }
    }
}

/** Para pantallas de 600 dp o más: lo mismo, en un carril a la izquierda y con los nombres siempre visibles. */
@Composable
internal fun CarrilNavegacion(actual: Int, pendientes: Int, quieto: Boolean, alElegir: (Int) -> Unit, modifier: Modifier = Modifier, puntoMas: Boolean = false) = LetraAcotada {
    Column(modifier.fillMaxHeight().width(92.dp).background(Aspecto.paleta.bloque).padding(vertical = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        for (p in Pestana.entries) Item(p, p.ordinal == actual, pendientes.takeIf { p == Pestana.ACTUALIZAR } ?: 0, quieto, vertical = true, punto = puntoMas && p == Pestana.MAS) { alElegir(p.ordinal) }
    }
}

@Composable
private fun Item(p: Pestana, abierta: Boolean, pendientes: Int, quieto: Boolean, vertical: Boolean, punto: Boolean, al: () -> Unit) {
    val nombre = stringResource(p.nombre)
    val dicho = if (pendientes > 0) nombre + ", " + pluralStringResource(R.plurals.mar_pendientes, pendientes, pendientes) else if (punto) nombre + ", " + stringResource(R.string.mar_tab_mas_actualiza) else nombre
    // La píldora es de un color liso desde el primer cuadro: solo se anima su ancho (antes el color subía desde transparente y se veía a medias)
    val fondo = if (abierta) Aspecto.paleta.acentoSuave else androidx.compose.ui.graphics.Color.Transparent
    val tinta by animateColorAsState(if (abierta) Aspecto.paleta.acento else Aspecto.paleta.suave, tween(if (quieto) 0 else 200), label = "tinta")
    val base = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).clip(CircleShape).selectable(abierta, role = Role.Tab, onClick = al, indication = ripple(), interactionSource = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() })
        .semantics { contentDescription = dicho }
    if (vertical) Column(base.padding(vertical = 4.dp, horizontal = 4.dp).fillMaxWidth(), Arrangement.Center, Alignment.CenterHorizontally) {
        Column(Modifier.clearAndSetSemantics { }, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.width(56.dp).height(32.dp).clip(CircleShape).background(fondo), Alignment.Center) { IconoConGlobo(p.icono, pendientes, tinta, punto) }
            Text(nombre, Modifier.padding(top = 2.dp), color = tinta, style = MaterialTheme.typography.labelMedium, maxLines = 1, textAlign = TextAlign.Center)
        }
    } else Row(base.background(fondo).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.Center, Alignment.CenterVertically) {
        Row(Modifier.clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically) {
            IconoConGlobo(p.icono, pendientes, tinta, punto)
            AnimatedVisibility(abierta, enter = if (quieto) androidx.compose.animation.EnterTransition.None else expandHorizontally() + fadeIn(), exit = if (quieto) androidx.compose.animation.ExitTransition.None else shrinkHorizontally() + fadeOut()) {
                Text(nombre, Modifier.padding(start = 8.dp), color = tinta, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun IconoConGlobo(icono: ImageVector, pendientes: Int, tinta: androidx.compose.ui.graphics.Color, punto: Boolean = false) = Box {
    if (punto) Box(Modifier.align(Alignment.TopEnd).offset(4.dp, (-3).dp).size(10.dp).clip(CircleShape).background(Aspecto.paleta.acento))
    Icon(icono, null, Modifier.size(24.dp), tint = tinta)
    if (pendientes > 0) Box(Modifier.align(Alignment.TopEnd).offset(8.dp, (-5).dp).defaultMinSize(minWidth = 16.dp, minHeight = 16.dp).clip(CircleShape).background(Aspecto.paleta.acento).padding(horizontal = 4.dp), Alignment.Center) {
        Text(if (pendientes > 9) "9+" else pendientes.toString(), color = Aspecto.paleta.sobreAcento, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 14.sp, fontFeatureSettings = "tnum"), maxLines = 1)
    }
}

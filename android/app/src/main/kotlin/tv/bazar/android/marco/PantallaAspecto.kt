@file:OptIn(ExperimentalLayoutApi::class)

package tv.bazar.android.marco

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import tv.bazar.android.R
import tv.bazar.android.tema.ACENTO_MOVIL
import tv.bazar.android.tema.Acento
import tv.bazar.android.tema.Aspecto
import tv.bazar.android.tema.LocalPaleta
import tv.bazar.android.tema.ModoAspecto
import tv.bazar.android.tema.PaletaClara
import tv.bazar.android.tema.PaletaOled
import tv.bazar.android.tema.PaletaOscura
import tv.bazar.android.tema.paletaConAcento
import tv.bazar.android.tienda.Bloque
import tv.bazar.android.tienda.Boton
import tv.bazar.android.tienda.Tono

private fun nombreAcento(a: Acento) = when (a) { Acento.VERDE -> R.string.mar_asp_c_verde; Acento.AZUL -> R.string.mar_asp_c_azul; Acento.VIOLETA -> R.string.mar_asp_c_violeta; Acento.TURQUESA -> R.string.mar_asp_c_turquesa; Acento.ROSA -> R.string.mar_asp_c_rosa }

/** «Aspecto»: modo, negro OLED y color. Todo se aplica y se guarda al tocar; no hay botón de aceptar. */
@Composable
internal fun PantallaAspecto(margen: PaddingValues) {
    val contexto = LocalContext.current
    fun cambia(f: () -> Unit) { f(); Aspecto.guarda(contexto) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(margen).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp)) {
        VistaPrevia()
        Bloque(titulo = stringResource(R.string.mar_asp_modo)) {
            Opcion(R.string.mar_asp_sistema, Aspecto.modo == ModoAspecto.SISTEMA) { cambia { Aspecto.modo = ModoAspecto.SISTEMA } }
            Opcion(R.string.mar_asp_claro, Aspecto.modo == ModoAspecto.CLARO) { cambia { Aspecto.modo = ModoAspecto.CLARO } }
            Opcion(R.string.mar_asp_oscuro, Aspecto.modo == ModoAspecto.OSCURO) { cambia { Aspecto.modo = ModoAspecto.OSCURO } }
            Interruptor(R.string.mar_asp_oled, R.string.mar_asp_oled_det, Aspecto.oled) { cambia { Aspecto.oled = it } }
        }
        Bloque(titulo = stringResource(R.string.mar_asp_color)) {
            val base = if (!Aspecto.oscuro) PaletaClara else if (Aspecto.oled) PaletaOled else PaletaOscura
            FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(10.dp)) {
                for (a in Acento.entries) Muestra(stringResource(nombreAcento(a)), paletaConAcento(base, if (base.oscura) a.oscuro else a.claro).acento, Aspecto.acento == a.id) { cambia { Aspecto.acento = a.id } }
                Aspecto.colorMovil?.let { (oscuro, claro) -> Muestra(stringResource(R.string.mar_asp_c_movil), paletaConAcento(base, if (base.oscura) oscuro else claro).acento, Aspecto.acento == ACENTO_MOVIL) { cambia { Aspecto.acento = ACENTO_MOVIL } } }
            }
            val sel = if (Aspecto.acento == ACENTO_MOVIL && Aspecto.hayColorMovil) R.string.mar_asp_c_movil else nombreAcento(Acento.entries.firstOrNull { it.id == Aspecto.acento } ?: Acento.VERDE)
            Text(stringResource(sel), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(if (Aspecto.hayColorMovil) R.string.mar_asp_c_movil_det else R.string.mar_asp_c_movil_no), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Opcion(texto: Int, elegida: Boolean, al: () -> Unit) {
    val p = LocalPaleta.current
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp)).background(if (elegida) p.acentoSuave else Color.Transparent).selectable(elegida, role = Role.RadioButton, onClick = al).padding(horizontal = 12.dp, vertical = 8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(Modifier.size(22.dp).clip(CircleShape).border(2.dp, if (elegida) p.acento else p.linea, CircleShape).padding(5.dp).background(if (elegida) p.acento else Color.Transparent, CircleShape))
        Text(stringResource(texto), color = if (elegida) p.acento else p.texto, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun Interruptor(titulo: Int, detalle: Int, valor: Boolean, alCambiar: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(14.dp)).toggleable(valor, role = Role.Switch, onValueChange = alCambiar).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(titulo), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(detalle), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        Switch(valor, null)
    }
}

@Composable
private fun Muestra(nombre: String, color: Color, elegida: Boolean, al: () -> Unit) {
    val p = LocalPaleta.current
    Box(Modifier.size(52.dp).clip(CircleShape).border(if (elegida) 3.dp else 1.dp, if (elegida) p.texto else p.linea, CircleShape).padding(5.dp).clip(CircleShape).background(color)
        .selectable(elegida, role = Role.RadioButton, onClick = al).semantics { contentDescription = nombre }, Alignment.Center) {
        if (elegida) Icon(Ico.Hecho, null, Modifier.size(22.dp), tint = if (color.luminanciaClara()) Color(0xFF0B0F14) else Color.White)
    }
}
private fun Color.luminanciaClara() = tv.bazar.android.tema.contraste(this, Color(0xFF0B0F14)) >= tv.bazar.android.tema.contraste(this, Color.White)

/** Una miniatura de la app con lo que se ve de verdad: fondo, bloque, botones y la barra. */
@Composable
private fun VistaPrevia() {
    val p = LocalPaleta.current; val forma = RoundedCornerShape(22.dp)
    Column(Modifier.fillMaxWidth().clip(forma).background(p.fondo).border(1.dp, p.linea, forma).padding(14.dp).clearAndSetSemantics { }, Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.mar_asp_vista), color = p.suave, style = MaterialTheme.typography.labelMedium)
        Bloque {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(p.acentoSuave), Alignment.Center) { Icon(Ico.MisApps, null, Modifier.size(24.dp), tint = p.acento) }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.mar_asp_ej_titulo), color = p.texto, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.mar_asp_ej_det), color = p.suave, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Boton(stringResource(R.string.mar_asp_ej_boton), tono = Tono.FUERTE, chico = true) { }
                Boton(stringResource(R.string.mar_asp_ej_otro), tono = Tono.NEUTRO, chico = true) { }
            }
            Text(stringResource(R.string.mar_asp_ej_error), color = p.peligro, style = MaterialTheme.typography.bodyMedium)
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(p.bloque).padding(horizontal = 8.dp, vertical = 6.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
            for ((i, ic) in listOf(Ico.Catalogo, Ico.Actualizar, Ico.MisApps, Ico.Mas).withIndex()) {
                Box(Modifier.size(width = 56.dp, height = 36.dp).clip(CircleShape).background(if (i == 0) p.acentoSuave else Color.Transparent), Alignment.Center) { Icon(ic, null, Modifier.size(24.dp), tint = if (i == 0) p.acento else p.suave) }
            }
        }
    }
}

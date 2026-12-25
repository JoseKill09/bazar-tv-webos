package tv.bazar.android.catalogo

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.bazar.android.R
import tv.bazar.android.tema.LocalPaleta
import tv.bazar.android.tienda.InsigniaRoot
import tv.bazar.android.tienda.App
import tv.bazar.android.tienda.Fase
import tv.bazar.android.tienda.Icono
import tv.bazar.android.tienda.Tarea
import tv.bazar.android.tienda.limpia

/** Una fila del catálogo: icono, nombre, resumen de una línea y, a la derecha, lo que se puede hacer o cómo va. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Fila(app: App, tarea: Tarea?, avisaRoot: Boolean, alAbrir: () -> Unit, alInstalar: () -> Unit, modifier: Modifier = Modifier, vuela: Boolean = true) {
    val titulo = remember(app.titulo) { limpia(app.titulo, 80) }; val p = LocalPaleta.current; val c = LocalContext.current
    Row(
        modifier.fillMaxWidth().alpha(if (app.sePuede) 1f else .6f).clickable(role = Role.Button, onClick = alAbrir).heightIn(min = 68.dp).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(tv.bazar.android.tienda.LocalVuela provides vuela) { Icono(app.id, titulo, app.icono, Modifier.size(48.dp)) }
        Column(Modifier.weight(1f)) {
            Text(titulo, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (app.root || !app.sePuede || app.nueva || app.cambiaOrigen || app.matriz.isNotEmpty() || app.matrizUrl.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(vertical = 2.dp)) {
                if (app.nueva) Pastilla(stringResource(R.string.cat_nueva), p.acento)
                if (app.root) InsigniaRoot(avisa = avisaRoot)
                if (app.matriz.isNotEmpty() || app.matrizUrl.isNotEmpty()) Pastilla(stringResource(R.string.cat_fork), p.suave)
                if (app.cambiaOrigen) Pastilla(stringResource(R.string.cat_otro_repo), p.aviso)
                if (!app.sePuede) Pastilla(stringResource(R.string.cat_st_no_compatible), p.peligro)
            }
            if (app.resumen.isNotBlank()) Text(remember(app.resumen) { limpia(app.resumen, 160) }, Modifier.testTag("recortable"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val meta = remember(app.descargas, app.autor, app.id) { listOfNotNull(app.autor.takeIf { it.isNotBlank() }?.let { limpia(it, 30) }, app.descargas.takeIf { it > 0 }?.let { c.getString(R.string.cat_descargas_n, descargasCorto(c, it)) }).joinToString(" · ") }
            if (meta.isNotEmpty()) Text(meta, Modifier.padding(top = 1.dp), style = MaterialTheme.typography.labelSmall, color = p.suave, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Accion(app, titulo, tarea, avisaRoot, alInstalar)
    }
}

/** El control de la derecha: instalar, actualizar, progreso, instalada o no compatible. */
@Composable
private fun Accion(app: App, titulo: String, tarea: Tarea?, avisaRoot: Boolean, alInstalar: () -> Unit): Unit { val p = LocalPaleta.current; when {
    tarea != null -> Anillo(tarea)
    app.cambiaOrigen -> BotonIcono(Glifo.SUBIR, stringResource(R.string.cat_st_otro_repo, titulo), fondo = p.aviso, tinta = p.sobreAviso, al = alInstalar)
    app.actualiza -> BotonIcono(Glifo.SUBIR, stringResource(R.string.cat_st_actualizar, titulo), fondo = p.acento, tinta = p.sobreAcento, al = alInstalar)
    app.instalada.isNotEmpty() -> { val d = stringResource(R.string.cat_st_instalada); Box(Modifier.size(48.dp).semantics { contentDescription = d }, Alignment.Center) { Glifo(Glifo.CHECK, p.acento) } }
    !app.sePuede -> Box(Modifier.size(48.dp), Alignment.Center) { Glifo(Glifo.PROHIBIDO, p.suave) }
    avisaRoot -> BotonIcono(Glifo.BAJAR, stringResource(R.string.cat_st_instalar_igual, titulo), fondo = p.aviso, tinta = p.sobreAviso, al = alInstalar)
    else -> BotonIcono(Glifo.BAJAR, stringResource(R.string.cat_st_instalar, titulo), fondo = p.realce, tinta = p.texto, al = alInstalar)
} }

/** Cómo va una tarea: anillo que se llena al descargar, o girando mientras la tele comprueba, instala o quita. */
@Composable
internal fun Anillo(t: Tarea, modifier: Modifier = Modifier) {
    val texto = textoFase(t); val fija = t.fase == Fase.DESCARGANDO && t.pct > 0; val p = LocalPaleta.current
    Box(modifier.size(48.dp).semantics(mergeDescendants = true) { contentDescription = texto; if (fija) progressBarRangeInfo = ProgressBarRangeInfo(t.pct / 100f, 0f..1f) }, Alignment.Center) {
        when {
            fija -> CircularProgressIndicator({ t.pct / 100f }, Modifier.size(34.dp), p.acento, 3.dp, p.linea)
            t.fase == Fase.ESPERA -> { CircularProgressIndicator({ 0f }, Modifier.size(34.dp), p.acento, 3.dp, p.linea); Glifo(Glifo.MAS, p.suave, Modifier.size(18.dp)) }
            else -> CircularProgressIndicator(Modifier.size(34.dp), p.acento, 3.dp, p.linea)
        }
    }
}

/** Una fila gris que respira mientras llegan las apps. */
@Composable
internal fun FilaEsqueleto(n: Int, modifier: Modifier = Modifier) {
    val p = LocalPaleta.current
    val a = rememberInfiniteTransition(label = "esqueleto").animateFloat(.35f, .8f, infiniteRepeatable(tween(900), RepeatMode.Reverse), "alfa")
    Row(modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 16.dp, vertical = 10.dp).graphicsLayer { alpha = a.value }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(11.dp)).background(p.realce))
        Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
            Box(Modifier.fillMaxWidth(if (n % 3 == 0) .5f else .7f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(p.realce))
            Box(Modifier.fillMaxWidth(.9f).height(11.dp).clip(RoundedCornerShape(6.dp)).background(p.realce))
        }
        Box(Modifier.size(40.dp).clip(CircleShape).background(p.realce))
    }
}

/** Tarjeta de «Nuevo desde tu última visita»: icono, nombre y resumen, algo mayor que una fila. */
@Composable
internal fun TarjetaNueva(app: App, vuela: Boolean, al: () -> Unit, modifier: Modifier = Modifier) {
    val titulo = remember(app.titulo) { limpia(app.titulo, 80) }; val p = LocalPaleta.current
    Column(modifier.width(168.dp).clip(RoundedCornerShape(20.dp)).background(p.bloque).clickable(role = Role.Button, onClick = al).padding(14.dp), Arrangement.spacedBy(6.dp)) {
        androidx.compose.runtime.CompositionLocalProvider(tv.bazar.android.tienda.LocalVuela provides vuela) { Icono(app.id, titulo, app.icono, Modifier.size(56.dp)) }
        // Todas miden lo mismo: se reserva el sitio de dos líneas de nombre y dos de resumen, se usen o no
        Box {
            Column(Modifier.alpha(0f).clearAndSetSemantics {}, Arrangement.spacedBy(6.dp)) {
                Text("", style = MaterialTheme.typography.titleMedium, minLines = 2, maxLines = 2)
                Text("", style = MaterialTheme.typography.bodySmall, minLines = 2, maxLines = 2)
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(titulo, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (app.resumen.isNotBlank()) Text(remember(app.resumen) { limpia(app.resumen, 120) }, Modifier.testTag("recortable"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

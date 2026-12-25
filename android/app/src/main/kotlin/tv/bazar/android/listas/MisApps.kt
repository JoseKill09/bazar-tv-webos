@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package tv.bazar.android.listas

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.key
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.remember
import tv.bazar.android.R
import tv.bazar.android.tema.LocalPaleta
import tv.bazar.android.tienda.Bloque
import tv.bazar.android.tienda.Espacio
import tv.bazar.android.tienda.Icono
import tv.bazar.android.tienda.Suelta
import tv.bazar.android.tienda.App
import tv.bazar.android.tienda.DeCopia
import tv.bazar.android.tienda.Motivo
import tv.bazar.android.tienda.Tienda
import tv.bazar.android.tienda.Tono
import tv.bazar.android.tienda.recuerdaInstalar

/** Cuántas de la copia se ven sin plegar. Con más, la tarjeta empieza plegada. */
private const val VISIBLES = 4

private sealed interface Confirma {
    data class Quitar(val id: String, val titulo: String) : Confirma
    data class IgnorarUna(val id: String, val titulo: String) : Confirma
    data object IgnorarTodas : Confirma
}

internal fun puedeRestaurar(m: Motivo?) = m == null || m == Motivo.ROOT

/** Lo que reparte la barra de espacio: lo de tus apps, lo que la tele no deja detallar y lo libre. Sin inventar nada: «otros» es solo lo que sobra. */
internal data class Reparto(val tuyas: Long, val otros: Long, val libre: Long, val total: Long)
internal fun reparte(esp: Espacio, tuyas: Long): Reparto {
    val total = esp.total.coerceAtLeast(1); val libre = esp.libre.coerceIn(0, total); val usado = total - libre; val t = tuyas.coerceIn(0, usado)
    return Reparto(t, usado - t, libre, total)
}

@Composable
internal fun PantallaMisApps(tienda: Tienda, margen: PaddingValues, alAbrir: (String) -> Unit) {
    val e by tienda.estado.collectAsState(); val obras = recuerdaObras(); val instalar = recuerdaInstalar(tienda)
    var porTam by rememberSaveable { mutableStateOf(false) }
    var desglose by rememberSaveable { mutableStateOf(false) }
    var plegada by rememberSaveable { mutableStateOf<Boolean?>(null) }; val abierta = !(plegada ?: (e.faltan.size > VISIBLES))
    var confirma by remember { mutableStateOf<Confirma?>(null) }
    val enQuita = e.tareas.filter { it.quita && !it.fin }.map { it.id }.toSet()
    val lista = if (porTam) e.instaladas.sortedByDescending { it.ocupa } else e.instaladas.sortedBy { it.titulo.lowercase() }
    val sueltas = if (porTam) e.sueltas.sortedByDescending { it.ocupa } else e.sueltas.sortedBy { it.titulo.lowercase() }
    val avisaCopia = tv.bazar.android.tienda.LocalAvisos.current
    val estadoLista = rememberLazyListState()

    LazyColumn(Modifier.fillMaxWidth().then(sueltaFoco(estadoLista)), estadoLista, contentPadding = margenLista(margen)) {
        if (e.faltan.isNotEmpty()) {
            item("copia") {
                Bloque(Modifier.fillMaxWidth().padding(bottom = 10.dp).then(mueve()).animateContentSize(), pluralStringResource(R.plurals.lis_copia_t, e.faltan.size, e.faltan.size)) {
                    Text(stringResource(R.string.lis_copia_sub), style = MaterialTheme.typography.bodySmall, color = LocalPaleta.current.suave)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val ok = pluralResumen()
                        BotonO(stringResource(R.string.lis_restaurar_todas), tono = Tono.FUERTE, ocupado = obras.ocupada("restaura"), activo = e.faltan.any { puedeRestaurar(it.motivo) }) {
                            obras.lanza("restaura") { val (si, no) = tienda.restaura(); avisaCopia.di(ok(si, no), false) }
                        }
                        BotonO(stringResource(R.string.lis_ignorar_todas), ocupado = obras.ocupada("ignora*")) { confirma = Confirma.IgnorarTodas }
                        BotonO(stringResource(if (abierta) R.string.lis_copia_ocultar else R.string.lis_copia_ver), tono = Tono.TEXTO) { plegada = abierta }
                    }
                }
            }
            if (abierta) itemsIndexed(e.faltan, key = { _, d -> "f${d.id}" }) { i, d -> FilaCopia(d, i, e.faltan.size, e.avisaRoot(true), e.tarea(d.id)?.fin == false, obras, alAbrir, mueve(), { instalar(d.id, null) }) { confirma = Confirma.IgnorarUna(d.id, d.titulo) } }
        }
        e.espacio?.let { esp ->
            item("espacio") {
                val tuyas = (e.instaladas.sumOf { it.ocupa } + e.sueltas.sumOf { it.ocupa })
                val quitables = (e.instaladas.map { Triple(it.id, it.titulo, it.ocupa) } + e.sueltas.map { Triple(it.id, it.titulo, it.ocupa) }).filter { it.third > 0 }.sortedByDescending { it.third }
                BloqueEspacio(reparte(esp, tuyas), desglose, { desglose = !desglose }, quitables, enQuita, obras, Modifier.padding(top = 4.dp).then(mueve())) { id, t -> confirma = Confirma.Quitar(id, t) }
            }
        }
        item("cab") {
            val nombre = stringResource(R.string.lis_orden_nombre); val tam = stringResource(R.string.lis_orden_tam)
            Cabecera(stringResource(R.string.lis_inst_titulo) + if (lista.isNotEmpty()) " · ${lista.size}" else "", Modifier.padding(top = 10.dp)) {
                Segmentos(listOf(nombre, tam), if (porTam) 1 else 0) { porTam = it == 1 }
            }
        }
        if (lista.isEmpty()) item("nada") { Vacia(stringResource(R.string.lis_vacias), stringResource(R.string.lis_vacias_sub)) }
        itemsIndexed(lista, key = { _, a -> a.id }) { i, a -> FilaInstalada(a, iconoDe(a, e.apps), i, lista.size, a.id in enQuita || obras.ocupada("d${a.id}"), obras, alAbrir, mueve(), tienda) { confirma = Confirma.Quitar(a.id, a.titulo) } }
        if (sueltas.isNotEmpty()) {
            item("sueltas") { TituloGrupo(stringResource(R.string.lis_sueltas_t), mueve(), stringResource(R.string.lis_sueltas_sub)) }
            itemsIndexed(sueltas, key = { _, s -> "s${s.id}" }) { i, s -> FilaSuelta(s, i, sueltas.size, s.id in enQuita || obras.ocupada("d${s.id}"), obras, tienda, mueve()) { confirma = Confirma.Quitar(s.id, s.titulo) } }
        }
    }

    confirma?.let { c ->
        val (titulo, cuerpo, si) = when (c) {
            is Confirma.Quitar -> Triple(stringResource(R.string.lis_desinst_t, c.titulo), stringResource(R.string.lis_desinst_c), stringResource(R.string.lis_desinstalar))
            is Confirma.IgnorarUna -> Triple(stringResource(R.string.lis_ign_t, c.titulo), stringResource(R.string.lis_ign_c), stringResource(R.string.lis_ignorar))
            Confirma.IgnorarTodas -> Triple(stringResource(R.string.lis_ign_todas_t), pluralStringResource(R.plurals.lis_ign_todas_c, e.faltan.size, e.faltan.size), stringResource(R.string.lis_ignorar_todas))
        }
        Dialogo(titulo, cuerpo, si, { confirma = null }) {
            confirma = null
            when (c) {
                is Confirma.Quitar -> obras.lanza("d${c.id}") { tienda.desinstala(c.id) }
                is Confirma.IgnorarUna -> obras.lanza("ignora${c.id}") { tienda.ignoraDeCopia(listOf(c.id)) }
                Confirma.IgnorarTodas -> obras.lanza("ignora*") { tienda.ignoraDeCopia(e.faltan.map { it.id }) }
            }
        }
    }
}

/** Texto del resultado de restaurar: «3 en cola · 1 se queda fuera». */
@Composable private fun pluralResumen(): (Int, Int) -> String {
    val r = androidx.compose.ui.platform.LocalContext.current.resources
    return { si, no ->
        val a = r.getQuantityString(R.plurals.lis_rest_ok, si, si)
        if (no > 0) r.getString(R.string.lis_rest_res, a, r.getQuantityString(R.plurals.lis_rest_fuera, no, no)) else a
    }
}

@Composable
internal fun Dialogo(titulo: String, cuerpo: String, si: String, cierra: () -> Unit, acepta: () -> Unit) {
    val p = LocalPaleta.current
    AlertDialog(
        onDismissRequest = cierra, containerColor = p.bloque, shape = RoundedCornerShape(24.dp),
        title = { Text(titulo, style = MaterialTheme.typography.titleLarge, color = p.texto) },
        text = { Text(cuerpo, style = MaterialTheme.typography.bodyMedium, color = p.suave) },
        confirmButton = { BotonO(si, tono = Tono.PELIGRO, al = acepta) },
        dismissButton = { BotonO(stringResource(R.string.lis_cancelar), tono = Tono.TEXTO, al = cierra) },
    )
}

/** Dos o tres opciones juntas, una elegida (orden, filtro…). Cada una mide 48 dp como mínimo y se lee como botón de radio. */
@Composable
internal fun Segmentos(textos: List<String>, elegido: Int, modifier: Modifier = Modifier, cambia: (Int) -> Unit) {
    val p = LocalPaleta.current
    Row(modifier.clip(RoundedCornerShape(16.dp)).background(p.realce), verticalAlignment = Alignment.CenterVertically) {
        textos.forEachIndexed { i, t ->
            Box(
                Modifier.padding(3.dp).clip(RoundedCornerShape(13.dp)).background(if (i == elegido) p.acentoSuave else Color.Transparent).selectable(i == elegido, role = Role.RadioButton) { cambia(i) }
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).padding(horizontal = 14.dp), contentAlignment = Alignment.Center,
            ) { Text(t, style = MaterialTheme.typography.labelMedium, color = if (i == elegido) p.acento else p.suave) }
        }
    }
}

@Composable
private fun Vacia(titulo: String, texto: String) = Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(titulo, style = MaterialTheme.typography.titleMedium, color = LocalPaleta.current.texto)
    Text(texto, style = MaterialTheme.typography.bodySmall, color = LocalPaleta.current.suave, modifier = Modifier.padding(top = 2.dp))
}

/** «Espacio de la tele»: barra de uso y, al tocarlo, el desglose en tres tramos con tus apps de mayor a menor. */
@Composable
private fun BloqueEspacio(r: Reparto, abierto: Boolean, alterna: () -> Unit, apps: List<Triple<String, String, Long>>, quitando: Set<String>, obras: Obras, modifier: Modifier, quita: (String, String) -> Unit) {
    val p = LocalPaleta.current; val usado = 1f - r.libre.toFloat() / r.total
    val cTuyas = p.acento; val cOtros = p.suave.copy(alpha = .55f); val cLibre = p.linea
    val accion = stringResource(if (abierto) R.string.lis_esp_ocultar else R.string.lis_esp_ver)
    Bloque(modifier.fillMaxWidth().padding(bottom = 10.dp).animateContentSize()) {
        Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = accion, role = Role.Button, onClick = alterna), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.lis_espacio_titulo), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = p.texto)
                val giro by androidx.compose.animation.core.animateFloatAsState(if (abierto) 180f else 0f, tv.bazar.android.tienda.muelleSuave(), label = "giro")
                androidx.compose.material3.Icon(Dibujos.Flecha, null, Modifier.size(24.dp).graphicsLayer { rotationZ = giro }, tint = p.suave)
            }
            val barra = stringResource(R.string.lis_espacio_libre, peso(r.libre), peso(r.total))
            if (!abierto) BarraEspacio(listOf(1f - r.libre.toFloat() / r.total to if (usado > .9f) p.peligro else p.acento, r.libre.toFloat() / r.total to cLibre), barra)
            else BarraEspacio(listOf(r.tuyas.toFloat() / r.total to cTuyas, r.otros.toFloat() / r.total to cOtros, r.libre.toFloat() / r.total to cLibre), barra)
            Text(barra, style = MaterialTheme.typography.bodySmall, color = p.suave)
        }
        if (abierto) {
            Leyenda(cTuyas, stringResource(R.string.lis_esp_tuyas), peso(r.tuyas)); Leyenda(cOtros, stringResource(R.string.lis_esp_otros), peso(r.otros)); Leyenda(cLibre, stringResource(R.string.lis_esp_libre), peso(r.libre))
            Text(stringResource(R.string.lis_esp_nota), style = MaterialTheme.typography.bodySmall, color = p.suave)
            if (apps.isNotEmpty()) {
                Text(stringResource(R.string.lis_esp_tus_apps), style = MaterialTheme.typography.titleMedium, color = p.texto, modifier = Modifier.padding(top = 6.dp))
                apps.forEach { (id, titulo, ocupa) ->
                    key(id) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(titulo, style = MaterialTheme.typography.bodyMedium, color = p.texto)
                                Text(peso(ocupa), style = MaterialTheme.typography.bodySmall, color = p.suave)
                            }
                            BotonIcono(Dibujos.Papelera, stringResource(R.string.lis_desinstalar_a, titulo), tono = Tono.PELIGRO, ocupado = id in quitando || obras.ocupada("d$id")) { quita(id, titulo) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Leyenda(color: Color, nombre: String, valor: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(12.dp).clip(CircleShape).background(color)); Spacer(Modifier.width(10.dp))
    Text(nombre, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = LocalPaleta.current.texto)
    Text(valor, style = MaterialTheme.typography.bodyMedium, color = LocalPaleta.current.suave, modifier = Modifier.padding(start = 8.dp))
}

/** Barra partida en tramos de color; los tramos casi vacíos no desaparecen del todo. */
@Composable
private fun BarraEspacio(tramos: List<Pair<Float, Color>>, descripcion: String) {
    val visibles = tramos.filter { it.first > 0f }
    Row(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(LocalPaleta.current.linea).semantics { contentDescription = descripcion }, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        visibles.forEach { (f, c) -> Box(Modifier.weight(f.coerceAtLeast(.015f)).height(12.dp).background(c)) }
    }
}

/** Una fila de Mis apps, compacta: abrir y desinstalar a la derecha como iconos. Con letra grande o poco ancho, los iconos bajan a la derecha de abajo. */
@Composable
private fun FilaInstalada(a: App, icono: String, i: Int, n: Int, quitando: Boolean, obras: Obras, alAbrir: (String) -> Unit, modifier: Modifier, tienda: Tienda, quita: () -> Unit) {
    val detalle = listOf(a.instalada, if (a.ocupa > 0) peso(a.ocupa) else "").filter { it.isNotEmpty() }.joinToString(" · ")
    FilaCompacta(a.id, a.titulo, icono, detalle, if (a.actualiza) stringResource(R.string.lis_hay_nueva, a.version) else "", i, n, modifier, { alAbrir(a.id) },
        stringResource(R.string.lis_abrir_a, a.titulo), obras.ocupada("a${a.id}"), !quitando, { obras.lanza("a${a.id}") { tienda.abre(a.id) } },
        stringResource(R.string.lis_desinstalar_a, a.titulo), quitando, quita)
}

@Composable
private fun FilaSuelta(s: Suelta, i: Int, n: Int, quitando: Boolean, obras: Obras, tienda: Tienda, modifier: Modifier, quita: () -> Unit) {
    val detalle = listOf(s.version, if (s.ocupa > 0) peso(s.ocupa) else "").filter { it.isNotEmpty() }.joinToString(" · ")
    FilaCompacta(s.id, s.titulo, "", detalle, "", i, n, modifier, null, stringResource(R.string.lis_abrir_a, s.titulo), obras.ocupada("a${s.id}"), !quitando, { obras.lanza("a${s.id}") { tienda.abre(s.id) } },
        stringResource(R.string.lis_desinstalar_a, s.titulo), quitando, quita)
}

@Composable
private fun FilaCompacta(
    id: String, titulo: String, icono: String, detalle: String, nota: String, i: Int, n: Int, modifier: Modifier, alPulsar: (() -> Unit)?,
    abrirDesc: String, abriendo: Boolean, puedeAbrir: Boolean, abre: () -> Unit, quitarDesc: String, quitando: Boolean, quita: () -> Unit,
) {
    val p = LocalPaleta.current; val lado = ladoIcono(40.dp); val grande = LocalDensity.current.fontScale >= 1.5f
    val acciones: @Composable () -> Unit = {
        BotonIcono(Dibujos.Abrir, abrirDesc, tono = Tono.SUAVE, ocupado = abriendo, activo = puedeAbrir, al = abre)
        BotonIcono(Dibujos.Papelera, quitarDesc, tono = Tono.PELIGRO, ocupado = quitando, al = quita)
    }
    val texto: @Composable (Modifier) -> Unit = { m ->
        Row(m, verticalAlignment = Alignment.CenterVertically) {
            Icono(id, titulo, icono, Modifier.size(lado))
            Column(Modifier.weight(1f).padding(start = 10.dp, end = 4.dp)) {
                Text(titulo, style = MaterialTheme.typography.titleMedium.copy(fontSize = MaterialTheme.typography.bodyLarge.fontSize), color = p.texto)
                if (detalle.isNotEmpty()) Text(detalle, style = MaterialTheme.typography.bodySmall, color = p.suave)
                if (nota.isNotEmpty()) Text(nota, style = MaterialTheme.typography.bodySmall, color = p.acento)
            }
        }
    }
    Box(modifier.fillMaxWidth().celda(i, n).then(if (alPulsar != null) Modifier.clickable(onClick = alPulsar) else Modifier)) {
        if (grande) Column(Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 4.dp)) { texto(Modifier.fillMaxWidth()); Row(Modifier.align(Alignment.End)) { acciones() } }
        else Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { texto(Modifier.weight(1f)); acciones() }
    }
}

@Composable
private fun FilaCopia(d: DeCopia, i: Int, n: Int, sinRoot: Boolean, enCola: Boolean, obras: Obras, alAbrir: (String) -> Unit, modifier: Modifier, restaura: () -> Unit, ignora: () -> Unit) {
    val motivo = when (d.motivo) {
        Motivo.SIN_CATALOGO -> R.string.lis_m_catalogo; Motivo.ROOT -> if (sinRoot) R.string.lis_m_root else null; Motivo.INCOMPATIBLE -> R.string.lis_m_incompat; Motivo.SIN_HUELLA -> R.string.lis_m_huella; Motivo.ORIGEN -> R.string.lis_m_origen; null -> null
    }
    val ocupada = obras.ocupada("ignora${d.id}") || obras.ocupada("ignora*")
    FilaApp(d.id, d.titulo, "", motivo?.let { stringResource(it) }.orEmpty(), i, n, modifier) {
        when {
            puedeRestaurar(d.motivo) -> BotonO(stringResource(R.string.lis_restaurar), tono = Tono.FUERTE, ocupado = enCola, activo = !ocupada, al = restaura)
            d.motivo == Motivo.SIN_HUELLA || d.motivo == Motivo.ORIGEN -> BotonO(stringResource(R.string.lis_ver_ficha), tono = Tono.SUAVE, activo = !ocupada) { alAbrir(d.id) }
        }
        BotonO(stringResource(R.string.lis_ignorar), ocupado = ocupada, al = ignora)
    }
}

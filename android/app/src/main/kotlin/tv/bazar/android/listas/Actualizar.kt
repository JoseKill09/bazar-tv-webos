@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package tv.bazar.android.listas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.key
import androidx.compose.ui.draw.clip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tv.bazar.android.R
import tv.bazar.android.tema.LocalPaleta
import tv.bazar.android.tienda.Bloque
import tv.bazar.android.tienda.App
import tv.bazar.android.tienda.Fase
import tv.bazar.android.tienda.Icono
import tv.bazar.android.tienda.Modo
import tv.bazar.android.tienda.TIENDA
import tv.bazar.android.tienda.Tarea
import tv.bazar.android.tienda.Tienda
import tv.bazar.android.tienda.Tono
import tv.bazar.android.tienda.recuerdaInstalar

@Composable
internal fun PantallaActualizar(tienda: Tienda, margen: PaddingValues, alAbrir: (String) -> Unit) {
    val e by tienda.estado.collectAsState(); val obras = recuerdaObras(); val instalar = recuerdaInstalar(tienda); val alcance = rememberCoroutineScope()
    // Entre pulsar y que aparezca la tarea pasa un instante: ese rato la app ya se ve ocupada
    var pedidas by remember { mutableStateOf(emptySet<String>()) }
    fun pide(id: String) { if (id in pedidas) return; pedidas += id; instalar(id, null); alcance.launch { delay(1500); pedidas -= id } }
    val pendientes = e.porActualizar; val enCurso = e.tareas.filter { !it.fin }
    val ocupadaApp = { id: String -> id in pedidas || enCurso.any { it.id == id } }
    val porLanzar = pendientes.filter { !ocupadaApp(it.id) }
    val otroRepo = e.apps.filter { it.cambiaOrigen && it.instalada.isNotEmpty() }
    val comprobando = obras.ocupada("refresca") || e.leyendo

    val lista = rememberLazyListState()
    LazyColumn(Modifier.fillMaxWidth().then(sueltaFoco(lista)), lista, contentPadding = margenLista(margen)) {
        item("cab") {
            Cabecera(stringResource(R.string.lis_act_titulo) + if (pendientes.isNotEmpty()) " · ${pendientes.size}" else "", detalle = stringResource(if (e.modo == Modo.MOVIL) R.string.lis_act_sub_movil else R.string.lis_act_sub_tele))
            FlowRow(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (pendientes.size > 1) BotonO(stringResource(R.string.lis_act_todas), tono = Tono.FUERTE, activo = porLanzar.isNotEmpty()) { porLanzar.forEach { pide(it.id) } }
                BotonO(stringResource(R.string.lis_comprobar), ocupado = comprobando) { obras.lanza("refresca") { tienda.refresca() } }
            }
        }
        if (enCurso.isNotEmpty()) item("curso") {
            Bloque(Modifier.fillMaxWidth().padding(bottom = 10.dp).then(mueve()), stringResource(R.string.lis_tareas_titulo)) {
                enCurso.forEach { t -> key(t.n) { FilaTarea(t, e.apps.firstOrNull { it.id == t.id }, e.modo, obras) { obras.lanza("c${t.n}") { tienda.cancela(t.n) } } } }
            }
        }
        if (pendientes.isEmpty() && otroRepo.isEmpty()) item("vacio") {
            Bloque(Modifier.fillMaxWidth()) { Vacio(stringResource(R.string.lis_al_dia), stringResource(R.string.lis_al_dia_sub)) }
        } else itemsIndexed(pendientes, key = { _, a -> a.id }) { i, a -> FilaActualiza(a, iconoDe(a, e.apps), i, pendientes.size, ocupadaApp(a.id), alAbrir, mueve()) { pide(a.id) } }
        if (otroRepo.isNotEmpty()) {
            item("otro") { TituloGrupo(stringResource(R.string.lis_otro_t), mueve(), stringResource(R.string.lis_otro_sub)) }
            itemsIndexed(otroRepo, key = { _, a -> "o${a.id}" }) { i, a ->
                val de = stringResource(R.string.lis_version_a, a.instalada, a.version.ifEmpty { "—" })
                FilaApp(a.id, a.titulo, iconoDe(a, e.apps), de, i, otroRepo.size, mueve(), alPulsar = { alAbrir(a.id) }, nota = if (a.origenAnterior.isNotEmpty()) stringResource(R.string.lis_otro_de, a.origenAnterior, a.repo) else a.repo) {
                    BotonO(stringResource(R.string.lis_ver_ficha), tono = Tono.SUAVE) { alAbrir(a.id) }
                }
            }
        }
    }
}

@Composable
private fun FilaActualiza(a: App, icono: String, i: Int, n: Int, ocupada: Boolean, alAbrir: (String) -> Unit, modifier: Modifier, al: () -> Unit) {
    val de = stringResource(R.string.lis_version_a, a.instalada.ifEmpty { "—" }, a.version.ifEmpty { "—" })
    val detalle = if (a.tam > 0) "$de · ${peso(a.tam)}" else de
    FilaApp(a.id, a.titulo, icono, detalle, i, n, modifier, alPulsar = { alAbrir(a.id) }, nota = if (a.id == TIENDA) stringResource(R.string.lis_tienda_nota) else "") {
        BotonO(stringResource(if (ocupada) R.string.lis_act_en_curso else R.string.lis_act_una), tono = Tono.FUERTE, ocupado = ocupada, al = al)
    }
}

@Composable
private fun FilaTarea(t: Tarea, app: App?, modo: Modo, obras: Obras, cancela: () -> Unit) {
    val fase = stringResource(when (t.fase) {
        Fase.ESPERA -> R.string.lis_f_espera
        Fase.DESCARGANDO -> if (modo == Modo.MOVIL) R.string.lis_f_descarga_movil else R.string.lis_f_descarga_tele
        Fase.COMPROBANDO -> R.string.lis_f_comprueba
        Fase.INSTALANDO -> R.string.lis_f_instala
        Fase.QUITANDO -> R.string.lis_f_quita
        else -> R.string.lis_f_espera
    })
    val sabe = t.fase == Fase.DESCARGANDO && t.pct > 0
    val p = LocalPaleta.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icono(t.id, t.titulo, app?.icono.orEmpty(), Modifier.size(ladoIcono(44.dp)))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(t.titulo, style = MaterialTheme.typography.titleMedium, color = p.texto)
                Text(if (sabe) "$fase · ${stringResource(R.string.lis_pct, t.pct)}" else fase, style = MaterialTheme.typography.bodySmall, color = p.suave)
            }
            if (t.cancelable) BotonO(stringResource(R.string.lis_cancelar), ocupado = obras.ocupada("c${t.n}")) { cancela() }
        }
        val m = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp))
        if (sabe) LinearProgressIndicator(progress = { t.pct / 100f }, modifier = m, color = p.acento, trackColor = p.acentoSuave)
        else LinearProgressIndicator(modifier = m, color = p.acento, trackColor = p.acentoSuave)
    }
}

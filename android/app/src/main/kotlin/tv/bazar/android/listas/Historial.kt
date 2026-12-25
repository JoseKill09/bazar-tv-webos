@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package tv.bazar.android.listas

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import tv.bazar.android.R
import tv.bazar.android.tema.LocalPaleta
import tv.bazar.android.tienda.Apunte
import tv.bazar.android.tienda.FalloTienda
import tv.bazar.android.tienda.Tienda
import tv.bazar.android.tienda.Tono
import java.text.DateFormat
import java.util.Date

internal enum class Clase { INSTALADA, ACTUALIZADA, QUITADA }
internal data class Linea(val a: Apunte, val clase: Clase)
internal sealed interface FilaHist { data class Dia(val dia: Long, val cuando: Long) : FilaHist; data class Item(val l: Linea, val i: Int = 0, val n: Int = 1) : FilaHist }

private const val DIA = 86_400_000L

/** «Actualizada» se deduce: se instala algo que ya estaba puesto (hay una instalación anterior de la misma app sin quitarla en medio). Lo más reciente va primero. */
internal fun clasifica(lista: List<Apunte>): List<Linea> {
    val orden = lista.sortedByDescending { it.cuando }; val puesta = HashSet<String>(); val r = ArrayList<Linea>()
    for (a in orden.asReversed()) { r += Linea(a, if (a.quita) { puesta -= a.id; Clase.QUITADA } else if (a.id in puesta) Clase.ACTUALIZADA else { puesta += a.id; Clase.INSTALADA }) }
    return r.asReversed()
}
internal fun agrupaPorDia(lineas: List<Linea>, zona: java.util.TimeZone = java.util.TimeZone.getDefault()): List<FilaHist> {
    val r = ArrayList<FilaHist>()
    // Cada día es un grupo: la posición de la línea dentro de él decide las esquinas del fondo
    for ((dia, l) in lineas.groupBy { (it.a.cuando + zona.getOffset(it.a.cuando)).floorDiv(DIA) }) {
        r += FilaHist.Dia(dia, l.first().a.cuando); l.forEachIndexed { i, x -> r += FilaHist.Item(x, i, l.size) }
    }
    return r
}

private sealed interface Carga { data object Leyendo : Carga; data class Lista(val l: List<Linea>) : Carga; data class Mal(val texto: String) : Carga }

@Composable
internal fun PantallaHistorial(tienda: Tienda, margen: PaddingValues) {
    var carga by remember { mutableStateOf<Carga>(Carga.Leyendo) }; var intento by remember { mutableStateOf(0) }
    val generico = stringResource(R.string.lis_error_generico)
    LaunchedEffect(intento) {
        carga = Carga.Leyendo
        carga = try { Carga.Lista(clasifica(tienda.historial())) } catch (c: CancellationException) { throw c } catch (f: FalloTienda) { Carga.Mal(f.message.orEmpty().ifEmpty { generico }) } catch (e: Exception) { Carga.Mal(generico) }
    }
    val c = carga
    val filas = remember(c) { if (c is Carga.Lista) agrupaPorDia(c.l) else emptyList() }
    val estadoLista = androidx.compose.foundation.lazy.rememberLazyListState(); val p = LocalPaleta.current
    LazyColumn(Modifier.fillMaxWidth(), estadoLista, contentPadding = margenLista(margen)) {
        item("cab") { Cabecera(stringResource(R.string.lis_his_titulo), detalle = stringResource(R.string.lis_his_sub)) }
        when (c) {
            Carga.Leyendo -> item("lee") { Row(Modifier.fillMaxWidth().padding(vertical = 28.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator(color = p.acento) } }
            is Carga.Mal -> item("mal") {
                Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(c.texto, style = MaterialTheme.typography.bodyMedium, color = p.peligro)
                    BotonO(stringResource(R.string.lis_reintentar), tono = Tono.NEUTRO) { intento++ }
                }
            }
            is Carga.Lista -> if (c.l.isEmpty()) item("vacio") {
                Column(Modifier.fillMaxWidth().padding(vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.lis_his_vacio), style = MaterialTheme.typography.titleMedium, color = p.texto)
                    Text(stringResource(R.string.lis_his_vacio_sub), style = MaterialTheme.typography.bodyMedium, color = p.suave, modifier = Modifier.padding(top = 4.dp))
                }
            } else items(filas, key = { when (it) { is FilaHist.Dia -> "d${it.dia}"; is FilaHist.Item -> "a${it.l.a.cuando}${it.l.a.id}${it.l.a.quita}" } }, contentType = { it::class }) { f ->
                when (f) {
                    is FilaHist.Dia -> TituloGrupo(titularDia(f.cuando), mueve())
                    is FilaHist.Item -> FilaApunte(f.l, f.i, f.n, mueve())
                }
            }
        }
    }
}

@Composable
private fun titularDia(cuando: Long): String {
    val r = LocalContext.current.resources; val ahora = System.currentTimeMillis(); val z = java.util.TimeZone.getDefault()
    val d = { t: Long -> (t + z.getOffset(t)).floorDiv(DIA) }
    return when (d(ahora) - d(cuando)) { 0L -> r.getString(R.string.lis_his_hoy); 1L -> r.getString(R.string.lis_his_ayer); else -> DateFormat.getDateInstance(DateFormat.LONG).format(Date(cuando)) }
}

@Composable
private fun FilaApunte(l: Linea, i: Int, n: Int, modifier: Modifier) {
    val a = l.a; val hora = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(a.cuando)); val p = LocalPaleta.current
    val que = stringResource(when (l.clase) { Clase.INSTALADA -> R.string.lis_his_instalada; Clase.ACTUALIZADA -> R.string.lis_his_actualizada; Clase.QUITADA -> R.string.lis_his_quitada })
    val color = if (l.clase == Clase.QUITADA) p.peligro else p.acento
    Column(modifier.fillMaxWidth().celda(i, n).animateContentSize().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text(a.titulo, style = MaterialTheme.typography.titleMedium, color = p.texto, modifier = Modifier.weight(1f).padding(end = 8.dp))
            Text(hora, style = MaterialTheme.typography.labelMedium, color = p.suave)
        }
        Text(listOf(que, a.version).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = color)
        val resto = listOfNotNull(a.repo.takeIf { it.isNotEmpty() }, a.quien.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.lis_his_desde, it) }).joinToString(" · ")
        if (resto.isNotEmpty()) Text(resto, style = MaterialTheme.typography.bodySmall, color = p.suave)
    }
}

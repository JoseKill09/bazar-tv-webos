@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package tv.bazar.android.listas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import tv.bazar.android.R
import tv.bazar.android.tema.LocalPaleta
import tv.bazar.android.tienda.Bloque
import tv.bazar.android.tienda.Nivel
import tv.bazar.android.tienda.Repo
import tv.bazar.android.tienda.Tienda
import tv.bazar.android.tienda.Tono

private val ORDEN = listOf<Nivel?>(Nivel.OFICIAL, Nivel.AUTOR, Nivel.COMUNIDAD, Nivel.PROPIO, null)
private fun tituloNivel(n: Nivel?) = when (n) { Nivel.OFICIAL -> R.string.lis_niv_oficial; Nivel.AUTOR -> R.string.lis_niv_autor; Nivel.COMUNIDAD -> R.string.lis_niv_comunidad; Nivel.PROPIO -> R.string.lis_niv_propio; null -> R.string.lis_niv_otros }

/** El repositorio de la propia tienda: viene de serie con nivel propio, no se puede apagar y de él llegan las actualizaciones firmadas. */
internal fun esDeLaTienda(r: Repo) = r.nivel == Nivel.PROPIO && r.deSerie

/** Los repositorios que casan con la búsqueda y el [filtro] de nivel, agrupados por nivel y sin grupos vacíos. El de la tienda va el primero entre los oficiales. */
internal fun agrupa(repos: List<Repo>, busca: String, filtro: Nivel? = null): List<Pair<Nivel?, List<Repo>>> {
    val q = busca.trim().lowercase()
    val vistos = if (q.isEmpty()) repos else repos.filter { q in it.nombre.lowercase() || q in it.url.lowercase() }
    fun grupo(r: Repo) = if (esDeLaTienda(r)) Nivel.OFICIAL else r.nivel
    return ORDEN.filter { filtro == null || it == filtro }.map { n -> n to vistos.filter { grupo(it) == n }.sortedByDescending { esDeLaTienda(it) } }.filter { it.second.isNotEmpty() }
}

private sealed interface Fila {
    data class Grupo(val nivel: Nivel?, val n: Int) : Fila
    data class Item(val repo: Repo, val i: Int, val n: Int) : Fila
}

@Composable
internal fun PantallaRepos(tienda: Tienda, margen: PaddingValues) {
    val e by tienda.estado.collectAsState(); val obras = recuerdaObras()
    var busca by rememberSaveable { mutableStateOf("") }; var nueva by rememberSaveable { mutableStateOf("") }; var filtro by rememberSaveable { mutableStateOf(-1) }
    var malaUrl by remember { mutableStateOf(false) }; var resultado by remember { mutableStateOf<Int?>(null) }; var quitar by remember { mutableStateOf<Repo?>(null) }
    // Lo que se ve al tocar un interruptor, hasta que la tele lo confirma; si falla, se borra y vuelve atrás
    val optimista = remember { mutableStateMapOf<String, Boolean>() }
    LaunchedEffect(Unit) { obras.lanza("lee") { tienda.leeRepos() } }
    LaunchedEffect(e.repos) { e.repos.forEach { if (optimista[it.url] == it.activo) optimista.remove(it.url) } }

    val niveles = listOf(Nivel.OFICIAL, Nivel.AUTOR, Nivel.COMUNIDAD); val nivelFiltro = niveles.getOrNull(filtro)
    val filas = remember(e.repos, busca, filtro) { agrupa(e.repos, busca, nivelFiltro).flatMap { (n, l) -> listOf<Fila>(Fila.Grupo(n, l.size)) + l.mapIndexed { i, r -> Fila.Item(r, i, l.size) } } }
    val fallidos = e.repos.count { it.activo && it.bien == false && !esDeLaTienda(it) }
    val lista = rememberLazyListState()

    // Los dos campos van arriba del todo, en elementos fijos y sin animar: lo que cambia (avisos, grupos, filas) queda siempre por debajo, así que no se mueven nunca.
    LazyColumn(Modifier.fillMaxWidth().then(sueltaFoco(lista)), lista, contentPadding = margenLista(margen)) {
        item("cab", contentType = "cab") { Cabecera(stringResource(R.string.lis_rep_titulo) + if (e.repos.isNotEmpty()) " · ${e.repos.size}" else "") }
        item("busca", contentType = "busca") {
            Bloque(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                Campo(busca, { busca = it }, stringResource(R.string.lis_rep_buscar), teclado = KeyboardOptions(imeAction = ImeAction.Search), alEnviar = {})
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Ficha(stringResource(R.string.lis_filtro_todos), filtro == -1) { filtro = -1 }
                    niveles.forEachIndexed { i, n -> Ficha(stringResource(tituloNivel(n)), filtro == i) { filtro = i } }
                }
            }
        }
        item("anadir", contentType = "anadir") {
            Bloque(Modifier.fillMaxWidth().padding(bottom = 10.dp), stringResource(R.string.lis_rep_anadir_t)) {
                fun anade() { if (!direccionHttps(nueva)) { malaUrl = true; return }; val u = nueva.trim(); obras.lanza("anade") { resultado = tienda.anadeRepo(u); nueva = "" } }
                val p = LocalPaleta.current
                Campo(nueva, { nueva = it; malaUrl = false; resultado = null }, stringResource(R.string.lis_rep_hint), error = malaUrl, teclado = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go), alEnviar = { anade() })
                Text(when { malaUrl -> stringResource(R.string.lis_rep_err_url); resultado != null -> pluralStringResource(R.plurals.lis_rep_anadido, resultado!!, resultado!!); else -> stringResource(R.string.lis_rep_ayuda) },
                    style = MaterialTheme.typography.bodySmall, color = if (malaUrl) p.peligro else if (resultado != null) p.acento else p.suave)
                BotonO(stringResource(R.string.lis_rep_anadir), tono = Tono.FUERTE, ocupado = obras.ocupada("anade"), activo = nueva.isNotBlank()) { anade() }
            }
        }
        if (e.leyendo || obras.ocupada("lee")) item("lee") {
            Column(Modifier.fillMaxWidth().padding(bottom = 6.dp).then(mueve())) {
                LinearProgressIndicator(Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)), color = LocalPaleta.current.acento, trackColor = LocalPaleta.current.acentoSuave)
                Text(stringResource(R.string.lis_leyendo), style = MaterialTheme.typography.bodySmall, color = LocalPaleta.current.suave, modifier = Modifier.padding(top = 4.dp))
            }
        }
        if (fallidos > 0) item("fallos") { Text(pluralStringResource(R.plurals.lis_rep_fallan, fallidos, fallidos), style = MaterialTheme.typography.bodyMedium, color = LocalPaleta.current.peligro, modifier = Modifier.padding(vertical = 4.dp).then(mueve())) }
        if (filas.isEmpty()) item("nada") { Text(stringResource(R.string.lis_rep_vacio), style = MaterialTheme.typography.bodyMedium, color = LocalPaleta.current.suave, modifier = Modifier.padding(vertical = 18.dp).then(mueve())) }
        items(filas, key = { when (it) { is Fila.Grupo -> "g${it.nivel}"; is Fila.Item -> "r${it.repo.url}" } }, contentType = { it::class }) { f ->
            when (f) {
                is Fila.Grupo -> TituloGrupo(stringResource(tituloNivel(f.nivel)) + " · ${f.n}", mueve())
                is Fila.Item -> {
                    val r = f.repo; val activo = optimista[r.url] ?: r.activo
                    FilaRepo(r, f.i, f.n, activo, obras.ocupada("a${r.url}"), obras.ocupada("q${r.url}"), mueve(), { si ->
                        optimista[r.url] = si
                        val j = obras.lanza("a${r.url}") { try { tienda.activaRepo(r.url, si) } catch (x: Exception) { optimista.remove(r.url); throw x } }
                        if (j == null) optimista.remove(r.url)
                    }) { quitar = r }
                }
            }
        }
    }

    quitar?.let { r -> Dialogo(stringResource(R.string.lis_rep_quitar_t, r.nombre), stringResource(R.string.lis_rep_quitar_c), stringResource(R.string.lis_rep_quitar), { quitar = null }) { quitar = null; obras.lanza("q${r.url}") { tienda.quitaRepo(r.url) } } }
}

/** Una opción de filtro: píldora que se lee como botón de radio; la zona de toque mide 48 dp aunque la píldora sea más baja. */
@Composable
private fun Ficha(texto: String, elegida: Boolean, al: () -> Unit) {
    val p = LocalPaleta.current
    Box(Modifier.selectable(elegida, role = Role.RadioButton, onClick = al).defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).padding(vertical = 5.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.clip(RoundedCornerShape(16.dp)).background(if (elegida) p.acentoSuave else p.realce).padding(horizontal = 14.dp, vertical = 8.dp)) {
            Text(texto, style = MaterialTheme.typography.labelMedium, color = if (elegida) p.acento else p.suave)
        }
    }
}

@Composable
private fun FilaRepo(r: Repo, i: Int, n: Int, activo: Boolean, cambiando: Boolean, quitando: Boolean, modifier: Modifier, cambia: (Boolean) -> Unit, quita: () -> Unit) {
    val p = LocalPaleta.current; val tienda = esDeLaTienda(r)
    // El de la tienda aún puede no estar publicado: no es un fallo, es que todavía no hay nada que leer
    val estado = when {
        r.bien == false && tienda -> stringResource(R.string.lis_rep_tienda_pronto)
        r.bien == false -> if (r.error.isNotEmpty()) stringResource(R.string.lis_rep_error, r.error) else stringResource(R.string.lis_rep_error_sin)
        r.bien == null -> stringResource(R.string.lis_rep_sin_leer)
        else -> pluralStringResource(R.plurals.lis_rep_apps, r.apps, r.apps)
    }
    val mal = r.bien == false && !tienda
    Column(modifier.fillMaxWidth().celda(i, n)) {
        Row(
            Modifier.fillMaxWidth().then(if (tienda) Modifier else Modifier.toggleable(activo, enabled = !cambiando, role = Role.Switch, onValueChange = cambia)).padding(start = 14.dp, end = 12.dp, top = 6.dp, bottom = 6.dp).defaultMinSize(minHeight = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                Text(r.nombre, style = MaterialTheme.typography.titleMedium, color = p.texto)
                Text(estado, style = MaterialTheme.typography.bodySmall, color = if (mal) p.peligro else p.suave)
                Text(r.url.removePrefix("https://"), style = MaterialTheme.typography.labelSmall, color = p.suave.copy(alpha = .7f))
            }
            if (tienda) Text(stringResource(R.string.lis_rep_fijo), style = MaterialTheme.typography.labelMedium, color = p.acento)
            else Switch(activo, null, enabled = !cambiando, colors = SwitchDefaults.colors(checkedTrackColor = p.acento, checkedThumbColor = p.sobreAcento, uncheckedTrackColor = p.realce, uncheckedBorderColor = p.linea, uncheckedThumbColor = p.suave))
        }
        if (tienda) Text(stringResource(R.string.lis_rep_tienda_nota), style = MaterialTheme.typography.bodySmall, color = p.suave, modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp))
        if (!r.deSerie) FlowRow(Modifier.padding(start = 6.dp, bottom = 2.dp)) { BotonO(stringResource(R.string.lis_rep_quitar), tono = Tono.TEXTO, ocupado = quitando, al = quita) }
    }
}

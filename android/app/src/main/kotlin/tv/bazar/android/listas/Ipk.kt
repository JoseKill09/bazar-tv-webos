@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package tv.bazar.android.listas

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import tv.bazar.android.R
import tv.bazar.android.tema.LocalPaleta
import tv.bazar.android.tienda.Bloque
import tv.bazar.android.tienda.ArchivoIpk
import tv.bazar.android.tienda.Enlace
import tv.bazar.android.tienda.FalloTienda
import tv.bazar.android.tienda.LocalAvisos
import tv.bazar.android.tienda.Modo
import tv.bazar.android.tienda.Tienda
import tv.bazar.android.tienda.Tono

/** Los .ipk no tienen un tipo MIME fiable: se mira el nombre. */
internal fun esIpk(nombre: String?) = nombre != null && nombre.trim().endsWith(".ipk", ignoreCase = true)

/** Una dirección https con servidor y sin espacios. */
internal fun direccionHttps(texto: String): Boolean {
    val t = texto.trim()
    if (t.any { it.isWhitespace() } || !t.startsWith("https://", ignoreCase = true)) return false
    return runCatching { !java.net.URI(t).host.isNullOrEmpty() }.getOrDefault(false)
}

@Composable
internal fun PantallaIpk(tienda: Tienda, margen: PaddingValues, entrante: Uri? = null, alConsumir: () -> Unit = {}) {
    val e by tienda.estado.collectAsState(); val obras = recuerdaObras(); val avisos = LocalAvisos.current; val alcance = rememberCoroutineScope()
    val contexto = LocalContext.current; val portapapeles = LocalClipboardManager.current
    var enlace by rememberSaveable { mutableStateOf("") }; var error by remember { mutableStateOf(false) }
    var archivos by remember { mutableStateOf<List<ArchivoIpk>>(emptyList()) }
    val envioIpk = remember(tienda) { EnvioIpk.de(tienda) }; val enviando by envioIpk.estado.collectAsState(); val envio = enviando.nombre
    val generico = stringResource(R.string.lis_error_generico)
    LaunchedEffect(enviando.fin) {
        when (val f = enviando.fin) {
            null -> return@LaunchedEffect
            is FinEnvio.Hecho -> avisos.di(contexto.getString(R.string.lis_ipk_enviado, f.nombre), false)
            FinEnvio.Cancelado -> avisos.di(contexto.getString(R.string.lis_ipk_cancelado), false)
            is FinEnvio.Fallo -> avisos.di(f.texto.ifEmpty { generico }, true)
        }
        envioIpk.reconoce()
    }
    val vacio = stringResource(R.string.lis_ipk_pegar_vacio)

    fun manda(url: String) {
        obras.lanza("enlace") {
            when (val r = tienda.ipkDeEnlace(url.trim())) {
                is Enlace.EnCola -> { avisos.di(contexto.getString(R.string.lis_ipk_cola, r.nombre), false); enlace = ""; archivos = emptyList() }
                is Enlace.Elegir -> archivos = r.archivos
            }
        }
    }
    // El archivo elegido (del selector o llegado de otra app) espera aquí a que la persona pulse: nunca se instala solo
    var elegido by remember { mutableStateOf<Elegido?>(null) }
    val noIpkN = { n: String -> contexto.getString(R.string.lis_ipk_no_ipk_n, n) }; val ilegible = stringResource(R.string.lis_ipk_ilegible)
    fun prepara(uri: Uri, deFuera: Boolean) {
        alcance.launch {
            val m = withContext(Dispatchers.IO) { leeArchivo(contexto, uri) }
            when {
                m == null -> { avisos.di(ilegible, true); if (deFuera) alConsumir() }
                !esIpk(m.nombre) -> { avisos.di(noIpkN(m.nombre), true); if (deFuera) alConsumir() }
                else -> elegido = Elegido(uri, m.nombre, m.tam, deFuera)
            }
        }
    }
    LaunchedEffect(entrante) { if (entrante != null) prepara(entrante, true) }
    fun envia(c: Elegido) {
        if (envio != null) return
        elegido = null; if (c.deFuera) alConsumir()
        envioIpk.envia(tienda, c.uri, c.nombre)
    }
    val selector = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { u -> prepara(u, false) } }

    val lista = rememberLazyListState(); val p = LocalPaleta.current
    LazyColumn(Modifier.fillMaxWidth().then(sueltaFoco(lista)), lista, contentPadding = margenLista(margen)) {
        item("cab") { Cabecera(stringResource(R.string.lis_ipk_titulo), detalle = stringResource(R.string.lis_ipk_aviso)) }
        elegido?.let { c ->
            item("elegido") {
                Bloque(Modifier.fillMaxWidth().padding(bottom = 10.dp).then(mueve()).animateContentSize(), stringResource(R.string.lis_ipk_elegido)) {
                    Text(c.nombre, style = MaterialTheme.typography.titleMedium, color = p.texto)
                    if (c.tam > 0) Text(peso(c.tam), style = MaterialTheme.typography.bodySmall, color = p.suave)
                    Text(stringResource(R.string.lis_ipk_confianza), style = MaterialTheme.typography.bodySmall, color = p.suave)
                    if (envio != null) Text(stringResource(R.string.lis_ipk_espera), style = MaterialTheme.typography.bodySmall, color = p.suave)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        BotonO(stringResource(R.string.lis_ipk_en_tele), tono = Tono.FUERTE, activo = envio == null) { envia(c) }
                        BotonO(stringResource(R.string.lis_descartar)) { elegido = null; if (c.deFuera) alConsumir() }
                    }
                }
            }
        }
        item("enlace") {
            Bloque(Modifier.fillMaxWidth().padding(bottom = 10.dp), stringResource(R.string.lis_ipk_enlace)) {
                Campo(
                    enlace, { enlace = it; error = false; archivos = emptyList() }, stringResource(R.string.lis_ipk_hint), error = error, maxLineas = 3,
                    teclado = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go), alEnviar = { if (direccionHttps(enlace)) manda(enlace) else error = true },
                )
                Text(stringResource(if (error) R.string.lis_ipk_err else if (e.modo == Modo.MOVIL) R.string.lis_ipk_quien_movil else R.string.lis_ipk_quien_tele), style = MaterialTheme.typography.bodySmall, color = if (error) p.peligro else p.suave)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BotonO(stringResource(R.string.lis_pegar)) { val t = portapapeles.getText()?.text.orEmpty().trim(); if (t.isEmpty()) avisos.di(vacio, true) else { enlace = t; error = false; archivos = emptyList() } }
                    BotonO(stringResource(R.string.lis_ipk_instalar), tono = Tono.FUERTE, ocupado = obras.ocupada("enlace"), activo = enlace.isNotBlank()) { if (direccionHttps(enlace)) manda(enlace) else error = true }
                }
            }
        }
        if (archivos.isNotEmpty()) {
            item("elegir") { TituloGrupo(stringResource(R.string.lis_ipk_elegir), mueve(), stringResource(R.string.lis_ipk_varios)) }
            itemsIndexed(archivos, key = { _, a -> a.url }) { i, a -> Box(Modifier.fillMaxWidth().celda(i, archivos.size).then(mueve())) { FilaArchivo(a, obras.ocupada("enlace")) { manda(a.url) } } }
        }
        item("archivo") {
            val nombre = envio
            if (nombre != null) Bloque(Modifier.fillMaxWidth().animateContentSize()) { EnvioEnCurso(nombre, enviando.avance) { envioIpk.cancela() } }
            else Bloque(Modifier.fillMaxWidth().animateContentSize(), stringResource(R.string.lis_ipk_del_movil)) {
                Text(stringResource(R.string.lis_ipk_del_movil_sub), style = MaterialTheme.typography.bodySmall, color = p.suave)
                BotonO(stringResource(R.string.lis_ipk_archivo)) { selector.launch(arrayOf("*/*")) }
            }
        }
    }
}

internal class Elegido(val uri: Uri, val nombre: String, val tam: Long, val deFuera: Boolean)
internal class Meta(val nombre: String, val tam: Long)

/** Nombre y tamaño de un archivo ajeno, leídos fuera del hilo principal. Es texto de otro: se limpia y se acota. null si no se puede leer (borrado, permiso perdido). */
internal fun leeArchivo(c: android.content.Context, uri: Uri): Meta? = try {
    var nombre: String? = null; var tam = -1L
    runCatching { c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) { nombre = it.getString(0); tam = if (it.isNull(1)) -1 else it.getLong(1) } } }
    c.contentResolver.openAssetFileDescriptor(uri, "r")!!.use { if (tam < 0) tam = it.length }
    val limpio = (nombre ?: uri.lastPathSegment).orEmpty().substringAfterLast('/').filter { !it.isISOControl() && it != '\u202E' }.trim().take(120)
    if (limpio.isEmpty()) null else Meta(limpio, tam.coerceIn(0, 1L shl 40))
} catch (e: Exception) { null }

@Composable
private fun FilaArchivo(a: ArchivoIpk, ocupado: Boolean, al: () -> Unit) {
    val p = LocalPaleta.current
    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(a.nombre, style = MaterialTheme.typography.titleMedium, color = p.texto)
        if (a.tam > 0) Text(peso(a.tam), style = MaterialTheme.typography.bodySmall, color = p.suave)
        BotonO(stringResource(R.string.lis_ipk_instalar), tono = Tono.FUERTE, activo = !ocupado, al = al)
    }
}

/** El envío de un archivo del móvil: avance y cancelar. */
@Composable
internal fun EnvioEnCurso(nombre: String, avance: Float, cancela: () -> Unit) {
    val p = LocalPaleta.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.lis_ipk_envia, nombre), style = MaterialTheme.typography.titleMedium, color = p.texto)
        val barra = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp))
        if (avance > 0f) LinearProgressIndicator(progress = { avance }, barra, color = p.acento, trackColor = p.acentoSuave)
        else LinearProgressIndicator(barra, color = p.acento, trackColor = p.acentoSuave)
        Text(stringResource(R.string.lis_pct, (avance * 100).toInt()), style = MaterialTheme.typography.bodySmall, color = p.suave)
        BotonO(stringResource(R.string.lis_cancelar), al = cancela)
    }
}

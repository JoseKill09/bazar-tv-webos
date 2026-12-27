package tv.bazar.android.tienda

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import tv.bazar.android.tema.LocalPaleta
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import coil.size.Size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer
import tv.bazar.android.R
import java.io.IOException

/* Lo que comparten el catálogo, las listas y el marco: el icono de una app y el «instalar» con sus avisos. */

private const val TOPE_BYTES = 6L * 1024 * 1024
private const val TOPE_DATA = 400_000
private const val TOPE_SVG = 512L * 1024
private const val TOPE_DATA_CAPTURA = 6_000_000

/** Solo https o data:image/…; las demás direcciones (http, file, content…) no se piden nunca. */
internal fun urlSegura(url: String, topeData: Int = TOPE_DATA) = url.startsWith("https://", true) && url.length <= 2048 && !haciaRedPrivada(url) || url.startsWith("data:image/", true) && url.length <= topeData
/** La dirección es una IP de casa, de loopback o reservada, con la forma que sea (los nombres se comprueban al conectar, en el cargador de imágenes). */
private fun haciaRedPrivada(url: String): Boolean = tv.bazar.android.nucleo.Url.parse(url)?.let { tv.bazar.android.nucleo.Destinos.privada(it.hostname) } ?: true
internal fun urlCaptura(url: String) = urlSegura(url, TOPE_DATA_CAPTURA)

/** Los textos de los repositorios son ajenos: sin caracteres de control ni de dirección y con tope. */
internal fun limpia(texto: String, max: Int): String {
    val t = if (texto.length > max) texto.take(max).trimEnd().trimEnd('…', '.', ' ') + "…" else texto
    return buildString(t.length) { for (c in t) if (c == '\n' || c == '\t' || (c >= ' ' && c != '\u007f' && c !in '‪'..'‮' && c !in '⁦'..'⁩' && c !in '\u0080'..'\u009f')) append(c) }
}

/** Limita lo que descarga una imagen: solo https y sin pasar de [TOPE_BYTES], vengan o no con tamaño. */
private class Limitado(private val d: ResponseBody) : ResponseBody() {
    private val tope = if (d.contentType()?.subtype?.contains("svg", true) == true) TOPE_SVG else TOPE_BYTES
    override fun contentType() = d.contentType()
    override fun contentLength() = d.contentLength()
    override fun source(): BufferedSource = object : ForwardingSource(d.source()) {
        var n = 0L
        override fun read(sink: Buffer, byteCount: Long): Long { val r = super.read(sink, byteCount); if (r > 0) { n += r; if (n > tope) throw IOException("imagen demasiado grande") }; return r }
    }.buffer()
}

/** Coil 2 no lee data:…, así que lo hacemos aquí: base64 o texto, con el mismo tope que las descargas. */
private class DatosFetcher(private val uri: android.net.Uri, private val opciones: coil.request.Options) : coil.fetch.Fetcher {
    override suspend fun fetch(): coil.fetch.FetchResult {
        val u = uri.toString(); val coma = u.indexOf(','); if (coma < 0) throw IOException("data: sin datos")
        val cab = u.substring(5, coma); val resto = u.substring(coma + 1)
        val bytes = if (cab.endsWith(";base64", true)) android.util.Base64.decode(resto, android.util.Base64.DEFAULT) else android.net.Uri.decode(resto).toByteArray()
        val mime = cab.substringBefore(';').ifEmpty { null }
        if (bytes.size > (if (mime?.contains("svg", true) == true) TOPE_SVG else TOPE_BYTES)) throw IOException("imagen demasiado grande")
        return coil.fetch.SourceResult(coil.decode.ImageSource(Buffer().write(bytes), opciones.context), mime, coil.decode.DataSource.MEMORY)
    }
    class Fabrica : coil.fetch.Fetcher.Factory<android.net.Uri> {
        override fun create(data: android.net.Uri, options: coil.request.Options, imageLoader: ImageLoader) = if (data.scheme.equals("data", true)) DatosFetcher(data, options) else null
    }
}

private var cargador: ImageLoader? = null
internal fun cargadorDe(c: Context): ImageLoader = cargador ?: ImageLoader.Builder(c.applicationContext.also { com.caverock.androidsvg.SVG.setInternalEntitiesEnabled(false) })
    // Sin direcciones privadas ni en la dirección ni en las redirecciones ni tras resolver el nombre; sin proxy, que resolvería el nombre fuera
    .okHttpClient(OkHttpClient.Builder().socketFactory(tv.bazar.android.nucleo.Destinos.Sockets()).proxy(java.net.Proxy.NO_PROXY).addNetworkInterceptor(Interceptor { cadena ->
        val p = cadena.request(); if (!p.isHttps) throw IOException("solo https")
        val r = cadena.proceed(p); val cuerpo = r.body ?: return@Interceptor r
        if (cuerpo.contentLength() > (if (cuerpo.contentType()?.subtype?.contains("svg", true) == true) TOPE_SVG else TOPE_BYTES)) { r.close(); throw IOException("imagen demasiado grande") }
        r.newBuilder().body(Limitado(cuerpo)).build()
    }).build())
    .components { add(DatosFetcher.Fabrica()); add(SvgDecoder.Factory()) }.crossfade(false).build().also { cargador = it }

/** Si la app sale dos veces en pantalla, solo una de las dos lleva el icono compartido: las claves no pueden repetirse. */
internal val LocalVuela = androidx.compose.runtime.staticCompositionLocalOf { true }

/** Seis a ocho tonos apagados que casan con el tema: la inicial de las apps sin icono va sobre uno de ellos, siempre el mismo para el mismo id. */
internal val TonosMonograma = listOf(Color(0xFF2F5D50), Color(0xFF3B4F7A), Color(0xFF6A4C7D), Color(0xFF7A4B3A), Color(0xFF55603A), Color(0xFF2F6475), Color(0xFF7A3F5A), Color(0xFF565B73))
internal fun tonoDe(id: String) = TonosMonograma[(id.hashCode().toLong() and 0x7fffffff).toInt() % TonosMonograma.size]

/** El icono ya listo (memoria, disco o red) de la primera fuente que sirva; null mientras llega o si ninguna sirve. [fallo] dice que no hay manera. */
@Composable
internal fun recuerdaIcono(icono: String, respaldo: String = ""): Pair<IconoListo?, Boolean> {
    val c = LocalContext.current
    val fuentes = remember(icono, respaldo) { listOf(icono, respaldo).filter(::urlSegura).distinct() }
    var listo by remember(fuentes) { mutableStateOf(fuentes.firstNotNullOfOrNull { CacheIconos.enMemoria(it) }) }
    var fallo by remember(fuentes) { mutableStateOf(fuentes.isEmpty()) }
    if (listo == null && !fallo) LaunchedEffect(fuentes) { for (u in fuentes) { val r = CacheIconos.obten(c, u); if (r != null) { listo = r; return@LaunchedEffect } }; fallo = true }
    return listo to fallo
}

/**
 * Icono de una app. Con dibujo a sangre se pinta sin fondo; con transparencia, sobre un color suave sacado del propio dibujo y con margen, sin letra detrás.
 * Sin icono (o si falla) sale la inicial sobre uno de los tonos de [TonosMonograma]. [respaldo] es el icono de la tele, por si el del catálogo no está.
 */
@Composable
fun Icono(id: String, titulo: String, icono: String, modifier: Modifier = Modifier, respaldo: String = "") {
    val (listo, fallo) = recuerdaIcono(icono, respaldo); val p = LocalPaleta.current
    val alfa by animateFloatAsState(if (listo != null) 1f else 0f, tween(140), label = "icono")
    val fondo by animateColorAsState(listo?.takeIf { !it.sangre }?.fondo ?: if (listo != null) Color.Transparent else if (fallo) tonoDe(id) else p.realce, tween(140), label = "fondo")
    androidx.compose.foundation.layout.Box(modifier.volable(id, titulo, icono, respaldo).clip(RoundedCornerShape(percent = 22)).background(fondo), Alignment.Center) {
        if (fallo && listo == null) Monograma(id, titulo)
        if (listo != null) Image(
            listo.imagen, null, Modifier.fillMaxSize(if (listo.sangre) 1f else .72f).graphicsLayer { this.alpha = alfa }, contentScale = if (listo.sangre) ContentScale.Crop else ContentScale.Fit, filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium,
        )
    }
}

@Composable
private fun Monograma(id: String, titulo: String) = BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) {
    val lado = if (constraints.hasBoundedWidth) maxWidth else 40.dp
    val letra = remember(id, titulo) { val t = titulo.trim().ifEmpty { id }; if (t.isEmpty()) "?" else String(Character.toChars(t.codePointAt(0))).uppercase() }
    Text(letra, Modifier.testTag("recortable"), color = Color(0xFFF2F4F7), fontSize = with(LocalDensity.current) { (lado * .46f).toSp() }, fontWeight = FontWeight.Bold)
}

/** La insignia de «necesita root»: un # de consola en un cuadrado. Siempre visible; [avisa] la pone en ámbar cuando la tele no tiene root. */
@Composable
fun InsigniaRoot(modifier: Modifier = Modifier, avisa: Boolean = false, tam: androidx.compose.ui.unit.Dp = 18.dp) {
    val p = LocalPaleta.current; val tinta = if (avisa) p.aviso else p.suave; val d = androidx.compose.ui.res.stringResource(R.string.cat_root_desc)
    androidx.compose.foundation.Canvas(modifier.size(tam).semantics { contentDescription = d }) {
        val u = size.minDimension / 24f; val t = androidx.compose.ui.graphics.drawscope.Stroke(1.8f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawRoundRect(tinta, androidx.compose.ui.geometry.Offset(1.5f * u, 1.5f * u), androidx.compose.ui.geometry.Size(21f * u, 21f * u), androidx.compose.ui.geometry.CornerRadius(6f * u), style = t)
        for (x in listOf(9.5f, 14.5f)) drawLine(tinta, androidx.compose.ui.geometry.Offset(x * u, 6.5f * u), androidx.compose.ui.geometry.Offset((x - 1.2f) * u, 17.5f * u), 1.8f * u, androidx.compose.ui.graphics.StrokeCap.Round)
        for (y in listOf(9.5f, 14.5f)) drawLine(tinta, androidx.compose.ui.geometry.Offset(6.5f * u, y * u), androidx.compose.ui.geometry.Offset(17.5f * u, (y - .4f) * u), 1.8f * u, androidx.compose.ui.graphics.StrokeCap.Round)
    }
}

/** La hoja inferior de la app: lo que hay que saber, un botón y «Cancelar». Con [cierraAlAceptar] = false quien la usa decide cuándo se va ([cerrando]). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HojaConfirma(
    titulo: String, texto: String, aceptar: String, alAceptar: () -> Unit, alCerrar: () -> Unit,
    tono: Tono = Tono.NEUTRO, cierraAlAceptar: Boolean = true, cerrando: Boolean = false, ocupada: Boolean = false, nota: String? = null,
) {
    val hoja = rememberModalBottomSheetState(skipPartiallyExpanded = true); val alcance = rememberCoroutineScope()
    LaunchedEffect(cerrando) { if (cerrando) { hoja.hide(); alCerrar() } }
    fun cierra(luego: () -> Unit) { alcance.launch { hoja.hide() }.invokeOnCompletion { alCerrar(); luego() } }
    ModalBottomSheet(alCerrar, sheetState = hoja, containerColor = MaterialTheme.colorScheme.surfaceContainer, contentColor = MaterialTheme.colorScheme.onSurface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp), Arrangement.spacedBy(12.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleLarge)
            Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (nota != null) Text(nota, style = MaterialTheme.typography.bodyMedium, color = LocalPaleta.current.peligro)
            Spacer(Modifier.height(4.dp))
            Boton(aceptar, Modifier.fillMaxWidth(), tono, activo = !ocupada) { if (cierraAlAceptar) cierra(alAceptar) else alAceptar() }
            Boton(androidx.compose.ui.res.stringResource(R.string.cat_cancelar), Modifier.fillMaxWidth(), Tono.TEXTO, activo = !ocupada) { cierra {} }
        }
    }
}

/** Qué permiso se está pidiendo y los que ya se dieron en esta misma instalación. */
private data class Hoja(val tipo: FalloTienda.Tipo, val id: String, val origen: String?, val huella: Boolean = false, val root: Boolean = false, val otro: Boolean = false)

/** Instala y encadena las hojas que hagan falta, en el orden de la tienda: origen, root y huella. Los permisos ya dados se acumulan. */
private class Instalador(val tienda: Tienda, val alcance: kotlinx.coroutines.CoroutineScope) : Instalar {
    lateinit var c: Context; lateinit var avisos: Avisos; var reconecta: tv.bazar.android.marco.Reconectar? = null
    var hoja by mutableStateOf<Hoja?>(null); var cerrando by mutableStateOf(false); var ocupada by mutableStateOf(false)
    override fun invoke(id: String, origen: String?) = intenta(Hoja(FalloTienda.Tipo.OTRO, id, origen))
    fun acepta(h: Hoja) = intenta(when (h.tipo) { FalloTienda.Tipo.ORIGEN -> h.copy(otro = true); FalloTienda.Tipo.ROOT -> h.copy(root = true); else -> h.copy(huella = true) })
    private fun intenta(p: Hoja) { alcance.launch {
        ocupada = true
        try {
            tienda.instala(p.id, p.origen, p.huella, p.root, p.otro)
            val t = tienda.estado.value.apps.firstOrNull { it.id == p.id }?.titulo ?: p.id
            avisos.di(c.getString(R.string.cat_en_cola, limpia(t, 60)), false); cierra()
        } catch (e: CancellationException) { throw e
        } catch (e: FalloTienda) {
            when (e.tipo) {
                FalloTienda.Tipo.ORIGEN, FalloTienda.Tipo.ROOT, FalloTienda.Tipo.SIN_HUELLA -> hoja = p.copy(tipo = e.tipo)
                else -> { avisos.di(e.message?.takeIf { it.isNotBlank() } ?: c.getString(R.string.cat_error), true); reconecta?.pide(e.tipo); cierra() }
            }
        } finally { ocupada = false }
    } }
    fun cierra() { if (hoja != null) cerrando = true }
    fun cerrada() { hoja = null; cerrando = false }
}

/** Pide lo que haga falta (root, sin huella) antes de poner una app en cola, y avisa del resultado con [LocalAvisos]. Vale para instalar y para actualizar. */
fun interface Instalar { operator fun invoke(id: String, origen: String?) }
@Composable
fun recuerdaInstalar(tienda: Tienda): Instalar {
    val c = LocalContext.current; val avisos = LocalAvisos.current; val alcance = rememberCoroutineScope()
    val i = remember(tienda) { Instalador(tienda, alcance) }
    val reconecta = tv.bazar.android.marco.LocalReconectar.current
    SideEffect { i.c = c; i.avisos = avisos; i.reconecta = reconecta }
    i.hoja?.let { h ->
        val app = i.tienda.estado.value.apps.firstOrNull { it.id == h.id }
        val (titulo, texto, nota) = when (h.tipo) {
            FalloTienda.Tipo.ORIGEN -> Triple(c.getString(R.string.cat_origen_titulo), if (app == null || app.origenAnterior.isBlank()) c.getString(R.string.cat_origen_sin_dato) else c.getString(R.string.cat_origen_texto, limpia(app.origenAnterior, 60), limpia(app.repo.ifBlank { "?" }, 60)), null)
            FalloTienda.Tipo.ROOT -> Triple(c.getString(R.string.cat_root_titulo), c.getString(R.string.cat_root_texto), c.getString(R.string.cat_root_riesgo))
            else -> Triple(c.getString(R.string.cat_huella_titulo), c.getString(R.string.cat_huella_texto), null)
        }
        HojaConfirma(titulo, texto, c.getString(R.string.cat_instalar_igual), { i.acepta(h) }, i::cerrada, cierraAlAceptar = false, cerrando = i.cerrando, ocupada = i.ocupada, nota = nota)
    }
    return i
}

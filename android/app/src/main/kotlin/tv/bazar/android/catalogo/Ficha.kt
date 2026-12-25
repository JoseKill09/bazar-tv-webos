package tv.bazar.android.catalogo

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import tv.bazar.android.R
import tv.bazar.android.nucleo.Catalogo
import tv.bazar.android.tema.LocalPaleta
import tv.bazar.android.tienda.App
import tv.bazar.android.tienda.Bloque
import tv.bazar.android.tienda.Boton
import tv.bazar.android.tienda.Categoria
import tv.bazar.android.tienda.Fase
import tv.bazar.android.tienda.Ficha
import tv.bazar.android.tienda.HojaConfirma
import tv.bazar.android.tienda.Icono
import tv.bazar.android.tienda.InsigniaRoot
import tv.bazar.android.tienda.Nivel
import tv.bazar.android.tienda.Novedades
import tv.bazar.android.tienda.Origen
import tv.bazar.android.tienda.TIENDA
import tv.bazar.android.tienda.Tarea
import tv.bazar.android.tienda.Tienda
import tv.bazar.android.tienda.Tono
import tv.bazar.android.tienda.cargadorDe
import tv.bazar.android.tienda.limpia
import tv.bazar.android.tienda.recuerdaIcono
import tv.bazar.android.tienda.recuerdaInstalar
import tv.bazar.android.tienda.tonoDe
import tv.bazar.android.tienda.urlCaptura

/** Cómo se abre un enlace; las pruebas lo cambian. Por defecto, el navegador, y solo si es https. */
internal val LocalAbreEnlace = staticCompositionLocalOf<((String) -> Unit)?> { null }
internal fun esHttps(url: String): Boolean { val u = Uri.parse(url); return u.scheme.equals("https", true) && !u.host.isNullOrBlank() && u.userInfo.isNullOrEmpty() && url.none { it.isWhitespace() || it < ' ' } }
private fun abreNavegador(c: Context, url: String) { if (esHttps(url)) try { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)) } catch (_: Exception) {} }

private sealed interface Carga { data object Cargando : Carga; data class Lista(val ficha: Ficha) : Carga; data class Fallo(val texto: String) : Carga }
private sealed interface Nov { data object Cargando : Nov; data class Lista(val n: Novedades) : Nov; data object Fallo : Nov }
private fun v(s: String) = limpia(s, 24).let { if (it.isNotEmpty() && it[0].isDigit()) "v$it" else it }
private const val LINEAS = 6
private const val LINEAS_NOVEDADES = 5

/**
 * La ficha de una app. Desde ella se puede saltar a la original de un fork o a sus forks: las fichas van apiladas aquí dentro
 * (atrás de la tele o del sistema vuelve a la anterior y, de la primera, a [alVolver]).
 */
@Composable
fun FichaApp(tienda: Tienda, id: String, margen: PaddingValues, alVolver: () -> Unit) {
    var pila by rememberSaveable(id) { mutableStateOf("") }
    val ids = remember(pila) { pila.split('\n').filter { it.isNotEmpty() } }
    val actual = ids.lastOrNull() ?: id
    val atras: () -> Unit = { if (ids.isNotEmpty()) { pila = ids.dropLast(1).joinToString("\n") } else { alVolver() } }
    // Ver el catálogo de una categoría: se deja pedido y se cierra toda la pila de fichas
    val verCategoria: (Categoria) -> Unit = { cat -> peticionCategoria = cat; alVolver() }
    BackHandler(enabled = ids.isNotEmpty()) { atras() }
    androidx.compose.runtime.key(actual) { FichaContenido(tienda, actual, margen, { pila = (ids + it).joinToString("\n") }, verCategoria, atras) }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun FichaContenido(tienda: Tienda, id: String, margen: PaddingValues, abreOtra: (String) -> Unit, verCategoria: (Categoria) -> Unit, alVolver: () -> Unit) {
    val estado by tienda.estado.collectAsState(); val p = LocalPaleta.current
    val c = LocalContext.current; val acciones = recuerdaAcciones(); val instalar = recuerdaInstalar(tienda)
    val abre = LocalAbreEnlace.current ?: { u: String -> abreNavegador(c, u) }
    var intento by remember { mutableIntStateOf(0) }
    // Al instalar o quitar cambia lo recomendado: se vuelve a leer sin vaciar la pantalla
    val puesta = estado.apps.firstOrNull { it.id == id }?.instalada
    val carga by produceState<Carga>(Carga.Cargando, id, intento, puesta) {
        if (value !is Carga.Lista) value = Carga.Cargando
        value = try { Carga.Lista(tienda.ficha(id)) } catch (e: CancellationException) { throw e } catch (e: Exception) { value as? Carga.Lista ?: Carga.Fallo(mensajeDe(c, e)) }
    }
    val ficha = (carga as? Carga.Lista)?.ficha
    val app = estado.apps.firstOrNull { it.id == id } ?: ficha?.app
    var origen by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var confirma by rememberSaveable { mutableIntStateOf(0) }
    var visor by rememberSaveable { mutableIntStateOf(-1) }
    var menu by remember { mutableIntStateOf(0) }
    val lista = rememberLazyListState(); val umbral = with(LocalDensity.current) { 110.dp.toPx() }; val tramoBarra = with(LocalDensity.current) { 28.dp.toPx() }
    val recogida by remember { derivedStateOf { lista.firstVisibleItemIndex > 0 || lista.firstVisibleItemScrollOffset > umbral } }
    val o = ficha?.origenes?.let { os -> os.firstOrNull { it.clave == (origen ?: ficha.elegido) } ?: os.firstOrNull() }
    val titulo = remember(app?.titulo) { limpia(app?.titulo ?: "", 100) }

    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        if (app == null) {
            Column(Modifier.fillMaxSize().padding(top = margen.calculateTopPadding() + 72.dp, start = 24.dp, end = 24.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                val f = carga as? Carga.Fallo
                Text(if (f != null) f.texto.ifBlank { stringResource(R.string.cat_ficha_error) } else stringResource(R.string.cat_cargando), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (f != null) Boton(stringResource(R.string.cat_reintentar), tono = Tono.SUAVE, chico = true) { intento++ }
            }
        } else {
            val tarea = estado.tareas.firstOrNull { it.id == id && !it.fin }
            var recuerda by remember { mutableStateOf<Tarea?>(null) }
            LaunchedEffect(tarea) { if (tarea != null) recuerda = tarea else if (recuerda != null) { delay(1500); recuerda = null } }
            // Si la tarea ya acabó pero la app aún no lo refleja, la barra se queda llena un momento en vez de volver a «Instalar»
            val enCurso = tarea ?: recuerda?.takeIf { r -> if (r.quita) app.instalada.isNotEmpty() else app.instalada.isEmpty() || app.actualiza }
            val instalada = app.instalada.isNotEmpty(); val esTienda = id == TIENDA
            val otro = ficha != null && o != null && o.clave != ficha.elegido
            val sePuede = o?.sePuede ?: app.sePuede
            val instalaAlgo = !instalada || app.actualiza || otro
            val pideRoot = o?.root ?: app.root; val avisaRoot = estado.avisaRoot(pideRoot) && !instalada
            val (icono, _) = recuerdaIcono(app.icono); val tono = icono?.tono ?: tonoDe(app.id)

            // La luz de la cabecera: el color del propio icono, que se va con el desplazamiento
            Box(Modifier.fillMaxSize().drawBehind {
                val sube = if (lista.firstVisibleItemIndex == 0) lista.firstVisibleItemScrollOffset.toFloat() else Float.MAX_VALUE
                val alto = 340.dp.toPx(); if (sube < alto) drawRect(Brush.verticalGradient(listOf(tono.copy(alpha = if (p.oscura) .30f else .24f), Color.Transparent), startY = -sube, endY = alto - sube), Offset(0f, 0f), androidx.compose.ui.geometry.Size(size.width, alto))
            })
            val forks = remember(app.forks, estado.apps) { app.forks.mapNotNull { f -> estado.apps.firstOrNull { it.id == f } }.take(30) }
            LazyColumn(Modifier.fillMaxSize().widthIn(max = 720.dp), lista, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = margen.calculateTopPadding() + 56.dp, bottom = margen.calculateBottomPadding() + 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item(key = "cab") {
                    Bloque {
                        Row(Modifier.fillMaxWidth().graphicsLayer { if (lista.firstVisibleItemIndex == 0) { val f = (lista.firstVisibleItemScrollOffset / 360f).coerceIn(0f, 1f); alpha = 1f - f * .8f; translationY = lista.firstVisibleItemScrollOffset * .2f } else alpha = 0f }, Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                            Icono(app.id, titulo, app.icono, Modifier.size(92.dp))
                            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                                Text(titulo, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
                                if (app.autor.isNotBlank()) Text(limpia(app.autor, 40), style = MaterialTheme.typography.bodyMedium, color = p.suave, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    CategoriaPulsable(app.cat, verCategoria)
                                    val resto = listOfNotNull((o?.version ?: app.version).let(::v).ifEmpty { null }, (o?.tam ?: app.tam).takeIf { it > 0 }?.let { Formatter.formatShortFileSize(c, it) }).joinToString(" · ")
                                    if (resto.isNotEmpty()) Text(resto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (instalada) Text(stringResource(R.string.cat_tienes, v(app.instalada)), style = MaterialTheme.typography.bodyMedium, color = p.acento)
                                // Se sigue un origen y no se cambia sin preguntar; pero si otro tiene una versión mayor, se dice
                                val otraNueva = instalada && !app.actualiza && !esTienda && !otro && ficha?.origenes?.any { it.sePuede && !it.root && Catalogo.compara(it.version, app.instalada) > 0 } == true
                                if (otraNueva) Text(stringResource(R.string.cat_mas_nueva), style = MaterialTheme.typography.bodySmall, color = p.suave)
                            }
                        }
                        Etiquetas(app, pideRoot, estado.avisaRoot(pideRoot), o?.nivel)
                        val etiqueta = when {
                            enCurso != null -> textoFase(enCurso)
                            !sePuede -> stringResource(R.string.cat_b_no_compatible)
                            !instalada && avisaRoot -> stringResource(R.string.cat_instalar_igual)
                            !instalada -> stringResource(R.string.cat_b_instalar)
                            otro -> stringResource(R.string.cat_b_instalar_v, v(o!!.version))
                            app.actualiza -> stringResource(R.string.cat_b_actualizar)
                            else -> stringResource(R.string.cat_b_abrir)
                        }
                        val fraccion = enCurso?.let { Avance.de(it) }
                        // Activo desde el primer momento: no depende de que la ficha haya terminado de cargar (si tarda o falla, instalar sigue valiendo)
                        if (!(esTienda && !instalaAlgo && enCurso == null)) BotonPrincipal(etiqueta, fraccion, enCurso != null, activo = enCurso != null || sePuede, tono = if (avisaRoot && instalaAlgo) Tono.AVISO else Tono.FUERTE) {
                            if (instalaAlgo) instalar(id, if (otro) o!!.clave else null) else acciones.lanza(R.string.cat_ok_abriendo) { tienda.abre(id) }
                        }
                        if (tarea != null && tarea.cancelable) Boton(stringResource(R.string.cat_b_cancelar_tarea), Modifier.align(Alignment.CenterHorizontally), Tono.TEXTO, chico = true) { acciones.lanza { tienda.cancela(tarea.n) } }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (instalada && instalaAlgo && !esTienda) Boton(stringResource(R.string.cat_b_abrir), tono = Tono.NEUTRO, chico = true) { acciones.lanza(R.string.cat_ok_abriendo) { tienda.abre(id) } }
                            if (ficha != null && ficha.anterior.isNotEmpty() && instalada) Boton(stringResource(R.string.cat_b_volver_a, v(ficha.anterior)), tono = Tono.NEUTRO, chico = true) { confirma = 2 }
                            if (instalada && !esTienda) Boton(stringResource(R.string.cat_b_desinstalar), tono = Tono.PELIGRO, chico = true) { confirma = 1 }
                        }
                        if (o != null && !o.sePuede) Aviso(stringResource(R.string.cat_av_incompatible))
                        else if (avisaRoot) Aviso(stringResource(R.string.cat_av_root))
                        else if (o != null && o.root && estado.conRoot) Nota(stringResource(R.string.cat_av_root_nota))
                        if (o != null && !o.verificable) Aviso(stringResource(R.string.cat_av_huella))
                        ficha?.noCabe?.takeIf { it.clave == o?.clave }?.let { nc -> Aviso(if (nc.ocupa > 0) stringResource(R.string.cat_av_no_cabe_ocupa, Formatter.formatShortFileSize(c, nc.ocupa), Formatter.formatShortFileSize(c, nc.libre)) else stringResource(R.string.cat_av_no_cabe_descarga, Formatter.formatShortFileSize(c, nc.descarga), Formatter.formatShortFileSize(c, nc.libre))) }
                        if (app.sinMantener()) Aviso(sinMantenerTexto(c, app))
                        if (app.cambiaOrigen) {
                            val repo = limpia(app.repo.ifBlank { "?" }, 60)
                            Aviso(if (app.origenAnterior.isBlank()) stringResource(R.string.cat_av_otro_repo_sin_dato, repo) else stringResource(R.string.cat_av_otro_repo, repo, limpia(app.origenAnterior, 60)))
                            Boton(stringResource(R.string.cat_b_otro_repo), tono = Tono.NEUTRO, chico = true) { instalar(id, null) }
                        }
                        if (app.matriz.isNotEmpty() || app.matrizUrl.isNotEmpty()) EsFork(app, estado.apps.firstOrNull { it.id == app.matriz }, abre, abreOtra)
                    }
                }
                val capturas = ficha?.capturas?.filter(::urlCaptura)?.take(12).orEmpty()
                if (capturas.isNotEmpty()) item(key = "capturas") { Bloque(titulo = stringResource(R.string.cat_capturas)) { Capturas(capturas) { visor = it } } }
                item(key = "desc") {
                    Bloque(titulo = stringResource(R.string.cat_descripcion)) {
                        when {
                            ficha == null && carga !is Carga.Fallo -> Esqueleto()
                            else -> { val t = limpia((ficha?.larga?.ifBlank { null } ?: app.resumen).trim(), 6000); if (t.isBlank()) Text(stringResource(R.string.cat_sin_descripcion), color = MaterialTheme.colorScheme.onSurfaceVariant) else Plegable(t, abre) }
                        }
                    }
                }
                if (ficha != null && o != null && !esTienda) item(key = "nov") { SeccionNovedades(tienda, id, o.clave, abre) }
                if (ficha != null && ficha.origenes.isNotEmpty()) item(key = "orig") { Bloque(titulo = stringResource(if (ficha.origenes.size > 1 || forks.isNotEmpty()) R.string.cat_version_titulo else R.string.cat_origen_unico_titulo)) { Origenes(ficha.origenes, o, ficha.elegido, estado.conRoot, forks, abreOtra) { origen = it } } }
                if (app.descargas > 0 || ficha?.descargasVersion.orZero() > 0 || app.estrellas > 0 || app.actividad > 0) item(key = "datos") { Bloque(titulo = stringResource(R.string.cat_datos)) { Datos(app, ficha?.descargasVersion.orZero()) } }
                if (o != null && esHttps(o.fuente)) item(key = "codigo") { Bloque { BotonCodigo(o.fuente) { abre(o.fuente) } } }
            }
            if (confirma == 1) HojaConfirma(stringResource(R.string.cat_des_titulo, titulo), stringResource(R.string.cat_des_texto), stringResource(R.string.cat_b_desinstalar), { acciones.lanza(R.string.cat_ok_desinstalando) { tienda.desinstala(id) } }, { confirma = 0 }, Tono.PELIGRO)
            if (confirma == 2 && ficha != null) HojaConfirma(stringResource(R.string.cat_ant_titulo, v(ficha.anterior)), stringResource(R.string.cat_ant_texto), stringResource(R.string.cat_b_volver), { acciones.lanza(R.string.cat_ok_anterior) { tienda.vuelveALaAnterior(id) } }, { confirma = 0 })
            if (visor >= 0) { val cs = ficha?.capturas?.filter(::urlCaptura)?.take(12).orEmpty(); if (cs.isNotEmpty()) Visor(cs, visor) { visor = -1 } }
        }
        // La barra de arriba: atrás, el nombre cuando la cabecera ya se ha recogido y el menú. Su fondo sube con el desplazamiento: nada pasa por detrás sin tapar
        val titular by animateFloatAsState(if (recogida) 1f else 0f, tween(180), label = "barra")
        Row(
            Modifier.fillMaxWidth().drawBehind {
                val k = if (lista.firstVisibleItemIndex > 0) 1f else (lista.firstVisibleItemScrollOffset / tramoBarra).coerceIn(0f, 1f)
                drawRect(p.fondo.copy(alpha = k)); drawRect(Brush.verticalGradient(listOf(p.fondo.copy(alpha = k), Color.Transparent), startY = size.height, endY = size.height + 14.dp.toPx()), Offset(0f, size.height), androidx.compose.ui.geometry.Size(size.width, 14.dp.toPx()))
            }.padding(top = margen.calculateTopPadding()).height(56.dp).padding(horizontal = 4.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
        ) {
            BotonIcono(Glifo.ATRAS, stringResource(R.string.cat_atras), al = alVolver)
            Text(titulo, Modifier.weight(1f).graphicsLayer { alpha = titular }.testTag("recortable"), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (app != null) Box {
                BotonIcono(Glifo.MAS, stringResource(R.string.cat_mas)) { menu = 1 }
                DropdownMenu(menu != 0, { menu = 0 }) {
                    if (menu == 2) for (k in Categoria.entries) DropdownMenuItem({ Text(nombreDe(c, k), color = if (k == app.cat) p.acento else p.texto) }, { menu = 0; acciones.lanza(R.string.cat_ok_categoria) { tienda.categoria(id, k) } }, trailingIcon = { if (k == app.cat) Glifo(Glifo.CHECK, p.acento, Modifier.size(20.dp)) })
                    else {
                        if (app.instalada.isNotEmpty() && id != TIENDA) DropdownMenuItem({ Text(stringResource(if (app.fijada) R.string.cat_m_desfijar else R.string.cat_m_fijar)) }, { menu = 0; acciones.lanza(if (app.fijada) R.string.cat_ok_desfijada else R.string.cat_ok_fijada) { tienda.fija(id, !app.fijada) } })
                        DropdownMenuItem({ Text(stringResource(if (app.oculta) R.string.cat_m_mostrar else R.string.cat_m_ocultar)) }, { menu = 0; acciones.lanza(if (app.oculta) R.string.cat_ok_visible else R.string.cat_ok_oculta) { tienda.oculta(id, !app.oculta) } })
                        DropdownMenuItem({ Text(stringResource(R.string.cat_m_categoria)) }, { menu = 2 })
                    }
                }
            }
        }
    }
}

private fun Int?.orZero() = this ?: 0

/** «Sin cambios desde 2023. Puede que no funcione.» o, si está archivada, que su autor la dio por terminada. */
internal fun sinMantenerTexto(c: Context, a: App): String =
    if (a.archivada || a.actividad <= 0) c.getString(R.string.cat_sin_mantener_archivada)
    else c.getString(R.string.cat_sin_mantener_desde, java.util.Calendar.getInstance().apply { timeInMillis = a.actividad }.get(java.util.Calendar.YEAR).toString())

/** La categoría de la cabecera: se pulsa y lleva al catálogo filtrado por ella. */
@Composable
private fun CategoriaPulsable(cat: Categoria, al: (Categoria) -> Unit) {
    val c = LocalContext.current; val p = LocalPaleta.current; val nombre = nombreDe(c, cat); val d = stringResource(R.string.cat_ver_categoria, nombre)
    Row(
        Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = d, role = Role.Button) { al(cat) }.padding(horizontal = 2.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically,
    ) { Text(nombre, style = MaterialTheme.typography.bodyMedium, color = p.acento, fontWeight = FontWeight.SemiBold); Glifo(Glifo.ENLACE, p.acento, Modifier.size(14.dp)) }
}

/** Las etiquetas de una app: root, fork, sin mantenimiento, nueva, de quién viene y versión fijada. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Etiquetas(app: App, pideRoot: Boolean, avisaRoot: Boolean, nivel: Nivel?) {
    val p = LocalPaleta.current
    val hay = pideRoot || app.matriz.isNotEmpty() || app.matrizUrl.isNotEmpty() || app.sinMantener() || app.nueva || nivel != null || app.fijada
    if (!hay) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (pideRoot) Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) { InsigniaRoot(avisa = avisaRoot); Text(stringResource(R.string.cat_root), style = MaterialTheme.typography.labelSmall, color = if (avisaRoot) p.aviso else p.suave) }
        if (app.nueva) Pastilla(stringResource(R.string.cat_nueva), p.acento)
        if (app.matriz.isNotEmpty() || app.matrizUrl.isNotEmpty()) Pastilla(stringResource(R.string.cat_fork), p.suave)
        if (app.sinMantener()) Pastilla(stringResource(R.string.cat_sin_mantener), p.aviso)
        if (nivel != null) Pastilla(nombreNivel(nivel), if (nivel == Nivel.COMUNIDAD) p.aviso else p.suave)
        if (app.fijada) Pastilla(stringResource(R.string.cat_fijada), p.suave)
    }
}

@Composable
internal fun nombreNivel(n: Nivel) = stringResource(when (n) { Nivel.PROPIO -> R.string.cat_nivel_propio; Nivel.OFICIAL -> R.string.cat_nivel_oficial; Nivel.AUTOR -> R.string.cat_nivel_autor; Nivel.COMUNIDAD -> R.string.cat_nivel_comunidad })

/** «Es un fork de X» con el botón para ir a la original: su ficha si está en el catálogo, y si no, su página. */
@Composable
private fun EsFork(app: App, original: App?, abre: (String) -> Unit, abreOtra: (String) -> Unit) {
    val p = LocalPaleta.current; val destino = original?.titulo?.let { limpia(it, 60) } ?: stringResource(R.string.cat_fork_otro_proyecto)
    val puede = original != null || esHttps(app.matrizUrl)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.realce).padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Glifo(Glifo.FORK, p.suave, Modifier.size(20.dp))
        Text(stringResource(R.string.cat_es_fork_de, destino), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        if (puede) Boton(stringResource(R.string.cat_ver_original), tono = Tono.SUAVE, chico = true) { if (original != null) abreOtra(original.id) else abre(app.matrizUrl) }
    }
}

/** Un fork es otra app: tocarlo abre su ficha, no cambia la versión elegida. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilaFork(f: App, al: () -> Unit) {
    val titulo = remember(f.titulo) { limpia(f.titulo, 80) }; val p = LocalPaleta.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = al).heightIn(min = 56.dp).padding(vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icono(f.id, titulo, f.icono, Modifier.size(40.dp))
        Column(Modifier.weight(1f)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(titulo, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Pastilla(stringResource(R.string.cat_fork), p.suave)
            }
            val l = listOfNotNull(f.autor.takeIf { it.isNotBlank() }?.let { limpia(it, 30) }, f.version.takeIf { it.isNotBlank() }?.let(::v)).joinToString(" · ")
            if (l.isNotEmpty()) Text(l, style = MaterialTheme.typography.bodySmall, color = p.suave, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Glifo(Glifo.ENLACE, p.suave, Modifier.size(18.dp))
    }
}

/** El avance de una instalación que solo sube: si la tele manda un número menor por el camino, la barra no retrocede. */
private object Avance {
    private var n = -1; private var v = 0f
    fun de(t: Tarea): Float {
        val objetivo = when (t.fase) { Fase.ESPERA -> 0f; Fase.DESCARGANDO -> t.pct / 100f; else -> 1f }
        if (t.n != n) { n = t.n; v = 0f }
        v = maxOf(v, objetivo); return v
    }
}

/**
 * El botón principal. Con [fraccion] es una barra de progreso con el texto dentro (en dos colores según lo cubierto); sin ella, un botón lleno.
 * [tono] FUERTE es el verde de siempre; AVISO, el ámbar de «Instalar de todos modos». Desactivado cambia de color, no de transparencia.
 */
@Composable
private fun BotonPrincipal(texto: String, fraccion: Float?, enCurso: Boolean, activo: Boolean, tono: Tono = Tono.FUERTE, al: () -> Unit) {
    val p = LocalPaleta.current; val f by animateFloatAsState(fraccion ?: 1f, tween(260), label = "avance")
    val forma = RoundedCornerShape(18.dp); val lleno = if (tono == Tono.AVISO) p.aviso else p.acento; val sobre = if (tono == Tono.AVISO) p.sobreAviso else p.sobreAcento; val pista = if (tono == Tono.AVISO) p.avisoSuave else p.acentoSuave
    val base = Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(forma)
    if (!enCurso) Box(base.background(if (activo) lleno else p.realce).clickable(enabled = activo, role = Role.Button, onClick = al).semantics { if (!activo) disabled() }, Alignment.Center) {
        Text(texto, Modifier.padding(horizontal = 16.dp, vertical = 14.dp), color = if (activo) sobre else p.suave, style = MaterialTheme.typography.labelLarge)
    } else Box(base.background(pista).semantics(mergeDescendants = true) { contentDescription = texto; progressBarRangeInfo = ProgressBarRangeInfo(f, 0f..1f) }, Alignment.Center) {
        Text(texto, Modifier.padding(horizontal = 16.dp, vertical = 14.dp), color = lleno, style = MaterialTheme.typography.labelLarge)
        Box(Modifier.matchParentSize().drawWithContent { clipRect(right = size.width * f) { this@drawWithContent.drawContent() } }.background(lleno).clearAndSetSemantics { }, Alignment.Center) {
            Text(texto, Modifier.padding(horizontal = 16.dp, vertical = 14.dp), color = sobre, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable private fun Nota(texto: String) = Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Esqueleto() = Column(Modifier, Arrangement.spacedBy(8.dp)) { for (w in listOf(1f, .9f, .6f)) Box(Modifier.fillMaxWidth(w).height(14.dp).clip(RoundedCornerShape(7.dp)).background(LocalPaleta.current.realce)) }

/** El mismo texto y el mismo aspecto, sin enlaces de verdad. Compose se cierra si un enlace cae en un párrafo que maxLines deja fuera. */
private fun sinEnlaces(t: AnnotatedString): AnnotatedString = buildAnnotatedString {
    append(AnnotatedString(t.text, t.spanStyles, t.paragraphStyles))
    for (l in t.getLinkAnnotations(0, t.length)) l.item.styles?.style?.let { addStyle(it, l.start, l.end) }
}
/** [t] con «…  Mostrar más» detrás, en su mismo párrafo: así sigue en el último renglón aunque sea un punto de una lista. */
private fun conCola(t: AnnotatedString, cola: String, estilo: SpanStyle): AnnotatedString {
    val total = t.length + 3 + cola.length
    return AnnotatedString(t.text + "…  " + cola, t.spanStyles + AnnotatedString.Range(estilo, t.length + 3, total), t.paragraphStyles.map { if (it.end == t.length) it.copy(end = total) else it })
}
private fun pulsa(e: LinkAnnotation) { e.linkInteractionListener?.onClick(e) }

/**
 * La descripción: Markdown interpretado y, si pasa de [lineas] líneas, recortada con «…  Mostrar más» en la misma última línea (nunca justo tras un título suelto).
 * Se despliega al tocar el texto (fuera de un enlace) y acaba con «Mostrar menos». TalkBack tiene la acción en el propio texto.
 */
@Composable
private fun Plegable(texto: String, abre: (String) -> Unit, lineas: Int = LINEAS) {
    val p = LocalPaleta.current; val abreVivo by rememberUpdatedState(abre)
    val r = remember(texto, p) { interpretaMarkdown(texto, EstiloMd(p.acento, p.suave, p.realce) { abreVivo(it) }) }
    var abierta by rememberSaveable(texto) { mutableStateOf(false) }; var corte by remember(texto) { mutableIntStateOf(-1) }; var puedePlegar by remember(texto) { mutableStateOf(false) }
    val mas = stringResource(R.string.cat_ver_mas); val menos = stringResource(R.string.cat_ver_menos)
    val acento = SpanStyle(color = p.acento, fontWeight = FontWeight.SemiBold)
    // Plegado, los enlaces los atiende el propio toque (y TalkBack, con sus acciones); desplegado no se corta nada y son enlaces normales
    val plano = remember(r) { sinEnlaces(r.texto) }; val fin = remember(r, corte) { if (corte >= 0) sinTituloColgando(r, corte) else r.texto.length }
    val aMano = remember(r, fin, abierta) { if (abierta) emptyList() else r.texto.getLinkAnnotations(0, r.texto.length).filter { it.end <= fin } }
    val mostrado: AnnotatedString = remember(r, abierta, corte, mas, menos, p) {
        when {
            abierta -> buildAnnotatedString { append(r.texto); if (r.texto.paragraphStyles.none { it.end == r.texto.length }) append("\n"); pushStyle(acento); append(menos); pop() }
            corte >= 0 -> conCola(plano.subSequence(0, fin), mas, acento)
            else -> plano
        }
    }
    var disposicion by remember { mutableStateOf<TextLayoutResult?>(null) }
    val alterna = { abierta = !abierta; if (!abierta) corte = -1 }
    Text(
        mostrado,
        Modifier.animateContentSize().semantics { onClick(if (abierta) menos else mas) { alterna(); true }; if (aMano.isNotEmpty()) customActions = aMano.map { l -> CustomAccessibilityAction(r.texto.text.substring(l.start, l.end)) { pulsa(l.item); true } } }.testTag("recortable")
            .pointerInput(mostrado, puedePlegar, aMano) {
                detectTapGestures { pos ->
                    val l = disposicion ?: return@detectTapGestures; val donde = l.getOffsetForPosition(pos)
                    aMano.firstOrNull { donde >= it.start && donde < it.end }?.let { pulsa(it.item); return@detectTapGestures }
                    if (!puedePlegar && !abierta) return@detectTapGestures
                    if (mostrado.getLinkAnnotations(donde, donde + 1).isEmpty()) alterna()
                }
            },
        style = MaterialTheme.typography.bodyMedium, maxLines = if (abierta) Int.MAX_VALUE else lineas, overflow = TextOverflow.Clip,
        onTextLayout = { l ->
            disposicion = l
            if (!abierta) {
                if (corte < 0) { if (l.hasVisualOverflow) { puedePlegar = true; corte = (l.getLineEnd(minOf(lineas, l.lineCount) - 1, visibleEnd = true) - 10).coerceAtLeast(10) } }
                else if (l.hasVisualOverflow) corte = (corte - 3).coerceAtLeast(10)
            }
        },
    )
}

@Composable
private fun Capturas(urls: List<String>, alAbrir: (Int) -> Unit) = LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    itemsIndexed(urls, key = { i, _ -> i }) { i, u ->
        val c = LocalContext.current; var razon by remember(u) { mutableFloatStateOf(16 / 9f) }; val d = stringResource(R.string.cat_captura_n, i + 1, urls.size)
        Box(Modifier.height(180.dp).widthIn(max = 340.dp).then(Modifier.size((180 * razon).dp, 180.dp)).clip(RoundedCornerShape(14.dp)).background(LocalPaleta.current.realce).semantics { contentDescription = d }.clickable(role = Role.Button) { alAbrir(i) }) {
            AsyncImage(ImageRequest.Builder(c).data(u).size(Size(720, 720)).build(), null, cargadorDe(c), Modifier.fillMaxSize(), contentScale = ContentScale.Fit, onSuccess = { s -> val w = s.result.drawable; if (w.intrinsicHeight > 0) razon = (w.intrinsicWidth.toFloat() / w.intrinsicHeight).coerceIn(.4f, 2.4f) })
        }
    }
}

/**
 * Una versión, un origen. Con una sola: «Se instala desde X · Autor». Con varias: se elige la VERSIÓN, y de cada una ya viene la mejor fuente (autor, oficial, comunidad).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Origenes(origenes: List<Origen>, puesto: Origen?, elegido: String, conRoot: Boolean, forks: List<App>, abreFork: (String) -> Unit, alElegir: (String) -> Unit) {
    var abierto by rememberSaveable { mutableStateOf(false) }
    val otras = (origenes.size - 1).coerceAtLeast(0) + forks.size
    Column(Modifier.animateContentSize(), Arrangement.spacedBy(2.dp)) {
        // Plegado se ve solo la versión que se va a instalar: la recomendada o la que se haya elegido
        ListaOrigenes(if (abierto) origenes else listOfNotNull(puesto ?: origenes.firstOrNull()), origenes.size == 1, puesto, elegido, conRoot, alElegir)
        if (abierto) for (f in forks) FilaFork(f) { abreFork(f.id) }
        if (otras > 0) BotonMasVersiones(abierto, otras) { abierto = !abierto }
    }
}
@Composable
private fun BotonMasVersiones(abierto: Boolean, otras: Int, al: () -> Unit) = BotonDesplegar(if (abierto) stringResource(R.string.cat_versiones_menos) else stringResource(R.string.cat_versiones_mas, otras), abierto, al)
/** Una línea a todo lo ancho que abre o cierra lo que tiene encima. */
@Composable
private fun BotonDesplegar(texto: String, abierto: Boolean, al: () -> Unit) {
    val p = LocalPaleta.current; val giro by animateFloatAsState(if (abierto) 180f else 0f, label = "giro")
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = al).heightIn(min = 48.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Text(texto, style = MaterialTheme.typography.titleMedium, color = p.acento)
        Glifo(Glifo.ABAJO, p.acento, Modifier.size(18.dp).graphicsLayer { rotationZ = giro })
    }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ListaOrigenes(origenes: List<Origen>, unica: Boolean, puesto: Origen?, elegido: String, conRoot: Boolean, alElegir: (String) -> Unit) {
    val c = LocalContext.current; val p = LocalPaleta.current
    if (unica) {
        val x = origenes[0]
        Text(
            stringResource(R.string.cat_se_instala_desde, limpia(x.nombre, 60), x.nivel?.let { nombreNivel(it) } ?: stringResource(R.string.cat_nivel_desconocido)), style = MaterialTheme.typography.bodyMedium,
        )
        if (x.deFork.isNotBlank()) Text(stringResource(R.string.cat_sale_de_fork, limpia(x.deFork, 60)), style = MaterialTheme.typography.bodySmall, color = p.suave)
        return
    }
    Column(Modifier.selectableGroup(), Arrangement.spacedBy(2.dp)) {
        for (x in origenes) {
            val sel = x.clave == puesto?.clave
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).selectable(sel, role = Role.RadioButton) { alElegir(x.clave) }.heightIn(min = 56.dp).padding(vertical = 6.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Box(Modifier.size(22.dp).clip(CircleShape).background(if (sel) p.acento else p.linea), Alignment.Center) { Box(Modifier.size(if (sel) 8.dp else 18.dp).clip(CircleShape).background(if (sel) p.sobreAcento else p.bloque)) }
                Column(Modifier.weight(1f)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(v(x.version).ifEmpty { limpia(x.nombre, 60) }, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        if (x.clave == elegido) Pastilla(stringResource(R.string.cat_recomendada), p.acento)
                        if (x.deFork.isNotBlank()) Pastilla(stringResource(R.string.cat_fork), p.suave)
                        if (x.root) InsigniaRoot(avisa = !conRoot)
                        if (!x.sePuede) Pastilla(stringResource(R.string.cat_origen_no_compatible), p.peligro)
                    }
                    val l = listOfNotNull(
                        x.nivel?.let { c.getString(nivelRes(it)) }, limpia(x.nombre, 40), x.tam.takeIf { it > 0 }?.let { Formatter.formatShortFileSize(c, it) },
                        x.deFork.takeIf { it.isNotBlank() }?.let { c.getString(R.string.cat_de_fork, limpia(it, 40)) },
                    ).joinToString(" · ")
                    Text(l, style = MaterialTheme.typography.bodySmall, color = if (x.nivel == Nivel.COMUNIDAD) p.aviso else p.suave)
                }
            }
        }
    }
}
private fun nivelRes(n: Nivel) = when (n) { Nivel.PROPIO -> R.string.cat_nivel_propio; Nivel.OFICIAL -> R.string.cat_nivel_oficial; Nivel.AUTOR -> R.string.cat_nivel_autor; Nivel.COMUNIDAD -> R.string.cat_nivel_comunidad }

/** Descargas (de GitHub, actualizaciones incluidas: no personas), estrellas y última actividad. Lo que no se sabe no se enseña. */
@Composable
private fun Datos(app: App, deVersion: Int) {
    val c = LocalContext.current; val p = LocalPaleta.current
    @Composable fun linea(k: String, valor: String) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) { Text(k, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = p.suave); Text(valor, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold) }
    if (app.descargas > 0) linea(stringResource(R.string.cat_datos_descargas), descargasCorto(c, app.descargas))
    if (deVersion > 0) linea(stringResource(R.string.cat_datos_esta_version), descargasCorto(c, deVersion))
    if (app.estrellas > 0) linea(stringResource(R.string.cat_datos_estrellas), descargasCorto(c, app.estrellas))
    if (app.actividad > 0) linea(stringResource(R.string.cat_datos_actividad), java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(app.actividad)))
    if (app.descargas > 0 || deVersion > 0) Text(stringResource(R.string.cat_datos_ayuda), style = MaterialTheme.typography.bodySmall, color = p.suave)
}

/** «Ver código en GitHub» con su logotipo; si es de otro sitio, un icono genérico y su nombre. */
@Composable
private fun BotonCodigo(url: String, al: () -> Unit) {
    val p = LocalPaleta.current; val host = remember(url) { Uri.parse(url).host.orEmpty().removePrefix("www.") }; val github = host == "github.com" || host.endsWith(".github.com")
    val texto = if (github) stringResource(R.string.cat_codigo_github) else stringResource(R.string.cat_codigo_en, limpia(host, 50))
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(16.dp)).background(p.realce).clickable(role = Role.Button, onClick = al).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) { Glifo(if (github) Glifo.GITHUB else Glifo.CODIGO, p.texto, Modifier.size(22.dp)); Text(texto, style = MaterialTheme.typography.labelLarge, color = p.texto) }
}

@Composable
private fun SeccionNovedades(tienda: Tienda, id: String, origen: String, abre: (String) -> Unit) {
    var intento by remember(id, origen) { mutableIntStateOf(0) }; var todas by rememberSaveable(id, origen) { mutableStateOf(false) }
    // Se pide al llegar a esta parte de la ficha, no al abrirla: GitHub limita las consultas (y lo leído se guarda unas horas)
    val nov by produceState<Nov>(Nov.Cargando, id, origen, intento) { value = Nov.Cargando; value = try { Nov.Lista(tienda.novedades(id, origen)) } catch (e: CancellationException) { throw e } catch (e: Exception) { Nov.Fallo } }
    val p = LocalPaleta.current
    Bloque(Modifier.fillMaxWidth().animateContentSize(), titulo = stringResource(R.string.cat_novedades)) {
        when (val n = nov) {
            Nov.Cargando -> Esqueleto()
            Nov.Fallo -> { Text(stringResource(R.string.cat_novedades_error), color = MaterialTheme.colorScheme.onSurfaceVariant); Boton(stringResource(R.string.cat_reintentar), tono = Tono.TEXTO, chico = true) { intento++ } }
            is Nov.Lista -> {
                val vs = n.n.versiones.take(15); val mudas = vs.none { it.texto.isNotBlank() }
                if (n.n.aviso.isNotBlank()) { if (mudas) Nota(limpia(n.n.aviso, 300)) else Aviso(limpia(n.n.aviso, 300)) }
                else if (vs.isEmpty()) Nota(stringResource(R.string.cat_novedades_vacio))
                // La última versión siempre a la vista, recortada; las anteriores, solo si se piden
                (if (todas) vs else vs.take(1)).forEachIndexed { i, x ->
                    if (i > 0) HorizontalDivider(Modifier.padding(vertical = 6.dp), color = p.linea)
                    Column(Modifier.padding(bottom = 4.dp), Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(v(x.version), style = MaterialTheme.typography.titleLarge)
                            if (x.fecha > 0) Text(java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(x.fecha)), style = MaterialTheme.typography.bodyMedium, color = p.suave)
                            if (x.nueva) Pastilla(stringResource(R.string.cat_nueva), p.acento)
                        }
                        if (x.texto.isNotBlank()) androidx.compose.runtime.key(x.version) { Plegable(limpia(x.texto, 2000), abre, LINEAS_NOVEDADES) }
                        else if (!(mudas && n.n.aviso.isNotBlank())) Nota(stringResource(R.string.cat_novedades_sin_notas))
                    }
                }
                if (vs.size > 1) BotonDesplegar(if (todas) stringResource(R.string.cat_novedades_menos) else stringResource(R.string.cat_novedades_todas, vs.size), todas) { todas = !todas }
            }
        }
    }
}

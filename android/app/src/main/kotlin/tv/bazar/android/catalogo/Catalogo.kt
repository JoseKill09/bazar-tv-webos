package tv.bazar.android.catalogo

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.bazar.android.R
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import tv.bazar.android.tienda.App
import tv.bazar.android.tienda.Categoria
import tv.bazar.android.tienda.TIENDA
import tv.bazar.android.tema.LocalPaleta
import tv.bazar.android.tienda.CampoTexto
import tv.bazar.android.tienda.LocalSubir
import tv.bazar.android.tienda.guardaIconos
import tv.bazar.android.tienda.sueltaFoco
import tv.bazar.android.tienda.Boton
import tv.bazar.android.tienda.Conexion
import tv.bazar.android.tienda.Tienda
import tv.bazar.android.tienda.Tono
import tv.bazar.android.tienda.recuerdaInstalar

/** Mientras la app esté abierta, lo último que se hizo en el catálogo: así abrir una ficha y volver lo deja como estaba. */
private var ultima: Vista? = null
internal fun olvidaVista() { ultima = null }
/**
 * La ficha pide ver el catálogo filtrado por una categoría. Quien lleve las pestañas debería pasar a la del Catálogo cuando esto no sea null;
 * el catálogo lo aplica y lo borra en cuanto se ve.
 */
var peticionCategoria by mutableStateOf<Categoria?>(null)
private const val PEQUENO = 120

/** [margen]: lo que tapan las barras del sistema y del marco. */
/** [visible]: la pestaña Catálogo está a la vista (el paginador mantiene vivas las vecinas); solo entonces Atrás actúa sobre la búsqueda. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun Catalogo(tienda: Tienda, margen: PaddingValues, visible: Boolean = true, alAbrir: (id: String) -> Unit) {
    val estado by tienda.estado.collectAsState()
    val vista = rememberSaveable(saver = Vista.Guarda) { ultima ?: Vista() }
    SideEffect { ultima = vista }
    val pedida = peticionCategoria
    LaunchedEffect(pedida) { if (pedida != null) { vista.quitaFiltros(); vista.cat = pedida.clave; vista.indice = 0; vista.desfase = 0; peticionCategoria = null } }
    // Atrás con búsqueda: la borra, cierra el teclado y deja el catálogo completo; sin búsqueda no actúa y la app se cierra como siempre
    val tecladoAtras = LocalSoftwareKeyboardController.current; val focoAtras = LocalFocusManager.current
    BackHandler(visible && vista.texto.isNotEmpty()) { vista.atras(); tecladoAtras?.hide(); focoAtras.clearFocus() }
    val instalar = recuerdaInstalar(tienda); val acciones = recuerdaAcciones(); val c = LocalContext.current
    val dir = LocalLayoutDirection.current; val apps = estado.apps

    // Con pocas apps se ordena al momento; con muchas, fuera del hilo principal
    val conRoot = estado.conRoot; val criterio = vista.criterio
    val rapido = remember(apps, criterio, conRoot) { if (apps.size <= PEQUENO) filtra(apps, criterio, conRoot) else null }
    val lento by produceState<List<App>?>(null, apps, criterio, conRoot) { value = if (apps.size <= PEQUENO) null else withContext(Dispatchers.Default) { filtra(apps, criterio, conRoot) } }
    val resultado = rapido ?: lento; val res = resultado ?: emptyList()
    // Los iconos de todas las apps se guardan en el móvil en segundo plano, sin repetir: así salen al instante al deslizar
    val iconos = remember(apps) { apps.map { it.icono } }
    LaunchedEffect(iconos) { if (iconos.any { it.isNotEmpty() }) guardaIconos(c.applicationContext, apps) }
    val cats = remember(apps) { categoriasConApps(apps) }; val hayNuevas = remember(apps) { apps.any { it.nueva && !it.oculta } }
    val nuevas = remember(apps) { apps.filter { it.nueva && !it.oculta && it.sePuede && it.id != TIENDA } }
    val tareas = remember(estado.tareas) { estado.tareas.filter { !it.fin }.associateBy { it.id } }
    val cargando = (apps.isEmpty() && (estado.conexion == Conexion.CONECTANDO || estado.leyendo)) || (apps.isNotEmpty() && resultado == null)
    val sinRed = estado.conexion == Conexion.SIN_CONEXION || estado.conexion == Conexion.DESEMPAREJADA

    var refrescando by remember { mutableStateOf(false) }
    // La persona lo pide (botón, tirar o Reintentar): se espera a que la tele termine de leer y se dice qué ha cambiado. Las lecturas automáticas no avisan.
    val refresca: () -> Unit = {
        if (!refrescando && !estado.leyendo) {
            refrescando = true; val antes = apps.map { it.id }.toSet()
            acciones.lanza {
                tienda.refresca()
                withTimeoutOrNull(3000) { tienda.estado.first { it.leyendo } }
                withTimeoutOrNull(120_000) { tienda.estado.first { !it.leyendo } }
                val nuevas = tienda.estado.value.apps.count { it.id !in antes }
                acciones.avisos.di(if (nuevas > 0) c.resources.getQuantityString(R.plurals.cat_actualizado_n, nuevas, nuevas) else c.getString(R.string.cat_actualizado_nada), false)
            }.invokeOnCompletion { refrescando = false }
        }
    }
    val tirar = rememberPullToRefreshState()

    PullToRefreshBox(
        refrescando || estado.leyendo, { refresca() }, Modifier.fillMaxSize().padding(start = margen.calculateLeftPadding(dir), end = margen.calculateRightPadding(dir)), tirar,
        indicator = { PullToRefreshDefaults.Indicator(tirar, refrescando || estado.leyendo, Modifier.align(Alignment.TopCenter).padding(top = margen.calculateTopPadding()), containerColor = LocalPaleta.current.bloque, color = LocalPaleta.current.acento) },
    ) {
        Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
            key(cargando) {
                val lista = rememberLazyListState(vista.indice, vista.desfase)
                LaunchedEffect(lista) { snapshotFlow { lista.firstVisibleItemIndex to lista.firstVisibleItemScrollOffset }.collect { (i, o) -> if (!cargando) { vista.indice = i; vista.desfase = o } } }
                var primera by remember { mutableStateOf(true) }
                LaunchedEffect(criterio) { if (primera) primera = false else lista.scrollToItem(0) }
                // Volver a tocar la pestaña Catálogo: arriba del todo y con suavidad (si está muy abajo, se salta cerca y solo se anima el final). No toca búsqueda ni filtros.
                val subir = LocalSubir.current
                LaunchedEffect(subir) { subir.collect { if (it == 0) { if (lista.firstVisibleItemIndex > 10) lista.scrollToItem(6); lista.animateScrollToItem(0) } } }
                LazyColumn(Modifier.fillMaxSize().widthIn(max = 720.dp).sueltaFoco(), lista, contentPadding = PaddingValues(bottom = margen.calculateBottomPadding() + 16.dp)) {
                    stickyHeader(key = "buscar") { Buscador(vista, margen.calculateTopPadding(), refrescando || estado.leyendo) { refresca() } }
                    if (sinRed) item(key = "red") { SinRed(estado.conexion == Conexion.DESEMPAREJADA) { refresca() } }
                    else if (estado.catalogoViejo && apps.isNotEmpty()) item(key = "viejo") { CatalogoViejo(estado.catalogoDe) { refresca() } }
                    if (nuevas.isNotEmpty() && !criterio.hayFiltro) item(key = "nuevo") { Nuevas(nuevas, vista) { vista.desdeNuevo = it; alAbrir(it) } }
                    item(key = "cats") {
                        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            item { Chip(stringResource(R.string.cat_todas), vista.cat == TODAS) { vista.cat = TODAS } }
                            if (hayNuevas) item { Chip(stringResource(R.string.cat_nuevas), vista.cat == NUEVAS) { vista.cat = NUEVAS } }
                            items(cats, key = { it.clave }) { c -> Chip(nombreDe(c), vista.cat == c.clave) { vista.cat = c.clave } }
                        }
                    }
                    item(key = "filtros") {
                        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            item { ChipOrden(vista) }
                            item { Chip(stringResource(R.string.cat_f_instaladas), vista.instaladas, filtro = true) { vista.instaladas = !vista.instaladas } }
                            item { Chip(stringResource(R.string.cat_f_sin_root), vista.sinRoot, filtro = true) { vista.sinRoot = !vista.sinRoot } }
                            item { Chip(stringResource(R.string.cat_f_mantenidas), vista.mantenidas, filtro = true) { vista.mantenidas = !vista.mantenidas } }
                            item { Chip(stringResource(R.string.cat_f_ocultas), vista.ocultas, filtro = true) { vista.ocultas = !vista.ocultas } }
                        }
                    }
                    item(key = "cuenta") {
                        val c = LocalContext.current
                        Text(if (cargando) stringResource(R.string.cat_cargando) else c.resources.getQuantityString(R.plurals.cat_cuenta, res.size, res.size), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    when {
                        cargando -> items(9, key = { "esqueleto$it" }) { FilaEsqueleto(it) }
                        res.isEmpty() && apps.isEmpty() -> item(key = "vacio") { Vacio(stringResource(R.string.cat_vacio), stringResource(R.string.cat_vacio_ayuda), stringResource(R.string.cat_comprobar)) { refresca() } }
                        res.isEmpty() -> item(key = "vacio") { Vacio(stringResource(R.string.cat_sin_resultados), stringResource(R.string.cat_sin_resultados_ayuda), if (criterio.hayFiltro) stringResource(R.string.cat_quitar_filtros) else null) { vista.quitaFiltros() } }
                        else -> items(res, key = { it.id }, contentType = { "fila" }) { a ->
                            Fila(a, tareas[a.id], estado.avisaRoot(a.root), { vista.desdeNuevo = null; alAbrir(a.id) }, { instalar(a.id, null) }, Modifier.animateItem(), vuela = vista.desdeNuevo != a.id)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Buscador(vista: Vista, arriba: Dp, ocupado: Boolean, alActualizar: () -> Unit) {
    val teclado = LocalSoftwareKeyboardController.current; val foco = LocalFocusManager.current; val pista = stringResource(R.string.cat_buscar); val p = LocalPaleta.current
    Column(Modifier.fillMaxWidth().background(p.fondo).padding(top = arriba)) {
        CampoTexto(
            vista.texto, { vista.texto = it.take(100) }, pista, Modifier.padding(horizontal = 16.dp, vertical = 6.dp).semantics { contentDescription = pista }, alEnviar = { teclado?.hide(); foco.clearFocus() },
            antes = { Glifo(Glifo.BUSCAR, p.suave) },
            despues = { Row(verticalAlignment = Alignment.CenterVertically) { if (vista.texto.isNotEmpty()) BotonIcono(Glifo.CERRAR, stringResource(R.string.cat_borrar_busqueda), tinta = p.suave, diametro = 32) { vista.texto = "" }; BotonActualizar(ocupado, alActualizar) } },
        )
    }
}

@Composable
private fun ChipOrden(vista: Vista) {
    var abierto by remember { mutableStateOf(false) }
    val nombres = mapOf(Orden.DESCARGAS to stringResource(R.string.cat_o_populares), Orden.NUEVAS to stringResource(R.string.cat_o_nuevas), Orden.NOMBRE to stringResource(R.string.cat_o_nombre))
    Box {
        Chip(stringResource(R.string.cat_orden, nombres.getValue(vista.orden)), false, glifo = Glifo.ORDEN) { abierto = true }
        val p = LocalPaleta.current
        DropdownMenu(abierto, { abierto = false }) {
            for ((o, n) in nombres) DropdownMenuItem(
                { Text(n, color = if (o == vista.orden) p.acento else p.texto) }, { vista.orden = o; abierto = false },
                trailingIcon = { if (o == vista.orden) Glifo(Glifo.CHECK, p.acento, Modifier.size(20.dp)) },
            )
        }
    }
}

@Composable
private fun SinRed(desemparejada: Boolean, alReintentar: () -> Unit) = Row(
    Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(LocalPaleta.current.aviso.copy(alpha = .14f)).padding(start = 14.dp, top = 4.dp, bottom = 4.dp, end = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    Text(stringResource(if (desemparejada) R.string.cat_desemparejada else R.string.cat_sin_conexion), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    Boton(stringResource(R.string.cat_reintentar), tono = Tono.TEXTO, chico = true, al = alReintentar)
}

/** Sin internet o con GitHub limitando: se enseña el último catálogo guardado y se dice de cuándo es. */
@Composable
private fun CatalogoViejo(de: Long, alReintentar: () -> Unit) = Row(
    Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(LocalPaleta.current.aviso.copy(alpha = .14f)).padding(start = 14.dp, top = 4.dp, bottom = 4.dp, end = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    val c = LocalContext.current
    Text(if (de > 0) stringResource(R.string.cat_viejo, java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(de))) else stringResource(R.string.cat_viejo_sin_fecha), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    Boton(stringResource(R.string.cat_reintentar), tono = Tono.TEXTO, chico = true, al = alReintentar)
}

@Composable
private fun Vacio(titulo: String, ayuda: String, boton: String?, al: () -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
    Box(Modifier.size(72.dp).clip(CircleShape).background(LocalPaleta.current.bloque), Alignment.Center) { Glifo(Glifo.BUSCAR, LocalPaleta.current.suave, Modifier.size(32.dp)) }
    Spacer(Modifier.height(4.dp))
    Text(titulo, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    Text(ayuda, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    if (boton != null) Boton(boton, Modifier.padding(top = 8.dp), Tono.SUAVE, chico = true, al = al)
}

/** Girar para actualizar el catálogo. Mientras la tele lee, gira (quieto si se quitaron las animaciones) y no se puede repetir. */
@Composable
private fun BotonActualizar(ocupado: Boolean, al: () -> Unit) {
    val c = LocalContext.current; val conAnimaciones = remember { android.provider.Settings.Global.getFloat(c.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f }
    val giro by rememberInfiniteTransition(label = "giro").animateFloat(0f, 360f, infiniteRepeatable(tween(1000, easing = LinearEasing)), "angulo")
    val d = stringResource(if (ocupado) R.string.cat_actualizando_catalogo else R.string.cat_actualizar_catalogo)
    Box(Modifier.size(48.dp).semantics { contentDescription = d; if (ocupado) disabled() }.clickable(enabled = !ocupado, role = Role.Button, onClick = al), Alignment.Center) {
        Glifo(Glifo.GIRAR, if (ocupado) LocalPaleta.current.acento else LocalPaleta.current.texto, Modifier.size(24.dp).graphicsLayer { rotationZ = if (ocupado && conAnimaciones) giro else 0f })
    }
}

/** «Nuevo desde tu última visita»: tarjetas que entran una a una, solo la primera vez. */
@Composable
private fun Nuevas(apps: List<App>, vista: Vista, alAbrir: (String) -> Unit) {
    val ya = vista.entrada
    Column(Modifier.padding(top = 6.dp)) {
        Text(stringResource(R.string.cat_nuevo_visita), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.titleMedium, color = LocalPaleta.current.acento)
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(apps, key = { _, a -> "n" + a.id }) { i, a ->
                var visible by remember { mutableStateOf(ya) }
                LaunchedEffect(Unit) { if (!ya) { delay(60L * i); visible = true; if (i == apps.lastIndex) vista.entrada = true } }
                AnimatedVisibility(visible, enter = fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 3 }) { TarjetaNueva(a, vista.desdeNuevo == a.id, { alAbrir(a.id) }) }
            }
        }
    }
}

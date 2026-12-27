package tv.bazar.android.marco

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tv.bazar.android.R
import tv.bazar.android.asistente.sinAnimaciones
import tv.bazar.android.catalogo.Catalogo
import tv.bazar.android.catalogo.FichaApp
import tv.bazar.android.listas.Actualizar
import tv.bazar.android.listas.MisApps
import tv.bazar.android.tema.Aspecto
import tv.bazar.android.tienda.LocalSubir
import kotlinx.coroutines.flow.MutableSharedFlow
import tv.bazar.android.tienda.Avisos
import tv.bazar.android.tienda.Boton
import tv.bazar.android.tienda.Conexion
import tv.bazar.android.tienda.EstadoTienda
import tv.bazar.android.tienda.Fase
import tv.bazar.android.tienda.FalloTienda
import tv.bazar.android.tienda.LocalAvisos
import tv.bazar.android.tienda.CapaVuelo
import tv.bazar.android.tienda.LocalEnFicha
import tv.bazar.android.tienda.LocalVuelo
import tv.bazar.android.tienda.Vuelo
import tv.bazar.android.tienda.Tarea
import tv.bazar.android.tienda.Teles
import tv.bazar.android.tienda.Tienda
import tv.bazar.android.tienda.Tono
import tv.bazar.android.tienda.muelleSuave

/** Las pantallas de contenido lo llaman cuando una acción falla con [FalloTienda.Tipo.CLAVE] o DESEMPAREJADA: lleva a reconectar. */
fun interface Reconectar { fun pide(tipo: FalloTienda.Tipo) }
val LocalReconectar = staticCompositionLocalOf { Reconectar { } }

/** Valores que una notificación puede pedir en el extra de Principal; cualquier otro se ignora. */
const val DESTINO_ACTUALIZAR = "actualizar"
const val DESTINO_MIS_APPS = "misapps"
const val DESTINO_AVISOS = "avisos"
val DESTINOS = setOf(DESTINO_ACTUALIZAR, DESTINO_MIS_APPS, DESTINO_AVISOS)

private const val ANCHO_CARRIL = 600
private const val PAGINAS_VIVAS = 3

/** Mientras la app está a la vista, la tienda trabaja; al irse, descansa (una instalación en curso no se corta). */
@Composable
private fun VidaDeLaTienda(tienda: Tienda) {
    val dueno = LocalLifecycleOwner.current
    DisposableEffect(tienda, dueno) {
        val oyente = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_START) tienda.empieza() else if (e == Lifecycle.Event.ON_STOP) tienda.para() }
        dueno.lifecycle.addObserver(oyente)
        onDispose { dueno.lifecycle.removeObserver(oyente); tienda.para() }
    }
}

/**
 * La tienda con la tele ya conectada: cuatro pestañas que se cambian tocando o deslizando, la ficha encima y lo que la tele va haciendo abajo.
 * Las acciones de «Más» que cambian de tele salen por los parámetros: las resuelve quien monta la app.
 */
@Composable
fun Marco(tienda: Tienda, teles: Teles, alCambiarTele: () -> Unit, alInstalarBazar: () -> Unit, alSoloMovil: () -> Unit, alReconectar: () -> Unit, entrante: android.net.Uri? = null, alConsumir: () -> Unit = {}, fichaInicial: String? = null,
    avisos: @Composable (PaddingValues) -> Unit = {}, invitacion: @Composable () -> Unit = {}, actualizacion: @Composable () -> Unit = {}, buscarActualizacion: @Composable () -> Unit = {},
    hayActualizacion: Boolean = false, destino: String? = null, alAtendido: () -> Unit = {},
) {
    val estado by tienda.estado.collectAsState()
    val tele by teles.actual.collectAsState()
    val quieto = sinAnimaciones()
    var ficha by rememberSaveable { mutableStateOf(fichaInicial) }
    val pager = rememberPagerState { Pestana.entries.size }
    val alcance = rememberCoroutineScope()
    val cola = remember { ColaAvisos() }
    // Volver a tocar la pestaña abierta: la pantalla de esa pestaña sube arriba (cada una escucha su índice)
    val subir = remember { MutableSharedFlow<Int>(extraBufferCapacity = 1) }
    var fiesta by remember { mutableStateOf<Tarea?>(null) }
    var atras by remember { mutableFloatStateOf(0f) }
    val vista = LocalView.current
    val recursos = LocalContext.current.resources
    val guardado = rememberSaveableStateHolder()
    val arriba = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues().calculateTopPadding()

    VidaDeLaTienda(tienda)
    LaunchedEffect(tienda) {
        tienda.acabadas.collect { t ->
            avisoDe(t, recursos)?.let(cola::di)
            if (t.fase == Fase.HECHA) {
                vista.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
                fiesta = t; launch { delay(1600); if (fiesta?.n == t.n) fiesta = null }
            }
        }
    }
    fun segura(que: suspend () -> Unit) { alcance.launch { try { que() } catch (e: CancellationException) { throw e } catch (e: Exception) { cola.di(Aviso(e.message ?: recursos.getString(R.string.mar_error_generico), true)) } } }
    fun elige(i: Int) { alcance.launch { if (quieto) pager.scrollToPage(i) else pager.animateScrollToPage(i, animationSpec = muelleSuave()) } }
    // Con una ficha encima, el primer toque en la barra la cierra; el siguiente, sobre la pestaña abierta, sube arriba
    fun toca(i: Int) { if (ficha != null) { ficha = null; if (i != pager.currentPage) elige(i) } else if (i == pager.currentPage) subir.tryEmit(i) else elige(i) }
    // Al abrir o cerrar una ficha, solo viaja el icono de esa app
    val vuelo = remember { Vuelo() }; val previa = remember { arrayOf(ficha) }
    LaunchedEffect(ficha) {
        val antes = previa[0]; val ahora = ficha; previa[0] = ahora; val id = ahora ?: antes
        vuelo.vuela(if (quieto || id == null || (antes == null) == (ahora == null)) "" else id, haciaFicha = ahora != null)
    }

    // Un archivo que llega de fuera cierra la ficha y lleva a «Instalar un IPK»; nada se envía sin que la persona lo confirme
    val pedida = tv.bazar.android.catalogo.peticionCategoria
    LaunchedEffect(pedida) { if (pedida != null) { ficha = null; elige(Pestana.CATALOGO.ordinal) } }
    LaunchedEffect(entrante) { if (entrante != null) { ficha = null; elige(Pestana.MAS.ordinal) } }

    // Una notificación abre una pestaña concreta; lo que no esté en la lista cerrada se ignora
    LaunchedEffect(destino) {
        val i = when (destino) { DESTINO_ACTUALIZAR -> Pestana.ACTUALIZAR; DESTINO_MIS_APPS -> Pestana.MIS_APPS; DESTINO_AVISOS -> Pestana.MAS; else -> null }
        if (i != null) { ficha = null; elige(i.ordinal) }
        if (destino != null) alAtendido()
    }

    val avisosLocal = remember(cola) { Avisos { texto, mal -> cola.di(Aviso(texto, mal)) } }
    val reconectar = remember(alSoloMovil, alReconectar) { Reconectar { tipo -> when (tipo) { FalloTienda.Tipo.CLAVE -> alSoloMovil(); FalloTienda.Tipo.DESEMPAREJADA -> alReconectar(); else -> Unit } } }
    // Atrás desde otra pestaña lleva al catálogo; la ficha y las pantallas de dentro tienen el suyo, que se registra después y manda
    BackHandler(ficha == null && pager.currentPage != 0) { elige(0) }
    PredictiveBackHandler(ficha != null) { eventos ->
        try { eventos.collect { atras = it.progress }; ficha = null; atras = 0f } catch (e: CancellationException) { atras = 0f; throw e }
    }

    CompositionLocalProvider(LocalAvisos provides avisosLocal, LocalReconectar provides reconectar, LocalSubir provides subir) {
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal))) {
            val carril = maxWidth >= ANCHO_CARRIL.dp
            val banda = estado.conexion == Conexion.SIN_CONEXION || estado.conexion == Conexion.DESEMPAREJADA
            val margen = PaddingValues(top = if (banda) 0.dp else arriba)
            val contenido: @Composable () -> Unit = {
                Box(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalVuelo provides vuelo) {
                        AnimatedContent(ficha, Modifier.fillMaxSize(), label = "ficha", contentKey = { it != null }, transitionSpec = {
                            if (quieto) ContentTransform(fadeIn(tween(0)), fadeOut(tween(0))) else fadeIn(tween(220)) togetherWith fadeOut(tween(180))
                        }) { id ->
                            CompositionLocalProvider(LocalEnFicha provides (id != null)) {
                                if (id == null) guardado.SaveableStateProvider("principal") {
                                    Column(Modifier.fillMaxSize()) {
                                        if (banda) Banda(estado.conexion, arriba, { segura { tienda.refresca() } }, if (estado.modo == tv.bazar.android.tienda.Modo.MOVIL) alSoloMovil else alReconectar)
                                        Box(Modifier.weight(1f).fillMaxWidth()) {
                                        HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = PAGINAS_VIVAS, key = { it }) { i ->
                                            Box(Modifier.fillMaxSize()) {
                                                when (Pestana.entries[i]) {
                                                    Pestana.CATALOGO -> Catalogo(tienda, margen, pager.currentPage == i && ficha == null) { ficha = it }
                                                    Pestana.ACTUALIZAR -> Actualizar(tienda, margen) { ficha = it }
                                                    Pestana.MIS_APPS -> MisApps(tienda, margen) { ficha = it }
                                                    Pestana.MAS -> Mas(tienda, tele, estado.modo, margen, pager.currentPage == i, quieto, alCambiarTele, alInstalarBazar, alSoloMovil, entrante, alConsumir, avisos, actualizacion, buscarActualizacion, destino == DESTINO_AVISOS) { teles.olvida() }
                                                }
                                            }
                                        }
                                        if (pager.currentPage == 0) Box(Modifier.align(Alignment.TopCenter).padding(top = margen.calculateTopPadding() + 8.dp, start = 12.dp, end = 12.dp)) { invitacion() }
                                        }
                                    }
                                } else Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).graphicsLayer {
                                    val k = atras; scaleX = 1f - .1f * k; scaleY = 1f - .1f * k; translationX = size.width * .04f * k; alpha = 1f - .3f * k
                                }) { FichaApp(tienda, id, PaddingValues(top = arriba)) { ficha = null } }
                            }
                        }
                    }
                    CapaVuelo(vuelo)
                    AvisosHost(cola, { id -> segura { tienda.abre(id) } }, Modifier.align(Alignment.BottomCenter))
                }
            }
            val barraTarea: @Composable () -> Unit = { BarraTarea(estado.tareas, fiesta, { n -> segura { tienda.cancela(n) } }) }
            val navegacion: @Composable () -> Unit = {
                Column(Modifier.background(Aspecto.paleta.bloque).windowInsetsPadding(WindowInsets.navigationBars)) {
                    AnimatedVisibility(
                        ficha == null, enter = if (quieto) EnterTransition.None else expandVertically(muelleSuave()) + fadeIn(), exit = if (quieto) ExitTransition.None else shrinkVertically(tween(160)) + fadeOut(tween(120)),
                    ) { BarraNavegacion(pager.currentPage, estado.porActualizar.size, quieto, ::toca, puntoMas = hayActualizacion) }
                }
            }
            if (carril) Row(Modifier.fillMaxSize()) {
                AnimatedVisibility(ficha == null, enter = if (quieto) EnterTransition.None else androidx.compose.animation.expandHorizontally() + fadeIn(), exit = if (quieto) ExitTransition.None else androidx.compose.animation.shrinkHorizontally() + fadeOut()) {
                    CarrilNavegacion(pager.currentPage, estado.porActualizar.size, quieto, ::toca, Modifier.windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.navigationBars)), puntoMas = hayActualizacion)
                }
                Column(Modifier.weight(1f).fillMaxSize()) { Box(Modifier.weight(1f)) { contenido() }; barraTarea(); Column(Modifier.background(Aspecto.paleta.bloque).windowInsetsPadding(WindowInsets.navigationBars)) {} }
            } else Column(Modifier.fillMaxSize()) { Box(Modifier.weight(1f)) { contenido() }; barraTarea(); navegacion() }
        }
    }
}

/** Sin conexión o sin emparejar: se dice arriba, sin tapar lo último que se sabía. */
@Composable
private fun Banda(conexion: Conexion, arriba: Dp, alReintentar: () -> Unit, alReconectar: () -> Unit) {
    val desemparejada = conexion == Conexion.DESEMPAREJADA
    Row(
        Modifier.fillMaxWidth().background(if (desemparejada) Aspecto.paleta.peligroSuave else Aspecto.paleta.bloque).padding(top = arriba).padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Text(
            stringResource(if (desemparejada) R.string.mar_desemparejada else R.string.mar_sin_conexion), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            color = if (desemparejada) Aspecto.paleta.peligro else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium,
        )
        Boton(stringResource(if (desemparejada) R.string.mar_reconectar else R.string.mar_reintentar), tono = if (desemparejada) Tono.PELIGRO else Tono.NEUTRO, chico = true) { if (desemparejada) alReconectar() else alReintentar() }
    }
}

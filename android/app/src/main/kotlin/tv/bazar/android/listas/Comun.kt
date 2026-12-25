@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package tv.bazar.android.listas

import android.text.format.Formatter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import tv.bazar.android.R
import tv.bazar.android.tema.LocalPaleta
import tv.bazar.android.tienda.Avisos
import tv.bazar.android.tienda.FalloTienda
import tv.bazar.android.tienda.Icono
import tv.bazar.android.tienda.LocalAvisos
import tv.bazar.android.tienda.Tarjeta
import tv.bazar.android.tienda.Tono
import tv.bazar.android.tienda.muelleSuave

/** Acciones de la tele que no se pueden pulsar dos veces: cada una tiene su clave y mientras corre se ve ocupada. Los fallos van a los avisos. */
internal class Obras(private val alcance: CoroutineScope, private val avisos: Avisos, private val generico: String, private val reconecta: tv.bazar.android.marco.Reconectar) {
    private val ocupadas = mutableStateListOf<String>()
    fun ocupada(clave: String) = clave in ocupadas
    fun lanza(clave: String, bloque: suspend () -> Unit): Job? {
        if (clave in ocupadas) return null
        ocupadas += clave
        return alcance.launch {
            try { bloque() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: FalloTienda) { avisos.di(e.message.orEmpty().ifEmpty { generico }, true); reconecta.pide(e.tipo) }
            catch (e: Exception) { avisos.di(generico, true) }
            finally { ocupadas -= clave }
        }
    }
}
@Composable internal fun recuerdaObras(): Obras {
    val avisos = LocalAvisos.current; val alcance = rememberCoroutineScope(); val generico = stringResource(R.string.lis_error_generico)
    val reconecta = tv.bazar.android.marco.LocalReconectar.current
    return remember(avisos, alcance, reconecta) { Obras(alcance, avisos, generico, reconecta) }
}

/** Botón de la lista: si [ocupado] enseña una ruedecita, no se puede pulsar y TalkBack lo dice. */
@Composable
internal fun BotonO(texto: String, modifier: Modifier = Modifier, tono: Tono = Tono.NEUTRO, ocupado: Boolean = false, activo: Boolean = true, al: () -> Unit) {
    val toque = remember { MutableInteractionSource() }; val pulsado by toque.collectIsPressedAsState(); val vista = LocalView.current
    val escala by animateFloatAsState(if (pulsado) .96f else 1f, muelleSuave(), label = "pulsado")
    val libre = activo && !ocupado; val quieto = stringResource(R.string.lis_ocupado)
    Row(
        modifier.graphicsLayer { scaleX = escala; scaleY = escala }.alpha(if (libre) 1f else .55f).clip(RoundedCornerShape(14.dp)).background(tono.fondo)
            .semantics { if (ocupado) stateDescription = quieto }
            .clickable(toque, ripple(color = tono.tinta), enabled = libre, role = Role.Button) { vista.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); al() }
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (ocupado) { CircularProgressIndicator(Modifier.size(16.dp), color = tono.tinta, strokeWidth = 2.dp); Spacer(Modifier.size(8.dp)) }
        CompositionLocalProvider(LocalContentColor provides tono.tinta) { Text(texto, color = tono.tinta, style = MaterialTheme.typography.labelLarge.copy(fontSize = MaterialTheme.typography.bodyMedium.fontSize), textAlign = TextAlign.Center) }
    }
}

/** Con «quitar animaciones» en el sistema, nada se mueve. */
@Composable internal fun animaciones(): Boolean {
    val c = LocalContext.current
    return remember { android.provider.Settings.Global.getFloat(c.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f }
}
@Composable internal fun LazyItemScope.mueve(): Modifier = if (animaciones()) Modifier.animateItem() else Modifier

/** Margen de la lista: el del marco más aire. */
@Composable internal fun margenLista(m: PaddingValues): PaddingValues {
    val d = androidx.compose.ui.platform.LocalLayoutDirection.current
    return PaddingValues(start = m.calculateStartPadding(d) + 16.dp, end = m.calculateEndPadding(d) + 16.dp, top = m.calculateTopPadding() + 14.dp, bottom = m.calculateBottomPadding() + 28.dp)
}

/** Título de una lista con lo que va a su lado (contador, selector…); si no cabe, baja debajo. */
@Composable
internal fun Cabecera(titulo: String, modifier: Modifier = Modifier, detalle: String = "", lado: @Composable FlowRowScope.() -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleLarge, color = LocalPaleta.current.texto, modifier = Modifier.semantics { heading() }); lado()
        }
        if (detalle.isNotEmpty()) Text(detalle, style = MaterialTheme.typography.bodyMedium, color = LocalPaleta.current.suave, modifier = Modifier.padding(top = 2.dp))
    }
}

/** Título de un grupo de filas que van sueltas en la lista (las filas llevan su propio fondo, ver [celda]). */
@Composable
internal fun TituloGrupo(titulo: String, modifier: Modifier = Modifier, detalle: String = "") = Column(modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp, start = 4.dp)) {
    Text(titulo, style = MaterialTheme.typography.titleMedium, color = LocalPaleta.current.texto, modifier = Modifier.semantics { heading() })
    if (detalle.isNotEmpty()) Text(detalle, style = MaterialTheme.typography.bodySmall, color = LocalPaleta.current.suave, modifier = Modifier.padding(top = 2.dp))
}

/** Fondo de la fila [i] de un grupo de [n]: en claro y oscuro, tarjetas pegadas (redondas solo arriba y abajo del grupo); en OLED, sin fondo y con una línea fina. */
@Composable
internal fun Modifier.celda(i: Int, n: Int): Modifier {
    val p = LocalPaleta.current; val grande = 24.dp; val chica = 6.dp; val ultima = i == n - 1
    val d = LocalDensity.current
    return if (p.bloques) padding(bottom = if (ultima) 12.dp else 2.dp)
        .clip(RoundedCornerShape(if (i == 0) grande else chica, if (i == 0) grande else chica, if (ultima) grande else chica, if (ultima) grande else chica)).background(p.bloque)
    else padding(bottom = if (ultima) 8.dp else 0.dp).drawBehind { if (!ultima) { val y = size.height - .5f; drawLine(p.linea, Offset(with(d) { 12.dp.toPx() }, y), Offset(size.width, y), strokeWidth = with(d) { 1.dp.toPx() }) } }
}

/** El icono necesita sitio para el monograma: su línea mide 26 sp, que con letra grande son más dp. */
@Composable internal fun ladoIcono(base: Dp): Dp = maxOf(base, (26 * LocalDensity.current.fontScale + 2).dp)

/** El icono del catálogo y, si no lo trae, el de otra copia de la misma app. */
internal fun iconoDe(a: tv.bazar.android.tienda.App, todas: List<tv.bazar.android.tienda.App>) = a.icono.ifEmpty { todas.firstOrNull { it.id == a.id && it.icono.isNotEmpty() }?.icono.orEmpty() }

/** Fila con icono, título, detalle y acciones, dentro de un grupo ([i] de [n]). En ancho las acciones van a la derecha; en estrecho o con letra grande, debajo. */
@Composable
internal fun FilaApp(id: String, titulo: String, icono: String, detalle: String, i: Int, n: Int, modifier: Modifier = Modifier, alPulsar: (() -> Unit)? = null, nota: String = "", acciones: @Composable FlowRowScope.() -> Unit) {
    val ancha = LocalDensity.current.fontScale < 1.3f; val p = LocalPaleta.current; val lado = ladoIcono(48.dp)
    BoxWithConstraints(modifier.fillMaxWidth().celda(i, n).then(if (alPulsar != null) Modifier.clickable(onClick = alPulsar) else Modifier)) {
        val derecha = ancha && maxWidth >= 440.dp
        val texto: @Composable (Modifier) -> Unit = { m ->
            Row(m, verticalAlignment = Alignment.CenterVertically) {
                Icono(id, titulo, icono, Modifier.size(lado))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(titulo, style = MaterialTheme.typography.titleMedium, color = p.texto)
                    if (detalle.isNotEmpty()) Text(detalle, style = MaterialTheme.typography.bodySmall, color = p.suave)
                    if (nota.isNotEmpty()) Text(nota, style = MaterialTheme.typography.bodySmall, color = p.suave.copy(alpha = .85f), modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
        if (derecha) Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            texto(Modifier.weight(1f)); FlowRow(Modifier.padding(start = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = acciones)
        } else Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            texto(Modifier.fillMaxWidth())
            FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = acciones)
        }
    }
}

/** Dibujos de las acciones sin texto. */
internal object Dibujos {
    private fun v(nombre: String, d: String) = ImageVector.Builder(nombre, 24.dp, 24.dp, 24f, 24f)
        .addPath(androidx.compose.ui.graphics.vector.PathParser().parsePathString(d).toNodes(), fill = androidx.compose.ui.graphics.SolidColor(androidx.compose.ui.graphics.Color.Black)).build()
    val Abrir = v("abrir", "M19 19H5V5h7V3H5c-1.11 0-2 .9-2 2v14c0 1.1.89 2 2 2h14c1.1 0 2-.9 2-2v-7h-2v7zM14 3v2h3.59l-9.83 9.83 1.41 1.41L19 6.41V10h2V3h-7z")
    val Papelera = v("papelera", "M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z")
    val Flecha = v("flecha", "M7.41 8.59 12 13.17l4.59-4.58L18 10l-6 6-6-6 1.41-1.41z")
}

/** Botón de solo icono: 48 dp para el dedo y el nombre de la acción para TalkBack. */
@Composable
internal fun BotonIcono(icono: ImageVector, descripcion: String, modifier: Modifier = Modifier, tono: Tono = Tono.SUAVE, ocupado: Boolean = false, activo: Boolean = true, al: () -> Unit) {
    val vista = LocalView.current; val quieto = stringResource(R.string.lis_ocupado); val libre = activo && !ocupado
    Box(
        modifier.size(48.dp).alpha(if (libre) 1f else .55f).clip(CircleShape)
            .semantics { contentDescription = descripcion; if (ocupado) stateDescription = quieto }
            .clickable(enabled = libre, role = Role.Button) { vista.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); al() },
        contentAlignment = Alignment.Center,
    ) { if (ocupado) CircularProgressIndicator(Modifier.size(20.dp), color = tono.tinta, strokeWidth = 2.dp) else Icon(icono, null, Modifier.size(24.dp), tint = tono.tinta) }
}

/** Estado vacío: un círculo con una marca que entra con un muelle (quieto si se han quitado las animaciones). */
@Composable
internal fun Vacio(titulo: String, texto: String, modifier: Modifier = Modifier, contenido: @Composable () -> Unit = {}) {
    val anima = animaciones(); val p = LocalPaleta.current
    var entra by remember { mutableStateOf(!anima) }; LaunchedEffect(Unit) { entra = true }
    val e by animateFloatAsState(if (entra) 1f else 0f, muelleSuave(), label = "entra")
    Column(modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(84.dp).graphicsLayer { scaleX = .6f + .4f * e; scaleY = .6f + .4f * e; alpha = e }.clip(CircleShape).background(p.acentoSuave), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(38.dp)) {
                val t = Stroke(width = size.width * .11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                val ruta = androidx.compose.ui.graphics.Path().apply { moveTo(size.width * .08f, size.height * .54f); lineTo(size.width * .38f, size.height * .84f); lineTo(size.width * .92f, size.height * .16f) }
                drawPath(ruta, p.acento, style = t)
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(titulo, style = MaterialTheme.typography.titleLarge, color = p.texto, textAlign = TextAlign.Center)
        Text(texto, style = MaterialTheme.typography.bodyMedium, color = p.suave, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
        contenido()
    }
}

/**
 * Campo de texto de las listas, con la forma y el foco que pide la app: redondeado, sin quedarse marcado (se suelta al enviar). Misma firma que el CampoTexto del tema
 * para cambiarlo por él al unir las ramas.
 */
@Composable
internal fun Campo(
    valor: String, alCambiar: (String) -> Unit, pista: String, modifier: Modifier = Modifier, alEnviar: (() -> Unit)? = null, error: Boolean = false,
    teclado: KeyboardOptions = KeyboardOptions.Default, maxLineas: Int = 1, despues: (@Composable () -> Unit)? = null,
) {
    val p = LocalPaleta.current; val foco = LocalFocusManager.current; val tec = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        valor, alCambiar, modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp), singleLine = maxLineas == 1, maxLines = maxLineas, isError = error, shape = RoundedCornerShape(20.dp),
        placeholder = { Text(pista) }, trailingIcon = despues,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = p.acento, unfocusedBorderColor = p.linea, cursorColor = p.acento, errorBorderColor = p.peligro, errorCursorColor = p.peligro,
            focusedTextColor = p.texto, unfocusedTextColor = p.texto, errorTextColor = p.texto, focusedPlaceholderColor = p.suave, unfocusedPlaceholderColor = p.suave, errorPlaceholderColor = p.suave,
        ),
        keyboardOptions = teclado.copy(imeAction = if (alEnviar != null && teclado.imeAction == ImeAction.Default) ImeAction.Done else teclado.imeAction),
        keyboardActions = KeyboardActions(onAny = { alEnviar?.invoke(); tec?.hide(); foco.clearFocus() }),
    )
}

/**
 * Suelta el foco (y el teclado) al desplazar, al tocar fuera y al cerrarse el teclado: el campo no se queda marcado en verde.
 * Va en el modificador de la LazyColumn.
 */
@Composable
internal fun sueltaFoco(estado: LazyListState): Modifier {
    val foco = LocalFocusManager.current; val tec = LocalSoftwareKeyboardController.current; val ime = WindowInsets.ime; val d = LocalDensity.current
    LaunchedEffect(estado) { snapshotFlow { estado.isScrollInProgress }.collect { if (it) { tec?.hide(); foco.clearFocus() } } }
    LaunchedEffect(ime) { var estuvo = false; snapshotFlow { ime.getBottom(d) > 0 }.collect { if (estuvo && !it) foco.clearFocus(); estuvo = it } }
    return Modifier.pointerInput(Unit) { detectTapGestures { tec?.hide(); foco.clearFocus() } }
}

@Composable internal fun peso(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

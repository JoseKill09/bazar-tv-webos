package tv.bazar.android.marco

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import tv.bazar.android.R
import tv.bazar.android.listas.Historial
import tv.bazar.android.listas.InstalarIpk
import tv.bazar.android.listas.Repositorios
import tv.bazar.android.tema.Aspecto
import tv.bazar.android.tienda.Boton
import tv.bazar.android.tienda.Modo
import tv.bazar.android.tienda.Tarjeta
import tv.bazar.android.tienda.Tienda
import tv.bazar.android.tienda.TeleGuardada
import tv.bazar.android.tienda.Tono
import tv.bazar.android.tienda.muelleSuave

const val CODIGO_FUENTE = "https://github.com/JoseKill09/bazar-tv-webos"
/** El aviso legal completo (en inglés y en español) vive en el repositorio. */
const val AVISO_LEGAL = "$CODIGO_FUENTE/blob/main/DISCLAIMER.md"

internal enum class Sub { REPOS, IPK, ACERCA, CREDITOS, AVISOS, HISTORIAL, ASPECTO }

/** Una licencia concreta se guarda como LICENCIA + su posición. */
private const val LICENCIA = 100

@Composable
internal fun Mas(
    tienda: Tienda, tele: TeleGuardada?, modo: Modo, margen: PaddingValues, activa: Boolean, quieto: Boolean,
    alCambiar: () -> Unit, alInstalarBazar: () -> Unit, alSoloMovil: () -> Unit, entrante: Uri?, alConsumir: () -> Unit,
    avisos: @Composable (PaddingValues) -> Unit, actualizacion: @Composable () -> Unit, buscarActualizacion: @Composable () -> Unit, abrirAvisos: Boolean, alQuitar: () -> Unit,
) {
    var sub by rememberSaveable { mutableIntStateOf(-1) }
    // Volver a tocar «Más» estando dentro de una pantalla lleva al menú; ya en el menú, sube arriba (eso lo hace el menú)
    val subir = tv.bazar.android.tienda.LocalSubir.current
    LaunchedEffect(subir) { subir.collect { if (it == Pestana.MAS.ordinal && sub >= 0) sub = -1 } }
    LaunchedEffect(entrante) { if (entrante != null) sub = Sub.IPK.ordinal }
    LaunchedEffect(abrirAvisos) { if (abrirAvisos) sub = Sub.AVISOS.ordinal }
    BackHandler(activa && sub >= 0) { sub = when { sub >= LICENCIA -> Sub.CREDITOS.ordinal; sub == Sub.CREDITOS.ordinal -> Sub.ACERCA.ordinal; else -> -1 } }
    AnimatedContent(sub, Modifier.fillMaxSize(), label = "mas", transitionSpec = {
        val dentro = targetState > initialState
        if (quieto) ContentTransform(fadeIn(tween(0)), fadeOut(tween(0)))
        else (slideInHorizontally(muelleSuave()) { if (dentro) it / 4 else -it / 4 } + fadeIn(tween(200, 60))) togetherWith (slideOutHorizontally(muelleSuave()) { if (dentro) -it / 4 else it / 4 } + fadeOut(tween(100)))
    }) { s ->
        when (s) {
            Sub.REPOS.ordinal -> Subpagina(R.string.mar_mas_repos, margen, { sub = -1 }) { m -> Repositorios(tienda, m) }
            Sub.IPK.ordinal -> Subpagina(R.string.mar_mas_ipk, margen, { sub = -1 }) { m -> InstalarIpk(tienda, m, entrante, alConsumir) }
            Sub.ACERCA.ordinal -> Subpagina(R.string.mar_mas_acerca, margen, { sub = -1 }) { m -> Acerca(m, buscarActualizacion) { sub = Sub.CREDITOS.ordinal } }
            Sub.AVISOS.ordinal -> Subpagina(R.string.mar_mas_avisos, margen, { sub = -1 }) { m -> avisos(m) }
            Sub.HISTORIAL.ordinal -> Subpagina(R.string.mar_mas_historial, margen, { sub = -1 }) { m -> Historial(tienda, m) }
            Sub.ASPECTO.ordinal -> Subpagina(R.string.mar_mas_aspecto, margen, { sub = -1 }) { m -> PantallaAspecto(m) }
            Sub.CREDITOS.ordinal -> Subpagina(R.string.mar_creditos_titulo, margen, { sub = Sub.ACERCA.ordinal }) { m -> Creditos(m) { sub = LICENCIA + it } }
            in LICENCIA until LICENCIA + BIBLIOTECAS.size -> Subpagina(R.string.mar_licencia, margen, { sub = Sub.CREDITOS.ordinal }) { m -> Licencia(s - LICENCIA, m) }
            else -> Menu(tele, modo, margen, actualizacion, { sub = it.ordinal }, alCambiar, alInstalarBazar, alSoloMovil, alQuitar)
        }
    }
}

@Composable
private fun Menu(
    tele: TeleGuardada?, modo: Modo, margen: PaddingValues, actualizacion: @Composable () -> Unit, alAbrir: (Sub) -> Unit, alCambiar: () -> Unit, alInstalarBazar: () -> Unit, alSoloMovil: () -> Unit, alQuitar: () -> Unit,
) {
    var pregunta by rememberSaveable { mutableStateOf(false) }
    val rollo = rememberScrollState(); val subir = tv.bazar.android.tienda.LocalSubir.current
    LaunchedEffect(subir) { subir.collect { if (it == Pestana.MAS.ordinal) rollo.animateScrollTo(0) } }
    Column(Modifier.fillMaxSize().verticalScroll(rollo).padding(margen).padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.mar_tab_mas), Modifier.semantics { heading() }.padding(start = 4.dp, top = 4.dp), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineMedium)
        actualizacion()
        if (tele != null) Tarjeta(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Icon(Ico.Tele, null, Modifier.size(28.dp), tint = Aspecto.paleta.acento)
                Column(Modifier.weight(1f)) {
                    Text(tele.nombre.ifBlank { stringResource(R.string.mar_tele_sin_nombre) }, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
                    Text("${tele.ip} · " + stringResource(if (modo == Modo.TELE) R.string.mar_modo_tele else R.string.mar_modo_movil), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Grupo {
            Fila(Ico.Repos, R.string.mar_mas_repos, R.string.mar_mas_repos_det) { alAbrir(Sub.REPOS) }
            Fila(Ico.Ipk, R.string.mar_mas_ipk, R.string.mar_mas_ipk_det) { alAbrir(Sub.IPK) }
            Fila(Ico.Aspecto, R.string.mar_mas_aspecto, R.string.mar_mas_aspecto_det) { alAbrir(Sub.ASPECTO) }
            Fila(Ico.Historial, R.string.mar_mas_historial, R.string.mar_mas_historial_det) { alAbrir(Sub.HISTORIAL) }
            Fila(Ico.Campana, R.string.mar_mas_avisos, R.string.mar_mas_avisos_det) { alAbrir(Sub.AVISOS) }
        }
        Grupo {
            Fila(Ico.Cambiar, R.string.mar_mas_cambiar, R.string.mar_mas_cambiar_det, al = alCambiar)
            if (modo == Modo.MOVIL) Fila(Ico.Tele, R.string.mar_mas_instalar_bazar, R.string.mar_mas_instalar_bazar_det, al = alInstalarBazar)
            else Fila(Ico.Movil, R.string.mar_mas_solo_movil, R.string.mar_mas_solo_movil_det, al = alSoloMovil)
            if (tele != null) Fila(Ico.Papelera, R.string.mar_mas_quitar, null, peligro = true) { pregunta = true }
        }
        Grupo { Fila(Ico.Info, R.string.mar_mas_acerca, null) { alAbrir(Sub.ACERCA) } }
    }
    if (pregunta) AlertDialog(
        onDismissRequest = { pregunta = false }, containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = { Text(stringResource(R.string.mar_quitar_titulo)) }, text = { Text(stringResource(R.string.mar_quitar_texto)) },
        confirmButton = { TextButton({ pregunta = false; alQuitar() }) { Text(stringResource(R.string.mar_quitar_si), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ pregunta = false }) { Text(stringResource(R.string.mar_cancelar)) } },
    )
}

@Composable
private fun Grupo(filas: @Composable () -> Unit) = Tarjeta(Modifier.fillMaxWidth()) { Column { filas() } }

@Composable
private fun Fila(icono: ImageVector, titulo: Int, detalle: Int?, peligro: Boolean = false, al: () -> Unit) {
    val tinta = if (peligro) Aspecto.paleta.peligro else MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = al).heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Icon(icono, null, Modifier.size(24.dp), tint = if (peligro) Aspecto.paleta.peligro else Aspecto.paleta.acento)
        Column(Modifier.weight(1f)) {
            Text(stringResource(titulo), color = tinta, style = MaterialTheme.typography.titleMedium)
            if (detalle != null) Text(stringResource(detalle), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        if (!peligro) Icon(Ico.Sigue, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Una pantalla de «Más» con su flecha para volver. Lo de dentro recibe el margen que le queda. */
@Composable
internal fun Subpagina(titulo: Int, margen: PaddingValues, alVolver: () -> Unit, contenido: @Composable (PaddingValues) -> Unit) {
    val atras = stringResource(R.string.mar_atras)
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(top = margen.calculateTopPadding()).padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(alVolver, Modifier.size(48.dp).semantics { contentDescription = atras }) { Icon(Ico.Atras, null, tint = MaterialTheme.colorScheme.onSurface) }
            Text(stringResource(titulo), Modifier.semantics { heading() }.padding(start = 4.dp), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleLarge)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) { contenido(PaddingValues(bottom = margen.calculateBottomPadding())) }
    }
}

@Composable
private fun Acerca(margen: PaddingValues, buscarActualizacion: @Composable () -> Unit, alCreditos: () -> Unit) {
    val contexto = LocalContext.current
    val version = remember(contexto) { runCatching { contexto.packageManager.getPackageInfo(contexto.packageName, 0).versionName }.getOrNull().orEmpty() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(margen).padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(16.dp)) {
        Column {
            Text(stringResource(R.string.app), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.displaySmall)
            Text(stringResource(R.string.mar_version, version), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
        }
        buscarActualizacion()
        Text(stringResource(R.string.mar_acerca_texto), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge)
        Tarjeta(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) {
                Dato(R.string.mar_licencia, "GPL-3.0")
                Dato(R.string.mar_codigo, CODIGO_FUENTE)
            }
        }
        Boton(stringResource(R.string.mar_ver_codigo), Modifier.fillMaxWidth(), Tono.SUAVE) { abreHttps(contexto, CODIGO_FUENTE) }
        Tarjeta(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.mar_legal_titulo), Modifier.semantics { heading() }, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.mar_legal_resumen), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Boton(stringResource(R.string.mar_legal_completo), Modifier.fillMaxWidth(), Tono.SUAVE) { abreHttps(contexto, AVISO_LEGAL) }
        Boton(stringResource(R.string.mar_creditos_titulo), Modifier.fillMaxWidth(), Tono.NEUTRO, al = alCreditos)
        Text(stringResource(R.string.mar_creditos), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun Dato(etiqueta: Int, valor: String) = Column {
    Text(stringResource(etiqueta), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    Text(valor, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge)
}

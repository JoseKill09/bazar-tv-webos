package tv.bazar.android.actualiza

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import tv.bazar.android.R
import tv.bazar.android.tema.LocalPaleta
import tv.bazar.android.tienda.Boton
import tv.bazar.android.tienda.Tarjeta
import tv.bazar.android.tienda.Tono

private fun textoFallo(m: FalloAct) = when (m) {
    FalloAct.SIN_INTERNET -> R.string.act_f_internet
    FalloAct.SERVIDOR -> R.string.act_f_servidor
    FalloAct.FIRMA_INFO -> R.string.act_f_firma_info
    FalloAct.FIRMA -> R.string.act_f_firma
    FalloAct.CERTIFICADO -> R.string.act_f_cert
    FalloAct.PAQUETE -> R.string.act_f_paquete
    FalloAct.SIN_ESPACIO -> R.string.act_f_espacio
    FalloAct.CANCELADO -> R.string.act_f_cancelado
    FalloAct.BLOQUEADO -> R.string.act_f_bloqueado
    FalloAct.INCOMPATIBLE -> R.string.act_f_incompatible
    FalloAct.OTRO -> R.string.act_f_otro
}

/** Lleva al ajuste «instalar apps desconocidas» de esta app (un solo paso). */
fun abreAjusteInstalar(ctx: Context) {
    val i = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).also { if (ctx !is Activity) it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    try { ctx.startActivity(i) } catch (e: ActivityNotFoundException) { ctx.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).also { if (ctx !is Activity) it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }) }
}

@Composable
private fun sinAnimaciones(): Boolean { val c = LocalContext.current; return remember(c) { Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f } }

/** Al volver a la app, si faltaba el permiso y ya se ha dado, la actualización sigue sola. */
@Composable
private fun AlVolver(a: Actualizador) {
    val dueno = LocalLifecycleOwner.current
    DisposableEffect(dueno, a) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) a.alVolver() }
        dueno.lifecycle.addObserver(o); onDispose { dueno.lifecycle.removeObserver(o) }
    }
}

@Composable
private fun idioma() = LocalConfiguration.current.locales[0].language

/** Un solo botón con el avance dentro: la barra se llena de fondo y el texto dice qué pasa. */
@Composable
private fun BotonAvance(texto: String, fraccion: Float?, modifier: Modifier = Modifier) {
    val f by animateFloatAsState(fraccion ?: 0f, if (sinAnimaciones()) androidx.compose.animation.core.snap() else tv.bazar.android.tienda.muelleSuave(), label = "avance")
    val desc = stringResource(R.string.act_progreso)
    Box(
        modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(18.dp)).background(Tono.SUAVE.fondo)
            .semantics(mergeDescendants = true) {
                contentDescription = desc; stateDescription = texto
                if (fraccion != null) progressBarRangeInfo = ProgressBarRangeInfo(fraccion, 0f..1f)
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        if (fraccion != null) Box(Modifier.fillMaxWidth(f.coerceIn(0f, 1f)).fillMaxHeight().background(LocalPaleta.current.acento.copy(alpha = .28f)))
        Text(texto, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), color = LocalPaleta.current.acento, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

/** Para «Más» y el Catálogo: solo aparece si hay una versión nueva (o una actualización en marcha). */
@Composable
fun TarjetaActualizacion(a: Actualizador, modifier: Modifier = Modifier) {
    val e by a.estado.collectAsState(); val ctx = LocalContext.current
    AlVolver(a)
    TarjetaActualizacion(e, modifier, a::actualiza, a::cancela) { abreAjusteInstalar(ctx) }
}

@Composable
fun TarjetaActualizacion(e: EstadoAct, modifier: Modifier = Modifier, actualiza: () -> Unit, cancela: () -> Unit, abreAjuste: () -> Unit) {
    val a = when (e) {
        is EstadoAct.Disponible -> e.a; is EstadoAct.Descargando -> e.a; is EstadoAct.Verificando -> e.a; is EstadoAct.EsperaTele -> e.a; is EstadoAct.FaltaPermiso -> e.a
        is EstadoAct.Instalando -> e.a; is EstadoAct.Confirmar -> e.a; is EstadoAct.Fallo -> e.a; else -> null
    } ?: return
    Tarjeta(modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (e is EstadoAct.FaltaPermiso) {
                Text(stringResource(R.string.act_permiso_titulo), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.act_permiso_texto), color = LocalPaleta.current.suave, style = MaterialTheme.typography.bodyMedium)
                Boton(stringResource(R.string.act_permiso_boton), Modifier.fillMaxWidth(), Tono.FUERTE, al = abreAjuste)
                Boton(stringResource(R.string.act_cancelar), Modifier.fillMaxWidth(), Tono.TEXTO, chico = true, al = cancela)
                return@Column
            }
            Text(stringResource(R.string.act_nueva, a.versionName), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            val notas = a.notas.para(idioma())
            if (notas.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.act_novedades), color = LocalPaleta.current.suave, style = MaterialTheme.typography.labelMedium)
                    Text(notas, color = LocalPaleta.current.suave, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (e is EstadoAct.Fallo) Text(stringResource(textoFallo(e.motivo)), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = LocalPaleta.current.peligro, style = MaterialTheme.typography.bodyMedium)
            when (e) {
                is EstadoAct.Descargando -> { val f = (e.hecho.toFloat() / a.bytes).coerceIn(0f, 1f); BotonAvance(stringResource(R.string.act_descargando, (f * 100).toInt()), f) }
                is EstadoAct.Verificando -> BotonAvance(stringResource(R.string.act_verificando), null)
                is EstadoAct.EsperaTele -> BotonAvance(stringResource(R.string.act_espera_tele), null)
                is EstadoAct.Instalando -> BotonAvance(stringResource(R.string.act_instalando), null)
                is EstadoAct.Confirmar -> BotonAvance(stringResource(R.string.act_confirmar), null)
                else -> Boton(stringResource(R.string.act_actualizar), Modifier.fillMaxWidth(), Tono.FUERTE, al = actualiza)
            }
            if (e is EstadoAct.Descargando || e is EstadoAct.EsperaTele || e is EstadoAct.Confirmar) Boton(stringResource(R.string.act_cancelar), Modifier.fillMaxWidth(), Tono.TEXTO, chico = true, al = cancela)
        }
    }
}

/** Para Acerca de: versión instalada, botón y resultado. */
@Composable
fun BuscarActualizaciones(a: Actualizador, versionActual: String, modifier: Modifier = Modifier) {
    val e by a.estado.collectAsState()
    BuscarActualizaciones(e, versionActual, modifier, a::buscaAhora)
}

@Composable
fun BuscarActualizaciones(e: EstadoAct, versionActual: String, modifier: Modifier = Modifier, busca: () -> Unit) {
    val libre = e !is EstadoAct.Buscando && e !is EstadoAct.Descargando && e !is EstadoAct.Verificando && e !is EstadoAct.Instalando && e !is EstadoAct.Confirmar && e !is EstadoAct.EsperaTele
    val resultado = when (e) {
        is EstadoAct.Buscando -> stringResource(R.string.act_buscando)
        is EstadoAct.AlDia -> stringResource(R.string.act_al_dia)
        is EstadoAct.Disponible -> stringResource(R.string.act_hay, e.a.versionName)
        is EstadoAct.Fallo -> if (e.a != null) stringResource(R.string.act_hay, e.a.versionName) else stringResource(textoFallo(e.motivo))
        else -> ""
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.act_version, versionActual), style = MaterialTheme.typography.bodyLarge)
        if (resultado.isNotEmpty()) Text(resultado, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = if (e is EstadoAct.Fallo && e.a == null) LocalPaleta.current.peligro else LocalPaleta.current.suave, style = MaterialTheme.typography.bodyMedium)
        Boton(stringResource(R.string.act_buscar), Modifier.fillMaxWidth(), Tono.NEUTRO, activo = libre, al = busca)
    }
}

/** «Bazar TV está actualizada» con las novedades, una sola vez tras reabrir la app ya actualizada. */
@Composable
fun AvisoActualizadaUi(a: Actualizador, modifier: Modifier = Modifier) {
    val av by a.aviso.collectAsState()
    av?.let { AvisoActualizadaUi(it, modifier, a::descartaAviso) }
}

@Composable
fun AvisoActualizadaUi(av: AvisoActualizada, modifier: Modifier = Modifier, entendido: () -> Unit) {
    val notas = av.notas.para(idioma())
    Tarjeta(modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.act_actualizada), Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.act_actualizada_a, av.versionName), color = LocalPaleta.current.suave, style = MaterialTheme.typography.bodyMedium)
            if (notas.isNotEmpty()) {
                Text(stringResource(R.string.act_novedades), color = LocalPaleta.current.suave, style = MaterialTheme.typography.labelMedium)
                Text(notas, color = LocalPaleta.current.suave, style = MaterialTheme.typography.bodyMedium)
            }
            Boton(stringResource(R.string.act_entendido), Modifier.fillMaxWidth(), Tono.SUAVE, al = entendido)
        }
    }
}

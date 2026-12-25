package tv.bazar.android.fondo

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.heading
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.toggleable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import tv.bazar.android.R
import tv.bazar.android.tema.LocalPaleta
import tv.bazar.android.tienda.Boton
import tv.bazar.android.tienda.Tarjeta
import tv.bazar.android.tienda.Tono

/** Pide el permiso de notificaciones y devuelve si se concedió. Se inyecta para poder probarlo. */
fun interface PideAvisos { fun pide(alResultado: (Boolean) -> Unit) }
@Composable
fun recuerdaPideAvisos(): PideAvisos {
    var cb by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    val lanza = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> cb?.invoke(ok); cb = null }
    return remember(lanza) { PideAvisos { r -> cb = r; lanza.launch(Manifest.permission.POST_NOTIFICATIONS) } }
}

/** Cuándo toca más o menos la próxima vez; null si aún no hay una primera. */
fun siguiente(est: EstadoFondo, f: Funcion): Long? {
    val (ultima, horas) = when (f) { Funcion.SESION -> est.ultimaSesion to PERIODO_SESION_H; Funcion.NOVEDADES -> est.ultimaNovedades to 24L; Funcion.BORRADAS -> est.ultimaBorradas to 12L }
    return if (ultima == 0L) null else ultima + horas * 3_600_000L
}

private fun abre(c: Context, vararg intentos: Intent) { for (i in intentos) if (runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return }

@Composable
fun AvisosYSesion(margen: PaddingValues, control: ControlFondo, modifier: Modifier = Modifier, reloj: Reloj = Reloj { System.currentTimeMillis() }, permiso: (Context) -> Boolean = ::permisoDeAvisos, pide: PideAvisos = recuerdaPideAvisos()) {
    val est by control.estado.collectAsState(); val ctx = LocalContext.current; val ambito = rememberCoroutineScope()
    var sinPermiso by remember { mutableStateOf(false) }
    var renovando by remember { mutableStateOf(false) }; var leyendo by remember { mutableStateOf(false) }
    var pedirClave by remember { mutableStateOf(false) }; var falloLeer by remember { mutableStateOf<MotivoAcceso?>(null) }
    var sinKeyServer by remember { mutableStateOf(false) } // con la clave escrita y sin respuesta, lo normal es Key Server apagado
    var revisa by remember { mutableIntStateOf(0) }       // vuelve a mirar el permiso tras pedirlo
    val ahora = reloj.ahora()

    fun lee(clave: String?) {
        ambito.launch {
            leyendo = true; falloLeer = null; sinKeyServer = false
            try { control.leeCodigo(clave); pedirClave = false; if (control.estado.value.sesion) control.renuevaAhora() } // la primera renovación, ya: así se ve cuánto queda
            catch (e: CancellationException) { throw e }
            catch (e: FalloAcceso) { if (e.motivo == MotivoAcceso.SIN_CLAVE || e.motivo == MotivoAcceso.CLAVE_INCORRECTA) { pedirClave = true; if (clave != null) falloLeer = e.motivo } else { sinKeyServer = clave != null && e.motivo == MotivoAcceso.SIN_RESPUESTA; if (!sinKeyServer) pedirClave = false; falloLeer = e.motivo } }
            catch (e: Exception) { falloLeer = MotivoAcceso.SIN_RESPUESTA }
            leyendo = false
        }
    }
    fun enciende(f: Funcion) { control.activa(f, true); sinPermiso = false; if (f == Funcion.SESION && !est.hayCodigo) lee(null) }
    fun alterna(f: Funcion, on: Boolean) {
        if (!on) { control.activa(f, false); return }
        if (permiso(ctx)) enciende(f) else pide.pide { ok -> revisa++; if (ok) enciende(f) else sinPermiso = true }
    }

    Column(modifier.verticalScroll(rememberScrollState()).padding(margen).padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.fon_titulo), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        Text(stringResource(R.string.fon_sub), style = MaterialTheme.typography.bodyMedium, color = LocalPaleta.current.suave)

        Bloque(R.string.fon_sesion_t, R.string.fon_sesion_d, est.sesion, { alterna(Funcion.SESION, it) }) {
            if (est.sesion) {
                val q = est.quedan(ahora)
                Text(when { q == null -> stringResource(R.string.fon_quedan_nada); q < 24 -> stringResource(R.string.fon_quedan_hoy); else -> pluralStringResource(R.plurals.fon_quedan, q / 24, q / 24) },
                    style = MaterialTheme.typography.titleLarge, color = if (q != null && q < HORAS_AVISO) LocalPaleta.current.peligro else LocalPaleta.current.acento)
                Tiempos(est, Funcion.SESION, ahora)
                val res = falloLeer?.let { when (it) { MotivoAcceso.SIN_RESPUESTA -> if (sinKeyServer) R.string.fon_acc_sin_keyserver else R.string.fon_acc_sin_respuesta; MotivoAcceso.SIN_CODIGO -> R.string.fon_acc_sin_codigo; MotivoAcceso.CLAVE_INCORRECTA -> R.string.fon_acc_clave_incorrecta; MotivoAcceso.SIN_CLAVE -> null } }
                    ?: when { !est.hayCodigo || est.resultado == Resultado.SIN_CODIGO -> R.string.fon_res_sin_codigo; est.resultado == Resultado.RECHAZADA -> R.string.fon_res_rechazada; est.resultado == Resultado.TEMPORAL -> R.string.fon_res_temporal; est.resultado == Resultado.BIEN -> R.string.fon_res_bien; else -> null }
                if (res != null) Text(stringResource(res), style = MaterialTheme.typography.bodyMedium, color = if (falloLeer == null && (res == R.string.fon_res_bien || res == R.string.fon_res_sin_codigo)) LocalPaleta.current.suave else LocalPaleta.current.peligro, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                val rechazada = est.resultado == Resultado.RECHAZADA
                if (est.hayCodigo && !rechazada) Boton(stringResource(if (renovando) R.string.fon_renovando else R.string.fon_renovar), Modifier.fillMaxWidth(), Tono.SUAVE, activo = !renovando) {
                    ambito.launch { renovando = true; try { control.renuevaAhora() } finally { renovando = false } }
                }
                if (pedirClave) PedirClave(falloLeer == MotivoAcceso.CLAVE_INCORRECTA, leyendo, { pedirClave = false; falloLeer = null }) { lee(it) }
                else Boton(stringResource(if (leyendo) R.string.fon_leyendo else R.string.fon_leer), Modifier.fillMaxWidth(), if (!est.hayCodigo || rechazada) Tono.SUAVE else Tono.NEUTRO, activo = !leyendo) { lee(null) }
            }
        }
        Bloque(R.string.fon_nov_t, R.string.fon_nov_d, est.novedades, { alterna(Funcion.NOVEDADES, it) }) { if (est.novedades) Tiempos(est, Funcion.NOVEDADES, ahora) }
        Bloque(R.string.fon_bor_t, R.string.fon_bor_d, est.borradas, { alterna(Funcion.BORRADAS, it) }) { if (est.borradas) Tiempos(est, Funcion.BORRADAS, ahora) }

        if (sinPermiso || (revisa >= 0 && (est.sesion || est.novedades || est.borradas) && !permiso(ctx))) Nota(R.string.fon_perm_t, R.string.fon_perm, R.string.fon_perm_ajustes) {
            abre(ctx, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName), Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
        }
        Nota(R.string.fon_limites_t, R.string.fon_limites, null, R.string.fon_uno) {}
        // Solo lleva a la lista del sistema: no se pide la exención ni se muestra ningún diálogo de permiso
        Nota(R.string.fon_bat_t, R.string.fon_bat, R.string.fon_bat_ajustes) { abre(ctx, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))) }
    }
}

@Composable
private fun Tiempos(est: EstadoFondo, f: Funcion, ahora: Long) {
    val c = LocalContext.current
    fun fecha(t: Long) = DateUtils.formatDateTime(c, t, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH)
    val ultima = when (f) { Funcion.SESION -> est.ultimaSesion; Funcion.NOVEDADES -> est.ultimaNovedades; Funcion.BORRADAS -> est.ultimaBorradas }
    val sig = siguiente(est, f)
    Text(stringResource(R.string.fon_ultima, if (ultima == 0L) stringResource(R.string.fon_nunca) else fecha(ultima)), style = MaterialTheme.typography.bodySmall, color = LocalPaleta.current.suave)
    Text(stringResource(R.string.fon_siguiente, when { sig == null -> stringResource(R.string.fon_pronto); sig <= ahora -> stringResource(R.string.fon_proximas); else -> fecha(sig) }), style = MaterialTheme.typography.bodySmall, color = LocalPaleta.current.suave)
}

/** Interruptor con su explicación: toda la fila se pulsa, y TalkBack lo anuncia como interruptor con su estado. */
@Composable
private fun Bloque(titulo: Int, texto: Int, on: Boolean, cambia: (Boolean) -> Unit, detalle: @Composable () -> Unit) = Tarjeta(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(on, role = Role.Switch, onValueChange = cambia), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(titulo), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(texto), style = MaterialTheme.typography.bodySmall, color = LocalPaleta.current.suave)
            }
            Switch(on, null)
        }
        detalle()
    }
}

@Composable
private fun Nota(titulo: Int, texto: Int, boton: Int?, extra: Int? = null, al: () -> Unit) = Tarjeta(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(titulo), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(texto), style = MaterialTheme.typography.bodySmall, color = LocalPaleta.current.suave)
        if (extra != null) Text(stringResource(extra), style = MaterialTheme.typography.bodySmall, color = LocalPaleta.current.suave)
        if (boton != null) Boton(stringResource(boton), Modifier.fillMaxWidth(), Tono.NEUTRO, chico = true, al = al)
    }
}

/** Va en el sitio del botón que la abre: más abajo quedaría fuera de la pantalla. La passphrase no se guarda. */
@Composable
private fun PedirClave(mal: Boolean, ocupado: Boolean, cancela: () -> Unit, sigue: (String) -> Unit) {
    var clave by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.fon_clave_t), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.fon_clave_d), style = MaterialTheme.typography.bodySmall, color = LocalPaleta.current.suave)
        OutlinedTextField(clave, { clave = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.fon_clave_campo)) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false), isError = mal, supportingText = if (mal) ({ Text(stringResource(R.string.fon_acc_clave_incorrecta)) }) else null)
        Boton(stringResource(if (ocupado) R.string.fon_leyendo else R.string.fon_seguir), Modifier.fillMaxWidth(), Tono.SUAVE, activo = clave.isNotEmpty() && !ocupado, chico = true) { sigue(clave) }
        Boton(stringResource(R.string.fon_cancelar), Modifier.fillMaxWidth(), Tono.TEXTO, chico = true, al = cancela)
    }
}

/** Tarjeta pequeña que el marco enseña al conectar la tele. No hace nada por sí sola: [alVer] lleva a Avisos y sesión, [alCerrar] la descarta. */
@Composable
fun InvitacionAvisos(alVer: () -> Unit, alCerrar: () -> Unit, modifier: Modifier = Modifier) = Tarjeta(modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.fon_inv_t), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.fon_inv), style = MaterialTheme.typography.bodySmall, color = LocalPaleta.current.suave)
        Boton(stringResource(R.string.fon_inv_ver), Modifier.fillMaxWidth(), Tono.SUAVE, chico = true, al = alVer)
        Boton(stringResource(R.string.fon_inv_no), Modifier.fillMaxWidth(), Tono.TEXTO, chico = true, al = alCerrar)
    }
}

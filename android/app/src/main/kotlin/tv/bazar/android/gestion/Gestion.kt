package tv.bazar.android.gestion

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import tv.bazar.android.R
import tv.bazar.android.tele.Buscador
import tv.bazar.android.tienda.Teles

private const val TOPE_BUSQUEDA = 30_000L

/**
 * Emparejar con la Bazar TV de la tele, por QR o PIN. Acaba en [Teles.vincula]; entonces llama a [alListo].
 * [alInstalar] vuelve al asistente; [alVolver] solo existe si ya hay una tele y se puede dejar como estaba.
 */
@Composable
fun Gestion(buscador: Buscador, teles: Teles, alInstalar: () -> Unit, alVolver: (() -> Unit)?, alListo: () -> Unit) {
    val contexto = LocalContext.current
    var pantalla by rememberSaveable(stateSaver = GuardaPantalla) { mutableStateOf<Pantalla>(Pantalla.Conectar) }
    var aviso by rememberSaveable { mutableStateOf<AvisoCamara?>(null) }
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { si ->
        if (si) pantalla = Pantalla.Lector else aviso = AvisoCamara.SIN_PERMISO
    }
    fun ve(p: Pantalla) { aviso = null; pantalla = p }
    fun escanea() = when {
        !contexto.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) -> aviso = AvisoCamara.SIN_CAMARA
        contexto.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED -> ve(Pantalla.Lector)
        else -> permiso.launch(Manifest.permission.CAMERA)
    }

    when (val p = pantalla) {
        Pantalla.Conectar -> {
            BackHandler { if (alVolver != null) alVolver() else alInstalar() }
            Conectar(
                aviso = aviso, alEscanear = ::escanea, alPin = { ve(Pantalla.Buscando()) }, alInstalar = alInstalar,
                alAjustes = {
                    runCatching { contexto.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", contexto.packageName, null))) }
                },
                alVolver = alVolver,
            )
        }
        Pantalla.Lector -> {
            BackHandler { ve(Pantalla.Conectar) }
            Lector(
                alLeer = { ve(Pantalla.Vinculando(it.base, codigo = it.codigo)) }, alPin = { ve(Pantalla.Buscando()) }, alCerrar = { ve(Pantalla.Conectar) },
                alFallar = { pantalla = Pantalla.Conectar; aviso = AvisoCamara.SIN_CAMARA },
            )
        }
        is Pantalla.Buscando -> {
            BackHandler { ve(Pantalla.Conectar) }
            LaunchedEffect(p) {
                val halladas = try { withTimeout(TOPE_BUSQUEDA) { buscador.bazares() } }
                catch (e: TimeoutCancellationException) { emptyList() } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() }
                ve(trasBuscar(halladas, p.anterior))
            }
            Buscando(alAMano = { ve(Pantalla.AMano) }) { ve(Pantalla.Conectar) }
        }
        is Pantalla.Elegir -> {
            BackHandler { ve(Pantalla.Conectar) }
            Elegir(p.bases, p.cambiada, alElegir = { ve(Pantalla.Pin(it)) }, alBuscar = { ve(Pantalla.Buscando()) }, alAMano = { ve(Pantalla.AMano) })
        }
        Pantalla.Ninguna -> {
            BackHandler { ve(Pantalla.Conectar) }
            Ninguna(alBuscar = { ve(Pantalla.Buscando()) }, alAMano = { ve(Pantalla.AMano) }, alVolver = { ve(Pantalla.Conectar) })
        }
        Pantalla.AMano -> {
            BackHandler { ve(Pantalla.Conectar) }
            AMano(alConectar = { ve(Pantalla.Pin(it)) }, alVolver = { ve(Pantalla.Conectar) })
        }
        is Pantalla.Pin -> {
            BackHandler { ve(Pantalla.Conectar) }
            PedirPin(p.base, alEnviar = { ve(Pantalla.Vinculando(p.base, pin = it)) }, alVolver = { ve(Pantalla.Conectar) })
        }
        is Pantalla.Vinculando -> {
            BackHandler { ve(Pantalla.Conectar) }
            LaunchedEffect(p) {
                try { teles.vincula(p.base, p.codigo, p.pin); alListo() }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { ve(Pantalla.Fallo(p.base, e.message?.takeIf { it.isNotBlank() } ?: contexto.getString(R.string.mar_vincula_fallo), p.pin != null)) }
            }
            Cargando(ipDe(p.base))
        }
        is Pantalla.Fallo -> {
            BackHandler { ve(Pantalla.Conectar) }
            // Con la Bazar TV de la tele antigua, reintentar no sirve de nada: el botón principal lleva al asistente para ponerle la nueva
            Fallo(p, alReintentar = { ve(if (p.conPin) Pantalla.Pin(p.base) else Pantalla.Conectar) }, alOtra = { ve(Pantalla.Conectar) }, alActualizar = if (pideActualizarLaTele(contexto, p.mensaje)) alInstalar else null)
        }
    }
}

/** El fallo viene de una Bazar TV antigua en la tele (el texto es uno de los que dicen «Actualiza Bazar TV en la tele»). */
internal fun pideActualizarLaTele(contexto: android.content.Context, mensaje: String) =
    intArrayOf(R.string.red_actualiza, R.string.red_ilegible, R.string.red_peticion, R.string.red_accion_desconocida).any { mensaje == contexto.getString(it) }

package tv.bazar.android

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import tv.bazar.android.actualiza.Actualiza
import tv.bazar.android.actualiza.Actualizador
import tv.bazar.android.actualiza.AvisoActualizadaUi
import tv.bazar.android.actualiza.BuscarActualizaciones
import tv.bazar.android.actualiza.EstadoAct
import tv.bazar.android.actualiza.TarjetaActualizacion
import tv.bazar.android.firma.Firma
import tv.bazar.android.fondo.AvisadorSistema
import tv.bazar.android.fondo.AvisosYSesion
import tv.bazar.android.fondo.Catalogo
import tv.bazar.android.fondo.Fondo
import tv.bazar.android.fondo.InvitacionAvisos
import tv.bazar.android.fondo.RedCasaSistema
import tv.bazar.android.marco.DESTINO_AVISOS
import tv.bazar.android.tele.AccesoSsh
import tv.bazar.android.tienda.Conexion
import tv.bazar.android.tienda.Fase
import tv.bazar.android.fondo.Piezas as PiezasFondo
import tv.bazar.android.marco.Raiz
import tv.bazar.android.movil.LectorUri
import tv.bazar.android.movil.PlanoAndroid
import tv.bazar.android.movil.TextosAndroid
import tv.bazar.android.movil.TiendaMovil
import tv.bazar.android.nucleo.NucleoRed
import tv.bazar.android.red.ArchivosDeContexto
import tv.bazar.android.red.CofreKeystore
import tv.bazar.android.red.FabricaMovil
import tv.bazar.android.red.Liberable
import tv.bazar.android.red.TelesGuardadas
import tv.bazar.android.red.TextosDeContexto
import tv.bazar.android.tele.CifraKeystore
import tv.bazar.android.tele.Llaves
import tv.bazar.android.tele.MandoSsh
import tv.bazar.android.tele.RedDeCasa
import tv.bazar.android.tele.TeleLg
import tv.bazar.android.tienda.Modo
import tv.bazar.android.tienda.Teles
import tv.bazar.android.tienda.Tienda
import java.io.File

/** El único sitio donde se unen las piezas reales. */
@Composable
fun Montaje(entrante: Uri? = null, alConsumir: () -> Unit = {}, destino: String? = null, alAtendido: () -> Unit = {}) {
    val contexto = LocalContext.current.applicationContext
    val piezas = remember { Piezas.de(contexto) }
    val fondo = piezas.fondo; val act = piezas.actualizador
    val est by fondo.estado.collectAsState(); val ea by act.estado.collectAsState(); val actual by piezas.teles.actual.collectAsState(); val tienda by piezas.teles.tienda.collectAsState()
    // El enlace de «Ver los avisos» de la invitación: se suma al destino que pide una notificación
    var propio by remember { mutableStateOf<String?>(null) }
    val version = remember { runCatching { contexto.packageManager.getPackageInfo(contexto.packageName, 0).versionName }.getOrNull().orEmpty() }

    LaunchedEffect(Unit) { fondo.reprograma(); act.buscaAlAbrir() }
    // Lo que la app ve de verdad en la tele vale como comprobación buena para el aviso de apps borradas; lo que se quita a propósito no cuenta
    LaunchedEffect(tienda) {
        val t = tienda ?: return@LaunchedEffect
        launch { t.estado.map { e -> if (e.conexion == Conexion.CONECTADA && !e.leyendo) (e.instaladas.map { it.id } + e.sueltas.map { it.id }).toSet() else emptySet() }.distinctUntilChanged().collect { if (it.isNotEmpty()) fondo.listaVista(it) } }
        launch { t.acabadas.collect { if (it.quita && it.fase == Fase.HECHA) fondo.desinstaladas(listOf(it.id)) } }
    }
    val hayNueva = when (ea) { is EstadoAct.Reposo, is EstadoAct.Buscando, is EstadoAct.AlDia -> false; is EstadoAct.Fallo -> (ea as EstadoAct.Fallo).a != null; else -> true }

    Box {
        Raiz(
            piezas.teles, piezas.tele, piezas.tele, entrante, alConsumir,
            avisos = { margen -> AvisosYSesion(margen, fondo) },
            invitacion = { if (est.invitar && actual != null) InvitacionAvisos({ propio = DESTINO_AVISOS; fondo.cierraInvitacion() }, fondo::cierraInvitacion) },
            actualizacion = { TarjetaActualizacion(act) },
            buscarActualizacion = { BuscarActualizaciones(act, version) },
            hayActualizacion = hayNueva, destino = destino ?: propio, alAtendido = { if (destino != null) alAtendido() else propio = null },
        )
        AvisoActualizadaUi(act, Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(16.dp))
    }
}

/** Una sola vez por proceso: girar el móvil no puede crear otra tienda ni cortar una instalación. */
internal class Piezas private constructor(private val contexto: Context) {
    private val firma = Firma.deLaApp(contexto)
    val tele = TeleLg(contexto, firma::deLaTele)
    val teles: Teles = TelesGuardadas(
        carpeta = contexto.noBackupFilesDir, textos = TextosDeContexto(contexto), cofre = CofreKeystore(),
        archivos = ArchivosDeContexto(contexto.contentResolver), fabrica = Movil(contexto, tele, firma),
    )
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.Main) // no .immediate: así un cambio de modo con la misma tele no cuenta como olvidarla

    /** Se busca solo al abrir (cada 12 h como mucho) y no instala mientras la tele esté instalando algo. */
    val actualizador: Actualizador by lazy { Actualiza.deLaApp(contexto, { teles.tienda.value?.estado?.value?.tareas?.isNotEmpty() == true }) }

    /** Avisos y renovación en segundo plano. Es la misma instancia para la pantalla y para los trabajos del sistema (ver [Bazar]). */
    val fondo: Fondo by lazy {
        val textos = TextosAndroid(contexto)
        val acceso = AccesoSsh({ ip -> Llaves(File(contexto.noBackupFilesDir, "llaves"), CifraKeystore(), textos, RedDeCasa(tele, ip)) }, textos, { ip -> RedDeCasa(tele, ip) })
        // Los trabajos leen la lista ya guardada (la de la tienda del móvil); con la tele sin conectar, o la de Bazar TV aún sin leer, no hay nada que decir y no se avisa
        val catalogo = Catalogo {
            val t = teles.tienda.value ?: return@Catalogo null
            if (t.estado.value.modo == Modo.TELE && t.estado.value.apps.isEmpty()) null else withTimeoutOrNull(8_000) { t.estado.first { it.apps.isNotEmpty() } }?.apps
        }
        Fondo(contexto, PiezasFondo(acceso, { teles.actual.value?.ip }, catalogo, red = RedCasaSistema(contexto), avisador = AvisadorSistema(contexto))).also { it.vigila(ambito, teles.actual) }
    }

    companion object {
        @Volatile private var unica: Piezas? = null
        fun de(contexto: Context): Piezas = unica ?: synchronized(this) { unica ?: Piezas(contexto.applicationContext).also { unica = it } }
    }
}

/** El modo «Solo el móvil»: la llave de cada tele y su tienda por SSH. */
private class Movil(private val contexto: Context, private val tele: TeleLg, private val firma: Firma) : FabricaMovil {
    private val textos = TextosAndroid(contexto)
    private val nucleo by lazy { NucleoRed.crea(contexto) }
    private fun llaves(ip: String) = Llaves(File(contexto.noBackupFilesDir, "llaves"), CifraKeystore(), textos, RedDeCasa(tele, ip))
    private fun mando(ip: String) = MandoSsh(ip, llaves(ip), textos, RedDeCasa(tele, ip))

    override suspend fun conecta(ip: String, clave: String): String {
        llaves(ip).conecta(ip, clave)
        val m = mando(ip)
        // El nombre es un detalle: si la tele no lo dice, la llave ya está comprobada
        return try { m.datos().modelo } catch (e: CancellationException) { throw e } catch (e: Exception) { "" } finally { m.cierra() }
    }

    override fun tienda(ip: String): Tienda {
        val t = TiendaMovil(
            carpeta = File(contexto.filesDir, "movil/" + ip.replace('.', '_')), descargas = File(contexto.cacheDir, "movil"), nucleo = nucleo,
            mando = mando(ip), textos = textos, lector = LectorUri(contexto), firmaValida = firma::deLaTele, plano = PlanoAndroid(contexto),
        )
        return object : Tienda by t, Liberable { override fun libera() = t.libera() }
    }

    override fun olvida(ip: String) = llaves(ip).olvida(ip)
}

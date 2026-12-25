package tv.bazar.android.fondo

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import tv.bazar.android.tienda.TeleGuardada

/** Lo que usa la pantalla. */
interface ControlFondo {
    val estado: StateFlow<EstadoFondo>
    /** Encender o apagar. Al encender se programa el trabajo; al apagar se cancela y se retira su aviso. */
    fun activa(f: Funcion, on: Boolean)
    suspend fun renuevaAhora(): Renovada
    /** Lee el código de la tele por SSH. Lanza [FalloAcceso]; con SIN_CLAVE hay que repetir con la passphrase. */
    suspend fun leeCodigo(clave: String?)
    fun cierraInvitacion()
}

/** Todo lo que el director conecta. [ip] es la de la tele actual, o null si no hay. */
class Piezas(val acceso: AccesoTele, val ip: () -> String?, val catalogo: Catalogo, val pasarela: PasarelaLg = PasarelaHttp.lg(), val cofre: Cofre = CofreAes.delSistema(),
    val red: RedCasa, val reloj: Reloj = Reloj { System.currentTimeMillis() }, val avisador: Avisador)

interface Planificador { fun programa(f: Funcion); fun cancela(f: Funcion) }

class Fondo(contexto: Context, private val p: Piezas, private val plan: Planificador = PlanificadorWm(contexto)) : ControlFondo {
    private val ajustes = Ajustes(contexto, p.cofre)
    private val renovador = Renovador(ajustes, p.pasarela, p.reloj, p.avisador)
    private val novedades = AvisoActualizaciones(ajustes, p.catalogo, p.reloj, p.avisador)
    private val borradas = AvisoBorradas(ajustes, p.acceso, p.red, p.reloj, p.avisador)
    private val uno = Mutex()      // un solo renovador a la vez, sea el trabajo o el botón
    override val estado get() = ajustes.estado

    override fun activa(f: Funcion, on: Boolean) {
        ajustes.activa(f, on)
        if (on) plan.programa(f) else { plan.cancela(f); p.avisador.quita(canalDe(f)) }
    }
    /** Al arrancar la app: vuelve a pedir los trabajos de lo que esté encendido (no repite los que ya existen). */
    fun reprograma() { Funcion.entries.filter { estado.value.on(it) }.forEach(plan::programa) }

    override suspend fun renuevaAhora() = uno.withLock { renovador.renueva(true) }
    override suspend fun leeCodigo(clave: String?) { val ip = p.ip() ?: throw FalloAcceso(MotivoAcceso.SIN_RESPUESTA); renovador.leeCodigo(p.acceso, ip, clave) }
    override fun cierraInvitacion() = ajustes.cierraInvitacion()

    /** Para el trabajo periódico. true = reintentar con espera. */
    suspend fun trabajoSesion(intento: Int): Boolean {
        if (!estado.value.sesion || p.ip() == null) return false
        val r = uno.withLock { renovador.renueva(definitivo = intento >= REINTENTOS) }
        return r is Renovada.Temporal && intento < REINTENTOS
    }
    suspend fun trabajoNovedades() { if (estado.value.novedades) novedades.comprueba() }
    suspend fun trabajoBorradas() { if (estado.value.borradas) borradas.comprueba(p.ip()) }

    /** Desde la app, con la tele conectada: lo que se ve de verdad vale como una comprobación buena; lo que se quita a propósito deja de contar. */
    fun listaVista(ids: Collection<String>) { p.ip()?.let { borradas.vistas(it, ids) } }
    fun desinstaladas(ids: Collection<String>) { p.ip()?.let { borradas.quitadas(it, ids) } }

    /** Al olvidar la tele: se cancela todo y se borra todo, incluido el código. */
    fun olvida() {
        Funcion.entries.forEach(plan::cancela); Canal.entries.forEach(p.avisador::quita); ajustes.borraTodo()
    }
    /** Olvida cuando la tele guardada desaparece o cambia. La primera emisión solo se recuerda. */
    fun vigila(ambito: CoroutineScope, tele: StateFlow<TeleGuardada?>) {
        ambito.launch { var antes: String? = null; var primera = true
            tele.collect { t -> if (!primera && antes != null && t?.ip != antes) olvida(); antes = t?.ip; primera = false } }
    }

    companion object {
        const val REINTENTOS = 3
        private var unica: Fondo? = null
        private var proveedor: ((Context) -> Fondo)? = null
        /** Se llama en Application.onCreate: así los trabajos funcionan aunque el proceso nazca solo para ellos. */
        fun registra(proveedor: (Context) -> Fondo) { this.proveedor = proveedor; unica = null }
        fun de(c: Context): Fondo? = unica ?: proveedor?.invoke(c.applicationContext)?.also { unica = it }
        internal fun reinicia() { unica = null; proveedor = null }
        fun canalDe(f: Funcion) = when (f) { Funcion.SESION -> Canal.SESION; Funcion.NOVEDADES -> Canal.NOVEDADES; Funcion.BORRADAS -> Canal.BORRADAS }
    }
}

/** Sin alarmas exactas ni servicios permanentes: solo trabajo periódico del sistema. */
class PlanificadorWm(private val c: Context) : Planificador {
    override fun programa(f: Funcion) {
        val (horas, flex, red) = when (f) { Funcion.SESION -> Triple(PERIODO_SESION_H, 12L, NetworkType.CONNECTED); Funcion.NOVEDADES -> Triple(24L, 6L, NetworkType.NOT_REQUIRED); Funcion.BORRADAS -> Triple(12L, 3L, NetworkType.UNMETERED) }
        val pedido = when (f) { Funcion.SESION -> PeriodicWorkRequestBuilder<TrabajoSesion>(horas, TimeUnit.HOURS, flex, TimeUnit.HOURS); Funcion.NOVEDADES -> PeriodicWorkRequestBuilder<TrabajoNovedades>(horas, TimeUnit.HOURS, flex, TimeUnit.HOURS); Funcion.BORRADAS -> PeriodicWorkRequestBuilder<TrabajoBorradas>(horas, TimeUnit.HOURS, flex, TimeUnit.HOURS) }
            .setConstraints(Constraints.Builder().setRequiredNetworkType(red).setRequiresBatteryNotLow(true).build()).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES).build()
        WorkManager.getInstance(c).enqueueUniquePeriodicWork(nombre(f), ExistingPeriodicWorkPolicy.KEEP, pedido)
    }
    override fun cancela(f: Funcion) { WorkManager.getInstance(c).cancelUniqueWork(nombre(f)) }
    companion object { fun nombre(f: Funcion) = "fondo-" + f.name.lowercase() }
}

class TrabajoSesion(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork() = if (Fondo.de(applicationContext)?.trabajoSesion(runAttemptCount) == true) Result.retry() else Result.success()
}
class TrabajoNovedades(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result { Fondo.de(applicationContext)?.trabajoNovedades(); return Result.success() }
}
class TrabajoBorradas(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result { Fondo.de(applicationContext)?.trabajoBorradas(); return Result.success() }
}

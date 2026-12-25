package tv.bazar.android.listas

import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tv.bazar.android.tienda.FalloTienda
import tv.bazar.android.tienda.Tienda
import java.util.WeakHashMap

sealed interface FinEnvio { data class Hecho(val nombre: String) : FinEnvio; data object Cancelado : FinEnvio; /** Vacío = sin mensaje propio. */ data class Fallo(val texto: String) : FinEnvio }
data class EstadoEnvio(/** null = no hay envío en marcha. */ val nombre: String? = null, val avance: Float = 0f, /** Cómo acabó el último, hasta que la pantalla lo reconozca. */ val fin: FinEnvio? = null)

/** El envío de un IPK del móvil. Vive con la [Tienda], no con la pantalla: seguir en marcha al salir o girar, y al volver se ve su avance. */
class EnvioIpk private constructor() {
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _estado = MutableStateFlow(EstadoEnvio()); val estado: StateFlow<EstadoEnvio> get() = _estado
    private var trabajo: Job? = null

    /** false si ya hay uno en marcha: no se corta ni se mezcla. */
    fun envia(tienda: Tienda, archivo: Uri, nombre: String): Boolean {
        if (_estado.value.nombre != null) return false
        _estado.value = EstadoEnvio(nombre)
        trabajo = alcance.launch {
            var fin: FinEnvio = FinEnvio.Cancelado
            try { fin = FinEnvio.Hecho(tienda.ipkDeArchivo(archivo) { v -> _estado.update { if (it.nombre != null) it.copy(avance = v) else it } }) }
            catch (c: CancellationException) { throw c }
            catch (f: FalloTienda) { fin = FinEnvio.Fallo(f.message.orEmpty()) }
            catch (e: Exception) { fin = FinEnvio.Fallo("") }
            finally { _estado.value = EstadoEnvio(fin = fin); trabajo = null }
        }
        return true
    }
    fun cancela() { trabajo?.cancel() }
    /** La pantalla ya ha dado el aviso. */
    fun reconoce() { _estado.update { it.copy(fin = null) } }

    companion object {
        private val porTienda = WeakHashMap<Tienda, EnvioIpk>()
        fun de(tienda: Tienda): EnvioIpk = synchronized(porTienda) { porTienda.getOrPut(tienda) { EnvioIpk() } }
    }
}

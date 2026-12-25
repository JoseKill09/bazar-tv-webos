package tv.bazar.android.tele

import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.CancellationException
import tv.bazar.android.fondo.AccesoTele
import tv.bazar.android.fondo.FalloAcceso
import tv.bazar.android.fondo.MotivoAcceso
import tv.bazar.android.movil.Textos
import tv.bazar.android.tienda.FalloTienda

/**
 * Lo que necesitan los avisos de fondo, por SSH con la llave que ya guarda [Llaves] (la misma del modo «Solo el móvil»).
 * Sin llave guardada pide la clave de Key Server (SIN_CLAVE): con ella se entra y se guarda la llave, sin guardar la clave.
 * Nunca despierta la tele: si no contesta, no se sabe nada.
 */
internal class AccesoSsh(private val llaves: (String) -> Llaves, private val textos: Textos, private val red: (String) -> Red) : AccesoTele {
    private fun mando(ip: String) = MandoSsh(ip, llaves(ip), textos, red(ip))

    private fun traduce(e: Exception, concluyente: Boolean): FalloAcceso = when {
        e is FalloAcceso -> e
        e is FalloTienda && e.tipo == FalloTienda.Tipo.CLAVE -> FalloAcceso(if (concluyente) MotivoAcceso.CLAVE_INCORRECTA else MotivoAcceso.SIN_CLAVE)
        else -> FalloAcceso(MotivoAcceso.SIN_RESPUESTA)
    }

    /** En un hilo de red: la pantalla lo llama desde el principal, donde Android prohíbe conectar y parecía que la tele no contestaba. */
    override suspend fun leeSesion(ip: String, clave: String?): String = enIO {
        try {
            if (clave != null) llaves(ip).conecta(ip, clave)
            else if (llaves(ip).abre(ip) == null) throw FalloAcceso(MotivoAcceso.SIN_CLAVE)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { throw traduce(e, clave != null) }
        val m = mando(ip)
        try { m.lee(RUTA_CODIGO) ?: throw FalloAcceso(MotivoAcceso.SIN_CODIGO) }
        catch (e: CancellationException) { throw e } catch (e: Exception) { throw traduce(e, false) } finally { m.cierra() }
    }

    override suspend fun apps(ip: String): List<tv.bazar.android.fondo.AppTele> = enIO {
        val m = mando(ip)
        try { m.apps().map { tv.bazar.android.fondo.AppTele(it.id, it.version) } }
        catch (e: CancellationException) { throw e } catch (e: FalloTienda) { if (e.tipo == FalloTienda.Tipo.CLAVE) throw FalloAcceso(MotivoAcceso.SIN_CLAVE); throw IOException("sin lectura") } finally { m.cierra() }
    }

    /**
     * El SSH del modo desarrollador (9922) solo existe con el modo encendido. Si responde: encendido. Si no responde pero la tele sí está
     * despierta (puertos de control de webOS): apagado. Si no contesta nada: no se sabe (apagada o en otra red). Una sola lectura nunca avisa.
     */
    override suspend fun modoDesarrollador(ip: String): Boolean? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val r = red(ip)
        when {
            abierto(r, ip, PUERTO_SSH) -> true
            abierto(r, ip, 3000) || abierto(r, ip, 3001) -> false
            else -> null
        }
    }

    private fun abierto(r: Red, ip: String, puerto: Int) = esIp(ip) && try { Socket().use { s -> r.prepara(s); s.connect(InetSocketAddress(ip, puerto), 1500); true } } catch (e: IOException) { false }

    private companion object { const val RUTA_CODIGO = "/var/luna/preferences/devmode_enabled"; const val PUERTO_SSH = 9922 }
}

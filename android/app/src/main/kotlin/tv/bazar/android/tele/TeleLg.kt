package tv.bazar.android.tele

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import java.io.File
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Proxy
import java.net.Socket
import java.net.URL

/** La parte que toca Android: qué red es la de casa y dónde va el archivo temporal. El resto es Kotlin puro. */
class TeleLg internal constructor(private val contexto: Context, private val ajustes: Ajustes, private val firmaValida: VerificaFirma) : Instalador, Buscador {
    /** [firmaValida] comprueba la firma de la Bazar TV que se descarga; no hay valor por defecto. La del APK de prueba incluido se comprueba por su huella. */
    constructor(contexto: Context, firmaValida: VerificaFirma) : this(contexto, Ajustes(), firmaValida)

    override suspend fun busca(): List<String> = recorre(ajustes.puertoClave) { red, ip -> red.ofreceClave(ip, ajustes.puertoClave) }

    override suspend fun sinKeyServer(): List<String> = recorre(ajustes.puertoSsh) { _, _ -> true }

    override suspend fun keyServerEncendido(ip: String): Boolean =
        (redesDeCasa().map { it.first }.ifEmpty { listOf(RedDirecta) }).any { red -> enIO { red.ofreceClave(ip.trim(), ajustes.puertoClave) } }

    override suspend fun keyServerEncendido(ip: String, esperaMs: Int): Boolean =
        (redesDeCasa().map { it.first }.ifEmpty { listOf(RedDirecta) }).any { red -> enIO { red.ofreceClave(ip.trim(), ajustes.puertoClave, esperaMs) } }

    override suspend fun bazares(): List<String> =
        recorre(ajustes.puertoWeb) { red, ip -> red.esBazar(ip, ajustes.puertoWeb) }.map { "http://$it:${ajustes.puertoWeb}" }

    override fun instala(ip: String, clave: String): Flow<Avance> = flow {
        // Con Wi-Fi y cable a la vez, vale la que esté en la misma subred que la tele
        val redes = redesDeCasa()
        val red = redes.firstOrNull { mismaSubred(it.second, ip.trim()) }?.first ?: RedDirecta
        emitAll(Instalacion(File(contexto.cacheDir, "envio"), red, ajustes, firmaValida, incluida(contexto)).instala(ip, clave))
    }

    private suspend fun recorre(puerto: Int, confirma: (Red, String) -> Boolean): List<String> =
        redesDeCasa().distinctBy { it.second.substringBeforeLast('.') }
            .flatMap { (red, propia) -> recorreRed(vecinas(propia), puerto, red) { confirma(red, it) } }.distinct()

    /** Wi-Fi y cable, con la IPv4 del móvil en cada una. Nunca una VPN ni los datos móviles. */
    @Suppress("DEPRECATION") // allNetworks: la alternativa es asíncrona y aquí basta una foto del momento
    internal fun redesDeCasa(): List<Pair<Red, String>> {
        val cm = contexto.getSystemService(ConnectivityManager::class.java) ?: return emptyList()
        return cm.allNetworks.flatMap { n ->
            val c = cm.getNetworkCapabilities(n)
            val casa = c != null && !c.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                (c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
            if (!casa) emptyList() else cm.getLinkProperties(n)?.linkAddresses.orEmpty()
                .mapNotNull { (it.address as? Inet4Address)?.takeIf { a -> a.isSiteLocalAddress }?.hostAddress }
                .map { RedAndroid.para(n) to it }
        }
    }
}

/**
 * Sale por la red de casa aunque Android prefiera los datos (Wi-Fi sin internet) o haya una VPN encendida.
 * Una VPN estricta prohíbe elegir red: entonces se usa la salida normal.
 */
private class RedAndroid(private val red: Network) : Red {
    override fun prepara(s: Socket) = red.bindSocket(s)
    override fun abre(u: URL): HttpURLConnection = red.openConnection(u, Proxy.NO_PROXY) as HttpURLConnection

    companion object {
        fun para(n: Network): Red = if (runCatching { Socket().use { n.bindSocket(it) } }.isSuccess) RedAndroid(n) else RedDirecta
    }
}

/** La red de casa para hablar con la tele [ip], elegida en cada conexión: el móvil puede cambiar de Wi-Fi sin reiniciar la app. Si ninguna es la de la tele, la salida normal: puede haber una VPN hacia casa. */
internal class RedDeCasa(private val tele: TeleLg, private val ip: String) : Red {
    private fun red(): Red { val r = tele.redesDeCasa(); return r.firstOrNull { mismaSubred(it.second, ip) }?.first ?: RedDirecta }
    override fun prepara(s: Socket) = red().prepara(s)
    override fun abre(u: URL): HttpURLConnection = red().abre(u)
}

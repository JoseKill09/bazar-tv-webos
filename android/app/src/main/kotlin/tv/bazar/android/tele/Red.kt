package tv.bazar.android.tele

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URL

/** Por dónde se sale hacia la tele. En Android se ata a la red Wi-Fi o al cable; en las pruebas, directa. */
internal interface Red {
    fun prepara(s: Socket)
    fun abre(u: URL): HttpURLConnection
}

internal object RedDirecta : Red {
    override fun prepara(s: Socket) = Unit
    override fun abre(u: URL) = u.openConnection(Proxy.NO_PROXY) as HttpURLConnection
}

internal suspend fun <T> enIO(haz: suspend CoroutineScope.() -> T): T = withContext(Dispatchers.IO, haz)

/** Desde Android 17 se puede quitar a una app el acceso a la red de casa (permiso «Dispositivos cercanos»). */
val PIDE_RED_LOCAL = android.os.Build.VERSION.SDK_INT >= 37

internal fun esIp(ip: String) = ip.split('.').let { p -> p.size == 4 && p.all { it.length in 1..3 && it.all { c -> c in '0'..'9' } && it.toInt() <= 255 } }

internal fun mismaSubred(a: String, b: String) = a.substringBeforeLast('.') == b.substringBeforeLast('.')

/** Las otras 253 direcciones de la /24 de [propia]. */
internal fun vecinas(propia: String): List<String> =
    if (!esIp(propia)) emptyList() else (1..254).map { propia.substringBeforeLast('.') + "." + it } - propia

/** Llama a la vez a muchas puertas con poca espera y solo confirma donde contestan. */
@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun recorreRed(ips: List<String>, puerto: Int, red: Red, espera: Int = 1500, confirma: (String) -> Boolean): List<String> =
    withContext(Dispatchers.IO.limitedParallelism(96)) {
        coroutineScope { ips.map { ip -> async { ip.takeIf { red.abierto(ip, puerto, espera) && confirma(ip) } } }.awaitAll().filterNotNull() }
    }

private fun Red.abierto(ip: String, puerto: Int, espera: Int) = try {
    Socket().use { s -> prepara(s); s.connect(InetSocketAddress(ip, puerto), espera); true }
} catch (e: IOException) { false }

internal fun Red.ofreceClave(ip: String, puerto: Int, espera: Int = 0) = esIp(ip) && try { esClave(bajaClave(ip, puerto, null, espera)) } catch (e: IOException) { false }

internal fun esClave(b: ByteArray) = String(b, Charsets.ISO_8859_1).contains("PRIVATE KEY")

/** [espera] > 0 acorta los tiempos de conexión y lectura (en ms): para preguntar a menudo a una tele ya conocida. */
internal fun Red.bajaClave(ip: String, puerto: Int, abiertas: Abiertas? = null, espera: Int = 0): ByteArray = lee("http://$ip:$puerto/webos_rsa", abiertas, espera)

/** La web del móvil se presenta en su manifiesto; es estático y se sirve sin haber emparejado el teléfono. */
internal fun Red.esBazar(ip: String, puerto: Int) = try {
    JSONObject(String(lee("http://$ip:$puerto/manifest.json"))).optString("name") == "Bazar TV"
} catch (e: Exception) { false }

private fun Red.lee(url: String, abiertas: Abiertas? = null, espera: Int = 0): ByteArray {
    val c = abre(URL(url)).apply { connectTimeout = if (espera > 0) espera else 4000; readTimeout = if (espera > 0) espera else 6000; instanceFollowRedirects = false; useCaches = false; setRequestProperty("Connection", "close") }
    abiertas?.anota { c.disconnect() }
    try {
        if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
        return c.inputStream.use { it.leeHasta(64 * 1024) }
    } finally { c.disconnect() }
}

/** Lee todo, pero se niega si pasa de [tope]: quien contesta puede no ser quien creemos. */
internal fun InputStream.leeHasta(tope: Int): ByteArray {
    val s = ByteArrayOutputStream(); val b = ByteArray(8192)
    while (true) {
        val n = read(b); if (n < 0) return s.toByteArray()
        s.write(b, 0, n); if (s.size() > tope) throw IOException("Respuesta demasiado grande")
    }
}

/** Lo que hay que cortar si se cancela: leer de la red no atiende a la cancelación de las corrutinas. */
internal class Abiertas {
    private val lista = mutableListOf<() -> Unit>()
    private var cerrado = false
    fun anota(corta: () -> Unit) {
        if (synchronized(lista) { if (!cerrado) lista += corta; cerrado }) { runCatching(corta); throw IOException("Cancelado") }
    }
    fun cierra() = synchronized(lista) { cerrado = true; lista.toList().also { lista.clear() } }.asReversed().forEach { runCatching(it) }
}

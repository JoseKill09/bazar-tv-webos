package tv.bazar.android.tele

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.DigestInputStream
import java.security.MessageDigest

/** Dice si la firma de esta versión de Bazar TV es válida para su [canal] (vacío: el moderno) (ver firma/Firma.kt). Sin valor por defecto: quien no la pasa no compila. */
typealias VerificaFirma = (version: String, sha256: String, firma: String, canal: String) -> Boolean

internal class Version(val url: String, val bytes: Long, val sha256: String, val version: String = "", val firma: String = "")

/** Una versión que viaja dentro del APK. Solo la llevan los APK de prueba; se comprueba igual que la descargada. */
internal class Incluida(val indice: String, val abre: () -> InputStream) {
    fun copia(destino: File): Version = leeIndice(indice).also { v ->
        val huella = MessageDigest.getInstance("SHA-256")
        abre().use { e -> DigestInputStream(e, huella).use { d -> destino.outputStream().use { d.copyTo(it) } } }
        if (huella.digest().joinToString("") { "%02x".format(it) } != v.sha256) throw Fallido(Fallo.HUELLA, "El IPK incluido no coincide")
    }
}

private const val TOPE_IPK = 100L * 1024 * 1024

internal fun leeIndice(json: String): Version {
    val m = try { JSONObject(json).getJSONArray("packages").getJSONObject(0).getJSONObject("manifest") } catch (e: JSONException) { throw Fallido(Fallo.SERVIDOR, "Índice ilegible") }
    val sha = m.optJSONObject("ipkHash")?.optString("sha256").orEmpty().lowercase()
    if (!Regex("[0-9a-f]{64}").matches(sha)) throw Fallido(Fallo.HUELLA, "El índice no trae huella")
    val url = m.optString("ipkUrl"); if (url.isEmpty()) throw Fallido(Fallo.SERVIDOR, "El índice no trae la dirección del IPK")
    return Version(url, m.optLong("ipkSize", 0), sha, m.optString("version"), m.optString("firma"))
}

/** Habla con GitHub. Sigue las redirecciones a mano para que ninguna pueda salirse de HTTPS. */
internal class Descarga(private val soloHttps: Boolean, private val abiertas: Abiertas, private val firmaValida: VerificaFirma) {
    /** Un 404 del índice quiere decir que aún no hay Bazar TV publicada para esa tele ([Fallo.SIN_VERSION]), no que algo falle. */
    fun indice(url: String, canal: String = ""): Version = leeIndice(String(try { abre(url).let { c -> try { c.inputStream.use { it.leeHasta(1024 * 1024) } } finally { c.disconnect() } } } catch (e: Fallido) { throw if (e.fallo == Fallo.SERVIDOR && e.detalle == "HTTP 404") Fallido(Fallo.SIN_VERSION, "HTTP 404") else e }))
        .also { if (!firmaValida(it.version, it.sha256, it.firma, canal)) throw Fallido(Fallo.HUELLA, "La firma de esta versión no es válida") }

    suspend fun ipk(v: Version, destino: File, avisa: suspend (Float?) -> Unit) {
        val c = abre(v.url); val huella = MessageDigest.getInstance("SHA-256")
        val total = if (v.bytes > 0) v.bytes else c.contentLengthLong
        val tope = if (v.bytes > 0) v.bytes else TOPE_IPK
        try {
            c.inputStream.use { e -> destino.outputStream().use { s ->
                val b = ByteArray(16 * 1024); var van = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = e.read(b); if (n < 0) break
                    van += n; if (van > tope) throw Fallido(Fallo.HUELLA, "El archivo es mayor de lo anunciado")
                    s.write(b, 0, n); huella.update(b, 0, n)
                    avisa(if (total > 0) (van.toFloat() / total).coerceAtMost(1f) else null)
                }
            } }
        } finally { c.disconnect() }
        val real = huella.digest().joinToString("") { "%02x".format(it) }
        if (real != v.sha256) throw Fallido(Fallo.HUELLA, "Esperada ${v.sha256.take(12)}…, recibida ${real.take(12)}…")
    }

    /** La respuesta de un 200: su cuerpo, su tamaño (si lo dice) y cómo cortarla. */
    private class Conexion(val inputStream: InputStream, val contentLengthLong: Long, val disconnect: () -> Unit)

    /**
     * OkHttp con [tv.bazar.android.nucleo.Destinos.Sockets]: ni el índice, ni el IPK, ni ninguna redirección pueden llevar a una dirección de casa o reservada
     * (se comprueba la dirección ya resuelta, justo al conectar). Con [soloHttps] falso (solo pruebas) no se comprueba.
     */
    private val http by lazy {
        okhttp3.OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).proxy(java.net.Proxy.NO_PROXY)
            .socketFactory(tv.bazar.android.nucleo.Destinos.Sockets(abierta = !soloHttps)).connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS).readTimeout(20, java.util.concurrent.TimeUnit.SECONDS).cache(null).build()
    }

    private fun abre(direccion: String): Conexion {
        var u = try { java.net.URL(direccion) } catch (e: java.net.MalformedURLException) { throw Fallido(Fallo.SERVIDOR, "Dirección no válida") }
        repeat(6) {
            if (soloHttps && u.protocol != "https") throw Fallido(Fallo.SERVIDOR, "Dirección sin HTTPS")
            val llamada = try { http.newCall(okhttp3.Request.Builder().url(u).build()) } catch (e: IllegalArgumentException) { throw Fallido(Fallo.SERVIDOR, "Dirección no válida") }
            abiertas.anota { llamada.cancel() }
            val r = llamada.execute()
            val codigo = r.code
            if (codigo == 200) { val cuerpo = r.body ?: run { r.close(); throw Fallido(Fallo.SERVIDOR, "Respuesta vacía") }; return Conexion(cuerpo.byteStream(), cuerpo.contentLength()) { r.close(); llamada.cancel() } }
            val a = r.header("Location"); r.close()
            if (codigo !in intArrayOf(301, 302, 303, 307, 308) || a == null) throw Fallido(Fallo.SERVIDOR, "HTTP $codigo")
            u = try { java.net.URL(u, a) } catch (e: java.net.MalformedURLException) { throw Fallido(Fallo.SERVIDOR, "Dirección no válida") }
        }
        throw Fallido(Fallo.SERVIDOR, "Demasiadas redirecciones")
    }
}

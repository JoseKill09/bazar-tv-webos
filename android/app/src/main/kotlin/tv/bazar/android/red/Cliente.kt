package tv.bazar.android.red

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import tv.bazar.android.tienda.FalloTienda
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.coroutineContext

internal const val TOPE_CATALOGO = 32 shl 20
internal const val TOPE_RESPUESTA = 2 shl 20
internal const val TOPE_IPK = 400_000_000L

/**
 * Habla con una sola tele: el token solo se manda a [base], que tiene que ser «http://IP:puerto» de una red de casa (lo decide [valida]).
 * Nunca sigue redirecciones, no usa proxy y no deja que una respuesta llene la memoria.
 */
internal class Cliente(
    val base: String, private val token: String?, private val msgs: Mensajes, private val valida: (String) -> Boolean,
    private val espera: Int = 20_000, private val conexion: Int = 6_000,
) {
    override fun toString() = "Cliente($base)"
    @Volatile private var verificado = false
    fun invalida() { verificado = false }

    /**
     * Antes de mandar el token, la tele demuestra que lo conoce sin que viaje: devuelve HMAC-SHA256 de un reto nuestro con sha256(token) como clave.
     * No frena a quien se ponga en medio de la conversación, pero sí a otro aparato que tenga la IP de la tele en otra wifi.
     */
    private suspend fun verifica() {
        val h = sha256Hex(token!!.toByteArray()); val reto = ByteArray(16).also { SecureRandom().nextBytes(it) }.toHex()
        val r = abre("GET", "quien?r=$reto&t=${sha256Hex("id:$h".toByteArray()).take(16)}", null, null, autentica = false, en404 = FalloTienda(msgs.t(tv.bazar.android.R.string.red_desemparejada), FalloTienda.Tipo.DESEMPAREJADA)) { }
        val esperada = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(h.toByteArray(), "HmacSHA256")) }.doFinal("bazar-tv\n$reto".toByteArray()).toHex()
        val prueba = r.optString("prueba")
        if (!MessageDigest.isEqual(prueba.lowercase().toByteArray(), esperada.toByteArray())) throw msgs.noEsTuTele()
        verificado = true
    }

    /** Una Bazar TV anterior a la 1.0 no conoce «quien» y contesta 401; la nueva, 404 a un reto inventado. */
    suspend fun esAntigua(): Boolean {
        val nueva = FalloTienda("")
        return try { abre("GET", "quien?r=${"0".repeat(32)}&t=${"0".repeat(16)}", null, null, autentica = false, en404 = nueva) { }; false }
        catch (e: FalloTienda) { if (e === nueva) false else if (e.tipo == FalloTienda.Tipo.DESEMPAREJADA) true else throw e }
    }

    suspend fun obtiene(ruta: String, tope: Int = TOPE_RESPUESTA) = llama("GET", ruta, null, tope)
    suspend fun manda(ruta: String, cuerpo: JSONObject = JSONObject(), tope: Int = TOPE_RESPUESTA) = llama("POST", ruta, cuerpo.toString().toByteArray(), tope)

    /** [tam] en bytes tiene que ser exacto: se manda tal cual, sin pasar por memoria. [avisa] recibe los bytes ya enviados. */
    suspend fun sube(ruta: String, flujo: InputStream, tam: Long, avisa: (Long) -> Unit): JSONObject = abre("POST", ruta, "application/octet-stream", tam) { c ->
        val salida = c.outputStream; val b = ByteArray(32 * 1024); var n = 0L
        while (true) {
            coroutineContext.ensureActive()
            val l = flujo.read(b); if (l < 0) break
            if (n + l > tam) throw IOException("más de lo dicho")
            salida.write(b, 0, l); n += l; avisa(n)
        }
        salida.flush()
        if (n != tam) throw IOException("menos de lo dicho")
    }.also { flujo.close() }

    private suspend fun llama(metodo: String, ruta: String, cuerpo: ByteArray?, tope: Int): JSONObject =
        abre(metodo, ruta, if (cuerpo != null) "application/json" else null, cuerpo?.size?.toLong(), tope) { c -> if (cuerpo != null) c.outputStream.use { it.write(cuerpo) } }

    private suspend fun abre(metodo: String, ruta: String, tipo: String?, tam: Long?, tope: Int = TOPE_RESPUESTA, autentica: Boolean = true, en404: FalloTienda? = null, escribe: suspend (HttpURLConnection) -> Unit): JSONObject = withContext(Dispatchers.IO) { coroutineScope {
        if (!valida(base)) throw msgs.direccion()
        if (autentica && token != null && !verificado) verifica()
        val c = try { URL("$base/api/$ruta").openConnection(Proxy.NO_PROXY) as HttpURLConnection } catch (e: IOException) { throw msgs.sinConexion() }
        // Si se cancela, se corta la conexión: así no se queda un envío grande colgado
        val vigia = launch { try { awaitCancellation() } finally { c.disconnect() } }
        try {
            c.instanceFollowRedirects = false; c.useCaches = false; c.connectTimeout = conexion; c.readTimeout = espera; c.requestMethod = metodo
            c.setRequestProperty("Accept", "application/json"); c.setRequestProperty("Connection", "close")
            if (token != null && autentica) c.setRequestProperty("Authorization", "Bearer $token")
            if (tipo != null) { c.doOutput = true; c.setRequestProperty("Content-Type", tipo); if (tam != null) c.setFixedLengthStreamingMode(tam) }
            var escrito: IOException? = null
            if (tipo != null) try { escribe(c) } catch (e: IOException) { escrito = e } // la tele puede contestar sin esperar (413) y cortar el envío
            coroutineContext.ensureActive()
            val codigo = try { c.responseCode } catch (e: IOException) { throw msgs.sinConexion() }
            if (codigo in 300..399) throw msgs.redireccion()
            if (codigo == 404 && en404 != null) throw en404
            val flujo = (if (codigo >= 400) c.errorStream else c.inputStream) ?: java.io.ByteArrayInputStream(ByteArray(0))
            if (c.contentLengthLong > tope) throw msgs.muyGrande()
            val bytes = try { lee(flujo, tope) } catch (e: IOException) { throw msgs.sinConexion() }
            val json = try { if (bytes.isEmpty()) JSONObject() else JSONObject(String(bytes, Charsets.UTF_8)) } catch (e: JSONException) { if (codigo >= 400) JSONObject() else throw msgs.ilegible() }
            if (codigo >= 400) throw msgs.fallo(codigo, json.optString("error").takeIf { json.has("error") }, json.optString("codigo").takeIf { json.has("codigo") && it.isNotEmpty() }, ruta)
            if (escrito != null) throw msgs.sinConexion()
            json
        } finally { vigia.cancel(); c.disconnect() }
    } }

    private fun lee(f: InputStream, tope: Int): ByteArray = f.use {
        val sal = ByteArrayOutputStream(); val b = ByteArray(16 * 1024)
        while (true) { val l = it.read(b); if (l < 0) break; if (sal.size() + l > tope) throw msgs.muyGrande(); sal.write(b, 0, l) }
        sal.toByteArray()
    }

    private fun sha256Hex(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).toHex()
    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }

    companion object { fun cod(s: String) = URLEncoder.encode(s, "UTF-8") }
}

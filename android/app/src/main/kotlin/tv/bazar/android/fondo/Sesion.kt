package tv.bazar.android.fondo

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject

/** El código de sesión. Nada lo escribe: ni toString, ni excepciones. */
class Codigo private constructor(private val valor: String) {
    fun texto() = valor
    override fun toString() = "Codigo(***)"
    override fun equals(other: Any?) = other is Codigo && other.valor == valor
    override fun hashCode() = valor.hashCode()
    companion object {
        private val FORMA = Regex("[A-Za-z0-9_-]{8,128}")
        /** null si no tiene la forma de un código: así nada raro llega a una URL. */
        fun de(crudo: String?): Codigo? = crudo?.trim()?.takeIf { FORMA.matches(it) }?.let(::Codigo)
    }
}

enum class MotivoTemporal { SIN_RED, SERVIDOR, RESPUESTA }
sealed interface RespuestaLg {
    /** [horas] solo al consultar y si venía la cuenta atrás; null si no. */
    data class Bien(val horas: Int?) : RespuestaLg
    /** ERR_005: LG ya no reconoce esta sesión. */
    data object Rechazada : RespuestaLg
    data class Temporal(val motivo: MotivoTemporal) : RespuestaLg
}

interface PasarelaLg { suspend fun renueva(c: Codigo): RespuestaLg; suspend fun consulta(c: Codigo): RespuestaLg }

/** «999:58:40» → 999. null si no es una cuenta atrás. */
fun horasDe(msg: String?): Int? = msg?.let { Regex("(\\d{1,5}):([0-5]\\d):([0-5]\\d)").matchEntire(it.trim())?.groupValues?.get(1)?.toIntOrNull() }

/** Interpreta lo que contesta LG. Es una vía no oficial: lo que no encaja exactamente es [MotivoTemporal.RESPUESTA], nunca un éxito. */
fun interpreta(http: Int, cuerpo: String): RespuestaLg {
    if (http in 500..599) return RespuestaLg.Temporal(MotivoTemporal.SERVIDOR)
    val j = runCatching { JSONObject(cuerpo) }.getOrNull() ?: return RespuestaLg.Temporal(MotivoTemporal.RESPUESTA)
    val res = j.optString("result"); val cod = j.optString("errorCode"); val msg = j.optString("errorMsg")
    if (res == "fail" && (cod == "ERR_005" || msg.contains("Check user session", ignoreCase = true))) return RespuestaLg.Rechazada
    if (http == 200 && res == "success") return RespuestaLg.Bien(horasDe(msg))
    return RespuestaLg.Temporal(MotivoTemporal.RESPUESTA)
}

/** Solo https a developer.lge.com, sin seguir redirecciones. [paraPruebas] permite un servidor local y no existe en la aplicación. */
class PasarelaHttp private constructor(private val base: String, private val estricta: Boolean) : PasarelaLg {
    override suspend fun renueva(c: Codigo) = pide("/secure/ResetDevModeSession.dev", c)
    override suspend fun consulta(c: Codigo) = pide("/secure/CheckDevModeSession.dev", c)

    private suspend fun pide(ruta: String, c: Codigo): RespuestaLg = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val url = URL("$base$ruta?sessionToken=" + URLEncoder.encode(c.texto(), "UTF-8"))
        check(!estricta || (url.protocol == "https" && url.host == HOST && url.port == -1)) { "destino no permitido" }
        // Ninguna excepción lleva mensaje: el de una IOException puede traer la URL con el código
        try {
            val con = url.openConnection() as HttpURLConnection
            try {
                con.instanceFollowRedirects = false; con.connectTimeout = 15_000; con.readTimeout = 20_000; con.requestMethod = "GET"; con.setRequestProperty("Accept", "application/json")
                val http = con.responseCode
                if (http in 300..399) return@withContext RespuestaLg.Temporal(MotivoTemporal.RESPUESTA)
                val flujo = if (http >= 400) con.errorStream else con.inputStream
                val cuerpo = flujo?.use { String(it.readNBytes(TOPE), Charsets.UTF_8) }.orEmpty()
                interpreta(http, cuerpo)
            } finally { con.disconnect() }
        } catch (e: IOException) { RespuestaLg.Temporal(MotivoTemporal.SIN_RED) }
    }

    companion object {
        const val HOST = "developer.lge.com"; private const val TOPE = 16 * 1024
        fun lg() = PasarelaHttp("https://$HOST", true)
        fun paraPruebas(base: String) = PasarelaHttp(base, false)
    }
}

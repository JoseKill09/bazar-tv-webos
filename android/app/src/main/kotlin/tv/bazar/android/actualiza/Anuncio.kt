package tv.bazar.android.actualiza

import org.json.JSONObject
import java.net.URI
import tv.bazar.android.firma.Firma

/** Por qué no se pudo seguir. Cada uno tiene su texto en act_f_*. */
enum class FalloAct { SIN_INTERNET, SERVIDOR, FIRMA_INFO, FIRMA, CERTIFICADO, PAQUETE, SIN_ESPACIO, CANCELADO, BLOQUEADO, INCOMPATIBLE, OTRO }

/** Notas de la versión en los dos idiomas. Son texto ajeno: se limpian y nunca se interpretan. */
class Notas(en: String, es: String) {
    val en = limpia(en); val es = limpia(es)
    fun para(idioma: String) = (if (idioma == "es") es.ifEmpty { en } else en.ifEmpty { es })
    companion object {
        const val TOPE = 600
        fun limpia(t: String): String = t.filter { it == '\n' || !it.isISOControl() }.replace(Regex("\n{3,}"), "\n\n").trim().take(TOPE).trim()
    }
}

/** Lo que anuncia docs/android.json, ya comprobado en forma (la firma se comprueba aparte). */
class Anuncio(val versionCode: Long, val versionName: String, val url: String, val sha256: String, val bytes: Long, val notas: Notas, val firma: String)

internal fun esHostGitHub(h: String) = h == "github.com" || h.endsWith(".githubusercontent.com") && h.length > ".githubusercontent.com".length

/** https (salvo en pruebas), sin usuario ni puerto raro, y en un host permitido. */
internal fun urlValida(u: String, soloHttps: Boolean, host: (String) -> Boolean): Boolean = try {
    val x = URI(u)
    (x.scheme == "https" || (!soloHttps && x.scheme == "http")) && x.userInfo == null && x.host != null && host(x.host.lowercase()) && (x.port == -1 || !soloHttps || x.port == 443)
} catch (e: Exception) { false }

/** null si no tiene la forma esperada o si algún dato se sale de lo razonable. */
internal fun leeAnuncio(json: String, c: Config): Anuncio? = try {
    val o = JSONObject(json)
    val vc = o.getLong("versionCode"); val bytes = o.getLong("bytes")
    val nombre = o.getString("versionName"); val url = o.getString("url"); val sha = o.getString("sha256"); val firma = o.getString("firma")
    val n = o.optJSONObject("notas")
    if (vc !in 1..Int.MAX_VALUE || bytes !in 1..c.topeApk || !Regex("""[0-9A-Za-z.\-+]{1,32}""").matches(nombre) || !Firma.esSha(sha) || !urlValida(url, c.soloHttps, c.hostValido)) null
    else Anuncio(vc, nombre, url, sha, bytes, Notas(n?.optString("en", "") ?: "", n?.optString("es", "") ?: ""), firma)
} catch (e: Exception) { null }

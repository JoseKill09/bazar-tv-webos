package tv.bazar.android.firma

import android.content.Context
import org.json.JSONObject
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * Comprueba las firmas de las versiones (contrato en FIRMA.md): ECDSA P-256 + SHA-256, firma DER en base64.
 * Falla cerrado: sin llaves, con llaves rotas, con datos raros o con cualquier error, la respuesta es «no».
 * Vale la firma de cualquiera de las llaves.
 */
class Firma(llaves: List<String>) {
    private val claves: List<PublicKey> = llaves.mapNotNull { carga(it) }

    /** Hay al menos una llave válida; sin ella nada se ofrece ni se instala. */
    val hayLlaves get() = claves.isNotEmpty()

    /**
     * Bazar TV de la tele: `tv.bazar.app\n<versión>\n<sha256>` en el canal moderno ([canal] vacío) y `…\n<canal>` en los demás.
     * Quien comprueba usa siempre su canal: un paquete firmado para otro canal no vale.
     */
    fun deLaTele(version: String, sha: String, firma: String, canal: String = ""): Boolean =
        VERSION.matches(version) && esSha(sha) && (canal.isEmpty() || CANAL.matches(canal)) && comprueba("tv.bazar.app\n$version\n$sha" + if (canal.isEmpty()) "" else "\n$canal", firma)

    /** App Android: `tv.bazar.android\n<versionCode>\n<sha256>`. */
    fun deAndroid(versionCode: Long, sha: String, firma: String): Boolean =
        versionCode in 1..Int.MAX_VALUE && esSha(sha) && comprueba("tv.bazar.android\n$versionCode\n$sha", firma)

    private fun comprueba(texto: String, firma: String): Boolean {
        if (claves.isEmpty() || firma.isEmpty() || firma.length > 400) return false
        val der = try { Base64.getDecoder().decode(firma) } catch (e: Exception) { return false }
        val datos = texto.toByteArray(Charsets.UTF_8)
        return claves.any { k ->
            try { Signature.getInstance("SHA256withECDSA").run { initVerify(k); update(datos); verify(der) } } catch (e: Exception) { false }
        }
    }

    companion object {
        private val VERSION = Regex("""\d{1,6}(\.\d{1,6}){0,3}""")
        private val CANAL = Regex("[a-z0-9]{1,16}")
        private val SHA = Regex("[0-9a-f]{64}")
        fun esSha(s: String) = SHA.matches(s)

        /** Solo se aceptan llaves EC de curva de 256 bits; cualquier otra cosa se ignora. */
        private fun carga(b64: String): PublicKey? = try {
            val k = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(b64.trim())))
            k.takeIf { (it as? ECPublicKey)?.params?.order?.bitLength() == 256 }
        } catch (e: Exception) { null }

        /** `{"llaves":["…","…"]}`; si no se entiende, lista vacía. */
        fun llavesDe(json: String): List<String> = try {
            JSONObject(json).getJSONArray("llaves").let { a -> (0 until a.length()).mapNotNull { a.optString(it, "").takeIf { s -> s.isNotBlank() } } }
        } catch (e: Exception) { emptyList() }

        /** Las llaves incluidas en la app (assets/llaves-publicas.json). */
        fun deLaApp(ctx: Context) = Firma(try { llavesDe(ctx.assets.open("llaves-publicas.json").use { String(it.readBytes()) }) } catch (e: Exception) { emptyList() })
    }
}

package tv.bazar.android.tele

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.jcraft.jsch.JSch
import com.jcraft.jsch.KeyPair
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import tv.bazar.android.R
import tv.bazar.android.movil.Textos
import tv.bazar.android.tienda.FalloTienda
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Cifrar y descifrar lo que se guarda en disco. En el móvil lo hace una clave de Android Keystore; las pruebas inyectan otra. */
interface Cifra {
    fun cifra(claro: ByteArray): ByteArray
    /** Lanza si la clave ya no existe o el contenido no es el que se cifró. */
    fun descifra(cifrado: ByteArray): ByteArray
}

/** AES-GCM de 256 bits con [clave]. Formato: 12 bytes de IV y el resto, el cifrado con su etiqueta. */
open class CifraAes(private val clave: () -> SecretKey) : Cifra {
    override fun cifra(claro: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, clave())
        return c.iv + c.doFinal(claro)
    }
    override fun descifra(cifrado: ByteArray): ByteArray {
        require(cifrado.size > 12 + 16) { "Contenido demasiado corto" }
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, clave(), GCMParameterSpec(128, cifrado, 0, 12))
        return c.doFinal(cifrado, 12, cifrado.size - 12)
    }
}

/** La clave vive dentro de Android Keystore y no sale de él. */
class CifraKeystore(private val alias: String = "bazar_llaves") : CifraAes({ claveDelAlmacen(alias) }) {
    private companion object {
        fun claveDelAlmacen(alias: String): SecretKey {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (ks.getKey(alias, null) as? SecretKey)?.let { return it }
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
            }.generateKey()
        }
    }
}

/** Una clave en memoria, para las pruebas. */
class CifraEnMemoria(semilla: ByteArray = ByteArray(32) { it.toByte() }) : CifraAes({ SecretKeySpec(semilla, "AES") })

/** Lo necesario para entrar en una tele. [clave] es la clave privada ya sin frase; [huella] la del servidor SSH fijada la primera vez. */
class Credencial(val ip: String, val clave: ByteArray, val huella: String) { override fun toString() = "Credencial($ip)" }

/**
 * El cofre de llaves: pide la clave a Key Server, comprueba que abre la tele y la guarda cifrada.
 * La frase no se guarda: la clave se vuelve a escribir sin ella y lo que queda en disco va dentro de [cifra].
 * [carpeta] debe ser privada y sin copia de seguridad (noBackupFilesDir).
 */
internal class Llaves(private val carpeta: File, private val cifra: Cifra, private val textos: Textos, private val red: Red, private val puertoClave: Int, private val puertoSsh: Int) {
    constructor(carpeta: File, cifra: Cifra, textos: Textos, red: Red) : this(carpeta, cifra, textos, red, 9991, 9922)
    private fun archivo(ip: String) = File(carpeta, ip.replace('.', '_') + ".llave")
    private fun falla(t: FalloTienda.Tipo, id: Int, vararg a: Any) = FalloTienda(textos.t(id, *a), t)

    /** Entra en la tele con la frase y, si funciona, guarda la llave (sustituye a la anterior). */
    suspend fun conecta(ip: String, frase: String) = enIO {
        val ip = ip.trim(); val frase = frase.trim()
        if (!esIp(ip)) throw falla(FalloTienda.Tipo.SIN_CONEXION, R.string.mov_no_ip)
        val abiertas = Abiertas()
        try {
            val cifrada = try { red.bajaClave(ip, puertoClave, abiertas) } catch (e: CancellationException) { throw e } catch (e: IOException) { throw falla(FalloTienda.Tipo.SIN_CONEXION, R.string.mov_sin_keyserver) }
            if (!esClave(cifrada)) throw falla(FalloTienda.Tipo.SIN_CONEXION, R.string.mov_sin_keyserver)
            // La app escribe en mayúsculas; la tele puede usar minúsculas: se prueban las mezclas
            val buena = Ssh.variantes(frase).map { it.toByteArray() }.firstOrNull { Ssh.abreClave(cifrada, it) } ?: throw falla(FalloTienda.Tipo.CLAVE, R.string.mov_frase_mala)
            val llana = try { sinFrase(cifrada, buena) } finally { buena.fill(0) }
            val ssh = Ssh(ip, puertoSsh, red, abiertas, llana, null)
            val r = try { ssh.orden("echo bazar", terminal = false, plazo = 15_000) } catch (e: CancellationException) { throw e } catch (e: Exception) { throw traduce(e) }
            if (!r.texto.contains("bazar")) throw falla(FalloTienda.Tipo.SIN_CONEXION, R.string.mov_sin_conexion)
            guarda(Credencial(ip, llana, ssh.vista ?: throw falla(FalloTienda.Tipo.SIN_CONEXION, R.string.mov_sin_conexion)))
        } finally { abiertas.cierra() }
    }

    private fun sinFrase(cifrada: ByteArray, frase: ByteArray): ByteArray {
        val k = KeyPair.load(JSch(), cifrada, null)
        try {
            check(k.decrypt(frase)) { "frase" }
            return ByteArrayOutputStream().also { k.writePrivateKey(it) }.toByteArray()
        } finally { k.dispose() }
    }

    internal fun guarda(c: Credencial) {
        val json = JSONObject().put("ip", c.ip).put("k", Base64.getEncoder().encodeToString(c.clave)).put("h", c.huella).toString().toByteArray()
        carpeta.mkdirs(); val f = archivo(c.ip); val t = File(carpeta, f.name + ".tmp")
        t.writeBytes(cifra.cifra(json)); if (!t.renameTo(f)) { t.delete(); throw IOException("No se pudo guardar la llave") }
    }

    /** null si no hay llave guardada. Lanza [FalloTienda] de tipo CLAVE si hay pero ya no se puede abrir (Keystore borrado, archivo dañado). */
    fun abre(ip: String): Credencial? {
        if (!esIp(ip)) return null
        val f = archivo(ip); if (!f.exists()) return null
        return try {
            val j = JSONObject(String(cifra.descifra(f.readBytes())))
            Credencial(j.getString("ip").also { require(it == ip) }, Base64.getDecoder().decode(j.getString("k")), j.getString("h"))
        } catch (e: Exception) { throw falla(FalloTienda.Tipo.CLAVE, R.string.mov_clave_caducada) }
    }

    fun olvida(ip: String) { if (esIp(ip)) archivo(ip).delete() }

    /** Pasa un fallo de Ssh a lo que entiende la tienda. */
    internal fun traduce(e: Exception): FalloTienda = when {
        e is FalloTienda -> e
        e is HuellaDistinta -> falla(FalloTienda.Tipo.CLAVE, R.string.mov_huella_cambiada)
        e is Fallido && e.detalle.contains("Auth", ignoreCase = true) -> falla(FalloTienda.Tipo.CLAVE, R.string.mov_clave_caducada)
        e is Fallido && e.fallo == Fallo.CLAVE_INCORRECTA -> falla(FalloTienda.Tipo.CLAVE, R.string.mov_clave_caducada)
        else -> falla(FalloTienda.Tipo.SIN_CONEXION, R.string.mov_sin_conexion)
    }
}

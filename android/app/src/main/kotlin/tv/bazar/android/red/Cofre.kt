package tv.bazar.android.red

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Cifra los secretos que se guardan en disco. [aad] ata el dato a su sitio (la IP): copiado a otra entrada, no se abre. */
interface Cofre {
    fun cifra(datos: ByteArray, aad: ByteArray): ByteArray
    /** null si no se puede abrir: otra clave, dato alterado o clave perdida. */
    fun descifra(datos: ByteArray, aad: ByteArray): ByteArray?
}

/** AES-GCM con una clave que no sale del Android Keystore. */
class CofreKeystore(private val alias: String = "bazar_red_token") : Cofre {
    private fun clave(): SecretKey {
        val almacen = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (almacen.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        }.generateKey()
    }
    override fun cifra(datos: ByteArray, aad: ByteArray) = CifradoGcm.cifra(clave(), datos, aad)
    override fun descifra(datos: ByteArray, aad: ByteArray) = try { CifradoGcm.descifra(clave(), datos, aad) } catch (e: Exception) { null }
}

/** Formato: 12 bytes de IV y después el texto cifrado con su etiqueta. */
object CifradoGcm {
    private const val IV = 12
    fun cifra(k: SecretKey, datos: ByteArray, aad: ByteArray): ByteArray {
        // El IV lo pone el propio cifrador: el Android Keystore rechaza uno dado por la app (y eso impedía guardar la tele)
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, k); c.updateAAD(aad)
        val iv = c.iv; check(iv.size == IV)
        return iv + c.doFinal(datos)
    }
    fun descifra(k: SecretKey, datos: ByteArray, aad: ByteArray): ByteArray? {
        if (datos.size <= IV + 16) return null
        return try {
            val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, datos.copyOfRange(0, IV))); c.updateAAD(aad)
            c.doFinal(datos, IV, datos.size - IV)
        } catch (e: Exception) { null }
    }
}

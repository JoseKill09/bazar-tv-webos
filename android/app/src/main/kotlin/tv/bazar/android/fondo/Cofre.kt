package tv.bazar.android.fondo

import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface Cofre { fun cifra(claro: ByteArray): ByteArray; fun descifra(cifrado: ByteArray): ByteArray }

/** AES-GCM con la clave que dé [clave]. El IV (12 bytes, nuevo cada vez) va delante. Lanza excepción si el texto está manipulado. */
class CofreAes(private val clave: () -> SecretKey) : Cofre {
    override fun cifra(claro: ByteArray): ByteArray {
        val c = Cipher.getInstance(TRANSF); c.init(Cipher.ENCRYPT_MODE, clave())
        return c.iv + c.doFinal(claro)
    }
    override fun descifra(cifrado: ByteArray): ByteArray {
        require(cifrado.size > 12 + 16)
        val c = Cipher.getInstance(TRANSF); c.init(Cipher.DECRYPT_MODE, clave(), GCMParameterSpec(128, cifrado, 0, 12))
        return c.doFinal(cifrado, 12, cifrado.size - 12)
    }
    companion object { private const val TRANSF = "AES/GCM/NoPadding"
        /** La clave vive en el Android Keystore y no sale de él; no viaja en copias de seguridad. */
        fun delSistema(alias: String = "bazar_fondo") = CofreAes {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (ks.getKey(alias, null) as? SecretKey) ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
                init(android.security.keystore.KeyGenParameterSpec.Builder(alias, android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
                generateKey()
            }
        }
    }
}

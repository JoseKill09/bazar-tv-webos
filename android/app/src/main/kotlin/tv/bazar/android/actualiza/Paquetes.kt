package tv.bazar.android.actualiza

import android.content.Context
import android.content.pm.PackageManager
import java.io.File
import java.security.MessageDigest

/** Lo que importa de un paquete para decidir si es de fiar: quién es, qué versión es y quién lo firmó (sha256 de cada certificado). */
data class DatosPaquete(val paquete: String, val versionCode: Long, val firmas: Set<String>)

/** Lo que se le pregunta a Android. Aparte para poder simularlo en las pruebas. */
interface Paquetes {
    fun instalada(): DatosPaquete
    /** null si el archivo no se puede leer como APK. */
    fun delArchivo(f: File): DatosPaquete?
    /** Tiene el permiso «instalar apps desconocidas». */
    fun puedeInstalar(): Boolean
}

internal fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

@Suppress("DEPRECATION")
internal class PaquetesSistema(private val ctx: Context) : Paquetes {
    private val pm get() = ctx.packageManager
    private val marca = if (android.os.Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

    private fun de(i: android.content.pm.PackageInfo?): DatosPaquete? {
        i ?: return null
        val firmas = if (android.os.Build.VERSION.SDK_INT >= 28) i.signingInfo?.apkContentsSigners else i.signatures
        if (firmas.isNullOrEmpty()) return null
        return DatosPaquete(i.packageName, i.longVersionCode, firmas.map { hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }.toSet())
    }

    override fun instalada() = de(pm.getPackageInfo(ctx.packageName, marca)) ?: error("Sin firma instalada")
    override fun delArchivo(f: File) = try { de(pm.getPackageArchiveInfo(f.path, marca)) } catch (e: Exception) { null }
    override fun puedeInstalar() = pm.canRequestPackageInstalls()
}

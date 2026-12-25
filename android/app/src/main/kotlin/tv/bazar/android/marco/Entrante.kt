package tv.bazar.android.marco

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import java.util.Locale

/** Lo mismo que tolera el envío desde la app: más no, porque un IPK de verdad son pocos megas. */
internal const val TOPE_IPK = 512L * 1024 * 1024

/**
 * El archivo que otra app nos ofrece, o null. Solo content:// (nunca file://, que abriría rutas del propio móvil) y de otra autoridad que la nuestra.
 * Esto no instala nada: lo lleva a la pantalla de IPK para que la persona confirme.
 */
internal fun uriDeIntent(intent: Intent?, propio: String): Uri? {
    val u = when (intent?.action) {
        Intent.ACTION_VIEW -> intent.data
        Intent.ACTION_SEND -> if (android.os.Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else @Suppress("DEPRECATION") intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        else -> null
    } ?: return null
    val autoridad = u.authority?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
    return u.takeIf { it.scheme == "content" && autoridad != propio.lowercase(Locale.ROOT) && !autoridad.startsWith("$propio.") }
}

/** Fuera controles y marcas bidireccionales: con ellos un nombre puede parecer otro (p. ej. «x.ipk» que en realidad acaba distinto). */
internal fun limpiaNombre(texto: String) = texto.filterNot { Character.isISOControl(it) || it.code in BIDI || it.code in 0x202A..0x202E || it.code in 0x2066..0x2069 }.trim()
private val BIDI = setOf(0x061C, 0x200E, 0x200F, 0x200B, 0x200C, 0x200D, 0x2060, 0xFEFF)

/** El tipo que traiga el intent no es de fiar: manda el nombre, que tiene que acabar en .ipk, y el tamaño, si se sabe. Va en un hilo de fondo. */
internal fun esIpkAceptable(contexto: Context, uri: Uri): Boolean = try {
    contexto.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
        if (!c.moveToFirst()) return@use false
        val nombre = limpiaNombre(c.getString(0).orEmpty()); val i = c.getColumnIndex(OpenableColumns.SIZE)
        val tam = if (i >= 0 && !c.isNull(i)) c.getLong(i) else -1L
        nombre.lowercase(Locale.ROOT).endsWith(".ipk") && tam <= TOPE_IPK
    } ?: false
} catch (_: Exception) { false }

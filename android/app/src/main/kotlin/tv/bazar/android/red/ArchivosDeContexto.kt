package tv.bazar.android.red

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns

/**
 * Lee un archivo que la persona ha elegido (content://). Solo content://: file:// u otros esquemas no se abren nunca.
 * El tamaño es -1 si el proveedor no lo sabe; [TiendaTele] no envía así, porque la tele exige saberlo antes.
 */
class ArchivosDeContexto(private val cr: ContentResolver) : Archivos {
    override fun abre(uri: Uri): Abierto? {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return null
        var nombre = ""; var tam = -1L
        try {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 && !c.isNull(it) }?.let { nombre = c.getString(it).orEmpty() }
                    c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { tam = runCatching { c.getLong(it) }.getOrDefault(-1) }
                }
            }
        } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e }
        if (tam < 0) tam = try { cr.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1 } catch (e: Exception) { -1 }.let { if (it < 0) -1 else it }
        val flujo = try { cr.openInputStream(uri) } catch (e: Exception) { null } ?: return null
        return Abierto(limpia(nombre), tam, flujo)
    }

    /** Un nombre corto y sin saltos, rutas ni cosas raras: el servicio lo vuelve a limpiar, pero no se le manda basura. */
    private fun limpia(n: String): String {
        val x = n.substringAfterLast('/').filter { !it.isISOControl() }.trim().take(120)
        return x.ifEmpty { "archivo.ipk" }
    }
}

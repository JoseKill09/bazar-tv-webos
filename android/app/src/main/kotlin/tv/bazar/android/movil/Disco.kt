package tv.bazar.android.movil

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Archivos de ajustes por tele. Se escribe a un temporal y se renombra; antes de sustituir uno se guarda el anterior como «.ant».
 * Si uno está dañado se usa el anterior, y si tampoco sirve, se sigue con lo que haya por defecto: un archivo roto nunca impide arrancar.
 */
internal class Disco(private val carpeta: File) {
    fun <T> lee(nombre: String, lector: (String) -> T): T? {
        for (f in listOf(File(carpeta, nombre), File(carpeta, "$nombre.ant"))) {
            val r = try { if (f.isFile && f.length() < 64L * 1024 * 1024) lector(f.readText()) else null } catch (e: Exception) { null }
            if (r != null) return r
        }
        return null
    }

    fun objeto(nombre: String): JSONObject = lee(nombre) { JSONObject(it) } ?: JSONObject()

    fun guarda(nombre: String, json: Any): Boolean = try {
        carpeta.mkdirs()
        val f = File(carpeta, nombre); val t = File(carpeta, "$nombre.tmp")
        FileOutputStream(t).use { it.write(json.toString().toByteArray()); it.fd.sync() }
        if (f.exists()) runCatching { f.copyTo(File(carpeta, "$nombre.ant"), overwrite = true) }
        t.renameTo(f).also { if (!it) t.delete() }
    } catch (e: Exception) { false }
}

internal fun JSONObject.texto(k: String, def: String = "") = (opt(k) as? String) ?: def
internal fun JSONObject.entero(k: String): Long = (opt(k) as? Number)?.toLong() ?: 0L
internal fun JSONObject.lista(k: String): List<String> = optJSONArray(k)?.let { a -> (0 until a.length()).mapNotNull { a.opt(it) as? String } } ?: emptyList()
internal fun JSONObject.hijo(k: String): JSONObject = optJSONObject(k) ?: JSONObject()
internal fun JSONObject.objetos(k: String): List<JSONObject> = optJSONArray(k)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } } ?: emptyList()
internal fun Iterable<*>.jsonA() = JSONArray(toList())

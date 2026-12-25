package tv.bazar.android.tienda

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AColor
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import coil.request.ImageRequest
import coil.size.Size
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/*
 * Los iconos de todas las apps, reducidos y guardados en el móvil. Salen de aquí al instante aunque se deslice rápido:
 * primero memoria, luego disco y solo si no están, la red (con los mismos topes de seguridad que cualquier imagen: ver [cargadorDe]).
 * Lo que se calcula de cada icono (si llega a los bordes, color de fondo y color medio) va en el propio nombre del archivo.
 */

/** [sangre]: el dibujo llega a los cuatro bordes, sin fondo. [fondo]: color suave para los que tienen transparencia. [tono]: color medio del dibujo. */
@Immutable class IconoListo(val imagen: ImageBitmap, val sangre: Boolean, val fondo: Color, val tono: Color)

internal object CacheIconos {
    internal const val LADO = 144
    private const val TOPE_MEMORIA = 40 * 1024 * 1024
    private val memoria = object : LruCache<String, IconoListo>(TOPE_MEMORIA) { override fun sizeOf(k: String, v: IconoListo) = v.imagen.width * v.imagen.height * 4 }
    /** clave -> archivo; se llena una vez leyendo la carpeta. */
    private val indice = ConcurrentHashMap<String, File>()
    @Volatile private var leido = false
    private val enCurso = ConcurrentHashMap.newKeySet<String>()
    private val fallidos = ConcurrentHashMap.newKeySet<String>()
    private val cupo = Semaphore(3)

    fun clave(url: String): String = MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }.take(24)
    private fun carpeta(c: Context) = File(c.applicationContext.filesDir, "iconos").also { it.mkdirs() }

    private fun lee(c: Context) {
        if (leido) return
        synchronized(this) { if (leido) return; carpeta(c).listFiles()?.forEach { f -> if (f.name.endsWith(".webp")) indice[f.name.substringBefore('-')] = f else f.delete() }; leido = true }
    }

    fun enMemoria(url: String): IconoListo? = memoria.get(clave(url))
    fun guardada(c: Context, url: String): Boolean { lee(c); return indice.containsKey(clave(url)) }

    /** Del disco a la memoria. Devuelve null si no está o está dañado (se borra para volver a bajarlo). */
    private fun delDisco(c: Context, k: String): IconoListo? {
        lee(c); val f = indice[k] ?: return null
        val p = f.name.removeSuffix(".webp").split('-'); if (p.size != 4) { quita(k); return null }
        val b = try { BitmapFactory.decodeFile(f.path) } catch (_: Exception) { null } ?: run { quita(k); return null }
        val l = IconoListo(b.asImageBitmap(), p[1] == "s", Color(p[2].toLong(16).toInt()), Color(p[3].toLong(16).toInt()))
        memoria.put(k, l); return l
    }
    private fun quita(k: String) { indice.remove(k)?.delete(); memoria.remove(k) }

    /** Memoria, disco y, si hace falta, red. null si no hay manera. */
    suspend fun obten(c: Context, url: String): IconoListo? {
        if (!urlSegura(url)) return null
        val k = clave(url); memoria.get(k)?.let { return it }
        withContext(Dispatchers.IO) { delDisco(c, k) }?.let { return it }
        return baja(c, url)
    }

    private suspend fun baja(c: Context, url: String): IconoListo? = cupo.withPermit {
        val k = clave(url); memoria.get(k)?.let { return it }
        try {
            val r = cargadorDe(c).execute(ImageRequest.Builder(c).data(url).size(Size(LADO, LADO)).allowHardware(false).build())
            val d = r.drawable ?: return null
            val ancho = d.intrinsicWidth.takeIf { it > 0 } ?: LADO; val alto = d.intrinsicHeight.takeIf { it > 0 } ?: LADO
            val e = minOf(LADO.toFloat() / ancho, LADO.toFloat() / alto); val w = (ancho * e).toInt().coerceAtLeast(1); val h = (alto * e).toInt().coerceAtLeast(1)
            withContext(Dispatchers.Default) {
                val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val cv = android.graphics.Canvas(b); d.setBounds(0, 0, w, h); d.draw(cv)
                guarda(c, k, b)
            }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    }

    /** Calcula, guarda en disco y deja en memoria. */
    internal fun guarda(c: Context, k: String, b: Bitmap): IconoListo {
        val a = analiza(b); val nombre = "$k-${if (a.sangre) "s" else "t"}-${"%08x".format(a.fondo.toArgb())}-${"%08x".format(a.tono.toArgb())}.webp"
        try {
            lee(c); val f = File(carpeta(c), nombre); val tmp = File(f.parentFile, "$nombre.tmp")
            tmp.outputStream().use { b.compress(if (android.os.Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP, 100, it) }
            if (tmp.renameTo(f)) indice[k] = f else tmp.delete()
        } catch (_: Exception) { /* sin disco, sigue valiendo en memoria */ }
        return IconoListo(b.asImageBitmap(), a.sangre, a.fondo, a.tono).also { memoria.put(k, it) }
    }

    /** Quita del disco los iconos de apps que ya no están. */
    fun limpia(c: Context, vivas: Set<String>) { lee(c); for (k in indice.keys.toList()) if (k !in vivas) quita(k) }

    /** Guarda en el móvil el icono de cada app, pocos a la vez y sin repetir. Solo lee de red los que faltan. */
    suspend fun guardaTodos(c: Context, apps: List<App>) {
        val urls = apps.map { it.icono }.filter(::urlSegura).distinct(); val claves = urls.associateBy { clave(it) }
        withContext(Dispatchers.IO) { limpia(c, claves.keys); for ((k, _) in claves) { if (memoria.get(k) == null && indice.containsKey(k)) delDisco(c, k) } }
        val faltan = claves.filter { (k, _) -> !indice.containsKey(k) && k !in fallidos && enCurso.add(k) }
        coroutineScope {
            for ((k, u) in faltan) launch {
                try { if (baja(c, u) == null) fallidos += k } finally { enCurso.remove(k) }
            }
        }
    }

    /** Solo para pruebas. */
    fun reinicia() { memoria.evictAll(); indice.clear(); leido = false; enCurso.clear(); fallidos.clear() }
    fun cuantas(c: Context): Int { lee(c); return indice.size }

    class Analisis(val sangre: Boolean, val fondo: Color, val tono: Color)

    /** El dibujo llega a los bordes (sin fondo) o tiene transparencia (fondo suave sacado de sus colores, con contraste). */
    internal fun analiza(b: Bitmap): Analisis {
        val w = b.width; val h = b.height; val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        val g = maxOf(1, minOf(w, h) / 24)
        fun opacoBorde(xs: IntProgression, ys: IntProgression): Float { var n = 0; var o = 0; for (y in ys) for (x in xs) { n++; if (AColor.alpha(px[y * w + x]) >= 230) o++ }; return if (n == 0) 0f else o.toFloat() / n }
        val q = 4
        val sangre = opacoBorde(w / q until w - w / q, 0 until g) >= .92f && opacoBorde(w / q until w - w / q, h - g until h) >= .92f &&
            opacoBorde(0 until g, h / q until h - h / q) >= .92f && opacoBorde(w - g until w, h / q until h - h / q) >= .92f
        var sr = 0.0; var sg = 0.0; var sb = 0.0; var sw = 0.0; var claros = 0; var total = 0
        for (p in px) { val al = AColor.alpha(p); if (al < 40) continue; val wgt = al / 255.0; sr += AColor.red(p) * wgt; sg += AColor.green(p) * wgt; sb += AColor.blue(p) * wgt; sw += wgt; total++; if (luz(AColor.red(p), AColor.green(p), AColor.blue(p)) > .5) claros++ }
        if (sw == 0.0) return Analisis(false, Color(0xFF2A3342), Color(0xFF8893A6))
        val mr = (sr / sw).toInt(); val mg = (sg / sw).toInt(); val mb = (sb / sw).toInt(); val tono = Color(AColor.rgb(mr, mg, mb))
        val hsv = FloatArray(3); AColor.RGBToHSV(mr, mg, mb, hsv)
        val contenidoClaro = claros > total / 2
        // Fondo del mismo matiz, poco saturado y en el lado contrario al del dibujo; si aún no hay contraste suficiente, se empuja hacia el extremo
        var v = if (contenidoClaro) .20f else .94f; val s = (hsv[1] * .45f).coerceIn(.06f, .30f)
        val lum = luz(mr, mg, mb)
        fun razon(v: Float): Double { val k = AColor.HSVToColor(floatArrayOf(hsv[0], s, v)); val l2 = luz(AColor.red(k), AColor.green(k), AColor.blue(k)); return (maxOf(lum, l2) + .05) / (minOf(lum, l2) + .05) }
        var n = 0; while (razon(v) < 2.6 && n++ < 12) v = if (contenidoClaro) (v - .03f).coerceAtLeast(.02f) else (v + .015f).coerceAtMost(1f)
        return Analisis(sangre, Color(AColor.HSVToColor(floatArrayOf(hsv[0], s, v))), tono)
    }
    /** Luminancia relativa aproximada (0..1). */
    internal fun luz(r: Int, g: Int, b: Int): Double { fun f(x: Int): Double { val c = x / 255.0; return if (c <= .03928) c / 12.92 else Math.pow((c + .055) / 1.055, 2.4) }; return .2126 * f(r) + .7152 * f(g) + .0722 * f(b) }
}

/** Guarda en el móvil, reducidos, los iconos de todas las apps. Se llama en segundo plano tras leer el catálogo; sin repetir y quitando los que ya no están. */
suspend fun guardaIconos(c: Context, apps: List<App>) = CacheIconos.guardaTodos(c, apps)

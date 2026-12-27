package tv.bazar.android.nucleo

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext

/** Una respuesta HTTP ya recibida. Cerrarla corta la conexión. */
interface Respuesta : Closeable {
    val codigo: Int
    fun cab(nombre: String): String
    /** El cuerpo ya descomprimido; null si no hay. */
    fun cuerpo(): InputStream?
}
/** Una sola petición GET, sin seguir redirecciones. Bloqueante: el núcleo la llama desde Dispatchers.IO y la corta cerrando la [Respuesta]. */
fun interface Cliente { @Throws(IOException::class) fun abre(url: String, cabeceras: Map<String, String>): Respuesta }

/**
 * El cliente de verdad: OkHttp sin redirecciones automáticas (cada salto lo comprueba el núcleo) y con [Destinos.Sockets]: nunca conecta con una dirección
 * no pública, la haya puesto el repositorio en la dirección o la dé el DNS, y la comprobada es la misma a la que se conecta. Sin proxy: con uno, el nombre no se resolvería aquí.
 */
class ClienteUrl(private val agente: String = "BazarTV-Movil/1.0", private val conexionMs: Int = 10_000, private val lecturaMs: Int = 20_000) : Cliente {
    private val http = okhttp3.OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).proxy(java.net.Proxy.NO_PROXY)
        .socketFactory(Destinos.Sockets()).connectTimeout(conexionMs.toLong(), java.util.concurrent.TimeUnit.MILLISECONDS).readTimeout(lecturaMs.toLong(), java.util.concurrent.TimeUnit.MILLISECONDS)
        .cache(null).build()

    override fun abre(url: String, cabeceras: Map<String, String>): Respuesta {
        val pedido = try { okhttp3.Request.Builder().url(url).header("User-Agent", agente).apply { for ((k, v) in cabeceras) header(k, v) }.build() } catch (e: IllegalArgumentException) { throw IOException(e) }
        val llamada = http.newCall(pedido)
        val r = try { llamada.execute() } catch (e: IOException) { throw e } catch (e: Exception) { throw IOException(e) }
        return object : Respuesta {
            override val codigo = r.code
            override fun cab(nombre: String) = r.header(nombre) ?: ""
            override fun cuerpo(): InputStream? = r.body?.byteStream()
            override fun close() { r.close(); llamada.cancel() }
        }
    }
}

internal class Resp(val codigo: Int, val cab: (String) -> String, val texto: String)
class Plazos(val texto: Long = 25_000, val descripcion: Long = 8_000, val enlace: Long = 15_000, val novedades: Long = 12_000, val descarga: Long = 15 * 60_000L)

/**
 * Toda la red del núcleo. Solo https, también tras cada redirección; sin usuario ni contraseña en la dirección; topes de bytes y de tiempo total;
 * caché en disco con ETag / Last-Modified; como mucho [paralelas] peticiones a la vez en todo el núcleo.
 */
internal class Red(private val cliente: Cliente, private val textos: Textos, private val cache: File?, val plazos: Plazos = Plazos(), paralelas: Int = 16, private val maxCache: Long = 100L shl 20) {
    private val limite = Semaphore(paralelas)
    private val REDIRECCIONES = setOf(301, 302, 303, 307, 308)
    fun fallo(t: FalloNucleo.Tipo, d: String = "") = FalloNucleo(t, textos.fallo(t, d), d)

    /** Hace la petición (con redirecciones a mano) y le pasa la respuesta a [uso], todo dentro del [plazoMs] total. */
    suspend fun <T> pide(url: String, plazoMs: Long, cabeceras: Map<String, String> = emptyMap(), tolera: Set<Int> = emptySet(), uso: (Respuesta) -> T): T {
        val primera = Catalogo.enlace(url); if (primera.isEmpty() || primera.startsWith("data:")) throw fallo(FalloNucleo.Tipo.ENLACE_NO_SEGURO)
        val r = limite.withPermit {
            withTimeoutOrNull(plazoMs) { withContext(Dispatchers.IO) { bloqueante(primera, cabeceras, tolera, uso) } }
        }
        if (r == null) throw fallo(FalloNucleo.Tipo.TIEMPO)
        return r.valor
    }
    private class Caja<T>(val valor: T)

    @OptIn(InternalCoroutinesApi::class)
    private suspend fun <T> bloqueante(primera: String, cabeceras: Map<String, String>, tolera: Set<Int>, uso: (Respuesta) -> T): Caja<T> {
        val job = coroutineContext[Job]!!
        val abierta = java.util.concurrent.atomic.AtomicReference<Closeable?>(null)
        val h = job.invokeOnCompletion(onCancelling = true) { try { abierta.get()?.close() } catch (e: Exception) {} }
        try {
            var url = primera
            for (salto in 0 until 8) {
                job.ensureActive()
                val r = try { cliente.abre(url, cabeceras) } catch (e: IOException) { job.ensureActive(); throw fallo(FalloNucleo.Tipo.SIN_CONEXION) }
                abierta.set(r); job.ensureActive()
                try {
                    if (r.codigo in 200..299 || r.codigo in tolera) return Caja(try { uso(r) } catch (e: IOException) { job.ensureActive(); throw if (e.message?.contains("ENOSPC") == true || e.message?.contains("No space") == true) fallo(FalloNucleo.Tipo.SIN_ESPACIO) else fallo(FalloNucleo.Tipo.SIN_CONEXION) })
                    val sitio = r.cab("location")
                    if (r.codigo !in REDIRECCIONES || sitio.isEmpty()) throw fallo(FalloNucleo.Tipo.HTTP, r.codigo.toString())
                    url = Catalogo.enlace(sitio, url); if (url.isEmpty() || url.startsWith("data:")) throw fallo(FalloNucleo.Tipo.REDIRECCION_INSEGURA)
                } finally { try { r.close() } catch (e: Exception) {}; abierta.set(null) }
            }
            throw fallo(FalloNucleo.Tipo.REDIRECCIONES)
        } finally { h.dispose() }
    }

    /** Lee el cuerpo entero con tope; pasarse es un fallo. */
    fun lee(r: Respuesta, tope: Long): ByteArray {
        val largo = r.cab("content-length").toLongOrNull() ?: -1
        if (largo > tope && !r.cab("content-encoding").equals("gzip", ignoreCase = true)) throw fallo(FalloNucleo.Tipo.DEMASIADO_GRANDE)
        val e = r.cuerpo() ?: return ByteArray(0)
        e.use {
            val sal = ByteArrayOutputStream(if (largo in 1..tope) largo.toInt().coerceAtMost(1 shl 20) else 8192); val b = ByteArray(16384)
            while (true) { val n = it.read(b); if (n < 0) break; if (sal.size() + n > tope) throw fallo(FalloNucleo.Tipo.DEMASIADO_GRANDE); sal.write(b, 0, n) }
            return sal.toByteArray()
        }
    }
    private fun aTexto(b: ByteArray) = String(b, Charsets.UTF_8).let { if (it.startsWith("﻿")) it.substring(1) else it }

    // ---- Caché en disco: cuerpo y validadores, con nombre sacado del hash de la dirección (nada del remoto llega a una ruta)
    private fun archivos(url: String): Pair<File, File>? { val d = cache ?: return null; val h = Catalogo.corto(url) + Catalogo.corto("x$url"); return File(d, "$h.cuerpo") to File(d, "$h.meta") }
    private fun escribe(f: File, b: ByteArray) { val t = File(f.path + ".tmp"); t.writeBytes(b); if (!t.renameTo(f)) { f.delete(); t.renameTo(f) } }
    private var escrito = 0L
    private fun poda() {
        val d = cache ?: return; val l = d.listFiles()?.filter { it.isFile } ?: return
        var total = l.sumOf { it.length() }; if (total <= maxCache) return
        for (f in l.sortedBy { it.lastModified() }) { if (total <= maxCache * 7 / 10) break; total -= f.length(); f.delete() }
    }

    /** Texto con ETag / If-Modified-Since. 304 devuelve la copia de disco. */
    suspend fun texto(url: String, tope: Long, plazoMs: Long, conCache: Boolean = true): String {
        val par = if (conCache) archivos(url) else null; val cuerpo = par?.first; val meta = par?.second
        var cond = emptyMap<String, String>()
        if (cuerpo != null && meta != null && cuerpo.isFile && meta.isFile) try {
            val l = meta.readLines(); cond = buildMap { if (l.getOrNull(0).orEmpty().isNotEmpty()) put("If-None-Match", l[0]); if (l.getOrNull(1).orEmpty().isNotEmpty()) put("If-Modified-Since", l[1]) }
        } catch (e: IOException) {}
        for (intento in 0..1) {
            val r: ByteArray? = pide(url, plazoMs, cond, setOf(304)) { r ->
                if (r.codigo == 304) null else {
                    val b = lee(r, tope)
                    if (cuerpo != null && meta != null) {
                        val et = r.cab("etag").take(200); val lm = r.cab("last-modified").take(100)
                        if ((et.isNotEmpty() || lm.isNotEmpty()) && !et.contains('\n') && !lm.contains('\n')) try { cuerpo.parentFile?.mkdirs(); escribe(cuerpo, b); escribe(meta, "$et\n$lm\n".toByteArray()); escrito += b.size; if (escrito > maxCache / 4) { escrito = 0; poda() } } catch (e: IOException) {}
                    }
                    b
                }
            }
            if (r != null) return aTexto(r)
            val copia = try { if (cuerpo != null && cuerpo.length() <= tope) cuerpo.readBytes() else null } catch (e: IOException) { null }
            if (copia != null) return aTexto(copia)
            cond = emptyMap() // 304 sin copia: se pide otra vez sin condiciones
        }
        throw fallo(FalloNucleo.Tipo.SIN_CONEXION)
    }

    /** Petición simple sin caché, para GitHub: devuelve el código, las cabeceras y el texto si fue bien. */
    suspend fun consulta(url: String, cabeceras: Map<String, String>): Resp = pide(url, plazos.novedades, cabeceras, setOf(304, 403, 404, 410, 429)) { r ->
        Resp(r.codigo, { r.cab(it) }, if (r.codigo in 200..299) aTexto(lee(r, 6_000_000)) else "")
    }

    /** Descarga a [destino] con su sha256. Si falla o se cancela, el archivo parcial desaparece. */
    suspend fun baja(url: String, destino: File, tope: Long, avisa: (Long, Long) -> Unit): String {
        var bien = false
        try {
            val s = pide(url, plazos.descarga) { r ->
                val total = if (r.cab("content-encoding").equals("gzip", ignoreCase = true)) 0L else r.cab("content-length").toLongOrNull()?.takeIf { it > 0 } ?: 0L
                if (total > tope) throw fallo(FalloNucleo.Tipo.DEMASIADO_GRANDE)
                val h = MessageDigest.getInstance("SHA-256"); var n = 0L; var ultimo = 0L
                val e = r.cuerpo() ?: throw fallo(FalloNucleo.Tipo.DESCARGA_CORTADA)
                avisa(0, total)
                destino.parentFile?.mkdirs()
                e.use { ent -> destino.outputStream().use { sal ->
                    val b = ByteArray(32768)
                    while (true) {
                        val k = ent.read(b); if (k < 0) break
                        n += k; if (n > tope) throw fallo(FalloNucleo.Tipo.DEMASIADO_GRANDE)
                        h.update(b, 0, k); sal.write(b, 0, k)
                        val ahora = System.nanoTime(); if (ahora - ultimo > 150_000_000L) { ultimo = ahora; avisa(n, total) }
                    }
                } }
                if (total > 0 && n < total) throw fallo(FalloNucleo.Tipo.DESCARGA_CORTADA)
                avisa(n, if (total > 0) total else n)
                h.digest().joinToString("") { "%02x".format(it) }
            }
            bien = true; return s
        } finally { if (!bien) try { destino.delete() } catch (e: Exception) {} }
    }
}

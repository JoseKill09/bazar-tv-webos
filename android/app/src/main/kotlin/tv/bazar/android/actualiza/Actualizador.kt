package tv.bazar.android.actualiza

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import tv.bazar.android.firma.Firma
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Direcciones y topes. Solo cambian en las pruebas. [indice] null = no buscar (compilaciones de prueba). */
class Config(
    val indice: String?,
    val soloHttps: Boolean = true,
    val hostValido: (String) -> Boolean = ::esHostGitHub,
    val topeJson: Int = 64 * 1024,
    val topeApk: Long = 200L * 1024 * 1024,
    val cadaMs: Long = 12 * 3600_000L,
    val esperaTeleMs: Long = 2000,
) {
    companion object {
        const val INDICE = "https://raw.githubusercontent.com/JoseKill09/bazar-tv-webos/main/docs/android.json"
        /** Las compilaciones «prueba» (applicationId …prueba) no miran en GitHub si no se les da otra dirección. */
        fun paraApp(ctx: Context, inyectada: String? = null) = Config(inyectada ?: INDICE.takeUnless { ctx.packageName.endsWith(".prueba") })
    }
}

sealed interface EstadoAct {
    data object Reposo : EstadoAct
    data object Buscando : EstadoAct
    data object AlDia : EstadoAct
    data class Disponible(val a: Anuncio) : EstadoAct
    data class Descargando(val a: Anuncio, val hecho: Long) : EstadoAct
    data class Verificando(val a: Anuncio) : EstadoAct
    /** Hay una instalación en la tele en curso: se espera a que acabe. */
    data class EsperaTele(val a: Anuncio) : EstadoAct
    data class FaltaPermiso(val a: Anuncio) : EstadoAct
    data class Instalando(val a: Anuncio) : EstadoAct
    /** Android ha abierto su ventana de confirmación. */
    data class Confirmar(val a: Anuncio) : EstadoAct
    data class Fallo(val a: Anuncio?, val motivo: FalloAct) : EstadoAct
}

/** «Bazar TV está actualizada»: se enseña una vez, tras reabrir la app ya actualizada. */
class AvisoActualizada(val versionName: String, val notas: Notas)

internal class Falla(val motivo: FalloAct) : Exception(motivo.name)

/**
 * Busca, descarga, comprueba e instala las versiones nuevas de la propia app. Nada se instala sin pasar por [Firma], sha256, tamaño y
 * [Paquetes] (mismo paquete, mismo certificado, versionCode mayor y el anunciado). [ocupado] dice si hay una instalación en la tele en curso.
 */
class Actualizador internal constructor(
    private val ctx: Context, private val cfg: Config, private val firma: Firma, private val paquetes: Paquetes, private val instalador: Instalador,
    private val ocupado: () -> Boolean, private val scope: CoroutineScope, private val io: CoroutineDispatcher = Dispatchers.IO,
    private val ahora: () -> Long = System::currentTimeMillis, private val espacio: (File) -> Long = { it.usableSpace },
) {
    private val _estado = MutableStateFlow<EstadoAct>(EstadoAct.Reposo)
    val estado: StateFlow<EstadoAct> = _estado
    private val _aviso = MutableStateFlow<AvisoActualizada?>(null)
    val aviso: StateFlow<AvisoActualizada?> = _aviso
    private val prefs = ctx.getSharedPreferences("actualiza", Context.MODE_PRIVATE)
    private val carpeta get() = File(ctx.filesDir, "actualiza")
    private var trabajo: Job? = null
    @Volatile private var conexion: HttpURLConnection? = null

    /** Hay algo en marcha (descarga, comprobación, instalación…). */
    val trabajando get() = trabajo?.isActive == true

    init { avisaSiSeActualizo() }

    /** Al abrir la app: busca como mucho cada 12 h. */
    fun buscaAlAbrir() { if (ahora() - prefs.getLong("ultima", 0) >= cfg.cadaMs) busca(false) }

    /** El botón «Buscar actualizaciones». */
    fun buscaAhora() = busca(true)

    private fun busca(manual: Boolean) {
        if (trabajando || cfg.indice == null) return
        trabajo = scope.launch {
            if (manual) _estado.value = EstadoAct.Buscando
            try {
                val a = withContext(io) { descargaAnuncio(cfg.indice) }
                prefs.edit().putLong("ultima", ahora()).apply()
                val instalada = withContext(io) { paquetes.instalada() }
                _estado.value = if (a.versionCode > instalada.versionCode) EstadoAct.Disponible(a) else EstadoAct.AlDia
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                val m = e.aFallo()
                _estado.value = if (manual) EstadoAct.Fallo(null, m) else EstadoAct.Reposo
            }
        }
    }

    /** El botón «Actualizar». También sirve para reintentar. */
    fun actualiza() {
        if (trabajando) return
        val a = when (val s = _estado.value) { is EstadoAct.Disponible -> s.a; is EstadoAct.Fallo -> s.a; is EstadoAct.FaltaPermiso -> s.a; else -> null } ?: return
        trabajo = scope.launch { corre(a) }
    }

    fun cancela() { (_estado.value as? EstadoAct.FaltaPermiso)?.let { _estado.value = EstadoAct.Disponible(it.a) }; trabajo?.cancel(); conexion?.disconnect() }

    /** Al volver a la app (por ejemplo desde el ajuste de «apps desconocidas»): si faltaba el permiso y ya está, sigue sola. */
    fun alVolver() { if (_estado.value is EstadoAct.FaltaPermiso && paquetes.puedeInstalar()) actualiza() }

    fun descartaAviso() { _aviso.value = null }

    private suspend fun corre(a: Anuncio) {
        try {
            if (!paquetes.puedeInstalar()) { _estado.value = EstadoAct.FaltaPermiso(a); return }
            val f = withContext(io) { prepara(a) }
            _estado.value = EstadoAct.Descargando(a, f.length())
            withContext(io) { descarga(a, f) { _estado.value = EstadoAct.Descargando(a, it) } }
            _estado.value = EstadoAct.Verificando(a)
            val sha = withContext(io) { verifica(a, f) }
            while (ocupado()) { _estado.value = EstadoAct.EsperaTele(a); delay(cfg.esperaTeleMs) }
            if (!paquetes.puedeInstalar()) { _estado.value = EstadoAct.FaltaPermiso(a); return }
            _estado.value = EstadoAct.Instalando(a)
            guardaPendiente(a)
            val r = withContext(io) { instalador.instala(f, a, sha) { _estado.value = EstadoAct.Confirmar(a) } }
            if (r != null) { quitaPendiente(); _estado.value = EstadoAct.Fallo(a, r) }
            // Si todo va bien, Android reinicia la app y el aviso sale al reabrirla
        } catch (e: CancellationException) {
            quitaPendiente(); _estado.value = EstadoAct.Fallo(a, FalloAct.CANCELADO); throw e
        } catch (e: Exception) {
            quitaPendiente(); _estado.value = EstadoAct.Fallo(a, e.aFallo())
        }
    }

    private fun prepara(a: Anuncio): File {
        carpeta.mkdirs()
        val f = File(carpeta, "bazar-${a.versionCode}-${a.sha256.take(12)}.apk")
        carpeta.listFiles()?.filter { it != f }?.forEach { it.delete() }
        val falta = a.bytes - f.length().coerceAtMost(a.bytes)
        if (espacio(carpeta) < falta + a.bytes + 8L * 1024 * 1024) throw Falla(FalloAct.SIN_ESPACIO) // el archivo y su copia en la sesión
        return f
    }

    /** Abre [url] siguiendo redirecciones solo entre hosts permitidos. Devuelve la conexión con respuesta 200 o 206. */
    private fun conecta(url: String, desde: Long = 0): HttpURLConnection {
        var u = url
        repeat(6) {
            if (!urlValida(u, cfg.soloHttps, cfg.hostValido)) throw Falla(FalloAct.SERVIDOR)
            val c = URL(u).openConnection(java.net.Proxy.NO_PROXY) as HttpURLConnection
            c.instanceFollowRedirects = false; c.connectTimeout = 10_000; c.readTimeout = 20_000; c.useCaches = false
            c.setRequestProperty("Accept-Encoding", "identity")
            if (desde > 0) c.setRequestProperty("Range", "bytes=$desde-")
            conexion = c
            val code = c.responseCode
            if (code in intArrayOf(301, 302, 303, 307, 308)) {
                val l = c.getHeaderField("Location"); c.disconnect()
                u = try { URL(URL(u), l ?: "").toString() } catch (e: Exception) { throw Falla(FalloAct.SERVIDOR) }
            } else if (code == 200 || code == 206) return c else { c.disconnect(); throw Falla(FalloAct.SERVIDOR) }
        }
        throw Falla(FalloAct.SERVIDOR)
    }

    private fun descargaAnuncio(indice: String): Anuncio {
        val c = conecta(indice)
        val texto = try { c.inputStream.use { leeTope(it, cfg.topeJson) } } finally { c.disconnect() }
        val a = leeAnuncio(texto, cfg) ?: throw Falla(FalloAct.SERVIDOR)
        if (!firma.deAndroid(a.versionCode, a.sha256, a.firma)) throw Falla(FalloAct.FIRMA_INFO) // sin firma válida no se ofrece
        return a
    }

    private fun leeTope(i: java.io.InputStream, tope: Int): String {
        val s = java.io.ByteArrayOutputStream(); val b = ByteArray(8192)
        while (true) { val n = i.read(b); if (n < 0) break; s.write(b, 0, n); if (s.size() > tope) throw Falla(FalloAct.SERVIDOR) }
        return s.toString("UTF-8")
    }

    /** Reanuda si ya hay una parte con el mismo nombre (versión + sha). Lo que valga se decide al final con el sha256, no por la parte. */
    private suspend fun descarga(a: Anuncio, f: File, avisa: (Long) -> Unit) = coroutineScope {
        var hecho = if (f.exists()) f.length() else 0L
        if (hecho > a.bytes) { f.delete(); hecho = 0 }
        if (hecho == a.bytes) return@coroutineScope
        val c = conecta(a.url, hecho)
        // al cancelar se cierra la conexión para sacar la lectura bloqueada (sin API interna de Job)
        val vigia = launch(start = CoroutineStart.UNDISPATCHED) { try { awaitCancellation() } finally { c.disconnect() } }
        try {
            if (hecho > 0 && !(c.responseCode == 206 && c.getHeaderField("Content-Range")?.startsWith("bytes $hecho-") == true)) {
                if (c.responseCode != 200) throw Falla(FalloAct.SERVIDOR)
                hecho = 0; f.delete() // el servidor no reanuda: empieza de cero
            }
            if (hecho == 0L && c.responseCode != 200) throw Falla(FalloAct.SERVIDOR)
            val largo = c.contentLengthLong
            if (largo >= 0 && hecho + largo != a.bytes) throw Falla(FalloAct.SERVIDOR)
            var ultimo = 0L
            FileOutputStream(f, hecho > 0).use { out ->
                val b = ByteArray(32 * 1024)
                c.inputStream.use { i ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = i.read(b); if (n < 0) break
                        if (hecho + n > a.bytes) throw Falla(FalloAct.SERVIDOR)
                        out.write(b, 0, n); hecho += n
                        if (hecho - ultimo >= 64 * 1024 || hecho == a.bytes) { ultimo = hecho; avisa(hecho) }
                    }
                }
                out.fd.sync()
            }
            if (hecho != a.bytes) throw IOException("Descarga cortada") // se queda la parte para reanudar
        } finally { vigia.cancel(); c.disconnect() }
    }

    /** Todo lo que hay que cumplir antes de instalar. Si el archivo no es de fiar, se borra. Devuelve su sha256. */
    private fun verifica(a: Anuncio, f: File): String {
        try {
            if (f.length() != a.bytes) throw Falla(FalloAct.FIRMA)
            val sha = sha256(f)
            if (sha != a.sha256 || !firma.deAndroid(a.versionCode, sha, a.firma)) throw Falla(FalloAct.FIRMA)
            val instalada = paquetes.instalada()
            val nuevo = paquetes.delArchivo(f) ?: throw Falla(FalloAct.PAQUETE)
            if (nuevo.paquete != ctx.packageName || nuevo.paquete != instalada.paquete) throw Falla(FalloAct.PAQUETE)
            if (nuevo.firmas.isEmpty() || nuevo.firmas != instalada.firmas) throw Falla(FalloAct.CERTIFICADO)
            if (nuevo.versionCode != a.versionCode || nuevo.versionCode <= instalada.versionCode) throw Falla(FalloAct.PAQUETE)
            return sha
        } catch (e: Falla) { if (e.motivo != FalloAct.SIN_INTERNET) f.delete(); throw e }
    }

    private fun guardaPendiente(a: Anuncio) { prefs.edit().putLong("p_vc", a.versionCode).putString("p_nombre", a.versionName).putString("p_en", a.notas.en).putString("p_es", a.notas.es).apply() }
    private fun quitaPendiente() { prefs.edit().remove("p_vc").remove("p_nombre").remove("p_en").remove("p_es").apply() }

    private fun avisaSiSeActualizo() {
        val vc = prefs.getLong("p_vc", 0); if (vc == 0L) return
        val actual = try { paquetes.instalada().versionCode } catch (e: Exception) { return }
        if (actual >= vc) _aviso.value = AvisoActualizada(prefs.getString("p_nombre", "") ?: "", Notas(prefs.getString("p_en", "") ?: "", prefs.getString("p_es", "") ?: ""))
        quitaPendiente(); carpeta.listFiles()?.forEach { it.delete() }
    }
}

internal fun sha256(f: File): String {
    val d = MessageDigest.getInstance("SHA-256"); val b = ByteArray(64 * 1024)
    f.inputStream().use { i -> while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } }
    return hex(d.digest())
}

private fun Throwable.aFallo(): FalloAct = when {
    this is Falla -> motivo
    this is IOException && (message?.contains("ENOSPC") == true || message?.contains("No space left") == true) -> FalloAct.SIN_ESPACIO
    this is IOException -> FalloAct.SIN_INTERNET
    else -> FalloAct.OTRO
}

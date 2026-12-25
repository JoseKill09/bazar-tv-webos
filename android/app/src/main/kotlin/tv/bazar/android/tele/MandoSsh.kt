package tv.bazar.android.tele

import com.jcraft.jsch.Session
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import tv.bazar.android.R
import tv.bazar.android.movil.Textos
import tv.bazar.android.tienda.FalloTienda
import java.io.File
import java.io.IOException
import java.security.SecureRandom

/** Lo mismo que valida catalogo.js: lo único que puede viajar dentro de una orden como identificador. */
internal val ID_APP = Regex("[a-z0-9][a-z0-9.+-]{1,127}", RegexOption.IGNORE_CASE)

/** Entre comillas simples para la shell de la tele; una comilla dentro se cierra, se escapa y se vuelve a abrir. */
internal fun comilla(s: String) = "'" + s.replace("'", "'\\''") + "'"

private const val LUNA = "/usr/bin/luna-send-pub"
private const val TEMP = "/media/developer/temp"
private const val APPS = "/media/developer/apps/usr/palm/applications"
private const val AM = "luna://com.webos.applicationManager/"
private const val AI = "luna://com.webos.appInstallService/dev/"

/**
 * La tele por SSH, sin nada instalado en ella. Una sola sesión que se reutiliza, se reabre si se corta y se cierra tras [reposo] ms sin uso.
 * Las órdenes van de una en una. Nada que venga de fuera llega a la shell sin validarse (ids) y escaparse; los nombres temporales son propios y aleatorios.
 */
internal class MandoSsh(
    private val ip: String, private val llaves: Llaves, private val textos: Textos, private val red: Red,
    private val puertoSsh: Int, private val reposo: Long, private val tiempos: Tiempos,
) : Mando {
    constructor(ip: String, llaves: Llaves, textos: Textos, red: Red) : this(ip, llaves, textos, red, 9922, 90_000, Tiempos())

    internal data class Tiempos(val raiz: Long = 6_000, val consulta: Long = 20_000, val instala: Long = 240_000, val quita: Long = 90_000)

    private class Abierta(val ssh: Ssh, val s: Session, val abiertas: Abiertas)

    private val turno = Mutex()
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var abierta: Abierta? = null
    @Volatile private var ultimoUso = 0L
    private var vigilante: Job? = null
    private val azar = SecureRandom()

    // ---------- Sesión
    private fun conecta(): Abierta {
        abierta?.takeIf { it.s.isConnected }?.let { return it }
        cierraYa()
        val c = llaves.abre(ip) ?: throw FalloTienda(textos.t(R.string.mov_clave_caducada), FalloTienda.Tipo.CLAVE)
        val abiertas = Abiertas()
        try {
            val ssh = Ssh(ip, puertoSsh, red, abiertas, c.clave, null).also { it.fijada = c.huella }
            return Abierta(ssh, ssh.conecta(), abiertas).also { abierta = it; vigila() }
        } catch (e: Exception) { abiertas.cierra(); throw e }
    }

    private fun ahora() = System.nanoTime() / 1_000_000

    private fun vigila() {
        vigilante?.cancel()
        vigilante = ambito.launch {
            while (true) {
                val falta = reposo - (ahora() - ultimoUso)
                if (falta > 0) { delay(falta.coerceAtLeast(20)); continue }
                if (turno.tryLock()) try { if (ahora() - ultimoUso >= reposo) { cierraYa(); return@launch } } finally { turno.unlock() }
                delay(200)
            }
        }
    }

    private fun cierraYa() {
        vigilante?.cancel(); vigilante = null
        abierta?.let { runCatching { it.s.disconnect() }; it.abiertas.cierra() }; abierta = null
    }

    override fun cierra() = cierraYa()

    /** Una orden con la sesión, reabriéndola una vez si se había caído. [repite]: solo si la orden se puede lanzar dos veces sin daño. */
    private suspend fun <T> sesion(repite: Boolean, haz: suspend (Abierta) -> T): T = withContext(Dispatchers.IO) { turno.withLock {
        var intentos = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            try {
                return@withLock haz(conecta()).also { ultimoUso = ahora() }
            } catch (e: Exception) {
                // Cancelada a media orden: el canal queda con datos a medias en el cable, así que la sesión no se reutiliza (la limpieza abre otra)
                if (e is CancellationException || !currentCoroutineContext().isActive) { cierraYa(); throw if (e is CancellationException) e else CancellationException("cancelada") }
                cierraYa()
                val f = llaves.traduce(e)
                if (f.tipo != FalloTienda.Tipo.SIN_CONEXION || !repite || intentos++ >= 1) throw f
            }
        }
        error("")
    } }

    private suspend fun orden(o: Abierta, texto: String, terminal: Boolean, plazo: Long, envia: (suspend (java.io.OutputStream) -> Unit)? = null): Ssh.Respuesta {
        ultimoUso = ahora()
        val r = o.ssh.ordenEn(o.s, texto, terminal, plazo, envia)
        ultimoUso = ahora()
        return r
    }

    private fun corte() = IOException("La conexión se cortó")

    // ---------- luna-send-pub
    private fun luna(uri: String, params: JSONObject, extra: String = "") = "$LUNA -n 1 $extra${comilla(uri)} ${comilla(carga(params))}"

    /** Una llamada de una sola respuesta. Lanza si la tele la rechaza o contesta algo ilegible. */
    private suspend fun llama(uri: String, params: JSONObject, plazo: Long, repite: Boolean = true): JSONObject = sesion(repite) { o ->
        val r = orden(o, luna(uri, params), terminal = true, plazo = plazo)
        if (!r.entera) throw corte()
        val j = json(r.texto) ?: throw rechazo(r.texto)
        if (j.optBoolean("returnValue", true).not()) throw rechazo(j.optString("errorText").ifEmpty { r.texto })
        j
    }

    private fun rechazo(texto: String) = FalloTienda(textos.t(R.string.mov_rechazada, motivo(texto).take(120)), FalloTienda.Tipo.OTRO)

    // ---------- Mando
    override suspend fun datos(): DatosTele {
        val i = try { llama("luna://com.webos.service.tv.systemproperty/getSystemInfo", JSONObject().put("keys", org.json.JSONArray(listOf("modelName", "firmwareVersion", "sdkVersion"))), tiempos.consulta) }
        catch (e: FalloTienda) { if (e.tipo != FalloTienda.Tipo.OTRO) throw e; null } // si la tele no deja preguntarlo, se sigue sin esos datos: la compatibilidad queda sin comprobar
        return DatosTele(i?.optString("modelName").orEmpty().take(60), i?.optString("sdkVersion").orEmpty().take(30), esRoot())
    }

    /** Sin hbchannel o sin respuesta a tiempo: sin root. */
    private suspend fun esRoot(): Boolean = try {
        sesion(false) { o ->
            // Si el servicio no contesta a tiempo, el canal se cierra y la respuesta es que no hay root; la sesión sigue viva
            val r = try { orden(o, "$LUNA -n 1 -w ${tiempos.raiz - 1000} luna://org.webosbrew.hbchannel.service/getConfiguration '{}'", true, tiempos.raiz) } catch (e: IOException) { currentCoroutineContext().ensureActive(); null }
            r?.let { json(it.texto) }?.let { it.optBoolean("returnValue", true) && it.optBoolean("root", false) } ?: false
        }
    } catch (e: CancellationException) { throw e } catch (e: FalloTienda) { if (e.tipo == FalloTienda.Tipo.CLAVE) throw e; if (e.tipo == FalloTienda.Tipo.SIN_CONEXION) throw e; false }

    override suspend fun apps(): List<AppTele> {
        val j = llama(AM + "dev/listApps", JSONObject(), tiempos.consulta)
        val a = j.optJSONArray("apps") ?: throw rechazo(j.toString())
        val l = (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { x ->
            val id = x.optString("id"); if (!ID_APP.matches(id)) return@mapNotNull null
            AppTele(id, x.optString("title").limpio(80).ifEmpty { id }, x.optString("version").limpio(40).ifEmpty { "0" }, 0L)
        }
        // Medir cuesta unos segundos en la tele: solo se hace con apps o versiones que aún no se han medido, y una vez por versión
        if (l.any { medidas["${it.id}@${it.version}"] == null }) ocupaciones().let { m -> l.forEach { x -> medidas["${x.id}@${x.version}"] = m[x.id] ?: 0L } }
        return l.map { it.copy(ocupa = medidas["${it.id}@${it.version}"] ?: 0L) }
    }

    private val medidas = HashMap<String, Long>()

    /** Lo que ocupa cada carpeta de app, con du. Si la tele no tiene du o no deja mirar, vacío: solo se pierde el dato. */
    private suspend fun ocupaciones(): Map<String, Long> = try {
        sesion(true) { o ->
            val r = orden(o, "for d in $APPS/*; do du -sk \"\$d\" 2>/dev/null; done", true, tiempos.consulta)
            Regex("(\\d+)\\s+${Regex.escape(APPS)}/([^/\\s]+)").findAll(r.texto).associate { it.groupValues[2] to it.groupValues[1].toLong() * 1024 }
        }
    } catch (e: CancellationException) { throw e } catch (e: FalloTienda) { if (e.tipo != FalloTienda.Tipo.OTRO) throw e; emptyMap() }

    override suspend fun espacio(): Pair<Long, Long> = sesion(true) { o ->
        // df de busybox o de coreutils; si no hay, stat -f. Siempre en kB para no depender del formato
        val r = orden(o, "df -k $APPS 2>/dev/null || df -k /media/developer 2>/dev/null || stat -f -c '%b %a %S' /media/developer 2>/dev/null", true, tiempos.consulta)
        val df = Regex("(\\d+)\\s+(\\d+)\\s+(\\d+)\\s+\\d+%").find(r.texto)?.groupValues
        if (df != null) return@sesion df[3].toLong() * 1024 to df[1].toLong() * 1024
        val st = Regex("(?m)^\\s*(\\d+) (\\d+) (\\d+)\\s*$").find(r.texto.replace("\r", ""))?.groupValues
        if (st != null) return@sesion st[2].toLong() * st[3].toLong() to st[1].toLong() * st[3].toLong()
        throw IOException("La tele no dice cuánto espacio queda")
    }

    override suspend fun instala(id: String, ipk: File, sha256: String, avisa: (Float) -> Unit) {
        validaId(id); require(Regex("[0-9a-f]{64}").matches(sha256)) { "huella" }
        val base = "$TEMP/bazar-" + aleatorio(); val archivo = "$base.ipk"; val registro = "$base.log"
        val total = ipk.length().coerceAtLeast(1)
        viva()
        try {
            sesion(false) { o ->
                limpiaAntiguos(o)
                val r = orden(o, "cat > ${comilla(archivo)}; sha256sum ${comilla(archivo)}", false, 60_000 + total / 100) { s ->
                    ipk.inputStream().use { e ->
                        val b = ByteArray(16 * 1024); var van = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = e.read(b); if (n < 0) break
                            s.write(b, 0, n); van += n; avisa((van.toFloat() / total).coerceAtMost(1f))
                        }
                    }
                }
                if (!r.texto.trimStart().startsWith(sha256)) {
                    if (!r.entera) throw corte()
                    throw FalloTienda(textos.t(if (Regex("(?i)no space|full").containsMatchIn(r.errores)) R.string.mov_tele_sin_sitio else R.string.mov_huella_tele), FalloTienda.Tipo.OTRO)
                }
                val i = orden(o, sigue(AI + "install", JSONObject().put("id", id).put("ipkUrl", archivo).put("subscribe", true), registro, "installed", 180), true, tiempos.instala)
                if (!INSTALADA.containsMatchIn(i.texto)) {
                    currentCoroutineContext().ensureActive()
                    if (!i.entera) throw corte()
                    val m = motivo(i.texto)
                    throw FalloTienda(if (Regex("(?i)no available space|not enough (free )?space|no space").containsMatchIn(i.texto)) textos.t(R.string.mov_tele_sin_sitio) else textos.t(R.string.mov_rechazada, m.take(120)), FalloTienda.Tipo.OTRO)
                }
            }
        } finally { limpia(archivo, registro) }
    }

    override suspend fun desinstala(id: String) {
        validaId(id)
        val registro = "$TEMP/bazar-" + aleatorio() + ".log"
        viva()
        try {
            sesion(false) { o ->
                val r = orden(o, sigue(AI + "remove", JSONObject().put("id", id).put("subscribe", true), registro, "removed", 60), true, tiempos.quita)
                if (!Regex("\"state\": *\"removed\"").containsMatchIn(r.texto)) {
                    currentCoroutineContext().ensureActive()
                    if (!r.entera) throw corte()
                    throw rechazo(r.texto)
                }
            }
        } finally { limpia(registro) }
    }

    /** Lee un archivo pequeño de la tele (ruta fija escrita por la app, nunca de fuera). null si no existe o está vacío. */
    suspend fun lee(ruta: String): String? = sesion(true) { o ->
        val r = orden(o, "cat ${comilla(ruta)}", false, tiempos.consulta)
        if (!r.entera) throw corte()
        r.texto.take(512).takeIf { it.isNotBlank() }
    }

    override suspend fun abre(id: String) { validaId(id); viva(); llama(AM + "launch", JSONObject().put("id", id), tiempos.consulta, repite = false) }

    // ---------- Piezas
    /** Una orden de nada para saber si la sesión sigue viva (y reabrirla) antes de otra que no se puede repetir. */
    private suspend fun viva() { sesion(true) { o -> orden(o, "true", false, tiempos.raiz) } }

    /** El JSON de Android escapa las barras; luna-send-pub lo entiende, pero así la orden queda como la de install.sh. */
    private fun carga(j: JSONObject) = j.toString().replace("\\/", "/")

    private fun validaId(id: String) = require(ID_APP.matches(id)) { "Identificador no válido" }

    private fun aleatorio() = ByteArray(8).also { azar.nextBytes(it) }.joinToString("") { "%02x".format(it) }

    /** Como INSTALA: la respuesta va a un registro y se lee de él, porque luna-send-pub con -i no suelta su salida sin terminal propio. */
    private fun sigue(uri: String, params: JSONObject, registro: String, fin: String, segundos: Int): String {
        val r = comilla(registro)
        return ": > $r; $LUNA -w ${segundos * 1000} -i ${comilla(uri)} ${comilla(carga(params))} > $r 2>&1 & P=\$!; n=0; " +
            "while [ \$n -lt $segundos ] && ! grep -Eq '\"state\": *\"$fin\"|FAILED|errorText|\"returnValue\": *false' $r; do sleep 1; n=\$((n+1)); done; kill \$P 2>/dev/null; cat $r"
    }

    /** Restos de un intento anterior que murió: solo los nombres que pone esta app. */
    private suspend fun limpiaAntiguos(o: Abierta) { runCatching { orden(o, "rm -f $TEMP/bazar-????????????????.ipk $TEMP/bazar-????????????????.log", false, 10_000) } }

    /** Siempre se llama al acabar, también si se cancela o la conexión se cortó: por eso va fuera de la cancelación. */
    private suspend fun limpia(vararg archivos: String) = withContext(NonCancellable) {
        try { sesion(true) { o -> orden(o, "rm -f " + archivos.joinToString(" ") { comilla(it) }, false, 10_000) } } catch (e: Exception) { /* sin conexión: ya no hay forma de limpiar desde aquí */ }
    }

    private fun json(texto: String): JSONObject? {
        val t = texto.replace("\r", ""); val a = t.indexOf('{'); val b = t.lastIndexOf('}')
        if (a < 0 || b < a) return null
        return try { JSONObject(t.substring(a, b + 1)) } catch (e: JSONException) { null }
    }

    private fun String.limpio(n: Int) = replace(Regex("[\\u0000-\\u001f\\u202a-\\u202e\\u2066-\\u2069]"), "").trim().take(n)
}

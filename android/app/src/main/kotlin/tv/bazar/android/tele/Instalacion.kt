package tv.bazar.android.tele

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.security.SecureRandom

/** Direcciones y puertos. Solo cambian en las pruebas. */
internal data class Ajustes(
    val indice: String = "https://raw.githubusercontent.com/JoseKill09/bazar-tv-webos/main/docs/r.json",
    val soloHttps: Boolean = true,
    val puertoClave: Int = 9991,
    val puertoSsh: Int = 9922,
    val puertoWeb: Int = 8788,
)

internal class Fallido(val fallo: Fallo, val detalle: String = "") : Exception(detalle)

/** Lo mismo que docs/install.sh: clave, descarga, envío e instalación. */
internal class Instalacion(private val carpeta: File, private val red: Red, private val ajustes: Ajustes, private val firmaValida: VerificaFirma, private val incluida: Incluida? = null) {
    fun instala(ip: String, clave: String): Flow<Avance> = channelFlow {
        val abiertas = Abiertas()
        // Al cancelar, corta las conexiones: es lo que despierta a quien esté esperando a la red
        val vigia = launch(start = CoroutineStart.UNDISPATCHED) { try { awaitCancellation() } finally { abiertas.cierra() } }
        try {
            trabaja(ip.trim(), clave.trim(), abiertas)
            send(Avance.Listo)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            currentCoroutineContext().ensureActive() // si se canceló, el error es solo la conexión cortada
            val f = e as? Fallido ?: Fallido(Fallo.ENVIO, e.corto())
            send(Avance.Error(f.fallo, f.detalle.enUnaLinea()))
        } finally { vigia.cancel() }
    }.flowOn(Dispatchers.IO)

    private suspend fun ProducerScope<Avance>.trabaja(ip: String, frase: String, abiertas: Abiertas) {
        send(Avance.Paso(Fase.CLAVE))
        if (!esIp(ip)) throw Fallido(Fallo.SIN_RESPUESTA, "La dirección no es una IP")
        val clave = traduce(Fallo.SIN_RESPUESTA) { red.bajaClave(ip, ajustes.puertoClave, abiertas) }
        if (!esClave(clave)) throw Fallido(Fallo.SIN_RESPUESTA, "El puerto ${ajustes.puertoClave} no ofrece una clave")
        val ssh = Ssh(ip, ajustes.puertoSsh, red, abiertas, clave, frase)
        // La versión de webOS se mira antes de descargar o enviar nada
        val webos = leeWebos(ssh)
        if (webos.compat == Compat.ANTIGUA) throw Fallido(Fallo.TELE_ANTIGUA, webos.sdk)
        if (webos.compat != Compat.PROBADA) send(Avance.Nota(webos)) // BETA (webOS 4) también: se anuncia antes de descargar nada
        // Nombres al azar en cada intento: otra app con acceso a esa carpeta no puede preparar el archivo de antemano
        val nombre = "bazar-" + ByteArray(8).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val enLaTele = "$TEMP/$nombre.ipk"; val registro = "$TEMP/$nombre.log"

        send(Avance.Paso(Fase.DESCARGAR, 0f))
        limpiaRestos()
        val ipk = traduce(Fallo.ENVIO) { carpeta.mkdirs(); File.createTempFile("bazar", ".ipk", carpeta) }
        try {
            // El IPK que pueda llevar la app es el moderno: en otro canal no sirve y se descarga el que toca
            val paquete = webos.paquete ?: CompatWebos.PREDETERMINADO
            val v = incluida?.takeIf { usaIncluida(paquete) }?.copia(ipk) ?: traduce(Fallo.SIN_INTERNET) { Descarga(ajustes.soloHttps, abiertas, firmaValida).run { indice(CompatWebos.indiceDe(ajustes.indice, paquete), paquete.canal).also { ipk(it, ipk, aviso(Fase.DESCARGAR)) } } }
            envia(ssh, ipk, v.sha256, enLaTele)
        } finally { ipk.delete() }

        send(Avance.Paso(Fase.INSTALAR))
        val r = traduce(Fallo.SIN_RESPUESTA) { ssh.orden(ordenInstala(enLaTele, registro), terminal = true, plazo = 130_000) }
        if (!INSTALADA.containsMatchIn(r.texto)) {
            currentCoroutineContext().ensureActive()
            if (!r.entera) throw Fallido(Fallo.SIN_RESPUESTA, "La conexión se cortó mientras se instalaba")
            throw Fallido(Fallo.RECHAZADA, motivo(r.texto))
        }
        // Ya está instalada: si no se abre sola, no es un fallo
        try { ssh.orden(ABRE, terminal = true, plazo = 15_000) } catch (e: CancellationException) { throw e } catch (e: Exception) { currentCoroutineContext().ensureActive() }
    }

    /** Si la tele no contesta o contesta algo raro, ILEGIBLE: nunca impide instalar en una tele que hoy funciona (lo que falle de verdad, fallará después con su propio aviso). */
    private suspend fun leeWebos(ssh: Ssh): VeredictoWebos = CompatWebos.evalua(
        try { CompatWebos.leeSdk(ssh.orden(PIDE_SDK, terminal = true, plazo = 12_000).texto) } catch (e: CancellationException) { throw e } catch (e: Exception) { currentCoroutineContext().ensureActive(); null })

    private suspend fun ProducerScope<Avance>.envia(ssh: Ssh, ipk: File, sha256: String, EN_LA_TELE: String) {
        send(Avance.Paso(Fase.ENVIAR, 0f))
        val total = ipk.length(); val avisa = aviso(Fase.ENVIAR)
        val r = traduce(Fallo.ENVIO) {
            ssh.orden("cat > '$EN_LA_TELE'; sha256sum '$EN_LA_TELE'", terminal = false, plazo = 300_000) { s ->
                ipk.inputStream().use { e ->
                    val b = ByteArray(16 * 1024); var van = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = e.read(b); if (n < 0) break
                        s.write(b, 0, n); van += n; avisa(van.toFloat() / total)
                    }
                }
            }
        }
        if (r.texto.trimStart().startsWith(sha256)) return
        currentCoroutineContext().ensureActive()
        if (r.entera) runCatching { ssh.orden("rm -f '$EN_LA_TELE'", terminal = false, plazo = 10_000) }
        currentCoroutineContext().ensureActive()
        throw Fallido(Fallo.ENVIO, if (r.entera) r.errores.ifBlank { "La huella en la tele no coincide" } else "La conexión se cortó durante el envío")
    }

    /** Avisa como mucho una vez por cada 1 %. */
    private fun ProducerScope<Avance>.aviso(fase: Fase): suspend (Float?) -> Unit {
        var ultimo = 0
        return { p -> val c = p?.let { (it * 100).toInt() } ?: 0; if (c != ultimo) { ultimo = c; send(Avance.Paso(fase, p)) } }
    }

    /** Si la app murió a medias en otra ocasión, su archivo se borra ahora. */
    private fun limpiaRestos() = carpeta.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 3_600_000 }?.forEach { it.delete() }

    private inline fun <T> traduce(fallo: Fallo, haz: () -> T): T = try { haz() } catch (e: Fallido) { throw e } catch (e: CancellationException) { throw e } catch (e: Exception) { throw Fallido(fallo, e.corto()) }
}

/** El IPK que lleva la app (solo los APK de prueba) es el moderno: para otro canal no sirve. */
internal fun usaIncluida(p: Paquete?) = (p ?: CompatWebos.PREDETERMINADO) == Paquete.MODERNO

private fun Exception.corto() = javaClass.simpleName + (message?.let { ": $it" } ?: "")
private fun String.enUnaLinea() = replace(Regex("\\s+"), " ").trim().take(200)

/** Lo útil de lo que contestó la tele: su texto de error o, si no lo hay, el último estado. */
internal fun motivo(salida: String): String =
    Regex("\"(?:errorText|reason)\": *\"([^\"]+)\"").findAll(salida).lastOrNull()?.groupValues?.get(1)
        ?: Regex("\"state\": *\"([^\"]+)\"").findAll(salida).lastOrNull()?.groupValues?.get(1)
        ?: salida.enUnaLinea().takeLast(200).ifEmpty { "La tele no confirmó la instalación" }

internal val INSTALADA = Regex("\"state\": *\"installed\"")
private const val TEMP = "/media/developer/temp"

// La orden de install.sh con nombres de archivo que se le pasan. Vaciar antes el registro evita leer el de un intento anterior que se cortó.
internal fun ordenInstala(enLaTele: String, registro: String) = ": > '$registro'; luna-send-pub -w 90000 -i luna://com.webos.appInstallService/dev/install " +
    "\"{\\\"id\\\":\\\"tv.bazar.app\\\",\\\"ipkUrl\\\":\\\"$enLaTele\\\",\\\"subscribe\\\":true}\" > '$registro' 2>&1 & " +
    "P=\$!; n=0; while [ \$n -lt 90 ] && ! grep -Eq \"\\\"state\\\": *\\\"installed\\\"|FAILED|errorText|\\\"returnValue\\\": *false\" '$registro'; " +
    "do sleep 1; n=\$((n+1)); done; kill \$P 2>/dev/null; cat '$registro'; rm -f '$registro' '$enLaTele'"
private const val PIDE_SDK = "luna-send-pub -n 1 -w 8000 luna://com.webos.service.tv.systemproperty/getSystemInfo \"{\\\"keys\\\":[\\\"sdkVersion\\\"]}\""
private const val ABRE = "luna-send-pub -n 1 luna://com.webos.applicationManager/launch \"{\\\"id\\\":\\\"tv.bazar.app\\\"}\""

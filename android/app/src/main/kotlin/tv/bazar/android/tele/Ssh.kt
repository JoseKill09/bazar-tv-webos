package tv.bazar.android.tele

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.KeyPair
import com.jcraft.jsch.Session
import com.jcraft.jsch.SocketFactory
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation

/** Abre la clave de la tele y ejecuta órdenes con ella. Todo queda en memoria. */
internal class Ssh(private val ip: String, private val puerto: Int, private val red: Red, private val abiertas: Abiertas, clave: ByteArray, frase: String?) {
    /** Huella (sha256 en base64) que debe tener el servidor; si es distinta, no se manda nada. null: no se comprueba. [vista] es la de la última conexión. */
    internal var fijada: String? = null
    internal var vista: String? = null

    /** [entera] es false si la conexión se cortó antes de que la orden acabara. */
    class Respuesta(val texto: String, val errores: String, val entera: Boolean)

    private val jsch = JSch()

    init {
        // La app escribe siempre en mayúsculas; si la tele usara minúsculas, se encuentra aquí sin preguntar
        if (frase == null) jsch.addIdentity("tele", clave, null, null) // clave ya sin frase: la guarda Llaves cifrada
        else {
            val f = variantes(frase).map { it.toByteArray() }.firstOrNull { abreClave(clave, it) } ?: throw Fallido(Fallo.CLAVE_INCORRECTA)
            try { jsch.addIdentity("tele", clave, null, f) } finally { f.fill(0) }
        }
    }

    /** Como en install.sh, una conexión por orden. [terminal] equivale a «ssh -tt»: es del lado de la tele, aquí no hace falta ninguna. */
    suspend fun orden(orden: String, terminal: Boolean, plazo: Long, envia: (suspend (OutputStream) -> Unit)? = null): Respuesta = coroutineScope {
        val s = conecta()
        val reloj = launch { delay(plazo); s.disconnect() }
        try { cuerpo(s, orden, terminal, envia) { } } finally { reloj.cancel(); s.disconnect() }
    }

    /** Una orden por un canal nuevo de una sesión que ya está abierta. El plazo o la cancelación cierran solo el canal. */
    suspend fun ordenEn(s: Session, orden: String, terminal: Boolean, plazo: Long, envia: (suspend (OutputStream) -> Unit)? = null): Respuesta = coroutineScope {
        val canal = AtomicReference<ChannelExec?>()
        val corta = { canal.get()?.disconnect(); Unit }
        // En IO: si quien llama es un hilo único y está bloqueado leyendo, el plazo no podría ejecutarse en él
        val reloj = launch(Dispatchers.IO) { delay(plazo); corta() }
        val vigia = launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) { try { awaitCancellation() } finally { corta() } }
        try { cuerpo(s, orden, terminal, envia) { canal.set(it) } } finally { reloj.cancel(); vigia.cancel(); corta() }
    }

    private suspend fun cuerpo(s: Session, orden: String, terminal: Boolean, envia: (suspend (OutputStream) -> Unit)?, canal: (ChannelExec) -> Unit): Respuesta {
        val c = s.openChannel("exec") as ChannelExec; canal(c)
        val errores = ByteArrayOutputStream()
        c.setCommand(orden); c.setPty(terminal); c.setInputStream(null); c.setErrStream(errores)
        val sale = c.inputStream; val entra = envia?.let { c.outputStream }
        c.connect(ESPERA)
        if (envia != null && entra != null) try { envia(entra); entra.flush() } finally { runCatching { entra.close() } }
        val texto = String(sale.leeHasta(256 * 1024))
        // El código de salida puede llegar justo después del final del texto
        var n = 0; while (c.exitStatus == -1 && s.isConnected && !c.isClosed && n++ < 20) delay(50)
        return Respuesta(texto, String(errores.toByteArray()), c.exitStatus != -1)
    }

    internal fun conecta(): Session {
        val s = jsch.getSession("prisoner", ip, puerto)
        // Las teles solo firman con ssh-rsa (SHA-1), que JSch trae apagado. Va el primero para que no insista antes con rsa-sha2
        s.setConfig("server_host_key", "ssh-rsa,rsa-sha2-512,rsa-sha2-256,ecdsa-sha2-nistp256")
        s.setConfig("PubkeyAcceptedAlgorithms", "ssh-rsa,rsa-sha2-512,rsa-sha2-256")
        // Sin curve25519: en Android JSch no la tiene, y así las pruebas negocian lo mismo que el móvil
        s.setConfig("kex", "ecdh-sha2-nistp256,ecdh-sha2-nistp384,ecdh-sha2-nistp521,diffie-hellman-group-exchange-sha256,diffie-hellman-group16-sha512,diffie-hellman-group14-sha256")
        s.setConfig("PreferredAuthentications", "publickey")
        // Es la tele cuya clave acabamos de abrir, y la huella del IPK se comprueba en los dos lados. No se guarda nada
        s.setConfig("StrictHostKeyChecking", "no")
        s.setServerAliveInterval(10_000); s.serverAliveCountMax = 3
        s.setSocketFactory(object : SocketFactory {
            override fun createSocket(h: String, p: Int) = Socket().also { k ->
                abiertas.anota { k.close() }
                try { red.prepara(k); k.connect(InetSocketAddress(h, p), ESPERA) } catch (e: IOException) { runCatching { k.close() }; throw e }
            }
            override fun getInputStream(k: Socket) = k.getInputStream()
            override fun getOutputStream(k: Socket) = k.getOutputStream()
        })
        try { s.connect(ESPERA) } catch (e: JSchException) {
            val deRed = generateSequence<Throwable>(e) { it.cause }.any { it is IOException }
            throw Fallido(if (deRed) Fallo.SIN_RESPUESTA else Fallo.ENVIO, "SSH: ${e.message}")
        }
        val k = s.hostKey?.key
        vista = k?.let { java.util.Base64.getEncoder().encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(java.util.Base64.getDecoder().decode(it))) }
        if (fijada != null && fijada != vista) { s.disconnect(); throw HuellaDistinta() }
        return s
    }

    companion object {
        private const val ESPERA = 10_000

        /** La misma clave con todas las mezclas de mayúsculas y minúsculas; primero, tal como llega. Con 6 letras son 64. */
        fun variantes(frase: String): Sequence<String> {
            val letras = frase.indices.filter { frase[it] in 'A'..'Z' || frase[it] in 'a'..'z' }.take(6)
            return (0 until (1 shl letras.size)).asSequence().map { m ->
                val c = frase.toCharArray(); letras.forEachIndexed { n, i -> if (m shr n and 1 == 1) c[i] = c[i].code.xor(32).toChar() }; String(c)
            }
        }

        /**
         * Con una frase mala, el descifrado antiguo puede dar basura que parezca una clave.
         * Por eso, además, se firma algo y se comprueba.
         */
        fun abreClave(clave: ByteArray, frase: ByteArray): Boolean {
            val k = try { KeyPair.load(JSch(), clave, null) } catch (e: JSchException) { throw Fallido(Fallo.SIN_RESPUESTA, "La clave de la tele no se entiende") }
            return try {
                val dato = ByteArray(32) { it.toByte() }
                k.decrypt(frase) && k.getSignature(dato).let { f -> f != null && k.verifier.run { update(dato); verify(f) } }
            } catch (e: Exception) { false } catch (e: OutOfMemoryError) { false } // la basura puede anunciar un número de cientos de MB y JSch intenta reservarlo
            finally { k.dispose() }
        }
    }
}

/** El servidor ya no es el que se fijó en la primera conexión. */
internal class HuellaDistinta : Exception("La huella del servidor SSH ha cambiado")

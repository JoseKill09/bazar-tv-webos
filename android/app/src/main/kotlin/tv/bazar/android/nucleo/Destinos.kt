package tv.bazar.android.nucleo

import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketAddress
import java.net.UnknownHostException
import javax.net.SocketFactory

/**
 * Destinos que no son de internet (loopback, red de casa, enlace local, CGNAT, reservadas y sus formas dentro de IPv6): lo que traen los
 * repositorios, los catálogos y los índices (descargas de paquetes, iconos, capturas, changelogs…) no puede hacer que el móvil las pida.
 * Mismo criterio que `privada()` de fuente/servicio/catalogo.js. La tele de casa (SSH, puerta 8787) no pasa por aquí: es el propósito de la app.
 */
internal object Destinos {
    private fun v4(h: String): IntArray? { val m = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$").find(h) ?: return null; val n = m.groupValues.drop(1).map { it.toInt() }; return if (n.all { it < 256 }) n.toIntArray() else null }

    private fun privada4(q: IntArray): Boolean { val a = q[0]; val b = q[1]; val c = q[2]
        return a == 0 || a == 10 || a == 127 || a >= 224 || (a == 100 && b in 64..127) || (a == 169 && b == 254) || (a == 172 && b in 16..31) || (a == 192 && b == 168) ||
            (a == 192 && b == 0 && (c == 0 || c == 2)) || (a == 198 && (b == 18 || b == 19 || (b == 51 && c == 100))) || (a == 203 && b == 0 && c == 113) }

    /** Las 8 palabras de una IPv6 (acepta «::», cola con IPv4 y zona «%»), o null. */
    private fun grupos6(texto: String): IntArray? {
        var h = texto.replace(Regex("%.*$"), "").lowercase(); var cola: IntArray? = null
        Regex("^(.*:)(\\d+\\.\\d+\\.\\d+\\.\\d+)$").find(h)?.let { t -> val q = v4(t.groupValues[2]) ?: return null; cola = intArrayOf(q[0] * 256 + q[1], q[2] * 256 + q[3]); h = t.groupValues[1] + "0:0" }
        val d = h.split("::"); if (d.size > 2) return null
        fun parte(x: String) = if (x.isEmpty()) emptyList() else x.split(':')
        val a = parte(d[0]); val b = if (d.size == 2) parte(d[1]) else emptyList()
        if (if (d.size == 1) a.size != 8 else a.size + b.size > 7) return null
        val todo = a + (if (d.size == 2) List(8 - a.size - b.size) { "0" } else emptyList()) + b
        if (!todo.all { Regex("^[0-9a-f]{1,4}$").matches(it) }) return null
        val g = todo.map { it.toInt(16) }.toIntArray(); cola?.let { g[6] = it[0]; g[7] = it[1] }; return g
    }

    /** true si [host] (ya normalizado, con o sin corchetes) es una IP no pública o ilegible; false si es una IP pública o un nombre (los nombres se validan al conectar). */
    fun privada(host: String): Boolean {
        val h = host.removePrefix("[").removeSuffix("]")
        v4(h)?.let { return privada4(it) }
        if (!h.contains(':')) return false
        val g = grupos6(h) ?: return true
        fun v(i: Int) = intArrayOf(g[i] shr 8, g[i] and 255, g[i + 1] shr 8, g[i + 1] and 255)
        if (g.take(6).all { it == 0 }) return true                                    // ::, ::1 y ::a.b.c.d
        if (g.take(5).all { it == 0 } && g[5] == 0xffff) return privada4(v(6))        // ::ffff:a.b.c.d
        if (g[0] == 0x64 && g[1] == 0xff9b) return if (g.slice(2..5).all { it == 0 }) privada4(v(6)) else true // NAT64
        if (g[0] == 0x2002) return privada4(v(1))                                      // 6to4
        if (g[0] == 0x2001 && (g[1] == 0 || g[1] == 0xdb8)) return true               // Teredo y documentación
        return (g[0] and 0xfe00) == 0xfc00 || (g[0] and 0xffc0) == 0xfe80 || (g[0] and 0xffc0) == 0xfec0 || (g[0] and 0xff00) == 0xff00 || (g[0] == 0x100 && g[1] == 0 && g[2] == 0 && g[3] == 0)
    }

    /** La dirección ya resuelta: es la misma a la que se conecta, así que no hay hueco entre comprobar y conectar. */
    fun publica(a: InetAddress): Boolean = !privada(a.hostAddress.orEmpty()) && !a.isAnyLocalAddress && !a.isLoopbackAddress && !a.isLinkLocalAddress && !a.isSiteLocalAddress && !a.isMulticastAddress

    /** Solo para pruebas: admite 127.0.0.1 tal cual. */
    private fun permitida(a: InetAddress) = publica(a) || (Catalogo.local && a.hostAddress == "127.0.0.1")

    /**
     * Fábrica de sockets que se niega a conectar con una dirección no pública, mire por dónde llegue (nombre resuelto, IP escrita o redirección).
     * Con [abierta] (solo pruebas de descarga) no comprueba nada.
     */
    class Sockets(private val abierta: Boolean = false) : SocketFactory() {
        private fun guarda(e: SocketAddress) { val a = (e as? InetSocketAddress)?.address; if (!abierta && (a == null || !permitida(a))) throw IOException("Esta dirección no está permitida (red privada)") }
        /** Un Socket de verdad (no un envoltorio: el TLS lo necesita así) que solo comprueba la dirección al conectar. */
        private fun vigilado() = object : Socket() {
            override fun connect(e: SocketAddress?, t: Int) { guarda(e!!); super.connect(e, t) }
            override fun connect(e: SocketAddress?) { guarda(e!!); super.connect(e) }
        }
        override fun createSocket(): Socket = vigilado()
        override fun createSocket(host: String, port: Int): Socket = createSocket().also { it.connect(InetSocketAddress(host, port)) }
        override fun createSocket(host: String, port: Int, l: InetAddress, lp: Int): Socket = createSocket().also { it.bind(InetSocketAddress(l, lp)); it.connect(InetSocketAddress(host, port)) }
        override fun createSocket(a: InetAddress, port: Int): Socket = createSocket().also { it.connect(InetSocketAddress(a, port)) }
        override fun createSocket(a: InetAddress, port: Int, l: InetAddress, lp: Int): Socket = createSocket().also { it.bind(InetSocketAddress(l, lp)); it.connect(InetSocketAddress(a, port)) }
    }
}

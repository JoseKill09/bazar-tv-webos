package tv.bazar.android.gestion

// Qué direcciones se aceptan como «la tele de casa». Todo lo que venga de fuera (QR, búsqueda, teclado) pasa por aquí.

const val PUERTO = 8788
private val PUERTOS = PUERTO..8799

// [0-9] y no \d: en Android \d también admite cifras de otros alfabetos
private const val NUMERO = "(0|[1-9][0-9]{0,2})"
private const val IP = "$NUMERO\\.$NUMERO\\.$NUMERO\\.$NUMERO"
private val SOLO_IP = Regex(IP)
private val BASE = Regex("http://($IP):([0-9]{4})")
private val QR = Regex("(http://[0-9.]{7,15}:[0-9]{4})/?#v=([A-Za-z0-9_-]{8,64})") // el mismo formato de código que lee la web
private val A_MANO = Regex("(?:http://)?([0-9.]{7,15})(?::([0-9]{4}))?/?")

/** Solo las redes privadas: 10/8, 172.16/12 y 192.168/16. */
fun ipDeCasa(ip: String): Boolean {
    val n = SOLO_IP.matchEntire(ip)?.groupValues?.drop(1)?.map { it.toInt() } ?: return false
    if (n.any { it > 255 }) return false
    return n[0] == 10 || (n[0] == 172 && n[1] in 16..31) || (n[0] == 192 && n[1] == 168)
}

/** «http://IP:PUERTO», sin nada más detrás. */
fun baseValida(base: String): Boolean {
    val m = BASE.matchEntire(base) ?: return false
    return ipDeCasa(m.groupValues[1]) && m.groupValues.last().toInt() in PUERTOS
}

sealed interface Lectura {
    data class Buena(val base: String, val codigo: String) : Lectura
    /** No es un código de Bazar TV. */
    data object Ajena : Lectura
    /** Tiene la forma de uno, pero lleva fuera de la red de casa o a un puerto que no es el de la tele. */
    data object Fuera : Lectura
}

fun leeQr(texto: String): Lectura {
    val m = QR.matchEntire(texto) ?: return Lectura.Ajena
    val (base, codigo) = m.destructured
    return if (baseValida(base)) Lectura.Buena(base, codigo) else Lectura.Fuera
}

/** Lo que se teclea a mano: la IP y, si acaso, el puerto. Null si no sirve. */
fun baseDeTexto(texto: String): String? {
    val m = A_MANO.matchEntire(texto.trim().replace(',', '.')) ?: return null
    return "http://${m.groupValues[1]}:${m.groupValues[2].ifEmpty { PUERTO.toString() }}".takeIf(::baseValida)
}

fun ipDe(base: String) = base.removePrefix("http://").removeSuffix(":$PUERTO")

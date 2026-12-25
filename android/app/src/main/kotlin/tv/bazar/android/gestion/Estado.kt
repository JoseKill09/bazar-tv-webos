package tv.bazar.android.gestion

import androidx.compose.runtime.saveable.Saver

sealed interface Pantalla {
    data object Conectar : Pantalla
    data object Lector : Pantalla
    /** [anterior]: la dirección que ya no contesta, si se busca por eso. */
    data class Buscando(val anterior: String? = null) : Pantalla
    /** [cambiada]: la tele guardada ya no está en su dirección, así que tocará emparejar de nuevo. */
    data class Elegir(val bases: List<String>, val cambiada: Boolean = false) : Pantalla
    data object Ninguna : Pantalla
    data object AMano : Pantalla
    /** Pedir las seis cifras de la tele en [base]. */
    data class Pin(val base: String) : Pantalla
    /** Emparejando. Lleva el código del QR o el PIN, que son secretos: no se escriben en ningún registro ni se guardan. */
    class Vinculando(val base: String, val codigo: String? = null, val pin: String? = null) : Pantalla { override fun toString() = "Vinculando($base)" }
    /** La tele no ha aceptado el emparejamiento. [mensaje] ya viene en el idioma del móvil. */
    data class Fallo(val base: String, val mensaje: String, val conPin: Boolean) : Pantalla
}

fun trasBuscar(halladas: List<String>, anterior: String?): Pantalla {
    val bases = halladas.filter(::baseValida).distinct()
    return when {
        bases.isEmpty() -> Pantalla.Ninguna
        anterior != null && anterior in bases -> Pantalla.Pin(anterior)
        anterior != null -> Pantalla.Elegir(bases, cambiada = true)
        bases.size == 1 -> Pantalla.Pin(bases[0])
        else -> Pantalla.Elegir(bases)
    }
}

/** Sobrevive a que el sistema cierre la app. Ni el código del QR ni el PIN se guardan: se pide de nuevo. */
fun aTexto(p: Pantalla): String = when (p) {
    Pantalla.Conectar, Pantalla.Lector, is Pantalla.Vinculando, is Pantalla.Fallo -> "conectar"
    is Pantalla.Buscando -> "buscando ${p.anterior.orEmpty()}"
    is Pantalla.Elegir -> "elegir ${p.cambiada} ${p.bases.joinToString(" ")}"
    Pantalla.Ninguna -> "ninguna"
    Pantalla.AMano -> "amano"
    is Pantalla.Pin -> "pin ${p.base}"
}

fun deTexto(t: String): Pantalla {
    val x = t.split(' ').filter { it.isNotEmpty() }
    val bases = x.filter(::baseValida)
    return when (x.firstOrNull()) {
        "buscando" -> Pantalla.Buscando(bases.firstOrNull())
        "elegir" -> if (bases.isEmpty()) Pantalla.Conectar else Pantalla.Elegir(bases, x.getOrNull(1) == "true")
        "ninguna" -> Pantalla.Ninguna
        "amano" -> Pantalla.AMano
        "pin" -> bases.firstOrNull()?.let { Pantalla.Pin(it) } ?: Pantalla.Conectar
        else -> Pantalla.Conectar
    }
}

val GuardaPantalla = Saver<Pantalla, String>(save = { aTexto(it) }, restore = { deTexto(it) })

/** El PIN son seis cifras; se aceptan solo las de 0 a 9 (en Android un dígito puede ser de otro alfabeto). */
const val LARGO_PIN = 6
fun limpiaPin(texto: String) = texto.filter { it in '0'..'9' }.take(LARGO_PIN)

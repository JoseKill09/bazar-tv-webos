package tv.bazar.android.fondo

import android.content.Context
import android.util.Base64
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class Resultado { NINGUNO, BIEN, TEMPORAL, RECHAZADA, SIN_CODIGO }

/** Lo que se ve en pantalla. Sin el código. Tiempos en ms; 0 = nunca. */
@Immutable data class EstadoFondo(
    val sesion: Boolean = false, val novedades: Boolean = false, val borradas: Boolean = false,
    val hayCodigo: Boolean = false, val resultado: Resultado = Resultado.NINGUNO, val horas: Int? = null, val horasEn: Long = 0,
    val ultimaSesion: Long = 0, val ultimaNovedades: Long = 0, val ultimaBorradas: Long = 0, val invitar: Boolean = true,
) {
    fun on(f: Funcion) = when (f) { Funcion.SESION -> sesion; Funcion.NOVEDADES -> novedades; Funcion.BORRADAS -> borradas }
    /** Horas que quedan ahora, descontando lo pasado desde que se supo. */
    fun quedan(ahora: Long): Int? = horas?.let { (it - ((ahora - horasEn) / 3_600_000L).toInt()).coerceAtLeast(0) }
}

/** Todo lo que se guarda, en un archivo privado que no entra en copias de seguridad. El código va cifrado con [cofre]. */
class Ajustes(contexto: Context, private val cofre: Cofre) {
    private val p = contexto.getSharedPreferences("fondo", Context.MODE_PRIVATE)
    private val _estado = MutableStateFlow(lee())
    val estado: StateFlow<EstadoFondo> get() = _estado

    private fun lee() = EstadoFondo(
        p.getBoolean("sesion", false), p.getBoolean("novedades", false), p.getBoolean("borradas", false), p.contains("codigo"),
        runCatching { Resultado.valueOf(p.getString("resultado", "") ?: "") }.getOrDefault(Resultado.NINGUNO), if (p.contains("horas")) p.getInt("horas", 0) else null, p.getLong("horasEn", 0),
        p.getLong("ultimaSesion", 0), p.getLong("ultimaNovedades", 0), p.getLong("ultimaBorradas", 0), !p.getBoolean("invitacionCerrada", false),
    )
    private fun edita(b: android.content.SharedPreferences.Editor.() -> Unit) { p.edit().apply(b).commit(); _estado.value = lee() }

    fun activa(f: Funcion, on: Boolean) = edita { putBoolean(f.name.lowercase(), on); if (on) putBoolean("invitacionCerrada", true) }
    fun cierraInvitacion() = edita { putBoolean("invitacionCerrada", true) }

    fun codigo(): Codigo? = p.getString("codigo", null)?.let { s ->
        runCatching { Codigo.de(String(cofre.descifra(Base64.decode(s, Base64.NO_WRAP)), Charsets.UTF_8)) }.getOrNull()
    } ?: run { if (p.contains("codigo")) edita { remove("codigo") }; null }
    fun guardaCodigo(c: Codigo) = edita { putString("codigo", Base64.encodeToString(cofre.cifra(c.texto().toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)); putBoolean("rechazada", false) }
    fun rechazada() = p.getBoolean("rechazada", false)

    fun anotaSesion(r: Resultado, ahora: Long, horas: Int? = null) = edita {
        putString("resultado", r.name); putLong("ultimaSesion", ahora)
        if (horas != null) { putInt("horas", horas); putLong("horasEn", ahora) } else if (r == Resultado.BIEN) { remove("horas"); remove("horasEn") }   // renovada pero sin cuenta: no queda una cifra vieja
        putBoolean("rechazada", r == Resultado.RECHAZADA)
        if (r == Resultado.BIEN) remove("primerFallo") else if (r == Resultado.TEMPORAL && !p.contains("primerFallo")) putLong("primerFallo", ahora)
    }
    fun primerFallo() = p.getLong("primerFallo", 0)

    /** Cada aviso se repite solo si cambia su [clave]; vaciarla permite avisar de nuevo. */
    fun avisado(tipo: String): String? = p.getString("av_$tipo", null)
    fun avisa(tipo: String, clave: String?) = edita { if (clave == null) remove("av_$tipo") else putString("av_$tipo", clave) }

    fun anotaNovedades(ahora: Long) = edita { putLong("ultimaNovedades", ahora) }
    fun anotaBorradas(ahora: Long) = edita { putLong("ultimaBorradas", ahora) }
    /** Lo ya avisado, como id@versión. */
    fun yaAvisadas(): Set<String> = p.getStringSet("avisadasAct", emptySet()) ?: emptySet()
    fun guardaAvisadas(s: Set<String>) = edita { putStringSet("avisadasAct", s) }

    /** Las ids de la copia por tele, y la sospecha en curso (desde cuándo y de qué tipo). */
    fun copia(ip: String): Set<String> = if (p.getString("copiaIp", null) == ip) p.getStringSet("copia", emptySet()) ?: emptySet() else emptySet()
    fun guardaCopia(ip: String, ids: Set<String>) = edita { putString("copiaIp", ip); putStringSet("copia", ids) }
    fun sospecha(): Pair<String, Long>? = p.getString("sospecha", null)?.let { it to p.getLong("sospechaEn", 0) }
    fun anotaSospecha(tipo: String?, ahora: Long) = edita { if (tipo == null) { remove("sospecha"); remove("sospechaEn") } else { putString("sospecha", tipo); putLong("sospechaEn", ahora) } }

    /** Al olvidar la tele: todo fuera, incluido el código. */
    fun borraTodo() = edita { clear() }
}

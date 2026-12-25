package tv.bazar.android.nucleo

import android.content.res.Resources
import tv.bazar.android.R

/** Un fallo del núcleo. [message] ya viene en el idioma del móvil; [tipo] permite a otro traducirlo o decidir qué hacer. */
class FalloNucleo(val tipo: Tipo, mensaje: String, val detalle: String = "") : Exception(mensaje) {
    enum class Tipo { SIN_CONEXION, HTTP, REDIRECCION_INSEGURA, REDIRECCIONES, DEMASIADO_GRANDE, TIEMPO, SIN_FORMATO, JSON_ROTO, NINGUNA_APP, ENLACE_NO_SEGURO, SIN_IPK, NO_LEIDO, DESCARGA_CORTADA, SIN_ESPACIO }
}

/** Los textos que salen del núcleo hacia la persona. [TextosRes] los saca de los recursos `nuc_`. */
interface Textos {
    /** [detalle]: el código HTTP en HTTP; el motivo en NO_LEIDO. */
    fun fallo(tipo: FalloNucleo.Tipo, detalle: String = ""): String
    fun avisoRescate(entradas: Int): String
    fun preliminar(): String
    /** [aviso] seguido de «se muestra la copia de hace…». */
    fun conCopia(aviso: String, edadMs: Long): String
    fun limiteGithub(): String
    fun noConsulta(): String
    fun sinNotas(): String
    fun sinNovedades(): String
}

class TextosRes(private val r: Resources) : Textos {
    override fun fallo(tipo: FalloNucleo.Tipo, detalle: String): String = when (tipo) {
        FalloNucleo.Tipo.SIN_CONEXION -> r.getString(R.string.nuc_sin_conexion)
        FalloNucleo.Tipo.HTTP -> r.getString(R.string.nuc_http, detalle)
        FalloNucleo.Tipo.REDIRECCION_INSEGURA -> r.getString(R.string.nuc_redireccion_insegura)
        FalloNucleo.Tipo.REDIRECCIONES -> r.getString(R.string.nuc_redirecciones)
        FalloNucleo.Tipo.DEMASIADO_GRANDE -> r.getString(R.string.nuc_demasiado_grande)
        FalloNucleo.Tipo.TIEMPO -> r.getString(R.string.nuc_tiempo)
        FalloNucleo.Tipo.SIN_FORMATO -> r.getString(R.string.nuc_sin_formato)
        FalloNucleo.Tipo.JSON_ROTO -> r.getString(R.string.nuc_json_roto)
        FalloNucleo.Tipo.NINGUNA_APP -> r.getString(R.string.nuc_ninguna_app)
        FalloNucleo.Tipo.ENLACE_NO_SEGURO -> r.getString(R.string.nuc_enlace_no_seguro)
        FalloNucleo.Tipo.SIN_IPK -> r.getString(R.string.nuc_sin_ipk)
        FalloNucleo.Tipo.NO_LEIDO -> r.getString(R.string.nuc_no_leido, detalle)
        FalloNucleo.Tipo.DESCARGA_CORTADA -> r.getString(R.string.nuc_descarga_cortada)
        FalloNucleo.Tipo.SIN_ESPACIO -> r.getString(R.string.nuc_sin_espacio)
    }
    override fun avisoRescate(entradas: Int) = r.getQuantityString(R.plurals.nuc_rescate, entradas, entradas)
    override fun preliminar() = r.getString(R.string.nuc_preliminar)
    override fun conCopia(aviso: String, edadMs: Long): String {
        val h = Math.round(edadMs / 3600e3).toInt()
        val hace = if (h < 1) r.getString(R.string.nuc_hace_menos_hora) else if (h < 48) r.getString(R.string.nuc_hace_horas, h) else Math.round(h / 24.0).toInt().let { r.getQuantityString(R.plurals.nuc_hace_dias, it, it) }
        return r.getString(R.string.nuc_con_copia, aviso, hace)
    }
    override fun limiteGithub() = r.getString(R.string.nuc_limite_github)
    override fun noConsulta() = r.getString(R.string.nuc_no_consulta)
    override fun sinNotas() = r.getString(R.string.nuc_sin_notas)
    override fun sinNovedades() = r.getString(R.string.nuc_sin_novedades)
}

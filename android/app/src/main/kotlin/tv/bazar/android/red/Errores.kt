package tv.bazar.android.red

import tv.bazar.android.R
import tv.bazar.android.tienda.FalloTienda
import tv.bazar.android.tienda.FalloTienda.Tipo

/** Pasa lo que dice el servicio de la tele (en español, o en inglés si viene de más abajo) al idioma del móvil. */
internal class Mensajes(private val t: Textos) {
    private class Regla(val prefijo: String, val id: Int, val tipo: Tipo = Tipo.OTRO)

    // Los textos exactos de service.js, movil.js y emparejar.js; se busca por el principio
    private val reglas = listOf(
        Regla("Ya hay una tarea en marcha", R.string.red_ya_en_marcha), Regla("Bazar TV se está actualizando", R.string.red_tienda_actualizando),
        Regla("Esa versión ya no está", R.string.red_ya_no_esta), Regla("Bazar TV solo se actualiza", R.string.red_solo_propia), Regla("Esta tele tiene webOS", R.string.red_tele_antigua), Regla("Ya tienes esta versión", R.string.red_ya_tienes),
        Regla("Esta versión viene de otro", R.string.red_origen, Tipo.ORIGEN), Regla("Esta app necesita root", R.string.red_root), Regla("Esta app pide root", R.string.red_root), Regla("No es compatible", R.string.red_incompatible),
        Regla("Falta confirmar", R.string.red_huella, Tipo.SIN_HUELLA), Regla("No queda espacio suficiente", R.string.red_sin_sitio),
        Regla("No hay espacio en la tele", R.string.red_sin_sitio_instalar), Regla("App no encontrada", R.string.red_no_encontrada),
        Regla("El código ha caducado", R.string.red_pin_caducado), Regla("Demasiados intentos", R.string.red_pin_agotado), Regla("Activa primero la conexión", R.string.red_movil_apagado),
        Regla("Dirección no permitida", R.string.red_direccion_tele), Regla("Origen no permitido", R.string.red_direccion_tele), Regla("Petición", R.string.red_peticion),
        Regla("Ya se está enviando otro archivo", R.string.red_ya_subiendo), Regla("El archivo está vacío", R.string.red_archivo_vacio), Regla("El archivo es demasiado grande", R.string.red_archivo_grande),
        Regla("No queda espacio temporal", R.string.red_sin_sitio_temporal), Regla("El archivo no ha llegado", R.string.red_archivo_incompleto), Regla("El archivo no es un IPK", R.string.red_ipk_invalido),
        Regla("La dirección tiene que empezar", R.string.red_https), Regla("Ahí no hay ningún archivo", R.string.red_sin_ipk), Regla("Esa app no está instalada", R.string.red_no_instalada),
        Regla("Aún se están leyendo", R.string.red_leyendo), Regla("Repositorio desconocido", R.string.red_repo_desconocido), Regla("Solo se pueden quitar", R.string.red_repo_no_quitar),
        Regla("Ese repositorio ya está", R.string.red_repo_ya), Regla("Demasiados repositorios", R.string.red_repos_demasiados), Regla("No se conserva ninguna", R.string.red_sin_anterior),
        Regla("Demasiadas apps", R.string.red_marcas_demasiadas), Regla("La propia tienda", R.string.red_no_a_si_misma), Regla("Bazar TV no puede quitarse", R.string.red_no_a_si_misma),
        Regla("La descarga tardó demasiado", R.string.red_descarga_tarda), Regla("Acción desconocida", R.string.red_accion_desconocida), Regla("Categoría desconocida", R.string.red_categoria_desconocida),
        Regla("No existe", R.string.red_actualiza),
    )
    private val intentos = Regex("^Código incorrecto\\. Intentos restantes: ([0-9]{1,2})")
    private val ingles = Regex("\\b(the|is|are|not|cannot|can't|failed|invalid|unable|could|couldn't|please|was|denied|timed out|refused|unknown|already|missing|exceeded)\\b", RegexOption.IGNORE_CASE)
    private val conAcento = Regex("[áéíóúñ¿¡]", RegexOption.IGNORE_CASE)

    fun general() = t.cadena(R.string.red_general)

    /** El texto que da el servicio (de la petición o de una tarea) en el idioma del móvil. */
    fun traduce(texto: String): String {
        val x = limpia(texto)
        if (x.isEmpty()) return general()
        intentos.find(x)?.let { return t.cadena(R.string.red_pin_mal, it.groupValues[1].toInt()) }
        if (x.startsWith("Código incorrecto")) return t.cadena(R.string.red_pin_mal_sin_cuenta)
        if (x.startsWith("No se pudo leer: ")) return t.cadena(R.string.red_no_se_pudo_leer, x.removePrefix("No se pudo leer: ").take(120))
        if (x.startsWith("Error interno")) return general()
        reglas.firstOrNull { x.startsWith(it.prefijo) }?.let { return t.cadena(it.id) }
        return if (!conAcento.containsMatchIn(x) && ingles.containsMatchIn(x)) general() else x
    }

    /** Lo que ya no se muestra tal cual: sin saltos ni cosas de control, y corto. */
    private fun limpia(texto: String) = texto.filter { !it.isISOControl() || it == ' ' }.trim().take(200)

    fun fallo(http: Int, texto: String?, codigo: String?, ruta: String): FalloTienda {
        val tipoRoot = http == 409 && codigo == "root"
        val tipoOrigen = http == 409 && codigo == "origen"
        val tipoHuella = http == 409 && (codigo == "huella" || (codigo == null && (ruta.startsWith("instalar") || ruta.startsWith("volver"))))
        return when {
            http == 401 -> FalloTienda(t.cadena(R.string.red_desemparejada), Tipo.DESEMPAREJADA)
            tipoOrigen -> FalloTienda(t.cadena(R.string.red_origen), Tipo.ORIGEN)
            tipoRoot -> FalloTienda(t.cadena(R.string.red_root), Tipo.ROOT)
            tipoHuella -> FalloTienda(t.cadena(R.string.red_huella), Tipo.SIN_HUELLA)
            http == 404 && (texto.isNullOrBlank() || texto.startsWith("No existe")) -> FalloTienda(t.cadena(R.string.red_actualiza))
            http == 413 && texto.isNullOrBlank() -> FalloTienda(t.cadena(R.string.red_archivo_grande))
            texto.isNullOrBlank() -> FalloTienda(general())
            else -> FalloTienda(traduce(texto))
        }
    }

    fun noEsTuTele() = FalloTienda(t.cadena(R.string.red_no_es_tu_tele), Tipo.SIN_CONEXION)
    fun sinConexion() = FalloTienda(t.cadena(R.string.red_sin_conexion), Tipo.SIN_CONEXION)
    fun ilegible() = FalloTienda(t.cadena(R.string.red_ilegible))
    fun muyGrande() = FalloTienda(t.cadena(R.string.red_muy_grande))
    fun redireccion() = FalloTienda(t.cadena(R.string.red_redireccion))
    fun direccion() = FalloTienda(t.cadena(R.string.red_direccion))
    fun t(id: Int, vararg a: Any) = t.cadena(id, *a)
}

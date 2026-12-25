package tv.bazar.android.red

import org.json.JSONArray
import org.json.JSONObject
import tv.bazar.android.tienda.App
import tv.bazar.android.tienda.ArchivoIpk
import tv.bazar.android.tienda.Categoria
import tv.bazar.android.tienda.DeCopia
import tv.bazar.android.tienda.Espacio
import tv.bazar.android.tienda.Fase
import tv.bazar.android.tienda.Ficha
import tv.bazar.android.tienda.Motivo
import tv.bazar.android.tienda.Nivel
import tv.bazar.android.tienda.NoCabe
import tv.bazar.android.tienda.Novedad
import tv.bazar.android.tienda.Novedades
import tv.bazar.android.tienda.Origen
import tv.bazar.android.tienda.Repo
import tv.bazar.android.tienda.Suelta
import tv.bazar.android.tienda.Tarea

// Lo que cuenta la tele, pasado a los tipos de la tienda. Todo es texto ajeno: nunca falla por un campo que falte o venga raro.

private fun JSONObject.cad(k: String, max: Int = 4000) = if (isNull(k)) "" else optString(k).take(max)
private fun JSONObject.num(k: String): Long = if (isNull(k)) 0 else (opt(k) as? Number)?.toLong() ?: 0
private fun JSONObject.si(k: String, v: Boolean = false) = if (isNull(k)) v else opt(k) as? Boolean ?: v
private fun JSONObject.obj(k: String): JSONObject? = if (isNull(k)) null else optJSONObject(k)
private fun JSONArray?.objetos(tope: Int = 5000): List<JSONObject> = if (this == null) emptyList() else (0 until minOf(length(), tope)).mapNotNull { optJSONObject(it) }
private fun JSONArray?.textos(tope: Int = 200): List<String> = if (this == null) emptyList() else (0 until minOf(length(), tope)).mapNotNull { (opt(it) as? String)?.takeIf(String::isNotEmpty) }

fun categoriaDe(c: String) = Categoria.entries.firstOrNull { it.clave == c } ?: Categoria.OTRAS
fun nivelDe(c: String) = Nivel.entries.firstOrNull { it.clave == c }

internal fun leeApp(o: JSONObject) = App(
    id = o.cad("id", 200), titulo = o.cad("titulo", 200).ifEmpty { o.cad("id", 200) }, resumen = o.cad("resumen", 600), icono = o.cad("icono", 600_000),
    cat = categoriaDe(o.cad("cat")), repo = o.cad("repo", 200), nivel = nivelDe(o.cad("nivel")), version = o.cad("version", 60), instalada = o.cad("instalada", 60),
    actualiza = o.si("actualiza"), descargas = o.num("descargas").toInt().coerceAtLeast(0), tam = o.num("tam").coerceAtLeast(0), ocupa = o.num("ocupa").coerceAtLeast(0),
    root = o.si("root"), compatible = o.si("compatible", true), sinHuella = o.si("sinHuella"), oculta = o.si("oculta"), fijada = o.si("fijada"), nueva = o.si("nueva"), cambiaOrigen = o.si("cambiaOrigen"), origenAnterior = o.cad("origenAnterior", 200),
    // De la Bazar TV nueva (datos del robot); la antigua no los manda y se quedan en «no se sabe»
    autor = o.cad("autor", 200), estrellas = o.num("estrellas").coerceIn(0, Int.MAX_VALUE.toLong()).toInt(), actividad = o.num("actividad").coerceAtLeast(0), archivada = o.si("archivada"),
    matriz = o.cad("matriz", 200), matrizUrl = o.cad("matrizUrl", 600).takeIf { it.startsWith("https://") }.orEmpty(), forks = o.optJSONArray("forks").textos(100).map { it.take(200) },
)

internal fun appsDe(c: JSONObject) = c.optJSONArray("apps").objetos().filter { it.cad("id").isNotEmpty() }.map(::leeApp) to
    c.optJSONArray("sueltas").objetos().filter { it.cad("id").isNotEmpty() }.map { Suelta(it.cad("id", 200), it.cad("titulo", 200).ifEmpty { it.cad("id", 200) }, it.cad("version", 60), it.num("ocupa").coerceAtLeast(0)) }

internal fun faseDe(estado: String, fin: Boolean) = when (estado) {
    "espera" -> Fase.ESPERA; "descargando" -> Fase.DESCARGANDO; "comprobando" -> Fase.COMPROBANDO; "instalando" -> Fase.INSTALANDO; "quitando" -> Fase.QUITANDO
    "hecho" -> Fase.HECHA; "error" -> Fase.ERROR; "cancelada" -> Fase.CANCELADA
    else -> if (fin) Fase.ERROR else Fase.INSTALANDO
}

internal fun leeTarea(o: JSONObject, m: Mensajes): Tarea {
    val fin = o.si("fin"); val fase = faseDe(o.cad("estado"), fin)
    val error = if (fase == Fase.ERROR) m.traduce(o.cad("error")).ifEmpty { m.general() } else ""
    return Tarea(o.num("n").toInt(), o.cad("id", 200), o.cad("titulo", 200).ifEmpty { o.cad("id", 200) }, fase, o.num("pct").toInt().coerceIn(0, 100), o.cad("tipo") == "quitar" || fase == Fase.QUITANDO, error)
}

internal fun copiaDe(c: JSONObject) = c.optJSONArray("faltan").objetos().filter { it.cad("id").isNotEmpty() }.map {
    val titulo = it.cad("titulo", 200).ifEmpty { it.cad("id", 200) }
    val motivo = when (it.cad("estado")) {
        "sincatalogo" -> Motivo.SIN_CATALOGO; "incompatible" -> Motivo.INCOMPATIBLE; "sinhuella" -> Motivo.SIN_HUELLA; "origen" -> Motivo.ORIGEN
        "root" -> Motivo.ROOT // la tele antigua lo daba como estado; la nueva, como aviso aparte
        else -> if (it.si("root")) Motivo.ROOT else null
    }
    DeCopia(it.cad("id", 200), titulo, motivo)
}

internal fun reposDe(c: JSONObject) = c.optJSONArray("repos").objetos(200).filter { it.cad("url").isNotEmpty() }.map {
    val e = it.obj("estado")
    Repo(it.cad("nombre", 200).ifEmpty { it.cad("url", 200) }, it.cad("url", 600), nivelDe(it.cad("nivel")), it.si("activo", true), it.si("serie"), e?.num("n")?.toInt()?.coerceAtLeast(0) ?: 0,
        if (e == null || e.isNull("ok")) null else e.si("ok"), e?.cad("error", 300).orEmpty())
}

internal fun leeFicha(o: JSONObject): Ficha {
    val origenes = o.optJSONArray("origenes").objetos(60).map {
        Origen(it.cad("clave", 400), it.cad("repoNombre", 200), it.cad("version", 60), it.num("tam").coerceAtLeast(0), it.si("root"), it.si("compatible", true), it.si("verificable"), nivelDe(it.cad("nivel")), it.cad("fuente", 600), it.cad("deFork", 200))
    }
    val n = o.obj("noCabe")
    return Ficha(leeApp(o), o.cad("larga", 20_000), o.optJSONArray("capturas").textos(12), origenes, o.cad("elegido", 400), o.obj("anterior")?.cad("version", 60).orEmpty(),
        n?.let { NoCabe(it.cad("clave", 400), it.num("ocupa"), it.num("descarga"), it.num("libre")) }, o.num("descargasVersion").coerceIn(0, Int.MAX_VALUE.toLong()).toInt())
}

internal fun leeNovedades(o: JSONObject) = Novedades(
    o.optJSONArray("versiones").objetos(60).map { Novedad(it.cad("version", 60), it.num("fecha").coerceAtLeast(0), it.cad("texto", 8000), it.si("nueva")) }, o.cad("aviso", 400),
)

internal fun leeOpciones(o: JSONObject) = o.optJSONArray("opciones").objetos(60).filter { it.cad("url").isNotEmpty() }.map { ArchivoIpk(it.cad("nombre", 200), it.cad("url", 1000), it.num("tam").coerceAtLeast(0)) }

internal fun leeEspacio(o: JSONObject?) = o?.let { Espacio(it.num("libre").coerceAtLeast(0), it.num("total").coerceAtLeast(0)) }

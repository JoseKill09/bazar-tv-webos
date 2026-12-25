package tv.bazar.android.movil

import org.json.JSONArray
import org.json.JSONObject
import tv.bazar.android.nucleo.AppCat
import tv.bazar.android.nucleo.LecturaRepo
import tv.bazar.android.nucleo.OrigenCat
import tv.bazar.android.tele.ID_APP
import tv.bazar.android.tienda.Categoria
import tv.bazar.android.tienda.Nivel

/** La caché de repositorios en disco. Lo leído se revisa ficha a ficha: una dañada se descarta, no tumba el resto. */
internal object CatalogoDisco {
    fun categoria(c: String) = Categoria.entries.firstOrNull { it.clave == c } ?: Categoria.OTRAS
    fun nivel(c: String) = Nivel.entries.firstOrNull { it.clave == c } ?: Nivel.COMUNIDAD

    fun a(l: LecturaRepo) = JSONObject().put("aviso", l.aviso).put("apps", JSONArray(l.apps.map { a(it) }))
    private fun a(x: AppCat) = JSONObject().put("id", x.id).put("titulo", x.titulo).put("resumen", x.resumen).put("icono", x.icono).put("cat", x.cat.clave)
        .put("capturas", JSONArray(x.capturas)).put("descargas", x.descargas).put("larga", x.larga).put("larga2", x.larga2).put("origenes", JSONArray(x.origenes.map { a(it) }))
    private fun a(o: OrigenCat) = JSONObject().put("clave", o.clave).put("repo", o.repo).put("repoNombre", o.repoNombre).put("nivel", o.nivel.clave).put("version", o.version).put("ipk", o.ipk)
        .put("sha", o.sha).put("tam", o.tam).put("webos", o.webos).put("soc", o.soc).put("cambios", o.cambios).put("fuente", o.fuente)
        .also { j -> o.root?.let { j.put("root", it) }; o.compatible?.let { j.put("compatible", it) } }

    fun lectura(j: JSONObject) = LecturaRepo(j.objetos("apps").mapNotNull { app(it) }, j.texto("aviso"))

    private fun app(j: JSONObject): AppCat? {
        val id = j.texto("id"); if (!ID_APP.matches(id)) return null
        val o = j.objetos("origenes").mapNotNull { origen(it) }.ifEmpty { return null }
        return AppCat(id, j.texto("titulo", id), j.texto("resumen"), j.texto("icono"), categoria(j.texto("cat")), j.lista("capturas"), j.entero("descargas").toInt(), j.texto("larga"), j.texto("larga2"), o)
    }

    private fun origen(j: JSONObject): OrigenCat? {
        val clave = j.texto("clave"); if (clave.isEmpty()) return null
        return OrigenCat(clave, j.texto("repo"), j.texto("repoNombre"), nivel(j.texto("nivel")), j.texto("version"), j.texto("ipk"), j.texto("sha"), j.entero("tam"),
            j.opt("root") as? Boolean, j.opt("compatible") as? Boolean, j.texto("webos"), j.texto("soc"), j.texto("cambios"), j.texto("fuente"))
    }
}

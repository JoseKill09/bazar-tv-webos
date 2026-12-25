package tv.bazar.android.nucleo

/** Lo que el robot diario publica de una app (datos.json). Lo que falta o no vale queda en 0, vacío o false = no se sabe. */
internal class DatosApp(val d: Long, val d30: Long, val dv: Map<String, Long>, val e: Long, val u: Long, val arch: Boolean, val proy: String, val matriz: String, val matrizUrl: String, val forks: List<String>)

/**
 * datos.json de la rama «index»: gemela de `validaDatos` de catalogo.js. Es texto ajeno: se valida todo y lo que no cuadra se ignora;
 * un archivo que se pasa de tope (20.000 entradas) se rechaza entero. [forks] va en minúsculas.
 */
internal class DatosRobot(val apps: Map<String, DatosApp>, val forks: Map<String, String>, val rotos: Set<String>, val fecha: Long) {
    companion object {
        const val MAX = 20_000
        private val PROY = Regex("[A-Za-z0-9_.-]{1,100}/[A-Za-z0-9_.-]{1,100}")
        private val FECHA = Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}.*", RegexOption.DOT_MATCHES_ALL)
        private fun entero(v: Any?): Long? = if (v is Double && !v.isNaN() && !v.isInfinite() && v >= 0 && v < 1e15) Math.floor(v).toLong() else null
        private fun https(v: Any?) = Catalogo.enlace(v).takeIf { it.startsWith("https:") }.orEmpty()

        fun valida(texto: String): DatosRobot? {
            val d = try { Json.lee(texto) } catch (e: JsonMalo) { return null } as? Map<*, *> ?: return null
            if (d["v"] != 1.0) return null
            val ap = d["apps"] as? Map<*, *> ?: return null
            if (ap.size > MAX) return null
            val apps = LinkedHashMap<String, DatosApp>()
            for ((id, x) in ap) {
                if (id !is String || !Catalogo.ID.matches(id) || x !is Map<*, *>) continue
                val dd = entero(x["d"]) ?: 0; val d30 = entero(x["d30"]) ?: 0; val e = entero(x["e"]) ?: 0
                val dv = LinkedHashMap<String, Long>()
                (x["dv"] as? Map<*, *>)?.let { m -> for ((k, v) in m.entries.take(200)) { val n = entero(v) ?: 0; if (k is String && k.length <= 30 && n > 0) dv[k] = n } }
                val u = (x["u"] as? String)?.takeIf { FECHA.matches(it) }?.let { Js.fecha(it) }?.takeIf { it > 0 } ?: 0
                val proy = (x["proy"] as? String)?.takeIf { PROY.matches(it) }.orEmpty()
                val matriz = (x["matriz"] as? String)?.takeIf { Catalogo.ID.matches(it) && it != id }.orEmpty()
                val forks = ((x["forks"] as? List<*>)?.filterIsInstance<String>()?.filter { Catalogo.ID.matches(it) }?.take(200) ?: emptyList()).filter { it != id }
                apps[id] = DatosApp(dd, d30, dv, e, u, x["arch"] == true, proy, matriz, https(x["matrizUrl"]), forks)
            }
            val forks = LinkedHashMap<String, String>()
            (d["forks"] as? Map<*, *>)?.let { m -> if (m.size > MAX) return null; for ((k, v) in m) if (k is String && PROY.matches(k) && v is String && PROY.matches(v)) forks[k.lowercase()] = v }
            val rotos = LinkedHashSet<String>()
            (d["rotos"] as? List<*>)?.let { l -> if (l.size > MAX) return null; for (u in l) { val e = https(u); if (e.isNotEmpty()) rotos.add(e) } }
            return DatosRobot(apps, forks, rotos, (d["fecha"] as? String)?.let { Js.fecha(it) } ?: 0)
        }
    }
}

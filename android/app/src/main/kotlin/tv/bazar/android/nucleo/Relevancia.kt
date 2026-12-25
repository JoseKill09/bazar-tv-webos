package tv.bazar.android.nucleo

import java.text.Normalizer
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import tv.bazar.android.tienda.App
import tv.bazar.android.tienda.Nivel

/**
 * Buscador por relevancia (punto 36). Gemela de fuente/comun/relevancia.js: si cambia una, cambia la otra.
 * Grupos: nombre exacto > empieza por > palabra del nombre > autor o categoría > descripción; la popularidad nunca salta de grupo.
 * Dentro: lo que pide root sin tenerlo o no es compatible, debajo; luego puntos (0,5 descargas + 0,25 estrellas + 0,25 actividad), comunidad al final, título.
 */
object Relevancia {
    private const val DIA = 86_400_000L
    private const val DOS_ANOS = 730 * DIA
    private val SOBRA = Regex("[^a-z0-9ß-ɏЀ-ӿͰ-Ͽ]+")
    private val MARCAS = Regex("[̀-ͯ]")

    internal fun norm(s: String?): String = SOBRA.replace(MARCAS.replace(Normalizer.normalize((s ?: "").lowercase(), Normalizer.Form.NFD), ""), " ").trim(' ')
    private fun palabras(s: String) = if (s.isEmpty()) emptyList() else s.split(' ')

    /** Una errata: una letra de más, de menos, distinta, o dos seguidas cambiadas. */
    private fun unaErrata(a: String, b: String): Boolean {
        val n = a.length; val m = b.length
        if (kotlin.math.abs(n - m) > 1) return false
        var i = 0
        while (i < n && i < m && a[i] == b[i]) i++
        if (i == n && i == m) return true
        if (n == m) {
            if (a.substring(i + 1) == b.substring(i + 1)) return true
            return i + 1 < n && a[i] == b[i + 1] && a[i + 1] == b[i] && a.substring(i + 2) == b.substring(i + 2)
        }
        return if (n > m) a.substring(i + 1) == b.substring(i) else a.substring(i) == b.substring(i + 1)
    }
    private fun encaja(t: String, lista: List<String>) = lista.any { w -> w.startsWith(t) || (t.length >= 5 && (unaErrata(t, w) || unaErrata(t, w.take(t.length)))) }
    private fun todos(ts: List<String>, lista: List<String>) = ts.all { encaja(it, lista) }

    private fun grupo(a: App, q: String, ts: List<String>): Int {
        val n = norm(a.titulo)
        if (n == q) return 0
        if (n.startsWith(q)) return 1
        val pn = palabras(n)
        if (todos(ts, pn)) return 2
        val pa = palabras(norm(a.autor)) + palabras(norm(a.cat.clave))
        if (todos(ts, pa)) return 3
        if (todos(ts, pn + pa + palabras(norm(a.resumen)))) return 4
        return -1
    }
    private fun log(v: Double, tope: Double) = min(1.0, ln(1 + v) / ln(1 + tope))
    private fun puntos(a: App, ahora: Long): Long {
        val nd = if (a.descargas > 0) log(a.descargas.toDouble(), 1e6) else 0.5
        val ne = if (a.estrellas > 0) log(a.estrellas.toDouble(), 1e4) else 0.5
        val na = if (a.archivada) 0.0 else if (a.actividad > 0) (if (ahora - a.actividad > DOS_ANOS) 0.0 else max(0.0, 1 - (ahora - a.actividad).toDouble() / DOS_ANOS)) else 0.5
        return ((0.5 * nd + 0.25 * ne + 0.25 * na) * 1e9).roundToLong()
    }

    private class Fila(val a: App, val g: Int, val mala: Int, val p: Long, val c: Int, val t: String)

    /** [busca] vacía = «Populares»; con texto, solo las que coinciden. [ahora] en milisegundos. */
    fun ordena(apps: List<App>, busca: String, conRoot: Boolean, ahora: Long): List<App> {
        val q = norm(busca); val ts = palabras(q)
        val sal = ArrayList<Fila>()
        for (a in apps) {
            val g = if (q.isEmpty()) 0 else grupo(a, q, ts)
            if (g < 0) continue
            sal.add(Fila(a, g, if (!a.compatible || (a.root && !conRoot)) 1 else 0, puntos(a, ahora), if (a.nivel == Nivel.COMUNIDAD) 1 else 0, norm(a.titulo)))
        }
        return sal.sortedWith(compareBy<Fila>({ it.g }, { it.mala }, { -it.p }, { it.c }, { it.t }, { it.a.id })).map { it.a }
    }
}

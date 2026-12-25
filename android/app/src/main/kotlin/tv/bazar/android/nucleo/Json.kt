package tv.bazar.android.nucleo

/** JSON roto, demasiado hondo o demasiado grande. */
internal class JsonMalo(m: String) : Exception(m)

/**
 * Lector de JSON igual de estricto que `JSON.parse`, con topes: un origen hostil no puede agotar la memoria ni la pila.
 * Objetos → Map, listas → List, números → Double, cadenas, Boolean y null.
 */
internal object Json {
    const val PROFUNDIDAD = 400
    const val NODOS = 600_000

    fun lee(t: String): Any? = Lector(t).todo()

    private class Lector(val t: String) {
        var i = 0; var nodos = 0
        fun todo(): Any? { espacio(); val v = valor(0); espacio(); if (i != t.length) falla(); return v }
        fun falla(): Nothing = throw JsonMalo("JSON no válido en $i")
        fun espacio() { while (i < t.length) { val c = t[i]; if (c == ' ' || c == '\t' || c == '\n' || c == '\r') i++ else break } }
        fun cuenta() { if (++nodos > NODOS) throw JsonMalo("JSON demasiado grande") }
        fun valor(d: Int): Any? {
            if (i >= t.length) falla()
            cuenta()
            return when (val c = t[i]) {
                '{' -> { if (d >= PROFUNDIDAD) throw JsonMalo("JSON demasiado hondo"); objeto(d) }
                '[' -> { if (d >= PROFUNDIDAD) throw JsonMalo("JSON demasiado hondo"); lista(d) }
                '"' -> cadena()
                't' -> literal("true", true); 'f' -> literal("false", false); 'n' -> literal("null", null)
                else -> if (c == '-' || c in '0'..'9') numero() else falla()
            }
        }
        fun literal(p: String, v: Any?): Any? { if (!t.startsWith(p, i)) falla(); i += p.length; return v }
        fun objeto(d: Int): Any? {
            i++; val m = LinkedHashMap<String, Any?>(); espacio()
            if (i < t.length && t[i] == '}') { i++; return m }
            while (true) {
                espacio(); if (i >= t.length || t[i] != '"') falla()
                val k = cadena(); espacio(); if (i >= t.length || t[i] != ':') falla(); i++
                espacio(); m[k] = valor(d + 1); espacio()
                if (i >= t.length) falla()
                if (t[i] == ',') { i++; continue }
                if (t[i] == '}') { i++; return m }
                falla()
            }
        }
        fun lista(d: Int): Any? {
            i++; val l = ArrayList<Any?>(); espacio()
            if (i < t.length && t[i] == ']') { i++; return l }
            while (true) {
                espacio(); l.add(valor(d + 1)); espacio()
                if (i >= t.length) falla()
                if (t[i] == ',') { i++; continue }
                if (t[i] == ']') { i++; return l }
                falla()
            }
        }
        fun cadena(): String {
            i++; val ini = i
            // camino rápido: sin escapes
            while (i < t.length) { val c = t[i]; if (c == '"') { val s = t.substring(ini, i); i++; return s }; if (c == '\\' || c < ' ') break; i++ }
            val sb = StringBuilder(); sb.append(t, ini, i)
            while (true) {
                if (i >= t.length) falla()
                val c = t[i++]
                when {
                    c == '"' -> return sb.toString()
                    c < ' ' -> falla()
                    c != '\\' -> sb.append(c)
                    else -> { if (i >= t.length) falla()
                        when (t[i++]) {
                            '"' -> sb.append('"'); '\\' -> sb.append('\\'); '/' -> sb.append('/'); 'b' -> sb.append('\b'); 'f' -> sb.append('\u000C'); 'n' -> sb.append('\n'); 'r' -> sb.append('\r'); 't' -> sb.append('\t')
                            'u' -> { if (i + 4 > t.length) falla(); var v = 0; for (k in 0 until 4) { val h = Character.digit(t[i + k], 16); if (h < 0 || t[i + k].code > 127) falla(); v = v * 16 + h }; i += 4; sb.append(v.toChar()) }
                            else -> falla()
                        } }
                }
            }
        }
        fun numero(): Double {
            val ini = i
            if (t[i] == '-') i++
            if (i >= t.length) falla()
            if (t[i] == '0') i++ else if (t[i] in '1'..'9') { while (i < t.length && t[i] in '0'..'9') i++ } else falla()
            if (i < t.length && t[i] == '.') { i++; val a = i; while (i < t.length && t[i] in '0'..'9') i++; if (i == a) falla() }
            if (i < t.length && (t[i] == 'e' || t[i] == 'E')) { i++; if (i < t.length && (t[i] == '+' || t[i] == '-')) i++; val a = i; while (i < t.length && t[i] in '0'..'9') i++; if (i == a) falla() }
            return t.substring(ini, i).toDouble()
        }
    }

    /** Para guardar copias en disco. */
    fun escribe(v: Any?): String = StringBuilder().also { escribe(it, v) }.toString()
    private fun escribe(sb: StringBuilder, v: Any?) {
        when (v) {
            null -> sb.append("null"); is Boolean -> sb.append(v); is Int -> sb.append(v); is Long -> sb.append(v)
            is Double -> sb.append(if (v.isNaN() || v.isInfinite()) "null" else if (v == Math.floor(v) && Math.abs(v) < 1e15) v.toLong().toString() else v.toString())
            is String -> cadena(sb, v)
            is List<*> -> { sb.append('['); v.forEachIndexed { k, x -> if (k > 0) sb.append(','); escribe(sb, x) }; sb.append(']') }
            is Map<*, *> -> { sb.append('{'); var p = true; for ((k, x) in v) { if (!p) sb.append(','); p = false; cadena(sb, k.toString()); sb.append(':'); escribe(sb, x) }; sb.append('}') }
            else -> cadena(sb, v.toString())
        }
    }
    private fun cadena(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) when {
            c == '"' -> sb.append("\\\""); c == '\\' -> sb.append("\\\\"); c == '\n' -> sb.append("\\n"); c == '\r' -> sb.append("\\r"); c == '\t' -> sb.append("\\t")
            c < ' ' || c in '\uD800'..'\uDFFF' -> sb.append(String.format("\\u%04x", c.code))
            else -> sb.append(c)
        }
        sb.append('"')
    }
}

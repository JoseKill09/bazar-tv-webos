package tv.bazar.android.nucleo

import java.math.BigDecimal
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/**
 * Las pocas reglas de JavaScript de las que depende el comportamiento idéntico a los .js de fuente/servicio:
 * `trim`, `String(v)`, `Number(v)`, `parseInt`, `decodeURIComponent` y las expresiones regulares sin `\s`, `\w`, `\b` ni la bandera `i`,
 * que en Java y en Android (ICU) no significan lo mismo.
 */
internal object Js {
    /** Para usar dentro de [...]: el `\s` de JavaScript. */
    const val WS = "\\t\\n\\x0B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF"
    const val PALABRA = "A-Za-z0-9_"
    /** Todo menos los saltos de línea de JavaScript: el `.` de JavaScript. */
    const val PUNTO = "[^\\n\\r\\u2028\\u2029]"
    const val SIN_PALABRA_ANTES = "(?<![A-Za-z0-9_])"
    const val SIN_PALABRA_DESPUES = "(?![A-Za-z0-9_])"
    /** `^` y `$` de la bandera `m`. */
    const val INICIO_LINEA = "(?<![^\\n\\r\\u2028\\u2029])"
    const val FIN_LINEA = "(?![^\\n\\r\\u2028\\u2029])"

    fun esEspacio(c: Char): Boolean = when (c) {
        '\t', '\n', '\u000B', '\u000C', '\r', ' ', ' ', ' ', ' ', ' ', ' ', ' ', '　', '﻿' -> true
        else -> c in ' '..' '
    }
    fun trim(s: String): String {
        var a = 0; var b = s.length
        while (a < b && esEspacio(s[a])) a++
        while (b > a && esEspacio(s[b - 1])) b--
        return s.substring(a, b)
    }
    /** La palabra como clase de letras: `ci("ab")` = `[aA][bB]`. Solo ASCII, como la `i` de JavaScript sin `u`. */
    fun ci(p: String): String = buildString { for (c in p) if (c in 'a'..'z' || c in 'A'..'Z') append('[').append(c.lowercaseChar()).append(c.uppercaseChar()).append(']') else append(Regex.escape(c.toString())) }
    fun re(patron: String) = Regex(patron)

    /** `texto(v, n)` de catalogo.js: solo cadenas; sin controles ni marcas de dirección; recortado. */
    fun texto(v: Any?, n: Int): String {
        if (v !is String) return ""
        val sb = StringBuilder(v.length)
        for (c in v) { val k = c.code; if (k <= 8 || k in 0x0B..0x1F || k in 0x202A..0x202E || k in 0x2066..0x2069) continue; sb.append(c) }
        val t = trim(sb.toString())
        return if (t.length > n) t.substring(0, n) else t
    }

    fun truthy(v: Any?): Boolean = when (v) { null -> false; is Boolean -> v; is Double -> !(v == 0.0 || v.isNaN()); is String -> v.isNotEmpty(); else -> true }
    /** `a || b` */
    fun o(a: Any?, b: Any?): Any? = if (truthy(a)) a else b
    fun prop(v: Any?, k: String): Any? = (v as? Map<*, *>)?.get(k)

    /** JavaScript no puede convertir en texto ni en número un objeto con un «toString» propio que no es función (siempre ocurre con el JSON): lanza TypeError. */
    class ErrorDeTipo : RuntimeException("Cannot convert object to primitive value")
    /** `String(v)` */
    fun str(v: Any?): String = when (v) {
        null -> "null"; is String -> v; is Boolean -> v.toString(); is Double -> numStr(v)
        is List<*> -> v.joinToString(",") { if (it == null) "" else str(it) }
        is Map<*, *> -> if (v.containsKey("toString")) throw ErrorDeTipo() else "[object Object]"
        else -> "[object Object]"
    }
    fun numStr(d: Double): String {
        if (d.isNaN()) return "NaN"; if (d.isInfinite()) return if (d > 0) "Infinity" else "-Infinity"; if (d == 0.0) return "0"
        val neg = d < 0; val bd = BigDecimal(java.lang.Double.toString(Math.abs(d))).stripTrailingZeros()
        val dig = bd.unscaledValue().toString(); val k = dig.length; val n = k - bd.scale() // valor = 0.dig × 10^n
        val s = when {
            n in k..21 -> dig + "0".repeat(n - k)
            n in 1..21 -> dig.substring(0, n) + "." + dig.substring(n)
            n in -5..0 -> "0." + "0".repeat(-n) + dig
            else -> { val e = n - 1; (if (k == 1) dig else dig[0] + "." + dig.substring(1)) + "e" + (if (e < 0) "-" else "+") + Math.abs(e) }
        }
        return if (neg) "-$s" else s
    }
    private val DECIMAL = Regex("[+-]?(?:[0-9]+\\.?[0-9]*|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?")
    private fun cadenaANumero(s: String): Double {
        val t = trim(s); if (t.isEmpty()) return 0.0
        if (t == "Infinity" || t == "+Infinity") return Double.POSITIVE_INFINITY; if (t == "-Infinity") return Double.NEGATIVE_INFINITY
        if (t.length > 2 && t[0] == '0') { val r = when (t[1]) { 'x', 'X' -> 16; 'o', 'O' -> 8; 'b', 'B' -> 2; else -> 0 }
            if (r != 0) return if (t[2] == '-' || t[2] == '+') Double.NaN else try { BigInteger(t.substring(2), r).toDouble() } catch (e: NumberFormatException) { Double.NaN } }
        return if (DECIMAL.matches(t)) t.toDouble() else Double.NaN
    }
    /** `Number(v)`; un valor que falta (undefined) también sale como 0 porque todos los usos lo descartan igual. */
    fun num(v: Any?): Double = when (v) {
        null -> 0.0; is Boolean -> if (v) 1.0 else 0.0; is Double -> v; is String -> cadenaANumero(v); is List<*> -> cadenaANumero(str(v)); is Map<*, *> -> if (v.containsKey("toString")) throw ErrorDeTipo() else Double.NaN; else -> Double.NaN
    }
    /** `numero(v)` de catalogo.js */
    fun numero(v: Any?): Long { val n = num(v); return if (n > 0 && n < 1e15) Math.floor(n).toLong() else 0L }

    /** `parseInt(s, 10)`, sin NaN: devuelve null si no hay cifras. */
    fun parseInt10(s: String): Double? {
        var i = 0; while (i < s.length && esEspacio(s[i])) i++
        var neg = false; if (i < s.length && (s[i] == '+' || s[i] == '-')) { neg = s[i] == '-'; i++ }
        val ini = i; while (i < s.length && s[i] in '0'..'9') i++
        if (i == ini) return null
        val d = s.substring(ini, i).toDouble(); return if (neg) -d else d
    }
    /** `parseInt(s, 8) || 0` sobre el campo de un tar: ceros y espacios delante, cifras octales hasta la primera que no lo sea. */
    fun parseOctal(s: String): Long {
        var i = 0; while (i < s.length && esEspacio(s[i])) i++
        var neg = false; if (i < s.length && (s[i] == '+' || s[i] == '-')) { neg = s[i] == '-'; i++ }
        var v = 0.0; val ini = i; while (i < s.length && s[i] in '0'..'7') { v = v * 8 + (s[i] - '0'); i++ }
        if (i == ini) return 0
        return (if (neg) -v else v).toLong()
    }

    /** `decodeURIComponent`: lanza [IllegalArgumentException] como el URIError de JavaScript. */
    fun decodeURIComponent(s: String): String {
        if (s.indexOf('%') < 0) return s
        val sb = StringBuilder(); var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c != '%') { sb.append(c); i++; continue }
            val b = hex2(s, i); if (b < 0) throw IllegalArgumentException("URI malformed")
            if (b < 0x80) { sb.append(b.toChar()); i += 3; continue }
            val n = when { b and 0xE0 == 0xC0 -> 2; b and 0xF0 == 0xE0 -> 3; b and 0xF8 == 0xF0 -> 4; else -> throw IllegalArgumentException("URI malformed") }
            val bytes = ByteArray(n); bytes[0] = b.toByte(); i += 3
            for (k in 1 until n) { if (i >= s.length || s[i] != '%') throw IllegalArgumentException("URI malformed"); val x = hex2(s, i); if (x < 0 || x and 0xC0 != 0x80) throw IllegalArgumentException("URI malformed"); bytes[k] = x.toByte(); i += 3 }
            try { sb.append(Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes))) } catch (e: java.nio.charset.CharacterCodingException) { throw IllegalArgumentException("URI malformed") }
        }
        return sb.toString()
    }
    private fun hex2(s: String, i: Int): Int {
        if (i + 2 >= s.length) return -1
        val a = Character.digit(s[i + 1], 16); val b = Character.digit(s[i + 2], 16)
        return if (a < 0 || b < 0 || s[i + 1].code > 127 || s[i + 2].code > 127) -1 else a * 16 + b
    }
    /** `Date.parse` de las fechas ISO que usan GitHub y los archivos de cambios; 0 si no se entiende (en JavaScript sería NaN). */
    fun fecha(s: String?): Long {
        if (s == null) return 0
        val m = FECHA.matchEntire(s) ?: return 0
        val (anio, mes, dia) = Triple(m.groupValues[1], m.groupValues[2], m.groupValues[3])
        var y = anio.toLong(); if (anio.length > 4) { if (anio[0] == '-' && y == 0L) return 0 }
        val mo = mes.toIntOrNull() ?: 1; val d = dia.toIntOrNull() ?: 1
        if (mo !in 1..12 || d !in 1..31) return 0
        val h = m.groupValues[4].ifEmpty { "0" }.toInt(); val mi = m.groupValues[5].ifEmpty { "0" }.toInt(); val se = m.groupValues[6].ifEmpty { "0" }.toInt()
        val ms = m.groupValues[7].ifEmpty { "0" }.padEnd(3, '0').substring(0, 3).toInt()
        val tieneHora = m.groupValues[4].isNotEmpty()
        if (h > 24 || mi > 59 || se > 59 || (h == 24 && (mi != 0 || se != 0 || ms != 0))) return 0
        var desp = 0L
        val z = m.groupValues[8]
        if (z.isNotEmpty() && z != "Z") { val zh = z.substring(1, 3).toInt(); val zm = z.substring(4, 6).toInt(); if (zh > 23 || zm > 59) return 0; desp = (zh * 60L + zm) * 60000 * (if (z[0] == '-') 1 else -1) }
        else if (tieneHora && z.isEmpty()) desp = -java.util.TimeZone.getDefault().getOffset(0).toLong() // sin zona y con hora: la local
        val dias = diasDesde1970(y, mo, d)
        return dias * 86400000L + h * 3600000L + mi * 60000L + se * 1000L + ms + desp
    }
    private val FECHA = Regex("([+-][0-9]{6}|[0-9]{4})(?:-([0-9]{2})(?:-([0-9]{2}))?)?(?:T([0-9]{2}):([0-9]{2})(?::([0-9]{2})(?:\\.([0-9]{1,9}))?)?(Z|[+-][0-9]{2}:[0-9]{2})?)?")
    private fun diasDesde1970(y: Long, m: Int, d: Int): Long {
        val yy = if (m <= 2) y - 1 else y; val era = Math.floorDiv(yy, 400L); val yoe = yy - era * 400
        val doy = (153 * (if (m > 2) m - 3 else m + 9) + 2) / 5 + d - 1; val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097 + doe - 719468
    }
}

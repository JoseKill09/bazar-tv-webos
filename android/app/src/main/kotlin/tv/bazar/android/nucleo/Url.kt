package tv.bazar.android.nucleo

import java.math.BigInteger
import java.net.IDN
import java.net.InetAddress
import java.text.Normalizer

/**
 * Una dirección http o https tal como la normaliza `new URL()` (WHATWG). java.net.URI es más estricto (rechaza espacios, tildes…), así que
 * se hace aparte. Cualquier otro esquema, o una dirección con usuario o contraseña, no se admite: [parse] devuelve null.
 */
internal class Url(val esquema: String, val host: String, val puerto: Int?, val ruta: String, val consulta: String?, val fragmento: String?) {
    val hostname get() = host
    val pathname get() = ruta
    val href: String get() = "$esquema://$host" + (if (puerto != null) ":$puerto" else "") + ruta + (if (consulta != null) "?$consulta" else "") + (if (fragmento != null) "#$fragmento" else "")

    companion object {
        fun parse(entrada: String, base: Url? = null): Url? = try { Analiza(entrada, base).url() } catch (e: Fallo) { null }

        private class Fallo : Exception(null, null, false, false)
        private fun fallo(): Nothing = throw Fallo()

        private fun puertoPorDefecto(e: String) = if (e == "https") 443 else 80

        private class Analiza(entrada: String, val base: Url?) {
            val s: String = entrada.trim { it <= ' ' }.filter { it != '\t' && it != '\n' && it != '\r' }
            fun url(): Url {
                val m = ESQUEMA.find(s)
                var resto: String; var esq: String
                if (m != null) {
                    esq = m.groupValues[1].lowercase(); if (esq != "http" && esq != "https") fallo()
                    resto = s.substring(m.value.length)
                    if (base != null && base.esquema == esq && !resto.startsWith("//")) return relativa(resto, base)
                    return conAutoridad(esq, resto.trimStart('/', '\\'))
                }
                if (base == null) fallo()
                return relativa(s, base)
            }
            fun relativa(r: String, b: Url): Url {
                if (r.length >= 2 && esBarra(r[0]) && esBarra(r[1])) return conAutoridad(b.esquema, r.substring(2).trimStart('/', '\\'))
                val (cuerpo, frag) = parteFragmento(r)
                if (r.isEmpty()) return Url(b.esquema, b.host, b.puerto, b.ruta, b.consulta, null)
                if (r.startsWith("#")) return Url(b.esquema, b.host, b.puerto, b.ruta, b.consulta, codifica(frag!!, FRAGMENTO))
                val (rutaTxt, cons) = parteConsulta(cuerpo)
                val consulta = cons?.let { codifica(it, CONSULTA) }
                val fr = frag?.let { codifica(it, FRAGMENTO) }
                if (rutaTxt.isEmpty()) return Url(b.esquema, b.host, b.puerto, b.ruta, if (cons != null) consulta else b.consulta, fr)
                val inicial: List<String> = if (esBarra(rutaTxt[0])) emptyList() else b.ruta.split('/').drop(1).dropLast(1)
                return Url(b.esquema, b.host, b.puerto, rutaDe(rutaTxt, inicial), consulta, fr)
            }
            fun conAutoridad(esq: String, t: String): Url {
                val (cuerpo, frag) = parteFragmento(t); val (previo, cons) = parteConsulta(cuerpo)
                var fin = previo.indexOfFirst { esBarra(it) }; if (fin < 0) fin = previo.length
                val aut = previo.substring(0, fin); val rutaTxt = previo.substring(fin)
                val arroba = aut.lastIndexOf('@'); var hp = aut
                if (arroba >= 0) { if (aut.substring(0, arroba).isNotEmpty() && aut.substring(0, arroba) != ":") fallo(); hp = aut.substring(arroba + 1) }
                var host = hp; var puertoTxt = ""
                if (hp.startsWith("[")) { val c = hp.indexOf(']'); if (c < 0) fallo(); host = hp.substring(0, c + 1); val d = hp.substring(c + 1); if (d.isNotEmpty()) { if (d[0] != ':') fallo(); puertoTxt = d.substring(1) } }
                else { val c = hp.indexOf(':'); if (c >= 0) { host = hp.substring(0, c); puertoTxt = hp.substring(c + 1) } }
                if (host.isEmpty()) fallo()
                var puerto: Int? = null
                if (puertoTxt.isNotEmpty()) { if (!puertoTxt.all { it in '0'..'9' }) fallo(); val p = puertoTxt.trimStart('0').ifEmpty { "0" }; if (p.length > 5 || p.toInt() > 65535) fallo(); if (p.toInt() != puertoPorDefecto(esq)) puerto = p.toInt() }
                val h = normalizaHost(host)
                return Url(esq, h, puerto, if (rutaTxt.isEmpty()) "/" else rutaDe(rutaTxt, emptyList()), cons?.let { codifica(it, CONSULTA) }, frag?.let { codifica(it, FRAGMENTO) })
            }
        }

        private val ESQUEMA = Regex("^([A-Za-z][A-Za-z0-9+.\\-]*):")
        private fun esBarra(c: Char) = c == '/' || c == '\\'
        private fun parteFragmento(t: String): Pair<String, String?> { val i = t.indexOf('#'); return if (i < 0) t to null else t.substring(0, i) to t.substring(i + 1) }
        private fun parteConsulta(t: String): Pair<String, String?> { val i = t.indexOf('?'); return if (i < 0) t to null else t.substring(0, i) to t.substring(i + 1) }

        private fun rutaDe(txt: String, inicial: List<String>): String {
            val pila = ArrayList(inicial)
            val trozos = txt.split('/', '\\').let { if (txt.isNotEmpty() && esBarra(txt[0])) it.drop(1) else it }
            trozos.forEachIndexed { k, t ->
                val ultimo = k == trozos.size - 1; val l = t.lowercase()
                when {
                    l == ".." || l == ".%2e" || l == "%2e." || l == "%2e%2e" -> { if (pila.isNotEmpty()) pila.removeAt(pila.size - 1); if (ultimo) pila.add("") }
                    l == "." || l == "%2e" -> if (ultimo) pila.add("")
                    else -> pila.add(codifica(t, RUTA))
                }
            }
            return "/" + pila.joinToString("/")
        }

        private const val C0 = 0; private const val CONSULTA = 1; private const val RUTA = 2; private const val FRAGMENTO = 3
        private fun debeCodificar(b: Int, conjunto: Int): Boolean {
            if (b <= 0x20 || b >= 0x7F) return true
            val c = b.toChar()
            return when (conjunto) { CONSULTA -> c == '"' || c == '#' || c == '<' || c == '>' || c == '\''; RUTA -> c == '"' || c == '#' || c == '<' || c == '>' || c == '?' || c == '`' || c == '{' || c == '}'; FRAGMENTO -> c == '"' || c == '<' || c == '>' || c == '`'; else -> false }
        }
        private fun codifica(t: String, conjunto: Int): String {
            if (t.all { it.code in 0x21..0x7E && !debeCodificar(it.code, conjunto) }) return t
            val sb = StringBuilder()
            for (b in aUtf8(t)) { val x = b.toInt() and 0xFF; if (debeCodificar(x, conjunto)) sb.append('%').append("0123456789ABCDEF"[x shr 4]).append("0123456789ABCDEF"[x and 15]) else sb.append(x.toChar()) }
            return sb.toString()
        }
        /** UTF-8 con U+FFFD en vez de '?' para las mitades de pares sueltas. */
        private fun aUtf8(t: String): ByteArray {
            val sb = StringBuilder(t.length)
            var i = 0; while (i < t.length) { val c = t[i]; if (Character.isHighSurrogate(c) && i + 1 < t.length && Character.isLowSurrogate(t[i + 1])) { sb.append(c).append(t[i + 1]); i += 2 } else { sb.append(if (Character.isSurrogate(c)) '�' else c); i++ } }
            return sb.toString().toByteArray(Charsets.UTF_8)
        }

        private fun decodificaPorcentaje(t: String): String {
            if (t.indexOf('%') < 0) return t
            val bytes = java.io.ByteArrayOutputStream(); var i = 0; val u = aUtf8(t)
            while (i < u.size) { val b = u[i].toInt() and 0xFF
                if (b == '%'.code && i + 2 <= u.size - 1) { val a = Character.digit(u[i + 1].toInt(), 16); val c = Character.digit(u[i + 2].toInt(), 16); if (a >= 0 && c >= 0) { bytes.write(a * 16 + c); i += 3; continue } }
                bytes.write(b); i++ }
            return String(bytes.toByteArray(), Charsets.UTF_8)
        }

        private fun normalizaHost(h: String): String {
            if (h.startsWith("[")) return ipv6(h.substring(1, h.length - 1))
            var d = decodificaPorcentaje(h)
            if (d.any { it.code > 127 }) { d = try { IDN.toASCII(Normalizer.normalize(d, Normalizer.Form.NFKC).lowercase(), IDN.ALLOW_UNASSIGNED) } catch (e: IllegalArgumentException) { fallo() } }
            d = d.map { if (it in 'A'..'Z') it.lowercaseChar() else it }.joinToString("")
            if (d.isEmpty() || d.any { it.code <= 0x20 || it.code == 0x7F || it in "#%/:<>?@[\\]^|" }) fallo()
            if (terminaEnNumero(d)) return ipv4(d)
            return d
        }
        private fun terminaEnNumero(h: String): Boolean {
            val p = h.split('.').toMutableList()
            if (p.last().isEmpty()) { if (p.size == 1) return false; p.removeAt(p.size - 1) }
            val l = p.last(); if (l.isNotEmpty() && l.all { it in '0'..'9' }) return true
            return numeroIpv4(l) != null
        }
        private fun numeroIpv4(s: String): BigInteger? {
            if (s.isEmpty()) return null
            var t = s; var r = 10
            if (t.length >= 2 && (t.startsWith("0x") || t.startsWith("0X"))) { t = t.substring(2); r = 16 } else if (t.length >= 2 && t[0] == '0') { t = t.substring(1); r = 8 }
            if (t.isEmpty()) return BigInteger.ZERO
            if (!t.all { Character.digit(it, r) >= 0 && it.code < 128 }) return null
            return BigInteger(t, r)
        }
        private fun ipv4(h: String): String {
            val p = h.split('.').toMutableList(); if (p.last().isEmpty() && p.size > 1) p.removeAt(p.size - 1)
            if (p.size > 4) fallo()
            val n = p.map { numeroIpv4(it) ?: fallo() }
            for (k in 0 until n.size - 1) if (n[k] > BigInteger.valueOf(255)) fallo()
            if (n.last() >= BigInteger.valueOf(256).pow(5 - n.size)) fallo()
            var v = n.last(); for (k in 0 until n.size - 1) v += n[k] * BigInteger.valueOf(256).pow(3 - k)
            return (3 downTo 0).joinToString(".") { v.shiftRight(8 * it).and(BigInteger.valueOf(255)).toString() }
        }
        private fun ipv6(t: String): String {
            if (t.isEmpty() || !t.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }) fallo()
            val b = try { InetAddress.getByName("[$t]").address } catch (e: Exception) { fallo() }
            val v = if (b.size == 16) b else ByteArray(16).also { it[10] = -1; it[11] = -1; System.arraycopy(b, 0, it, 12, 4) }
            val w = IntArray(8) { ((v[2 * it].toInt() and 0xFF) shl 8) or (v[2 * it + 1].toInt() and 0xFF) }
            var mejor = -1; var largo = 0; var k = 0
            while (k < 8) { if (w[k] == 0) { var j = k; while (j < 8 && w[j] == 0) j++; if (j - k > largo) { largo = j - k; mejor = k }; k = j } else k++ }
            if (largo < 2) mejor = -1
            val sb = StringBuilder("["); var i = 0
            while (i < 8) { if (i == mejor) { sb.append(if (i == 0) "::" else ":"); i += largo; continue }; sb.append(Integer.toHexString(w[i])); if (i != 7) sb.append(':'); i++ }
            return sb.append(']').toString()
        }
    }
}

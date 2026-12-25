package tv.bazar.android.catalogo

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/*
 * Markdown básico para las descripciones: negrita, cursiva, títulos, listas, citas, código y enlaces https.
 * El texto es ajeno: aquí solo se decide el ESTILO. Nada se ejecuta ni se carga (ni imágenes ni HTML); un enlace solo es pulsable si es https,
 * y siempre se ve su dominio, para que «pulsa aquí» no pueda esconder a dónde va.
 */

/** [titulos]: tramos del texto resultante que son un título. [enlaces]: cuántos enlaces pulsables hay. */
class Renderizado(val texto: AnnotatedString, val titulos: List<IntRange>, val enlaces: Int)

class EstiloMd(val enlace: Color, val suave: Color, val codigoFondo: Color, val abre: (String) -> Unit)

private const val TOPE_ENLACES = 40
private const val LLANO = 1
private const val PUNTO = 2
private const val TITULO = 3
private val etiquetas = Regex("</?[a-zA-Z][^>\\n]{0,200}>")
private val saltoHtml = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
private val titulo = Regex("^\\s{0,3}(#{1,6})\\s+(.*?)\\s*#*\\s*$")
private val vineta = Regex("^(\\s*)([-*+•])\\s+(.*)$")
private val numerada = Regex("^(\\s*)(\\d{1,3})[.)]\\s+(.*)$")
private val regla = Regex("^\\s{0,3}([-*_])(\\s*\\1){2,}\\s*$")
private val soloUrl = Regex("https://[^\\s<>()\\[\\]]+")

/** Dominio visible de una dirección https, o null si no es una https con sitio. */
internal fun dominioHttps(url: String): String? = if (esHttps(url)) android.net.Uri.parse(url).host?.removePrefix("www.")?.take(60) else null

fun interpretaMarkdown(origen: String, e: EstiloMd): Renderizado {
    val entrada = saltoHtml.replace(origen.replace("\r\n", "\n").replace('\r', '\n'), "\n").let { etiquetas.replace(it, "") }
    val titulos = mutableListOf<IntRange>(); var enlaces = 0
    val t = buildAnnotatedString {
        var enCodigo = false; var hueco = false; var previo = 0 // 0 nada, LLANO, PUNTO o TITULO
        // Un título o un punto de lista ya es un párrafo aparte: un salto de línea a su lado se pintaría como renglones vacíos.
        // Entre ellos va un párrafo bajito (con un espacio, para que al leerlo en voz alta no se junten las palabras).
        fun separa(tipo: Int) {
            if (previo == LLANO && tipo == LLANO) append(if (hueco) "\n\n" else "\n")
            else if (previo != 0) {
                val alto = if (previo == PUNTO && tipo == PUNTO) .3f else if (hueco || tipo == TITULO) .7f else .25f
                withStyle(ParagraphStyle(lineHeight = alto.em)) { withStyle(SpanStyle(fontSize = (alto / 2).em)) { append(" ") } }
            }
            previo = tipo; hueco = false
        }
        for (linea0 in entrada.split('\n')) {
            val linea = linea0.trimEnd()
            if (linea.trimStart().startsWith("```")) { enCodigo = !enCodigo; continue }
            if (enCodigo) { separa(LLANO); val ini = length; append(linea.take(300)); addStyle(SpanStyle(fontFamily = FontFamily.Monospace, fontSize = .9.em, background = e.codigoFondo), ini, length); continue }
            if (linea.isBlank()) { hueco = true; continue }
            if (regla.matches(linea)) continue
            val h = titulo.matchEntire(linea); val v = if (h == null) vineta.matchEntire(linea) else null; val n = if (h == null && v == null) numerada.matchEntire(linea) else null
            separa(if (h != null) TITULO else if (v != null || n != null) PUNTO else LLANO)
            val ini = length
            when {
                h != null -> {
                    val peso = h.groupValues[1].length
                    withStyle(ParagraphStyle(lineHeight = 1.25.em)) { en(h.groupValues[2], e, { enlaces++ }, enlaces < TOPE_ENLACES, SpanStyle(fontWeight = FontWeight.Bold, fontSize = (if (peso <= 2) 1.18f else if (peso == 3) 1.08f else 1f).em)) }
                    titulos += ini until length
                }
                linea.trimStart().startsWith(">") -> withStyle(SpanStyle(color = e.suave, fontStyle = FontStyle.Italic)) { en(linea.trimStart().removePrefix(">").trim(), e, { enlaces++ }, enlaces < TOPE_ENLACES) }
                else -> {
                    when {
                        v != null -> { val sangria = (v.groupValues[1].length / 2).coerceAtMost(3); withStyle(ParagraphStyle(textIndent = TextIndent(((sangria * 14)).sp, ((sangria * 14) + 9).sp))) { append("• "); en(v.groupValues[3], e, { enlaces++ }, enlaces < TOPE_ENLACES) } }
                        n != null -> withStyle(ParagraphStyle(textIndent = TextIndent(0.sp, (n.groupValues[2].length * 8 + 8).sp))) { append(n.groupValues[2] + ". "); en(n.groupValues[3], e, { enlaces++ }, enlaces < TOPE_ENLACES) }
                        else -> en(linea, e, { enlaces++ }, enlaces < TOPE_ENLACES)
                    }
                }
            }
        }
    }
    return Renderizado(t, titulos, enlaces)
}

/** Una línea con sus marcas en línea: `código`, **negrita**, *cursiva*, [texto](https://…), https://… suelto. */
private fun AnnotatedString.Builder.en(s: String, e: EstiloMd, cuenta: () -> Unit, enlazar: Boolean, base: SpanStyle? = null) {
    var i = 0; val n = s.length; val libre = StringBuilder()
    fun vuelca() { if (libre.isNotEmpty()) { val ini = length; append(libre.toString()); if (base != null) addStyle(base, ini, length); libre.clear() } }
    fun conEstilo(estilo: SpanStyle, texto: String) { vuelca(); val ini = length; append(texto); addStyle(if (base != null) base.merge(estilo) else estilo, ini, length) }
    fun limiteDe(c: Char) = i == 0 || !s[i - 1].isLetterOrDigit()
    while (i < n) {
        val c = s[i]
        when {
            c == '\\' && i + 1 < n && s[i + 1] in "\\`*_{}[]()#+-.!>" -> { libre.append(s[i + 1]); i += 2 }
            c == '`' -> { val f = s.indexOf('`', i + 1); if (f > i + 1) { conEstilo(SpanStyle(fontFamily = FontFamily.Monospace, fontSize = .92.em, background = e.codigoFondo), s.substring(i + 1, f)); i = f + 1 } else { libre.append(c); i++ } }
            (c == '*' || c == '_') && s.startsWith("$c$c", i) && (c == '*' || limiteDe(c)) -> { val f = s.indexOf("$c$c", i + 2); if (f > i + 2 && !s[i + 2].isWhitespace()) { vuelca(); val ini = length; en(s.substring(i + 2, f), e, cuenta, enlazar, base); addStyle(SpanStyle(fontWeight = FontWeight.Bold), ini, length); i = f + 2 } else { libre.append(c).append(c); i += 2 } }
            (c == '*' || c == '_') && i + 1 < n && !s[i + 1].isWhitespace() && s[i + 1] != c && (c == '*' || limiteDe(c)) -> {
                var f = s.indexOf(c, i + 1); while (f != -1 && c == '_' && f + 1 < n && s[f + 1].isLetterOrDigit()) f = s.indexOf(c, f + 1)
                if (f > i + 1 && !s[f - 1].isWhitespace()) { vuelca(); val ini = length; en(s.substring(i + 1, f), e, cuenta, enlazar, base); addStyle(SpanStyle(fontStyle = FontStyle.Italic), ini, length); i = f + 1 } else { libre.append(c); i++ }
            }
            c == '!' && s.startsWith("![", i) -> { // las imágenes no se cargan: solo se deja su texto
                val f = s.indexOf("](", i); val fin = if (f > 0) s.indexOf(')', f) else -1
                if (fin > 0) { libre.append(s.substring(i + 2, f)); i = fin + 1 } else { libre.append(c); i++ }
            }
            c == '[' -> {
                val f = s.indexOf("](", i + 1); val fin = if (f > 0) s.indexOf(')', f + 2) else -1
                if (f > 0 && fin > 0) {
                    val texto = s.substring(i + 1, f).trim(); val url = s.substring(f + 2, fin).trim().substringBefore(' ')
                    if (texto.isNotEmpty() && enlazar && dominioHttps(url) != null) { enlace(texto, url, e, cuenta); i = fin + 1 }
                    else { libre.append(texto.ifEmpty { s.substring(i, fin + 1) }); i = fin + 1 }
                } else { libre.append(c); i++ }
            }
            c == 'h' && enlazar && s.startsWith("https://", i) && limiteDe(c) -> {
                val m = soloUrl.matchAt(s, i); if (m != null) { val u = m.value.trimEnd('.', ',', ';', ':', '!', '?', '"', '\''); if (dominioHttps(u) != null) { vuelca(); enlace(u.removePrefix("https://").removeSuffix("/").take(60), u, e, cuenta, mostrarDominio = false); i += u.length } else { libre.append(c); i++ } } else { libre.append(c); i++ }
            }
            else -> { libre.append(c); i++ }
        }
    }
    vuelca()
}

private fun AnnotatedString.Builder.enlace(texto: String, url: String, e: EstiloMd, cuenta: () -> Unit, mostrarDominio: Boolean = true) {
    cuenta(); val dom = dominioHttps(url)!!
    withLink(LinkAnnotation.Clickable(url, TextLinkStyles(SpanStyle(color = e.enlace, textDecoration = TextDecoration.Underline))) { e.abre(url) }) { append(texto) }
    if (mostrarDominio && !texto.contains(dom, true)) { val ini = length; append(" ($dom)"); addStyle(SpanStyle(color = e.suave, fontSize = .88.em), ini, length) }
}

/** Para saber si un título suelto quedaría al final de un recorte: devuelve dónde cortar para no dejarlo colgando. */
internal fun sinTituloColgando(r: Renderizado, corte: Int): Int {
    val t = r.texto.text; var c = corte.coerceIn(0, t.length)
    // Un título está colgando si lo que queda tras él en el recorte es poco o nada
    for (h in r.titulos) if (h.first < c && c - h.last <= 40 && h.last >= 0) { c = minOf(c, h.first) }
    return t.substring(0, c).trimEnd().length
}

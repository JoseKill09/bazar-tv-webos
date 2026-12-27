package tv.bazar.android.tele

/** Qué hacer con Bazar TV según la versión de webOS de la tele. PROBADA: seguir sin más; SIN_PROBAR: compatible, pero aún sin probar en una tele real; BETA: webOS 4, versión beta aparte; ANTIGUA: webOS 3 o anterior, no instalar; ILEGIBLE: avisar y seguir. */
enum class Compat { PROBADA, SIN_PROBAR, BETA, ANTIGUA, ILEGIBLE }

/**
 * Los paquetes de Bazar TV que existen. Cada uno tiene su [canal] (vacío en el moderno), que entra en el texto firmado, y su índice en docs/.
 * Para añadir otro: un valor aquí y un tramo en [CompatWebos.TRAMOS]; el compilador avisa de los `when` que falten.
 */
enum class Paquete(val canal: String, val indice: String) { MODERNO("", "r.json"), WEBOS5("webos5", "r-webos5.json"), WEBOS4("webos4", "r-webos4.json") }

/** Teles con número interno de [desde] a [hasta] (null: sin tope) usan [paquete]. */
data class Tramo(val desde: Int, val hasta: Int?, val paquete: Paquete)

/** [sdk] es siempre un número ya validado (o vacío si [compat] es ILEGIBLE): nunca texto crudo de la tele. [webos] es el nombre comercial, si se conoce. */
data class VeredictoWebos(val compat: Compat, val sdk: String, val webos: Int?, /** El que toca a esta tele; null si ninguno (ANTIGUA). Con versión ilegible, el predeterminado. */ val paquete: Paquete? = null)

/** Lo que dice la tele (sdkVersion) es dato ajeno: aquí se valida antes de comparar o enseñar nada. */
object CompatWebos {
    /** Número interno (sdkVersion) -> nombre comercial de webOS. Único sitio donde se cambia la correspondencia. */
    internal val NOMBRES = mapOf(4 to 4, 5 to 5, 6 to 6, 7 to 22, 8 to 23, 9 to 24, 10 to 25, 11 to 26)
    /** Tabla de tramos: único sitio donde se decide qué paquete toca a cada número interno. 4: webos4 (beta); 5 y 6: webos5; 7 o más: el moderno. Lo que no cae en ningún tramo (3 o anterior) es ANTIGUA y no se instala. */
    internal val TRAMOS = listOf(Tramo(4, 4, Paquete.WEBOS4), Tramo(5, 6, Paquete.WEBOS5), Tramo(7, null, Paquete.MODERNO))
    /** Lo que se usa si la versión no se puede leer: no se bloquea nada. */
    internal val PREDETERMINADO = Paquete.MODERNO
    /** Desde este número interno, probado en una tele real. */
    internal const val PRIMERO_PROBADO = 11
    /** webOS mínimo que pide Bazar TV, para los textos. */
    const val WEBOS_MINIMO = 22

    /** La dirección del índice de [p], a partir de la del moderno ([base], que acaba en `r.json`). */
    fun indiceDe(base: String, p: Paquete): String = if (p == Paquete.MODERNO) base else base.substringBeforeLast('/', "").let { if (it.isEmpty()) p.indice else "$it/${p.indice}" }
    /** ¿[url] es el índice de Bazar TV de algún canal? */
    fun esIndiceDeLaTienda(base: String, url: String) = Paquete.entries.any { indiceDe(base, it) == url }

    private val FORMATO = Regex("[0-9]{1,3}(\\.[0-9]{1,3}){0,3}")
    private val CLAVE = Regex("\"sdkVersion\"\\s*:\\s*\"([^\"]*)\"")

    /** El valor de sdkVersion en lo que contestó luna-send-pub, sin validar; null si no sale. */
    fun leeSdk(salida: String): String? = CLAVE.find(salida)?.groupValues?.get(1)

    fun evalua(sdk: String?, tramos: List<Tramo> = TRAMOS): VeredictoWebos {
        val limpio = sdk?.takeIf { FORMATO.matches(it) }
        val mayor = limpio?.substringBefore('.')?.toInt() ?: 0
        if (limpio == null || mayor == 0) return VeredictoWebos(Compat.ILEGIBLE, "", null, PREDETERMINADO)
        val paquete = tramos.firstOrNull { mayor >= it.desde && (it.hasta == null || mayor <= it.hasta) }?.paquete
        return when {
            paquete == null -> VeredictoWebos(Compat.ANTIGUA, limpio, null)
            paquete == Paquete.WEBOS4 -> VeredictoWebos(Compat.BETA, limpio, NOMBRES[mayor], paquete)
            mayor < PRIMERO_PROBADO -> VeredictoWebos(Compat.SIN_PROBAR, limpio, NOMBRES[mayor], paquete)
            else -> VeredictoWebos(Compat.PROBADA, limpio, NOMBRES[mayor], paquete)
        }
    }
}

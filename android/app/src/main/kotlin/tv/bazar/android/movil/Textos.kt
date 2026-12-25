package tv.bazar.android.movil

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

/** Los textos que se enseñan salen siempre de aquí, en el idioma del móvil. Las pruebas ponen los suyos. */
interface Textos {
    fun t(@StringRes id: Int, vararg args: Any): String
    fun plural(@PluralsRes id: Int, n: Int, vararg args: Any): String
}

class TextosAndroid(private val contexto: Context) : Textos {
    override fun t(id: Int, vararg args: Any) = contexto.getString(id, *args)
    override fun plural(id: Int, n: Int, vararg args: Any) = contexto.resources.getQuantityString(id, n, *args)
}

package tv.bazar.android.red

import android.content.Context
import androidx.annotation.StringRes

/** Los textos del idioma del móvil. Aparte del Context para poder probar sin él. */
fun interface Textos { fun cadena(@StringRes id: Int, vararg args: Any): String }

class TextosDeContexto(private val contexto: Context) : Textos {
    override fun cadena(id: Int, vararg args: Any): String = contexto.getString(id, *args)
}

/** Algo que se para y se suelta para siempre (la tienda anterior, al cambiar de tele). */
interface Liberable { fun libera() }

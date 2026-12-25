package tv.bazar.android.tele

import java.io.File

data class DatosTele(val modelo: String, /** Versión de webOS para comparar con la que pide cada app; vacía si no se sabe. */ val webos: String, val root: Boolean)
data class AppTele(val id: String, val titulo: String, val version: String, val ocupa: Long)

/** Manejar la tele por SSH, sin nada instalado en ella. Una conexión que se reutiliza y se reabre sola si se corta. Las órdenes van de una en una. */
interface Mando {
    suspend fun datos(): DatosTele
    suspend fun apps(): List<AppTele>
    /** Bytes libres y totales donde se instalan las apps. */
    suspend fun espacio(): Pair<Long, Long>
    /** Envía el archivo, comprueba en la tele que llegó entero ([sha256]) y lo instala. [avisa]: parte enviada, de 0 a 1. Limpia lo enviado aunque falle. */
    suspend fun instala(id: String, ipk: File, sha256: String, avisa: (Float) -> Unit)
    suspend fun desinstala(id: String)
    suspend fun abre(id: String)
    fun cierra()
}

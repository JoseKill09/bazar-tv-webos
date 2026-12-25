package tv.bazar.android.nucleo

import java.io.File
import tv.bazar.android.tienda.ArchivoIpk
import tv.bazar.android.tienda.Categoria
import tv.bazar.android.tienda.Nivel
import tv.bazar.android.tienda.Novedades

/*
 * La tienda sin tele ni pantallas: leer repositorios, unirlos y elegir versiones. Es el mismo comportamiento que
 * fuente/servicio/{catalogo,repos,categorias,novedades,manual,ipk}.js de Bazar TV: si cambia uno, cambia el otro.
 * Todo lo que llega de fuera se trata como no fiable.
 */

data class RepoDef(val nombre: String, val url: String, val nivel: Nivel)
/** [clave] identifica el IPK dentro de su repositorio: el mismo archivo en dos repositorios son dos orígenes. [root] y [compatible] son null si no se sabe. [sha] en minúsculas, o vacía. */
data class OrigenCat(
    val clave: String, val repo: String, val repoNombre: String, val nivel: Nivel, val version: String, val ipk: String, val sha: String, val tam: Long,
    val root: Boolean?, val compatible: Boolean?, val webos: String, val soc: String, val cambios: String, val fuente: String, /** Solo la lleva la propia Bazar TV; vacía en las demás. Ver firma/Firma.kt. */ val firma: String = "", /** «dueño/nombre» si el archivo sale de un fork; vacío si no o no se sabe. */ val deFork: String = "",
)
/** [larga] es la dirección de la descripción; [larga2], el texto que ya venía. */
data class AppCat(
    val id: String, val titulo: String, val resumen: String, val icono: String, val cat: Categoria, val capturas: List<String>, val descargas: Int,
    val larga: String, val larga2: String, /** En orden de prioridad; nunca vacía. */ val origenes: List<OrigenCat>,
    /** Del robot diario (datos.json), tras [Nucleo.une]; vacío, 0 o false = no se sabe. [descargas] sale de ahí cuando lo hay. */
    val autor: String = "", val estrellas: Int = 0, /** Última señal de vida, en ms. */ val actividad: Long = 0, val archivada: Boolean = false,
    val matriz: String = "", val matrizUrl: String = "", val forks: List<String> = emptyList(), /** Descargas por versión. */ val descargasVersion: Map<String, Int> = emptyMap(),
    /** Todos sus orígenes están en la lista de rotos: solo se enseña si ya está instalada (en [origenes] siguen todos). */ val rota: Boolean = false,
)
/** Una app tal como la da un solo repositorio: siempre con un único origen. */
/** [incompleta]: algún manifiesto falló por red (no por ser inválido); se conservó su ficha anterior y conviene reintentar pronto. */
class LecturaRepo(val apps: List<AppCat>, val aviso: String = "", val incompleta: Boolean = false)

interface Nucleo {
    /** Los repositorios incluidos, en orden de prioridad. */
    val deSerie: List<RepoDef>
    /** Lanza excepción con un mensaje corto si no se puede leer. */
    suspend fun leeRepo(repo: RepoDef): LecturaRepo
    /** Igual, con la copia guardada de este repositorio: lo que falle por red conserva su ficha de [previa] y la lectura sale [LecturaRepo.incompleta]. */
    suspend fun leeRepo(repo: RepoDef, previa: LecturaRepo?): LecturaRepo = leeRepo(repo)
    /** Lee datos.json del robot (silencioso si no está o falla) y lo aplica en los próximos [une]. */
    suspend fun leeDatos() {}
    /** Un origen por VERSIÓN, la más nueva primero, con la mejor fuente de cada una; [elegido] siempre está. */
    fun porVersion(app: AppCat, elegido: OrigenCat): List<OrigenCat> = Catalogo.porVersion(app, elegido)
    /** Otros orígenes del mismo archivo (misma huella) por si [origen] está caído. */
    fun respaldos(app: AppCat, origen: OrigenCat): List<OrigenCat> = Catalogo.respaldos(app, origen)
    /** [lecturas] en orden de prioridad. [webos] es la versión de la tele, o vacía. Quita las apps para adultos de los repositorios de serie. */
    fun une(lecturas: List<Pair<RepoDef, LecturaRepo>>, webos: String): List<AppCat>
    /** La versión recomendada; [repoSeguido] manda si tiene una que sirva. Si se salta a otro repositorio, quien llama lo nota porque [OrigenCat.repo] no es el seguido. */
    fun elige(app: AppCat, repoSeguido: String? = null): OrigenCat
    /** Positivo si [a] es posterior a [b]. */
    fun compara(a: String, b: String): Int
    /** Descripción larga en texto sin formato. Nunca falla: si no se puede leer, lo que haya. */
    suspend fun descripcion(app: AppCat): String
    suspend fun novedades(app: AppCat, origen: OrigenCat, instalada: String): Novedades
    /** De una dirección (también un repositorio o una publicación de GitHub) a sus .ipk. */
    suspend fun ipkDeEnlace(url: String): List<ArchivoIpk>
    /** Descarga a [destino] y devuelve su sha256. Solo https, también tras redirecciones. Pasarse de [tope] bytes es un fallo. Cancelable. */
    suspend fun baja(url: String, destino: File, tope: Long, avisa: (hecho: Long, total: Long) -> Unit): String
    /** El id que lleva dentro el IPK, o null si no es un IPK válido. */
    fun idDelIpk(ipk: File): String?
    /** Lo que ocupará instalado, o null. */
    fun ocupara(ipk: File): Long?
}

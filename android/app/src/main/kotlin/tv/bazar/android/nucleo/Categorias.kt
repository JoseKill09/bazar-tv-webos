package tv.bazar.android.nucleo

import java.text.Normalizer
import tv.bazar.android.tienda.Categoria

/** Paso a Kotlin de fuente/servicio/categorias.js. Orden: tu corrección > lista revisada > reglas seguras > repositorio > reglas > «otras». */
internal object Categorias {
    private val ANTIGUAS = mapOf("utilidades" to "herramientas", "luces" to "personalizacion", "salvapantallas" to "personalizacion")
    private val REGLAS = linkedMapOf(
        "juegos" to "game games juego juegos arcade puzzle chess ajedrez snake tetris doom quake solitaire solitario sudoku emulator emulador retroarch emulation pong racing platformer roguelike trivia minesweeper buscaminas tres raya laberinto maze flappy breakout pacman 2048",
        "streaming" to "youtube twitch iptv streaming stream tv television channel channels canal canales vod live directo m3u stremio anime movies series peliculas vimeo tiktok kick radio podcast podcasts netflix prime disney spotify crunchyroll",
        "multimedia" to "player reproductor video videos music musica audio media photo photos foto fotos gallery galeria image viewer visor karaoke subtitle subtitles codec vlc kodi dlna lyrics camera camara",
        "servidor" to "jellyfin plex emby server servidor nas smb nfs ftp sftp webdav mqtt homeassistant domotica homebridge nextcloud immich sonarr radarr transmission torrent adguard pihole vpn tailscale wireguard zerotier docker sunshine moonlight ssh vnc remote remoto",
        "lanzadores" to "launcher lanzador home dock dashboard inicio desktop escritorio homescreen",
        "personalizacion" to "screensaver salvapantallas wallpaper fondo fondos theme themes tema temas ambilight amblight hyperion led leds splash clock reloj icons iconos cursor boot animation aurora",
        "sistema" to "system sistema root rooted settings ajustes firmware service servicio daemon telemetry adblock dns network red hbchannel homebrew installer instalador developer devmode picture calibration calibracion hdmi cec keyboard teclado mando input button buttons remap autostart inputhook update updates",
        "herramientas" to "tool tools utility utilities herramienta herramientas browser navegador calculator calculadora weather tiempo calendar calendario notes notas timer temporizador translator traductor speedtest monitor info test clipboard qr converter file files archivos manager gestor terminal",
    )
    private val PALABRAS: Map<String, String> = HashMap<String, String>().also { m -> for ((c, t) in REGLAS) for (p in t.split(' ')) m[p] = c }
    private val MARCAS = Regex("[\\u0300-\\u036f]")
    private val NO_ALFANUM = Regex("[^a-z0-9]+")

    fun palabras(s: String): List<String> = NO_ALFANUM.split(MARCAS.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "").lowercase()).filter { it.isNotEmpty() }

    class Punto(val cat: String, val puntos: Int)
    fun puntua(id: String, titulo: String, resumen: String, larga2: String): Punto? {
        val n = LinkedHashMap<String, Int>()
        val fuerte = palabras(titulo + " " + id.split('.').drop(1).joinToString(" ")).toSet()
        val flojo = palabras(resumen + " " + larga2.take(600)).toSet()
        for (p in fuerte) PALABRAS[p]?.let { n[it] = (n[it] ?: 0) + 3 }
        for (p in flojo) if (!fuerte.contains(p)) PALABRAS[p]?.let { n[it] = (n[it] ?: 0) + 1 }
        val l = n.entries.sortedByDescending { it.value }
        if (l.isEmpty() || l[0].value < 2 || (l.size > 1 && l[1].value == l[0].value)) return null // poca señal o empate
        return Punto(l[0].key, l[0].value)
    }
    private val LISTA = Categoria.values().map { it.clave }.toSet()
    private fun vale(c: String?) = c != null && c in LISTA

    /** [catRepo] es la categoría que dice el repositorio (o una antigua). Devuelve la clave y el motivo. */
    fun clasifica(id: String, titulo: String, resumen: String, larga2: String, catRepo: String, correccion: String?, tabla: Map<String, String>?): Pair<String, String> {
        if (vale(correccion)) return correccion!! to "usuario"
        if (tabla != null && tabla.containsKey(id) && vale(tabla[id])) return tabla[id]!! to "lista"
        val repo = ANTIGUAS[catRepo] ?: catRepo; val r = puntua(id, titulo, resumen, larga2)
        // «herramientas» es el cajón de sastre de muchos repositorios: una señal fuerte lo corrige
        if (vale(repo) && repo != "otras" && !(repo == "herramientas" && r != null && r.puntos >= 4)) return repo to "repositorio"
        if (r != null) return r.cat to "reglas"
        return "otras" to "sin datos"
    }
    fun clasifica(a: AppCat, correccion: Categoria?, tabla: Map<String, String>?): Categoria =
        Categoria.values().first { it.clave == clasifica(a.id, a.titulo, a.resumen, a.larga2, a.cat.clave, correccion?.clave, tabla).first }
}

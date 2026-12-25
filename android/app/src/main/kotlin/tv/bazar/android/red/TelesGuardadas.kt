package tv.bazar.android.red

import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import tv.bazar.android.R
import tv.bazar.android.gestion.baseValida
import tv.bazar.android.gestion.ipDeCasa
import tv.bazar.android.tienda.FalloTienda
import tv.bazar.android.tienda.Modo
import tv.bazar.android.tienda.TeleGuardada
import tv.bazar.android.tienda.Teles
import tv.bazar.android.tienda.Tienda
import java.io.File

/** Lo que pone el otro agente para el modo sin Bazar TV en la tele (SSH desde el móvil). */
interface FabricaMovil {
    /** Pide la llave, comprueba que abre la tele y la guarda. Devuelve el nombre de la tele. */
    suspend fun conecta(ip: String, clave: String): String
    fun tienda(ip: String): Tienda
    fun olvida(ip: String)
}

/**
 * La tele con la que trabaja la app, guardada en [carpeta] (que no entra en copias de seguridad). Del modo TELE se guarda el token, cifrado con [cofre];
 * del modo MOVIL, solo la IP y el nombre (la llave va en el cofre de la [fabrica]). Cada modo guarda lo suyo y cambiar de uno a otro no borra el otro.
 * [direccionAnterior] es lo que guardaba la app antigua: se ofrece como [ultimaBase], nunca como conectada, porque no tenía token.
 */
class TelesGuardadas(
    private val carpeta: File, private val textos: Textos, private val cofre: Cofre, private val archivos: Archivos, private val fabrica: FabricaMovil? = null,
    private val direccionAnterior: () -> String? = { null }, private val valida: (String) -> Boolean = ::baseValida, private val ipValida: (String) -> Boolean = ::ipDeCasa,
    private val nombreMovil: String = "Android", private val ritmo: Ritmo = Ritmo(), private val puertos: Iterable<Int> = 8788..8797,
) : Teles {
    private val msgs = Mensajes(textos)
    private val archivo = File(carpeta, "teles.json")
    private val cerrojo = Mutex()
    private class Tele(val ip: String, val base: String, val nombre: String, val token: String?)
    private var guardada = mutableMapOf<Modo, Tele>()
    private var modo: Modo? = null
    private var ultima: String? = null

    private val _actual = MutableStateFlow<TeleGuardada?>(null)
    override val actual: StateFlow<TeleGuardada?> = _actual
    private val _tienda = MutableStateFlow<Tienda?>(null)
    override val tienda: StateFlow<Tienda?> = _tienda

    /** La última dirección que se usó (también la de la app antigua), para ofrecerla al emparejar. No es una tele conectada. */
    val ultimaBase: String? get() = ultima?.takeIf(valida) ?: direccionAnterior()?.takeIf(valida)

    init { carga() }

    private fun ipDe(base: String) = base.removePrefix("http://").substringBefore(':')

    // ---- disco
    private fun carga() {
        val j = try { JSONObject(archivo.readText()) } catch (e: Exception) { return }
        ultima = j.optString("ultima").takeIf { it.isNotEmpty() }
        j.optJSONObject("tele")?.let { t ->
            val base = t.optString("base"); val ip = ipDe(base)
            val token = t.optString("token").takeIf { it.isNotEmpty() }?.let { cofre.descifra(Base64.decode(it, Base64.NO_WRAP), ip.toByteArray()) }?.toString(Charsets.UTF_8)
            if (valida(base) && token != null) guardada[Modo.TELE] = Tele(ip, base, t.optString("nombre").take(80), token)
            else if (valida(base)) ultima = ultima ?: base // la clave se perdió o el archivo cambió: hay que emparejar otra vez
        }
        j.optJSONObject("movil")?.let { m -> val ip = m.optString("ip"); if (ipValida(ip) && fabrica != null) guardada[Modo.MOVIL] = Tele(ip, "", m.optString("nombre").take(80), null) }
        modo = j.optString("modo").let { m -> Modo.entries.firstOrNull { it.name == m } }?.takeIf { it in guardada }
        modo?.let { activa(it) }
    }

    private fun escribe() {
        val j = JSONObject().put("modo", modo?.name ?: "").put("ultima", ultima ?: "")
        guardada[Modo.TELE]?.let { t -> j.put("tele", JSONObject().put("base", t.base).put("nombre", t.nombre).put("token", Base64.encodeToString(cofre.cifra(t.token!!.toByteArray(), t.ip.toByteArray()), Base64.NO_WRAP))) }
        guardada[Modo.MOVIL]?.let { t -> j.put("movil", JSONObject().put("ip", t.ip).put("nombre", t.nombre)) }
        carpeta.mkdirs()
        val tmp = File(carpeta, "teles.json.tmp"); tmp.writeText(j.toString()); if (!tmp.renameTo(archivo)) { archivo.delete(); tmp.renameTo(archivo) }
    }

    // ---- la tienda en uso
    private fun suelta() {
        val t = _tienda.value; _tienda.value = null; _actual.value = null
        t?.para(); (t as? Liberable)?.libera()
    }

    private fun activa(m: Modo) {
        val t = guardada.getValue(m); suelta()
        val tienda = when (m) {
            Modo.TELE -> TiendaTele(textos, t.base, t.token!!, archivos, valida, { b -> alCambiarBase(t.ip, b) }, ritmo, puertos)
            Modo.MOVIL -> fabrica!!.tienda(t.ip)
        }
        modo = m; _tienda.value = tienda; _actual.value = TeleGuardada(t.ip, t.nombre, m)
    }

    private fun alCambiarBase(ip: String, base: String) {
        // Solo el mismo aparato: una IP distinta no hereda el token
        val t = guardada[Modo.TELE] ?: return
        if (t.ip != ip || ipDe(base) != ip || !valida(base)) return
        guardada[Modo.TELE] = Tele(t.ip, base, t.nombre, t.token); ultima = base; runCatching { escribe() }
    }

    // ---- Teles
    override suspend fun vincula(base: String, codigo: String?, pin: String?) = cerrojo.withLock {
        require((codigo != null) != (pin != null)) { "codigo o pin, no los dos" }
        if (!valida(base)) throw msgs.direccion()
        val c = Cliente(base, null, msgs, valida)
        if (c.esAntigua()) throw FalloTienda(textos.cadena(R.string.red_actualiza)) // antes de gastar el código
        val datos = JSONObject().put("nombre", nombreMovil)
        if (codigo != null) datos.put("codigo", codigo) else datos.put("pin", pin)
        val r = c.manda("vincular", datos)
        val token = r.optString("token").takeIf { it.length in 20..200 && it.all { ch -> ch.isLetterOrDigit() || ch == '-' || ch == '_' } } ?: throw msgs.ilegible()
        val nombre = try { Cliente(base, token, msgs, valida).obtiene("estado").optJSONObject("info")?.optString("modelName").orEmpty().take(80) } catch (e: FalloTienda) { "" }
        val ip = ipDe(base)
        ultima = base; fija(Modo.TELE, Tele(ip, base, nombre.ifEmpty { "TV" }, token))
    }

    override suspend fun conectaPorClave(ip: String, clave: String) = cerrojo.withLock {
        val f = fabrica ?: throw FalloTienda(textos.cadena(R.string.red_actualiza))
        if (!ipValida(ip)) throw msgs.direccion()
        val nombre = f.conecta(ip, clave)
        fija(Modo.MOVIL, Tele(ip, "", nombre.take(80).ifEmpty { "TV" }, null))
    }

    /** Lo guarda en disco antes de usarlo: si no se puede escribir, todo queda como estaba. */
    private fun fija(m: Modo, t: Tele) {
        val antes = guardada[m]; val modoAntes = modo; val ultimaAntes = ultima
        guardada[m] = t; modo = m
        try { escribe() } catch (e: java.io.IOException) {
            if (antes != null) guardada[m] = antes else guardada.remove(m); modo = modoAntes; ultima = ultimaAntes
            throw FalloTienda(msgs.general())
        }
        activa(m)
    }

    /** Vuelve a una tele ya guardada del otro modo, sin pedir nada. false si de ese modo no hay nada. */
    fun usa(m: Modo): Boolean { if (m !in guardada) return false; activa(m); runCatching { escribe() }; return true }

    /** Lo que hay guardado de cada modo, aunque ahora no se esté usando. */
    fun guardadas(): Map<Modo, TeleGuardada> = guardada.mapValues { TeleGuardada(it.value.ip, it.value.nombre, it.key) }

    override fun olvida() {
        val m = modo ?: return
        val t = guardada.remove(m)
        suelta(); modo = null
        if (m == Modo.MOVIL && t != null) fabrica?.olvida(t.ip)
        runCatching { escribe() }
    }

    override fun toString() = "TelesGuardadas(${_actual.value})"
}

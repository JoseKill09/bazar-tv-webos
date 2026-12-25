package tv.bazar.android.actualiza

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/** Instala un APK ya verificado. Devuelve null si Android lo aceptó, o el motivo del fallo. [alConfirmar] se avisa si Android pide confirmar. */
interface Instalador {
    suspend fun instala(archivo: File, a: Anuncio, sha: String, alConfirmar: () -> Unit): FalloAct?
}

/** Lo que cuenta el sistema sobre una sesión. */
internal sealed interface Respuesta {
    data object Confirmando : Respuesta
    data object Hecho : Respuesta
    class Mal(val estado: Int, val mensaje: String) : Respuesta
}

internal fun motivoDe(estado: Int, mensaje: String): FalloAct = when (estado) {
    PackageInstaller.STATUS_FAILURE_ABORTED -> FalloAct.CANCELADO
    PackageInstaller.STATUS_FAILURE_STORAGE -> FalloAct.SIN_ESPACIO
    PackageInstaller.STATUS_FAILURE_BLOCKED -> FalloAct.BLOQUEADO
    PackageInstaller.STATUS_FAILURE_INCOMPATIBLE, PackageInstaller.STATUS_FAILURE_CONFLICT -> if (mensaje.contains("SIGNATURE", true)) FalloAct.CERTIFICADO else FalloAct.INCOMPATIBLE
    PackageInstaller.STATUS_FAILURE_INVALID -> FalloAct.PAQUETE
    else -> if (mensaje.contains("VERIFICATION", true) || mensaje.contains("protect", true)) FalloAct.BLOQUEADO else FalloAct.OTRO
}

/** Recibe lo que dice el sistema. Una sesión que no es nuestra se ignora. */
internal object Resultados {
    private val canales = ConcurrentHashMap<Int, Channel<Respuesta>>()
    fun espera(sesion: Int): Channel<Respuesta> = Channel<Respuesta>(Channel.UNLIMITED).also { canales[sesion] = it }
    fun olvida(sesion: Int) { canales.remove(sesion)?.close() }

    @Suppress("DEPRECATION")
    fun llega(ctx: Context, i: Intent) {
        val id = i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        val canal = canales[id] ?: return
        when (val st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val c: Intent? = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else i.getParcelableExtra(Intent.EXTRA_INTENT)
                // Solo se lanza si es una pantalla del sistema: el intent viene dentro de otro y no debe poder llevar a una app ajena
                val sistema = c != null && ctx.packageManager.resolveActivity(c, 0)?.activityInfo?.applicationInfo?.let { it.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0 } == true
                if (!sistema) { canal.trySend(Respuesta.Mal(PackageInstaller.STATUS_FAILURE_BLOCKED, "")); return }
                try { ctx.startActivity(c!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); canal.trySend(Respuesta.Confirmando) }
                catch (e: Exception) { canal.trySend(Respuesta.Mal(PackageInstaller.STATUS_FAILURE_BLOCKED, "")) }
            }
            PackageInstaller.STATUS_SUCCESS -> canal.trySend(Respuesta.Hecho)
            else -> canal.trySend(Respuesta.Mal(st, i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: ""))
        }
    }
}

/** Declarado en el manifest, sin exportar: solo el instalador del sistema tiene el PendingIntent explícito que apunta aquí. */
class ResultadoInstalacion : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) = Resultados.llega(c, i)
}

/** PackageInstaller con sesión. Copia el archivo ya verificado y vuelve a comprobar su sha256 mientras lo copia. */
class InstaladorSistema(private val ctx: Context) : Instalador {
    private fun pendiente(sesion: Int): IntentSender {
        val i = Intent(ctx, ResultadoInstalacion::class.java).setAction("tv.bazar.android.INSTALACION") // explícito: va a nuestro receptor y a nadie más
        // Mutable porque el sistema le añade estado, sesión y el intent de confirmación; seguro por ser explícito, del receptor no exportado y filtrado por sesión
        val m = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(ctx, sesion, i, PendingIntent.FLAG_UPDATE_CURRENT or m).intentSender
    }

    override suspend fun instala(archivo: File, a: Anuncio, sha: String, alConfirmar: () -> Unit): FalloAct? {
        val pi = ctx.packageManager.packageInstaller
        val p = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName); setSize(archivo.length())
            // Con el permiso UPDATE_PACKAGES_WITHOUT_USER_ACTION, una app que se actualiza a sí misma no necesita confirmación (si Android lo permite)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            if (Build.VERSION.SDK_INT >= 33) setPackageSource(PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE)
        }
        val id = pi.createSession(p)
        val canal = Resultados.espera(id)
        try {
            pi.openSession(id).use { s ->
                val d = MessageDigest.getInstance("SHA-256")
                s.openWrite("bazar-tv.apk", 0, archivo.length()).use { o ->
                    archivo.inputStream().use { i -> val b = ByteArray(64 * 1024); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n); o.write(b, 0, n) } }
                    s.fsync(o)
                }
                if (hex(d.digest()) != sha) return FalloAct.FIRMA
                s.commit(pendiente(id))
            }
            for (r in canal) when (r) {
                Respuesta.Confirmando -> alConfirmar()
                Respuesta.Hecho -> return null
                is Respuesta.Mal -> return motivoDe(r.estado, r.mensaje)
            }
            return FalloAct.OTRO
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            return if (e.message?.contains("ENOSPC") == true || e.message?.contains("No space left") == true) FalloAct.SIN_ESPACIO else FalloAct.OTRO
        } finally { Resultados.olvida(id); runCatching { pi.abandonSession(id) } }
    }
}

/** El actualizador de toda la app. Se crea una vez (por ejemplo en Montaje) y se comparte. */
object Actualiza {
    @Volatile private var unico: Actualizador? = null
    fun deLaApp(ctx: Context, ocupado: () -> Boolean, indice: String? = null): Actualizador = unico ?: synchronized(this) {
        unico ?: Actualizador(
            ctx.applicationContext, Config.paraApp(ctx, indice), tv.bazar.android.firma.Firma.deLaApp(ctx), PaquetesSistema(ctx.applicationContext), InstaladorSistema(ctx.applicationContext), ocupado,
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate),
        ).also { unico = it }
    }
}

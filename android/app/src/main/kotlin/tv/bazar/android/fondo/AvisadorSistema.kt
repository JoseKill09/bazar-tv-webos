package tv.bazar.android.fondo

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import tv.bazar.android.Principal
import tv.bazar.android.R
import java.net.Inet4Address
import java.net.InetAddress

fun permisoDeAvisos(c: Context) = Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

/** Notificaciones reales. Un canal por función; en la pantalla de bloqueo solo sale el nombre de la app y una frase genérica. */
class AvisadorSistema(private val c: Context) : Avisador {
    private val nm get() = c.getSystemService(NotificationManager::class.java)

    private fun canal(k: Canal) {
        val (nombre, imp) = when (k) { Canal.SESION -> R.string.fon_canal_sesion to NotificationManager.IMPORTANCE_DEFAULT; Canal.NOVEDADES -> R.string.fon_canal_novedades to NotificationManager.IMPORTANCE_LOW; Canal.BORRADAS -> R.string.fon_canal_borradas to NotificationManager.IMPORTANCE_DEFAULT }
        nm.createNotificationChannel(NotificationChannel(k.clave, c.getString(nombre), imp).apply { lockscreenVisibility = Notification.VISIBILITY_PRIVATE; setShowBadge(false) })
    }

    override fun avisa(aviso: Aviso) {
        if (!permisoDeAvisos(c) || !nm.areNotificationsEnabled()) return
        val k = aviso.tipo.canal; canal(k)
        val (titulo, texto) = textos(aviso)
        // Explícito (clase propia) e inmutable
        val toque = PendingIntent.getActivity(c, k.id, Intent(c, Principal::class.java).putExtra(EXTRA_DESTINO, aviso.tipo.destino).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val publico = Notification.Builder(c, k.clave).setSmallIcon(R.mipmap.icono).setContentTitle(c.getString(R.string.app)).setContentText(c.getString(R.string.fon_publico)).build()
        nm.notify(k.id, Notification.Builder(c, k.clave).setSmallIcon(R.mipmap.icono).setContentTitle(titulo).setContentText(texto).setStyle(Notification.BigTextStyle().bigText(texto))
            .setContentIntent(toque).setAutoCancel(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(publico).setCategory(Notification.CATEGORY_STATUS).build())
    }
    override fun quita(canal: Canal) = nm.cancel(canal.id)

    private fun textos(a: Aviso): Pair<String, String> {
        val r = c.resources
        return when (a.tipo) {
            TipoAviso.SESION_FALLA -> r.getString(R.string.fon_av_falla_t) to r.getString(R.string.fon_av_falla)
            TipoAviso.SESION_RECHAZADA -> r.getString(R.string.fon_av_rechazada_t) to r.getString(R.string.fon_av_rechazada)
            TipoAviso.SESION_POCA -> r.getString(R.string.fon_av_poca_t) to r.getQuantityString(R.plurals.fon_av_poca, a.n, a.n)
            TipoAviso.ACTUALIZAR -> r.getQuantityString(R.plurals.fon_av_act_t, a.n, a.n) to (a.nombres.joinToString(", ") + if (a.n > a.nombres.size) r.getString(R.string.fon_y_mas) else "")
            TipoAviso.BORRADAS_MODO -> r.getString(R.string.fon_av_modo_t) to r.getString(R.string.fon_av_modo)
            TipoAviso.BORRADAS_APPS -> r.getString(R.string.fon_av_apps_t) to r.getString(R.string.fon_av_apps)
        }
    }
}

/** wifi + la tele en la misma red local que el móvil. Sin datos móviles ni VPN. */
class RedCasaSistema(private val c: Context) : RedCasa {
    override fun enCasa(ip: String): Boolean {
        val cm = c.getSystemService(ConnectivityManager::class.java); val red = cm.activeNetwork ?: return false
        if (cm.getNetworkCapabilities(red)?.let { it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !it.hasTransport(NetworkCapabilities.TRANSPORT_VPN) } != true) return false
        val destino = runCatching { InetAddress.getByName(ip) as? Inet4Address }.getOrNull()?.takeIf { ip.matches(Regex("\\d{1,3}(\\.\\d{1,3}){3}")) } ?: return false
        return cm.getLinkProperties(red)?.linkAddresses.orEmpty().any { la -> (la.address as? Inet4Address)?.let { mismaSubred(it.address, la.prefixLength, destino.address) } == true }
    }
}

fun mismaSubred(a: ByteArray, prefijo: Int, b: ByteArray): Boolean {
    if (a.size != 4 || b.size != 4 || prefijo !in 8..32) return false
    var bits = prefijo; for (i in 0 until 4) { val m = if (bits >= 8) 0xFF else if (bits > 0) (0xFF shl (8 - bits)) and 0xFF else 0; if ((a[i].toInt() and m) != (b[i].toInt() and m)) return false; bits = (bits - 8).coerceAtLeast(0) }
    return true
}

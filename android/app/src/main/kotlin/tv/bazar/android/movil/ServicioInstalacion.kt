package tv.bazar.android.movil

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.PowerManager
import android.provider.OpenableColumns
import android.net.Uri
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tv.bazar.android.R
import tv.bazar.android.tienda.Fase
import tv.bazar.android.tienda.Tienda

/**
 * Mantiene viva la instalación con la pantalla apagada. Solo existe mientras haya cola: nace con la primera tarea y se va con la última.
 *
 * Tipo dataSync: lo que hace es descargar un archivo y subirlo a otro equipo, que es justo lo que Android define para él. connectedDevice exige
 * permisos de Bluetooth, NFC, USB o IR (o CHANGE_WIFI_STATE) y está pensado para accesorios que se mantienen conectados, no para una transferencia.
 * dataSync tiene un tope de 6 horas por día en Android 15: una cola normal dura minutos, y si llegara al tope [onTimeout] la para sin romper nada.
 * Sin permiso de notificaciones el servicio funciona igual: solo no se ve el aviso en el panel.
 */
class ServicioInstalacion : Service() {
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var siguiendo: Job? = null
    private var cpu: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null
    private var nacido = 0L

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        val t = tienda
        if (i?.action == CANCELAR) { val n = i.getIntExtra(N, -1); if (t != null) ambito.launch(Dispatchers.Default) { runCatching { t.cancela(n) } }; return START_NOT_STICKY }
        canal()
        val primera = aviso(null, null)
        // Android exige llamar a startForeground aunque luego no haya nada que hacer
        if (android.os.Build.VERSION.SDK_INT >= 29) startForeground(NOTIF, primera, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(NOTIF, primera)
        if (t == null) { stopSelf(); return START_NOT_STICKY }
        if (siguiendo?.isActive != true) { nacido = System.currentTimeMillis(); bloquea(); siguiendo = ambito.launch { sigue(t) } }
        return START_NOT_STICKY
    }

    private suspend fun sigue(t: Tienda) {
        t.estado.collect { e ->
            if (e.tareas.isEmpty() || System.currentTimeMillis() - nacido > TOPE_MS) { stopSelf(); return@collect }
            bloquea()
            getSystemService(NotificationManager::class.java).notify(NOTIF, aviso(t, e.tareas.firstOrNull { it.fase != Fase.ESPERA } ?: e.tareas.first(), e.tareas.size))
        }
    }

    private fun canal() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CANAL, getString(R.string.mov_canal), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
    }

    private fun aviso(t: Tienda?, tarea: tv.bazar.android.tienda.Tarea?, total: Int = 1): Notification {
        val b = NotificationCompat.Builder(this, CANAL).setSmallIcon(android.R.drawable.stat_sys_download).setOngoing(true).setOnlyAlertOnce(true).setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW).setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (tarea == null) return b.setContentTitle(getString(R.string.mov_notif_preparando)).setProgress(0, 0, true).build()
        val fase = getString(when (tarea.fase) { Fase.ESPERA -> R.string.mov_fase_espera; Fase.DESCARGANDO -> R.string.mov_fase_descargando; Fase.COMPROBANDO -> R.string.mov_fase_comprobando; Fase.QUITANDO -> R.string.mov_fase_quitando; else -> R.string.mov_fase_instalando })
        b.setContentTitle(getString(if (tarea.quita) R.string.mov_notif_quitando else R.string.mov_notif_instalando, tarea.titulo))
        b.setContentText(if (total > 1) fase + " · " + resources.getQuantityString(R.plurals.mov_notif_mas, total - 1, total - 1) else fase)
        if (tarea.fase == Fase.DESCARGANDO && tarea.pct > 0) b.setProgress(100, tarea.pct, false) else b.setProgress(0, 0, true)
        packageManager.getLaunchIntentForPackage(packageName)?.let { b.setContentIntent(PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)) }
        if (tarea.cancelable) b.addAction(0, getString(R.string.mov_cancelar), PendingIntent.getService(this, tarea.n, Intent(this, ServicioInstalacion::class.java).setAction(CANCELAR).putExtra(N, tarea.n), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        return b.build()
    }

    /** CPU y Wi-Fi despiertos mientras dure la cola, con tope: el WakeLock se renueva solo mientras haya trabajo y deja de hacerlo pasado [TOPE_MS]. */
    @Suppress("DEPRECATION")
    private fun bloquea() {
        if (cpu == null) cpu = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bazar:instalacion").apply { setReferenceCounted(false) }
        cpu?.acquire(10 * 60_000L)
        if (wifi == null) wifi = applicationContext.getSystemService(WifiManager::class.java)?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "bazar:instalacion")?.apply { setReferenceCounted(false) }
        if (wifi?.isHeld != true) wifi?.acquire()
    }

    override fun onTimeout(startId: Int, fgsType: Int) { stopSelf() }

    override fun onDestroy() {
        siguiendo?.cancel(); ambito.cancel()
        runCatching { if (cpu?.isHeld == true) cpu?.release() }; runCatching { if (wifi?.isHeld == true) wifi?.release() }
        super.onDestroy()
    }

    companion object {
        private const val CANAL = "instalacion"; private const val NOTIF = 4101; private const val CANCELAR = "tv.bazar.android.movil.CANCELAR"; private const val N = "n"
        private const val TOPE_MS = 3 * 3600_000L
        /** La tienda a la que sigue el servicio: es del mismo proceso, no hace falta enlazarse. */
        @Volatile internal var tienda: Tienda? = null
    }
}

/** El enlace real con [ServicioInstalacion]. Si Android no deja arrancarlo (app en segundo plano sin permiso), la cola sigue igual sin él. */
class PlanoAndroid(private val contexto: Context) : SegundoPlano {
    override fun enMarcha(tienda: Tienda) {
        ServicioInstalacion.tienda = tienda
        try { contexto.startForegroundService(Intent(contexto, ServicioInstalacion::class.java)) } catch (e: Exception) { /* sin servicio, pero la cola sigue mientras viva el proceso */ }
    }
    override fun parado() { ServicioInstalacion.tienda = null; runCatching { contexto.stopService(Intent(contexto, ServicioInstalacion::class.java)) } }
}

/** Lee un archivo que eligió la persona (documento del sistema) sin pedir permisos de almacenamiento. */
class LectorUri(private val contexto: Context) : LectorArchivo {
    override fun abre(uri: Uri): LectorArchivo.Entrada {
        var nombre = ""; var tam = -1L
        runCatching { contexto.contentResolver.query(uri, null, null, null, null)?.use { c -> if (c.moveToFirst()) {
            c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { nombre = c.getString(it).orEmpty() }
            c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { tam = c.getLong(it) } } } }
        val e = contexto.contentResolver.openInputStream(uri) ?: throw java.io.IOException("No se pudo abrir el archivo")
        return LectorArchivo.Entrada(e, tam, nombre.ifEmpty { uri.lastPathSegment.orEmpty() })
    }
}

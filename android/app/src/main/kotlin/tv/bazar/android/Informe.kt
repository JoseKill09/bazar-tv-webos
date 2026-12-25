package tv.bazar.android

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Si la app se cierra sola, deja escrito por qué y lo enseña al volver a abrirla. Se queda en el móvil: solo sale si la persona lo copia. */
object Informe {
    private fun archivo(c: Context) = File(c.noBackupFilesDir, "cierre.txt")

    fun vigila(c: Context) {
        val anterior = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { hilo, e ->
            try { archivo(c).writeText("Hilo: ${hilo.name}\n" + e.stackTraceToString().take(14_000)) } catch (_: Throwable) {}
            anterior?.uncaughtException(hilo, e)
        }
    }

    /** Lo ocurrido desde la última vez que se miró, o null. Cada cierre se enseña una sola vez. */
    fun pendiente(c: Context): String? {
        val f = archivo(c); val pila = if (f.exists()) runCatching { f.readText() }.getOrNull().also { f.delete() } else null
        val prefs = c.getSharedPreferences("cierres", Context.MODE_PRIVATE); val visto = prefs.getLong("visto", 0)
        prefs.edit().putLong("visto", System.currentTimeMillis()).apply()
        val sistema = if (Build.VERSION.SDK_INT >= 30) runCatching { delSistema(c, visto) }.getOrDefault("") else ""
        if (pila == null && sistema.isEmpty()) return null
        val v = runCatching { c.packageManager.getPackageInfo(c.packageName, 0) }.getOrNull()
        @Suppress("DEPRECATION") return "Bazar TV ${v?.versionName} (${v?.versionCode}) · Android ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL}\n$sistema\n${pila.orEmpty()}".trim()
    }

    @androidx.annotation.RequiresApi(30)
    private fun delSistema(c: Context, desde: Long): String {
        val motivos = mapOf(ApplicationExitInfo.REASON_CRASH to "fallo", ApplicationExitInfo.REASON_CRASH_NATIVE to "fallo nativo", ApplicationExitInfo.REASON_ANR to "no respondía",
            ApplicationExitInfo.REASON_LOW_MEMORY to "sin memoria", ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE to "gasto excesivo", ApplicationExitInfo.REASON_INITIALIZATION_FAILURE to "no arrancó")
        return c.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(c.packageName, 0, 8)
            .filter { it.timestamp > desde && it.reason in motivos }
            .joinToString("\n") { i ->
                val traza = if (i.reason == ApplicationExitInfo.REASON_ANR) runCatching { i.traceInputStream?.bufferedReader()?.use { r -> r.readText().substringAfter("\"main\"", "").take(3500) } }.getOrNull().orEmpty() else ""
                "${SimpleDateFormat("dd/MM HH:mm:ss", Locale.ROOT).format(Date(i.timestamp))} · ${motivos[i.reason]} · ${i.description.orEmpty().take(300)} · ${i.pss / 1024} MB" + if (traza.isEmpty()) "" else "\n$traza"
            }
    }
}

@Composable
fun AvisoCierre() {
    val c = LocalContext.current; var texto by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { texto = withContext(Dispatchers.IO) { runCatching { Informe.pendiente(c.applicationContext) }.getOrNull() } }
    val t = texto ?: return
    AlertDialog(
        { texto = null }, title = { Text(stringResource(R.string.inf_titulo)) },
        text = { Text(stringResource(R.string.inf_texto) + "\n\n" + t.take(1500), Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodySmall) },
        confirmButton = { TextButton({ c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Bazar TV", t)); texto = null }) { Text(stringResource(R.string.inf_copiar)) } },
        dismissButton = { TextButton({ texto = null }) { Text(stringResource(R.string.inf_cerrar)) } },
    )
}

package tv.bazar.android

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import androidx.activity.SystemBarStyle
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.toArgb
import tv.bazar.android.tema.Aspecto
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.bazar.android.marco.DESTINOS
import tv.bazar.android.marco.esIpkAceptable
import tv.bazar.android.marco.uriDeIntent
import tv.bazar.android.tema.Tema

/** Extra del intent explícito que abre una pestaña: actualizar, misapps o avisos. */
const val EXTRA_PESTANA = "tv.bazar.android.PESTANA"

class Principal : ComponentActivity() {
    /** El .ipk que otra app nos ha dado y aún no se ha enseñado; vive lo que la actividad. */
    private var entrante by mutableStateOf<Uri?>(null)
    /** La pestaña que pidió una notificación, hasta que la tienda la abre. */
    private var destino by mutableStateOf<String?>(null)

    override fun onCreate(estado: Bundle?) {
        super.onCreate(estado)
        // El aspecto se lee antes de pintar nada: así no hay un cuadro con el color equivocado al abrir
        Aspecto.carga(this)
        aplicaAspecto()
        lifecycleScope.launch { snapshotFlow { Aspecto.paleta.fondo to Aspecto.oscuro }.collect { aplicaAspecto() } }
        // Al volver de recientes o recrearse, el intent es el mismo de antes: no se procesa otra vez
        if (estado == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) { recibe(intent); destino = destinoDe(intent) }
        setContent { Tema { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Montaje(entrante, { entrante = null }, destino) { destino = null }; AvisoCierre() } } }
    }

    /** Fondo de la ventana y barras del sistema (iconos claros u oscuros) según el aspecto vigente. */
    private fun aplicaAspecto() {
        val oscuro = Aspecto.oscuro
        window.setBackgroundDrawable(ColorDrawable(Aspecto.paleta.fondo.toArgb()))
        enableEdgeToEdge(
            statusBarStyle = if (oscuro) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = if (oscuro) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= 29) { window.isNavigationBarContrastEnforced = false; window.isStatusBarContrastEnforced = false }
    }

    override fun onConfigurationChanged(nueva: Configuration) { super.onConfigurationChanged(nueva); Aspecto.actualizaSistema(this) }
    override fun onResume() { super.onResume(); Aspecto.actualizaSistema(this) }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recibe(intent)
        destino = destinoDe(intent)
    }

    /** Solo un valor de la lista cerrada, y solo en un intent explícito (el de una notificación propia): lo demás se ignora. */
    private fun destinoDe(intent: Intent): String? = intent.takeIf { it.component != null }?.getStringExtra(EXTRA_PESTANA)?.takeIf { it in DESTINOS }

    private fun recibe(intent: Intent) {
        val uri = uriDeIntent(intent, packageName) ?: return
        // Un intent nunca se tiene en cuenta hasta comprobar el nombre y el tamaño, y luego solo lleva a la pantalla donde la persona confirma
        lifecycleScope.launch { if (withContext(Dispatchers.IO) { esIpkAceptable(applicationContext, uri) }) entrante = uri }
    }
}

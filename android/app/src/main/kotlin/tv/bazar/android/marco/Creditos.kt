package tv.bazar.android.marco

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.bazar.android.R
import tv.bazar.android.tema.Aspecto
import tv.bazar.android.tienda.Tarjeta

/** Una biblioteca que va dentro del APK. [textos] son archivos de assets/licencias, en orden: primero los avisos de copyright y luego la licencia. */
internal class Biblioteca(val nombre: String, val uso: Int, val licencia: String, val textos: List<String>, val url: String)

/** Lo que `:app:dependencies --configuration releaseRuntimeClasspath` mete en el APK y pide aviso. Si cambia una dependencia, cambia esta lista. */
internal val BIBLIOTECAS = listOf(
    Biblioteca("Jetpack Compose y AndroidX", R.string.mar_lic_androidx, "Apache-2.0", listOf("avisos/androidx.txt", "apache-2.0.txt"), "https://developer.android.com/jetpack"),
    Biblioteca("Kotlin y kotlinx.coroutines", R.string.mar_lic_kotlin, "Apache-2.0", listOf("avisos/kotlin.txt", "apache-2.0.txt"), "https://github.com/Kotlin"),
    Biblioteca("JSch (mwiede)", R.string.mar_lic_jsch, "BSD / ISC", listOf("jsch.txt"), "https://github.com/mwiede/jsch"),
    Biblioteca("Coil", R.string.mar_lic_coil, "Apache-2.0", listOf("avisos/coil.txt", "apache-2.0.txt"), "https://github.com/coil-kt/coil"),
    Biblioteca("OkHttp", R.string.mar_lic_okhttp, "Apache-2.0", listOf("avisos/okhttp.txt", "apache-2.0.txt"), "https://github.com/square/okhttp"),
    Biblioteca("Okio", R.string.mar_lic_okio, "Apache-2.0", listOf("avisos/okio.txt", "apache-2.0.txt"), "https://github.com/square/okio"),
    Biblioteca("AndroidSVG", R.string.mar_lic_svg, "Apache-2.0", listOf("avisos/svg.txt", "apache-2.0.txt"), "https://github.com/BigBadaboom/androidsvg"),
    Biblioteca("Accompanist Drawable Painter", R.string.mar_lic_accompanist, "Apache-2.0", listOf("avisos/accompanist.txt", "apache-2.0.txt"), "https://github.com/google/accompanist"),
    Biblioteca("ZXing", R.string.mar_lic_zxing, "Apache-2.0", listOf("avisos/zxing.txt", "apache-2.0.txt"), "https://github.com/zxing/zxing"),
    Biblioteca("ZXing Android Embedded", R.string.mar_lic_zxingae, "Apache-2.0", listOf("avisos/zxingae.txt", "apache-2.0.txt"), "https://github.com/journeyapps/zxing-android-embedded"),
    Biblioteca("Guava ListenableFuture", R.string.mar_lic_guava, "Apache-2.0", listOf("avisos/guava.txt", "apache-2.0.txt"), "https://github.com/google/guava"),
    Biblioteca("Exo 2", R.string.mar_lic_exo, "SIL OFL 1.1", listOf("ofl-exo2.txt"), "https://github.com/googlefonts/Exo-2.0"),
    Biblioteca("Bazar TV", R.string.mar_lic_bazar, "GPL-3.0", listOf("gpl-3.0.txt"), CODIGO_FUENTE),
)

/** Solo se abre lo que empieza por https://. */
internal fun abreHttps(contexto: android.content.Context, url: String) { if (url.startsWith("https://")) runCatching { contexto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }

private class Gracias(val nombre: String, val detalle: Int, val url: String?)
private val GRACIAS = listOf(
    Gracias("webosbrew y Homebrew Channel", R.string.mar_gra_webosbrew, "https://www.webosbrew.org/"),
    Gracias("webOS Dev Manager", R.string.mar_gra_devmanager, "https://github.com/webosbrew/dev-manager-desktop"),
    Gracias("Dev Mode Forever (lennylxx)", R.string.mar_gra_forever, null),
)

@Composable
internal fun Creditos(margen: PaddingValues, alLicencia: (Int) -> Unit) {
    val contexto = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(margen).padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(18.dp)) {
        Text(stringResource(R.string.mar_cred_autoria), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.mar_cred_apps), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
        Seccion(R.string.mar_cred_gracias) {
            Tarjeta(Modifier.fillMaxWidth()) {
                Column {
                    for (g in GRACIAS) Fila(g.nombre, stringResource(g.detalle), g.url != null) { g.url?.let { abreHttps(contexto, it) } }
                    Fila(stringResource(R.string.mar_gra_autores), stringResource(R.string.mar_gra_autores_det), false) {}
                }
            }
            Text(stringResource(R.string.mar_cred_aviso), Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        // Lo que la ley pide conservar, sin protagonismo
        Seccion(R.string.mar_cred_licencias) {
            Text(stringResource(R.string.mar_cred_licencias_sub), Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            Tarjeta(Modifier.fillMaxWidth()) { Column { BIBLIOTECAS.forEachIndexed { i, b -> Fila(b.nombre, b.licencia, true) { alLicencia(i) } } } }
        }
    }
}

@Composable
private fun Seccion(titulo: Int, contenido: @Composable () -> Unit) = Column {
    Text(stringResource(titulo), Modifier.semantics { heading() }.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
    contenido()
}

@Composable
private fun Fila(titulo: String, detalle: String, pulsable: Boolean, al: () -> Unit) {
    val base = if (pulsable) Modifier.clickable(role = Role.Button, onClick = al) else Modifier
    Row(base.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(titulo, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
            Text(detalle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        if (pulsable) Icon(Ico.Sigue, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** El texto completo de la licencia, tal como viene de su proyecto. Se lee del APK, sin internet. */
@Composable
internal fun Licencia(i: Int, margen: PaddingValues) {
    val b = BIBLIOTECAS[i]; val contexto = LocalContext.current
    val texto by produceState<String?>(null, i) {
        value = withContext(Dispatchers.IO) { b.textos.joinToString("\n\n") { n -> runCatching { contexto.assets.open("licencias/$n").bufferedReader().use { it.readText().trim() } }.getOrDefault("") } }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(margen).padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp)) {
        Text(b.nombre, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(b.uso), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
        if (b.url.startsWith("https://")) Row(Modifier.clickable(role = Role.Button) { abreHttps(contexto, b.url) }.heightIn(min = 48.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Icon(Ico.Fuera, null, Modifier.size(20.dp), tint = Aspecto.paleta.acento); Text(b.url.removePrefix("https://"), color = Aspecto.paleta.acento, style = MaterialTheme.typography.bodyMedium)
        }
        Text(texto.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
    }
}

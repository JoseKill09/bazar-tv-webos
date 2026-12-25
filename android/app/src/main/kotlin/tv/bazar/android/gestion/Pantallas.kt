package tv.bazar.android.gestion

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.bazar.android.R
import tv.bazar.android.tele.PIDE_RED_LOCAL

internal enum class AvisoCamara { SIN_PERMISO, SIN_CAMARA }

private val FormaBoton = RoundedCornerShape(16.dp)

// ---------- Piezas

/** Dibujo arriba y botones abajo, a mano del pulgar; en pantallas anchas, el dibujo a un lado. Si no cabe, se desplaza. */
@Composable
private fun Lienzo(escena: Escena, contenido: @Composable ColumnScope.() -> Unit, botones: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.safeDrawing)) {
        val alto = maxHeight
        if (maxWidth >= 600.dp) Row(Modifier.fillMaxSize().padding(horizontal = 32.dp), Arrangement.spacedBy(32.dp), Alignment.CenterVertically) {
            Dibujo(escena, Modifier.weight(1f))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).heightIn(min = alto).padding(vertical = 20.dp), Arrangement.Center) {
                Column(Modifier.widthIn(max = 480.dp)) { contenido(); Spacer(Modifier.height(24.dp)); botones() }
            }
        } else Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = alto).padding(horizontal = 24.dp, vertical = 16.dp), Arrangement.SpaceBetween,
        ) {
            Spacer(Modifier) // reparte el alto que sobre por encima y por debajo del contenido
            Column(Modifier.fillMaxWidth()) {
                Dibujo(escena, Modifier.align(Alignment.CenterHorizontally).padding(bottom = if (alto >= 700.dp) 28.dp else 16.dp))
                contenido()
            }
            Column(Modifier.fillMaxWidth().padding(top = 24.dp)) { botones() }
        }
    }
}

/** Lo que en los textos va entre ** se destaca: son los nombres que hay que buscar en la tele. */
@Composable
private fun destacado(@StringRes id: Int) = buildAnnotatedString {
    val fuerte = SpanStyle(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight(650))
    stringResource(id).split("**").forEachIndexed { i, t -> if (i % 2 == 1) withStyle(fuerte) { append(t) } else append(t) }
}

@Composable
private fun Titulo(@StringRes id: Int) = Text(stringResource(id), Modifier.semantics { heading() }, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineMedium)

@Composable
private fun Cuerpo(@StringRes id: Int, modifier: Modifier = Modifier) =
    Text(destacado(id), modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)

@Composable
private fun Principal(@StringRes id: Int, icono: ImageVector? = null, al: () -> Unit) = Boton(id, icono, ButtonDefaults.buttonColors(), al)

@Composable
private fun Segundo(@StringRes id: Int, icono: ImageVector? = null, al: () -> Unit) =
    Boton(id, icono, ButtonDefaults.buttonColors(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer), al)

@Composable
private fun Boton(@StringRes id: Int, icono: ImageVector?, colores: ButtonColors, al: () -> Unit) =
    Button(al, Modifier.fillMaxWidth().padding(bottom = 10.dp).heightIn(min = 56.dp), shape = FormaBoton, colors = colores, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        if (icono != null) { Icon(icono, null, Modifier.size(24.dp)); Spacer(Modifier.width(10.dp)) }
        Text(stringResource(id), Modifier.weight(1f, fill = false), textAlign = TextAlign.Center)
    }

@Composable
private fun Enlace(@StringRes id: Int, al: () -> Unit) = TextButton(al, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = FormaBoton) {
    Text(stringResource(id), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// ---------- Pantallas

@Composable
internal fun Conectar(aviso: AvisoCamara?, alEscanear: () -> Unit, alPin: () -> Unit, alInstalar: () -> Unit, alAjustes: () -> Unit, alVolver: (() -> Unit)?) = Lienzo(
    Escena.CODIGO,
    contenido = {
        Titulo(R.string.g_titulo)
        Cuerpo(R.string.g_pasos)
        if (aviso != null) Column(Modifier.fillMaxWidth().padding(top = 16.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = if (aviso == AvisoCamara.SIN_PERMISO) 4.dp else 14.dp)) {
            Text(
                stringResource(if (aviso == AvisoCamara.SIN_PERMISO) R.string.g_sin_permiso else R.string.g_sin_camara), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium,
            )
            if (aviso == AvisoCamara.SIN_PERMISO) TextButton(alAjustes, Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.g_ajustes)) }
        }
    },
    botones = {
        Principal(R.string.g_escanear, Iconos.Qr, alEscanear)
        Segundo(R.string.g_pin, al = alPin)
        if (alVolver != null) Enlace(R.string.g_volver_tele, alVolver)
        Enlace(R.string.g_sin_instalar, alInstalar)
    },
)

@Composable
internal fun Buscando(alAMano: () -> Unit, alCancelar: () -> Unit) = Lienzo(
    Escena.BUSCANDO,
    contenido = {
        Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) { Titulo(R.string.g_buscando); Cuerpo(R.string.g_buscando_sub) }
    },
    botones = { Segundo(R.string.g_a_mano, al = alAMano); Enlace(R.string.g_cancelar, alCancelar) },
)

@Composable
internal fun Elegir(bases: List<String>, cambiada: Boolean, alElegir: (String) -> Unit, alBuscar: () -> Unit, alAMano: () -> Unit) = Lienzo(
    Escena.CODIGO,
    contenido = {
        Titulo(if (cambiada) R.string.g_cambiada else R.string.g_elegir)
        Cuerpo(if (cambiada) R.string.g_cambiada_sub else R.string.g_elegir_sub)
        Column(Modifier.padding(top = 20.dp).clip(RoundedCornerShape(20.dp)), Arrangement.spacedBy(2.dp)) {
            for (b in bases) Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).clickable(role = Role.Button) { alElegir(b) }.heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
            ) {
                Icon(Iconos.Tele, null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.g_tele, ipDe(b)), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
                Icon(Iconos.Sigue, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    },
    botones = { Segundo(R.string.g_buscar_otra_vez, al = alBuscar); Enlace(R.string.g_a_mano, alAMano) },
)

@Composable
internal fun Ninguna(alBuscar: () -> Unit, alAMano: () -> Unit, alVolver: () -> Unit) = Lienzo(
    Escena.APAGADA,
    contenido = {
        Titulo(R.string.g_ninguna)
        Column(Modifier.padding(top = 16.dp), Arrangement.spacedBy(12.dp)) {
            for (id in listOfNotNull(R.string.g_rev_encendida, R.string.g_rev_abierta, R.string.g_rev_conexion, R.string.g_rev_wifi, R.string.g_rev_permiso.takeIf { PIDE_RED_LOCAL })) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Iconos.Hecho, null, Modifier.padding(top = 2.dp).size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Text(destacado(id), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
            }
        }
    },
    botones = { Principal(R.string.g_buscar_otra_vez, al = alBuscar); Segundo(R.string.g_a_mano, al = alAMano); Enlace(R.string.g_volver, alVolver) },
)

@Composable
internal fun AMano(alConectar: (String) -> Unit, alVolver: () -> Unit) {
    var texto by rememberSaveable { mutableStateOf("") }
    var mal by rememberSaveable { mutableStateOf(false) }
    val envia = { val b = baseDeTexto(texto); if (b != null) alConectar(b) else mal = true }
    Lienzo(
        Escena.CODIGO,
        contenido = {
            Titulo(R.string.g_mano_titulo)
            Cuerpo(R.string.g_mano_sub)
            OutlinedTextField(
                texto, { texto = it.take(40); mal = false }, Modifier.fillMaxWidth().padding(top = 20.dp), singleLine = true, isError = mal, shape = RoundedCornerShape(12.dp),
                textStyle = MaterialTheme.typography.titleLarge, label = { Text(stringResource(R.string.g_mano_campo)) },
                supportingText = { Text(stringResource(if (mal) R.string.g_mano_mal else R.string.g_mano_ejemplo), style = MaterialTheme.typography.bodySmall) },
                // Teclado de direcciones: el numérico de algunos móviles no tiene punto
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { envia() }),
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant),
            )
        },
        botones = { Principal(R.string.g_conectar, al = envia); Enlace(R.string.g_volver, alVolver) },
    )
}

@Composable
internal fun PedirPin(base: String, alEnviar: (String) -> Unit, alVolver: () -> Unit) {
    // Solo en memoria: es de un solo uso y no debe acabar en el estado guardado
    var pin by remember { mutableStateOf("") }
    val lista = pin.length == LARGO_PIN
    val envia = { if (lista) alEnviar(pin) }
    Lienzo(
        Escena.CODIGO,
        contenido = {
            Titulo(R.string.mar_pin_titulo)
            Cuerpo(R.string.mar_pin_sub)
            Text(stringResource(R.string.g_tele, ipDe(base)), Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(
                pin, { pin = limpiaPin(it) }, Modifier.fillMaxWidth().padding(top = 16.dp), singleLine = true, shape = RoundedCornerShape(12.dp),
                textStyle = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum", letterSpacing = 6.sp, textAlign = TextAlign.Center), label = { Text(stringResource(R.string.mar_pin_campo)) },
                supportingText = { Text(stringResource(R.string.mar_pin_ayuda, pin.length, LARGO_PIN), style = MaterialTheme.typography.bodySmall) },
                // Teclado numérico sin sugerencias ni memoria: es un secreto
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { envia() }),
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant),
            )
        },
        botones = {
            Button(envia, Modifier.fillMaxWidth().padding(bottom = 10.dp).heightIn(min = 56.dp), enabled = lista, shape = FormaBoton) { Text(stringResource(R.string.g_conectar), textAlign = TextAlign.Center) }
            Enlace(R.string.g_volver, alVolver)
        },
    )
}

@Composable
internal fun Fallo(p: Pantalla.Fallo, alReintentar: () -> Unit, alOtra: () -> Unit, alActualizar: (() -> Unit)? = null) = Lienzo(
    Escena.APAGADA,
    contenido = {
        Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            Titulo(R.string.mar_vincula_titulo)
            Text(p.mensaje, Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
        }
        Text(stringResource(R.string.g_tele, ipDe(p.base)), Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    },
    botones = { if (alActualizar != null) { Principal(R.string.g_actualizar_bazar, Iconos.Recargar, alActualizar); Enlace(R.string.g_reintentar, alReintentar) } else Principal(R.string.g_reintentar, Iconos.Recargar, alReintentar); Enlace(R.string.g_otra, alOtra) },
)

@Composable
internal fun Cargando(ip: String) = Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
    Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator()
        Text(stringResource(R.string.g_conectando), Modifier.padding(top = 20.dp), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(ip, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

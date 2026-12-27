package tv.bazar.android.asistente

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.bazar.android.R
import tv.bazar.android.tele.PIDE_RED_LOCAL
import tv.bazar.android.tele.Fallo
import tv.bazar.android.tele.Fase
import tv.bazar.android.tele.Compat
import tv.bazar.android.tele.CompatWebos
import tv.bazar.android.tele.VeredictoWebos
import tv.bazar.android.tema.Aspecto

private const val WEB_LG = "https://webostv.developer.lge.com"

@Composable
fun PantallaBazar(m: Modelo, alConectar: () -> Unit) = Pagina(stringResource(R.string.as_bazar_titulo), stringResource(R.string.as_bazar_texto), { DibujoBazar(it) }) {
    BotonFuerte(stringResource(R.string.as_bazar_no)) { m.sigue() }
    BotonSuave(stringResource(R.string.as_bazar_si), alConectar)
}

@Composable
fun PantallaModo(m: Modelo) = Pagina(stringResource(R.string.as_modo_titulo), stringResource(R.string.as_modo_texto), { DibujoTienesModo(it) }) {
    BotonFuerte(stringResource(R.string.as_modo_no)) { m.tieneModo(false) }
    BotonSuave(stringResource(R.string.as_modo_si)) { m.tieneModo(true) }
}

@Composable
fun PantallaCuenta(m: Modelo) {
    val contexto = LocalContext.current
    var abierta by rememberSaveable { mutableStateOf(false) }
    var sinNavegador by rememberSaveable { mutableStateOf(false) }
    val abre = {
        try { contexto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(WEB_LG))); abierta = true; sinNavegador = false } catch (_: Exception) { sinNavegador = true }
    }
    Pagina(stringResource(R.string.as_cuenta_titulo), stringResource(R.string.as_cuenta_texto), { DibujoCuenta(it) }, if (!sinNavegador) null else { { Aviso(stringResource(R.string.as_cuenta_sin_navegador)) } }) {
        // Cuando ya se ha ido a la web, lo principal pasa a ser seguir
        if (abierta) { BotonFuerte(stringResource(R.string.as_cuenta_hecha)) { m.sigue() }; BotonSuave(stringResource(R.string.as_cuenta_otra_vez), abre) }
        else { BotonFuerte(stringResource(R.string.as_cuenta_abrir), alPulsar = abre); BotonSuave(stringResource(R.string.as_cuenta_tengo)) { m.sigue() } }
    }
}

@Composable
fun PantallaTienda(m: Modelo) = Pagina(stringResource(R.string.as_tienda_titulo), stringResource(R.string.as_tienda_texto), { DibujoTienda(it) }) { BotonFuerte(stringResource(R.string.as_tienda_hecho)) { m.sigue() } }

@Composable
fun PantallaActivar(m: Modelo) = Pagina(stringResource(R.string.as_activar_titulo), stringResource(R.string.as_activar_texto), { DibujoActivar(it) }) { BotonFuerte(stringResource(R.string.as_activar_hecho)) { m.sigue() } }

@Composable
fun PantallaVolver(m: Modelo) = Pagina(stringResource(R.string.as_volver_titulo), stringResource(R.string.as_volver_texto), { DibujoVolver(it) }) { BotonFuerte(stringResource(R.string.as_volver_hecho)) { m.sigue() } }

@Composable
fun PantallaKeyServer(m: Modelo) {
    val tele = m.encontrada
    Pagina(stringResource(R.string.as_key_titulo), stringResource(R.string.as_key_texto), { DibujoKeyServer(tele != null, it) }, {
        EstadoBusqueda(tele != null, if (m.dormidas.isEmpty()) stringResource(R.string.as_key_buscando) else stringResource(R.string.as_key_dormida, m.dormidas.joinToString(", ")))
    }) {
        if (tele == null) BotonSuave(stringResource(R.string.as_key_a_mano)) { m.escribeAMano() }
        else if (m.espera) BotonFuerte(stringResource(R.string.as_continuar)) { m.elige(tele) }
    }
}

@Composable
private fun EstadoBusqueda(encontrada: Boolean, buscando: String) {
    val fondo by animateColorAsState(if (encontrada) Aspecto.paleta.acento else Aspecto.paleta.acento.copy(alpha = 0f), label = "fondo")
    // Mientras busca no lleva fondo, para que no parezca un botón
    val margen by animateDpAsState(if (encontrada) 12.dp else 0.dp, label = "margen")
    val tinta by animateColorAsState(if (encontrada) Aspecto.paleta.sobreAcento else Aspecto.paleta.acento, label = "tinta")
    Row(Modifier.background(fondo, RoundedCornerShape(28.dp)).heightIn(min = 56.dp).padding(start = margen, end = 22.dp, top = 8.dp, bottom = 8.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
        if (encontrada) Visto(tinta, Modifier.padding(6.dp).size(24.dp)) else Radar(tinta, Modifier.size(36.dp))
        Spacer(Modifier.width(10.dp))
        Text(if (encontrada) stringResource(R.string.as_key_encontrada) else buscando, style = MaterialTheme.typography.titleMedium, color = tinta)
    }
}

@Composable
fun PantallaNoAparece(m: Modelo) = Pagina(stringResource(R.string.as_key_no_titulo), stringResource(R.string.as_key_no_texto), { DibujoNoAparece(it) }, {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (t in listOfNotNull(R.string.as_key_no_wifi, R.string.as_key_no_server, R.string.as_key_no_abierta, R.string.as_key_no_vpn, R.string.as_key_no_permiso.takeIf { PIDE_RED_LOCAL })) Row {
            Box(Modifier.padding(top = 8.sp.enDp()).size(9.dp).background(Aspecto.paleta.acento, RoundedCornerShape(3.dp))); Spacer(Modifier.width(14.dp))
            Text(stringResource(t), style = MaterialTheme.typography.titleMedium)
        }
    }
    Spacer(Modifier.height(18.dp))
    EstadoBusqueda(false, stringResource(R.string.as_key_sigo))
}, apretada = true) { BotonSuave(stringResource(R.string.as_key_a_mano)) { m.escribeAMano() } }

@Composable
fun PantallaVarias(m: Modelo) = Pagina(stringResource(R.string.as_varias_titulo), stringResource(R.string.as_varias_texto), { DibujoVarias(it) }) {
    for (ip in m.teles) BotonSuave(stringResource(R.string.as_varias_tele, ip)) { m.elige(ip) }
}

@Composable
fun PantallaIp(m: Modelo) {
    val foco = LocalFocusManager.current
    Pagina(stringResource(R.string.as_ip_titulo), stringResource(R.string.as_ip_texto), { DibujoIp(it) }, {
        val fallo = m.errorIp?.let { stringResource(when (it) { ErrorIp.MAL_ESCRITA -> R.string.as_ip_mal; ErrorIp.FUERA_DE_CASA -> R.string.as_ip_fuera; ErrorIp.NO_RESPONDE -> R.string.as_ip_no_responde }) }
        OutlinedTextField(m.ip, m::cambiaIp, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.as_ip_etiqueta)) }, placeholder = { Text("192.168.1.50") }, isError = fallo != null,
            supportingText = fallo?.let { { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) } }, textStyle = MaterialTheme.typography.titleLarge, singleLine = true, shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { foco.clearFocus(); m.conectaIp() })
    }) { BotonFuerte(stringResource(if (m.probando) R.string.as_ip_probando else R.string.as_ip_conectar), !m.probando && m.ip.isNotEmpty()) { foco.clearFocus(); m.conectaIp() } }
}

@Composable
fun PantallaClave(m: Modelo) {
    val foco = LocalFocusManager.current
    val portapapeles = LocalClipboardManager.current
    var pegadoMal by rememberSaveable { mutableStateOf(false) }
    val lista = m.clave.length == LARGO_CLAVE
    val instala = { if (lista) { foco.clearFocus(); m.continuaClave() } }
    Pagina(stringResource(R.string.as_clave_titulo), stringResource(R.string.as_clave_texto), { DibujoClave(m.clave, it) }, {
        // El hueco de «Pegar» se queda al desaparecer: nada se mueve al empezar a escribir
        Box(Modifier.fillMaxWidth()) {
            CampoClave(m.clave, { pegadoMal = false; m.cambiaClave(it) }, Modifier.padding(bottom = 48.dp), instala)
            if (m.clave.isEmpty()) BotonTexto(stringResource(R.string.as_clave_pegar), Modifier.align(Alignment.BottomEnd)) {
                val t = limpiaClave(portapapeles.getText()?.text.orEmpty())
                pegadoMal = t.length != LARGO_CLAVE; if (!pegadoMal) m.cambiaClave(t)
            }
        }
        if (pegadoMal) Aviso(stringResource(R.string.as_clave_pegar_mal))
        if (m.conectando) { Spacer(Modifier.height(8.dp)); EstadoBusqueda(false, stringResource(R.string.mar_conectando_tele)) }
    }, apretada = true) {
        val boton = when (m.objetivo) { Objetivo.ELEGIR -> R.string.as_continuar; Objetivo.SOLO_MOVIL -> R.string.mar_conectar_movil; Objetivo.CON_BAZAR -> R.string.as_clave_instalar }
        BotonFuerte(stringResource(boton), lista && !m.conectando, instala)
    }
}

/** Las dos formas de usarla, explicadas en dos líneas cada una; la primera, la recomendada, no instala nada en la tele. */
@Composable
fun PantallaElegir(m: Modelo) = Pagina(stringResource(R.string.mar_elegir_titulo), null, { DibujoElegir(it) }, if (m.conectando) { { EstadoBusqueda(false, stringResource(R.string.mar_conectando_tele)) } } else null) {
    Opcion(R.string.mar_elegir_movil, R.string.mar_elegir_movil_det, true, !m.conectando) { m.soloMovil() }
    Opcion(R.string.mar_elegir_bazar, R.string.mar_elegir_bazar_det, false, !m.conectando) { m.instala() }
}

@Composable
private fun Opcion(@androidx.annotation.StringRes titulo: Int, @androidx.annotation.StringRes detalle: Int, recomendada: Boolean, activo: Boolean, al: () -> Unit) {
    val forma = RoundedCornerShape(18.dp)
    Column(
        Modifier.fillMaxWidth().alpha(if (activo) 1f else .5f).clip(forma).background(if (recomendada) Aspecto.paleta.acentoSuave else Aspecto.paleta.bloque).border(if (recomendada) 2.dp else 1.dp, if (recomendada) Aspecto.paleta.acento else Aspecto.paleta.linea, forma)
            .clickable(enabled = activo, role = Role.Button, onClick = al).heightIn(min = 72.dp).padding(16.dp),
        Arrangement.spacedBy(4.dp),
    ) {
        if (recomendada) Text(stringResource(R.string.mar_recomendada), color = Aspecto.paleta.acento, style = MaterialTheme.typography.labelMedium)
        Text(stringResource(titulo), color = Aspecto.paleta.texto, style = MaterialTheme.typography.titleLarge)
        Text(stringResource(detalle), color = Aspecto.paleta.suave, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun PantallaFalloTienda(m: Modelo, v: Vista.ErrorTienda) {
    val pideClave = v.tipo == tv.bazar.android.tienda.FalloTienda.Tipo.CLAVE
    Pagina(stringResource(R.string.mar_conex_titulo), v.mensaje, { DibujoFallo(Fallo.SIN_RESPUESTA, it) }) {
        BotonFuerte(stringResource(if (pideClave) R.string.mar_revisar_clave else R.string.as_reintentar)) { if (pideClave) m.atras() else m.soloMovil() }
        if (!pideClave) BotonSuave(stringResource(R.string.mar_revisar_clave)) { m.atras() }
    }
}

@Composable
fun PantallaInstalando(m: Modelo) {
    val fase = m.avance?.fase; val parte = m.avance?.parte?.coerceIn(0f, 1f)
    Pagina(stringResource(R.string.as_inst_titulo), stringResource(R.string.as_inst_texto), { DibujoInstalando(fase, parte, m.completa, it) }, {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (f in Fase.entries) RenglonFase(f, estadoDe(f, fase, m.completa), parte.takeIf { f == fase })
            m.nota?.let { NotaWebos(it) }
        }
    }) { if (!m.completa) BotonTexto(stringResource(R.string.as_inst_salir)) { m.atras() } }
}

@Composable
private fun RenglonFase(fase: Fase, estado: EstadoFase, parte: Float?) {
    val color by animateColorAsState(when (estado) { EstadoFase.PENDIENTE -> Aspecto.paleta.suave.copy(alpha = .75f); else -> Aspecto.paleta.texto }, label = "fase")
    val dicho = stringResource(when (estado) { EstadoFase.HECHA -> R.string.as_inst_hecho; EstadoFase.EN_CURSO -> R.string.as_inst_ahora; EstadoFase.PENDIENTE -> R.string.as_inst_pendiente })
    val nombre = stringResource(when (fase) { Fase.CLAVE -> R.string.as_inst_clave; Fase.DESCARGAR -> R.string.as_inst_descargar; Fase.ENVIAR -> R.string.as_inst_enviar; Fase.INSTALAR -> R.string.as_inst_instalar })
    val lleno by animateFloatAsState(parte ?: 0f, muelle(), label = "parte")
    // TalkBack avisa al cambiar de fase, no con cada tanto por ciento
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { stateDescription = dicho; if (estado == EstadoFase.EN_CURSO) liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.Top) {
        Box(Modifier.width(28.dp).height(26.sp.enDp().coerceAtLeast(28.dp)), Alignment.Center) {
            when (estado) {
                EstadoFase.HECHA -> Box(Modifier.size(24.dp).background(Aspecto.paleta.acento, RoundedCornerShape(50)), Alignment.Center) { Visto(Aspecto.paleta.sobreAcento, Modifier.size(15.dp)) }
                EstadoFase.EN_CURSO -> Radar(Aspecto.paleta.acento, Modifier.size(28.dp))
                EstadoFase.PENDIENTE -> Box(Modifier.size(20.dp).border(2.dp, Aspecto.paleta.linea, RoundedCornerShape(50)))
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row { TextoEntero(nombre, if (estado == EstadoFase.EN_CURSO) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium, Modifier.weight(1f).padding(end = 8.dp), color)
                if (parte != null) Text("${(parte * 100).toInt()} %", Modifier.clearAndSetSemantics { testTag = "parte-${(parte * 100).toInt()}" }, style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"), color = Aspecto.paleta.acento) }
            if (estado == EstadoFase.EN_CURSO) {
                Spacer(Modifier.height(8.dp))
                val barra = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).clearAndSetSemantics { }
                if (parte != null) LinearProgressIndicator({ lleno }, barra, Aspecto.paleta.acento, Aspecto.paleta.linea, StrokeCap.Round, 0.dp) { } else LinearProgressIndicator(barra, Aspecto.paleta.acento, Aspecto.paleta.linea, StrokeCap.Round)
            }
        }
    }
}

@Composable
fun PantallaListo(nota: VeredictoWebos?, alConectar: () -> Unit) = Pagina(stringResource(R.string.as_listo_titulo), stringResource(R.string.as_listo_texto), { DibujoListo(it) }, {
    val pasos = listOf(R.string.as_listo_ajustes, R.string.as_listo_tu_tele, R.string.as_listo_activo).map { stringResource(it) }
    Text(pasos.joinToString("  →\u00A0"), style = MaterialTheme.typography.titleLarge, color = Aspecto.paleta.acento)
    nota?.let { Spacer(Modifier.height(18.dp)); NotaWebos(it) }
    Spacer(Modifier.height(18.dp)); NotaKeyServer()
}) { BotonFuerte(stringResource(R.string.as_listo_conectar), alPulsar = alConectar) }

/** Una línea, sin alarma: la instalación sigue. SIN_PROBAR dice qué webOS es; BETA, que es una versión beta; ILEGIBLE, que no se pudo leer. */
@Composable
private fun NotaWebos(v: VeredictoWebos) = Text(
    when (v.compat) {
        Compat.SIN_PROBAR -> stringResource(R.string.as_nota_sin_probar, v.webos ?: 0, v.sdk)
        Compat.BETA -> stringResource(R.string.as_nota_beta, v.sdk)
        else -> stringResource(R.string.as_nota_ilegible, CompatWebos.WEBOS_MINIMO)
    },
    Modifier.fillMaxWidth().background(Aspecto.paleta.bloque, RoundedCornerShape(14.dp)).padding(14.dp), style = MaterialTheme.typography.bodyMedium, color = Aspecto.paleta.suave)

/** Al acabar, en los dos caminos: mientras Key Server está encendido, cualquiera de la red puede pedir la llave cifrada. */
@Composable
private fun NotaKeyServer() = Column(Modifier.fillMaxWidth().background(Aspecto.paleta.bloque, RoundedCornerShape(14.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(stringResource(R.string.mar_key_apagar), style = MaterialTheme.typography.titleMedium, color = Aspecto.paleta.texto)
    Text(stringResource(R.string.mar_key_motivo), style = MaterialTheme.typography.bodyMedium, color = Aspecto.paleta.suave)
}

/** El final de «Solo el móvil»: no se ha instalado nada en la tele. */
@Composable
fun PantallaListoMovil(alHecho: () -> Unit) = Pagina(stringResource(R.string.mar_listo_movil_titulo), stringResource(R.string.mar_listo_movil_texto), { DibujoElegir(it) }, { NotaKeyServer() }) {
    BotonFuerte(stringResource(R.string.mar_listo_hecho), alPulsar = alHecho)
}

@Composable
fun PantallaFallo(m: Modelo, fallo: Fallo, detalle: String) {
    val (titulo, texto, boton) = when (fallo) {
        Fallo.SIN_RESPUESTA -> Triple(R.string.as_fallo_sin_respuesta_titulo, R.string.as_fallo_sin_respuesta_texto, R.string.as_fallo_sin_respuesta_boton)
        Fallo.CLAVE_INCORRECTA -> Triple(R.string.as_fallo_clave_titulo, R.string.as_fallo_clave_texto, R.string.as_fallo_clave_boton)
        Fallo.SIN_INTERNET -> Triple(R.string.as_fallo_internet_titulo, R.string.as_fallo_internet_texto, R.string.as_reintentar)
        Fallo.SERVIDOR -> Triple(R.string.as_fallo_servidor_titulo, R.string.as_fallo_servidor_texto, R.string.as_reintentar)
        Fallo.HUELLA -> Triple(R.string.as_fallo_huella_titulo, R.string.as_fallo_huella_texto, R.string.as_fallo_huella_boton)
        Fallo.ENVIO -> Triple(R.string.as_fallo_envio_titulo, R.string.as_fallo_envio_texto, R.string.as_fallo_envio_boton)
        Fallo.RECHAZADA -> Triple(R.string.as_fallo_rechazada_titulo, R.string.as_fallo_rechazada_texto, R.string.as_fallo_rechazada_boton)
        Fallo.TELE_ANTIGUA -> Triple(R.string.as_fallo_antigua_titulo, R.string.as_fallo_antigua_texto, R.string.as_fallo_antigua_boton)
        Fallo.SIN_VERSION -> Triple(R.string.as_fallo_sin_version_titulo, R.string.as_fallo_sin_version_texto, R.string.as_fallo_antigua_boton)
    }
    // En TELE_ANTIGUA el detalle es solo el número de versión, ya validado: va dentro del texto, no en el desplegable
    val antigua = fallo == Fallo.TELE_ANTIGUA
    Pagina(stringResource(titulo), if (antigua) stringResource(texto, detalle) else stringResource(texto), { DibujoFallo(fallo, it) }, if (detalle.isBlank() || antigua) null else { { Detalle(detalle) } }) { BotonFuerte(stringResource(boton)) { m.arregla(fallo) } }
}

@Composable
private fun Detalle(detalle: String) {
    var abierto by rememberSaveable { mutableStateOf(false) }
    val giro by animateFloatAsState(if (abierto) 1f else 0f, muelle(), label = "giro")
    val estado = stringResource(if (abierto) R.string.as_fallo_cerrar else R.string.as_fallo_abrir)
    Row(Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = estado, role = Role.Button) { abierto = !abierto }.heightIn(min = 48.dp).padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.as_fallo_detalle), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium, color = Aspecto.paleta.suave)
        Spacer(Modifier.width(10.dp))
        Canvas(Modifier.size(12.dp)) { val y = size.height * (.3f + .4f * giro); val z = size.height * (.7f - .4f * giro); drawLine(Aspecto.paleta.suave, Offset(0f, y), Offset(size.width / 2, z), 2.dp.toPx(), StrokeCap.Round); drawLine(Aspecto.paleta.suave, Offset(size.width, y), Offset(size.width / 2, z), 2.dp.toPx(), StrokeCap.Round) }
    }
    AnimatedVisibility(abierto) {
        SelectionContainer { Text(detalle, Modifier.fillMaxWidth().background(Aspecto.paleta.bloque, RoundedCornerShape(10.dp)).padding(14.dp), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = Aspecto.paleta.suave) }
    }
}

@Composable
private fun Aviso(texto: String) = Text(texto, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)

@Composable
private fun Visto(color: Color, modifier: Modifier) = Canvas(modifier) {
    val p = Path().apply { moveTo(size.width * .1f, size.height * .55f); lineTo(size.width * .38f, size.height * .82f); lineTo(size.width * .9f, size.height * .2f) }
    drawPath(p, color, style = Stroke(size.width * .16f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

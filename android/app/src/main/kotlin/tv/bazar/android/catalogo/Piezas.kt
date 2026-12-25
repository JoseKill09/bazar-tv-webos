package tv.bazar.android.catalogo

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import tv.bazar.android.R
import tv.bazar.android.tema.LocalPaleta
import tv.bazar.android.tienda.Avisos
import tv.bazar.android.tienda.Categoria
import tv.bazar.android.tienda.Fase
import tv.bazar.android.tienda.FalloTienda
import tv.bazar.android.tienda.LocalAvisos
import tv.bazar.android.tienda.Tarea


internal fun mensajeDe(c: Context, e: Exception) = (e as? FalloTienda)?.message?.takeIf { it.isNotBlank() } ?: c.getString(R.string.cat_error)

/** Lanza una acción contra la tienda y dice el resultado abajo: lo que salió bien o lo que falló. */
internal class Acciones(private val alcance: CoroutineScope) {
    lateinit var c: Context; lateinit var avisos: Avisos; var reconecta: tv.bazar.android.marco.Reconectar? = null
    fun lanza(ok: Int? = null, bloque: suspend () -> Unit): Job = alcance.launch {
        try { bloque(); ok?.let { avisos.di(c.getString(it), false) } } catch (e: CancellationException) { throw e } catch (e: Exception) { avisos.di(mensajeDe(c, e), true); (e as? FalloTienda)?.let { reconecta?.pide(it.tipo) } }
    }
}
@Composable
internal fun recuerdaAcciones(): Acciones {
    val c = LocalContext.current; val avisos = LocalAvisos.current; val reconecta = tv.bazar.android.marco.LocalReconectar.current; val alcance = rememberCoroutineScope(); val a = remember { Acciones(alcance) }
    return a.also { SideEffect { it.c = c; it.avisos = avisos; it.reconecta = reconecta } }
}

internal fun nombreDe(c: Context, cat: Categoria) = c.getString(when (cat) {
    Categoria.HERRAMIENTAS -> R.string.cat_c_herramientas; Categoria.MULTIMEDIA -> R.string.cat_c_multimedia; Categoria.STREAMING -> R.string.cat_c_streaming
    Categoria.JUEGOS -> R.string.cat_c_juegos; Categoria.SERVIDOR -> R.string.cat_c_servidor; Categoria.LANZADORES -> R.string.cat_c_lanzadores
    Categoria.PERSONALIZACION -> R.string.cat_c_personalizacion; Categoria.SISTEMA -> R.string.cat_c_sistema; Categoria.OTRAS -> R.string.cat_c_otras
})
@Composable internal fun nombreDe(cat: Categoria) = nombreDe(LocalContext.current, cat)

/** Lo que está haciendo la tele con una app, en palabras. */
@Composable
internal fun textoFase(t: Tarea) = when (t.fase) {
    Fase.ESPERA -> stringResource(R.string.cat_p_cola)
    Fase.DESCARGANDO -> if (t.pct > 0) stringResource(R.string.cat_p_descargando, t.pct) else stringResource(R.string.cat_p_descargando0)
    Fase.COMPROBANDO -> stringResource(R.string.cat_p_comprobando)
    Fase.QUITANDO -> stringResource(R.string.cat_p_quitando)
    else -> stringResource(R.string.cat_p_instalando)
}

/** Una etiqueta pequeña: Nueva, Fork, No compatible. */
@Composable
internal fun Pastilla(texto: String, tinta: Color, modifier: Modifier = Modifier) =
    Text(texto, modifier.border(1.dp, tinta.copy(alpha = .55f), RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 1.dp), color = tinta, style = MaterialTheme.typography.labelSmall)

/** Categorías y filtros: la zona que se toca mide 48 dp aunque la píldora sea más baja. */
@Composable
internal fun Chip(texto: String, puesto: Boolean, modifier: Modifier = Modifier, filtro: Boolean = false, glifo: Glifo? = null, al: () -> Unit) {
    val p = LocalPaleta.current
    val fondo by animateColorAsState(if (puesto) p.acentoSuave else p.bloque, label = "chip")
    val tinta = if (puesto) p.acento else p.texto
    val zona = modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
    Box(if (filtro) zona.toggleable(puesto, role = Role.Checkbox, onValueChange = { al() }) else zona.selectable(puesto, role = Role.RadioButton, onClick = al), Alignment.Center) {
        Row(Modifier.clip(RoundedCornerShape(50)).background(fondo).border(BorderStroke(1.dp, if (puesto) p.acento.copy(alpha = .5f) else p.linea), RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 7.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            if (glifo != null) Glifo(glifo, tinta, Modifier.size(18.dp))
            Text(texto, color = tinta, style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** Botón redondo de 48 dp con un dibujo. */
@Composable
internal fun BotonIcono(g: Glifo, descripcion: String, modifier: Modifier = Modifier, fondo: Color = Color.Transparent, tinta: Color = LocalPaleta.current.texto, diametro: Int = 48, al: () -> Unit) =
    Box(modifier.size(48.dp).semantics { contentDescription = descripcion }.clickable(role = Role.Button, onClick = al), Alignment.Center) {
        Box(Modifier.size(diametro.dp).clip(CircleShape).background(fondo), Alignment.Center) { Glifo(g, tinta, Modifier.size(if (diametro >= 40) 22.dp else 24.dp)) }
    }

/** Un aviso con banda de color: ámbar para lo que conviene saber antes de instalar. */
@Composable
internal fun Aviso(texto: String, modifier: Modifier = Modifier, tinta: Color = LocalPaleta.current.aviso) =
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(14.dp)).background(tinta.copy(alpha = .12f)), Arrangement.spacedBy(12.dp)) {
        Box(Modifier.fillMaxHeight().width(4.dp).background(tinta))
        Text(texto, Modifier.weight(1f).padding(end = 12.dp, top = 10.dp, bottom = 10.dp), style = MaterialTheme.typography.bodyMedium, color = LocalPaleta.current.texto)
    }

/** 24 210 → «24 mil», 1 300 000 → «1,3 M». Una cifra decimal solo cuando importa; sin dato (0) quien llama no lo enseña. */
internal fun descargasCorto(c: Context, n: Int): String {
    val f = java.text.NumberFormat.getNumberInstance(c.resources.configuration.locales[0]).apply { maximumFractionDigits = 1; minimumFractionDigits = 0 }
    fun num(x: Double) = if (x >= 10) f.format(Math.floor(x)) else f.format(Math.floor(x * 10) / 10)
    return when {
        n < 1000 -> f.format(n)
        n < 1_000_000 -> c.getString(R.string.cat_n_mil, num(n / 1000.0))
        else -> c.getString(R.string.cat_n_millones, num(n / 1_000_000.0))
    }
}

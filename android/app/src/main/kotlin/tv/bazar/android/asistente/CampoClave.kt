package tv.bazar.android.asistente

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import tv.bazar.android.R
import tv.bazar.android.tema.Aspecto
import tv.bazar.android.tema.Exo

/** Seis casillas sobre un solo campo de texto. Lo escrito llega ya en mayúsculas desde el modelo. */
@Composable
fun CampoClave(clave: String, alCambiar: (String) -> Unit, modifier: Modifier = Modifier, alAceptar: () -> Unit) {
    val recursos = LocalContext.current.resources
    val toque = remember { MutableInteractionSource() }
    val dentro by toque.collectIsFocusedAsState()
    val nombre = recursos.getString(R.string.as_clave_campo)
    val dicho = if (clave.isEmpty()) recursos.getString(R.string.as_clave_vacia) else recursos.getString(R.string.as_clave_van, clave.length, clave.toList().joinToString())
    BasicTextField(
        value = TextFieldValue(clave, TextRange(clave.length)), onValueChange = { alCambiar(it.text) },
        modifier = modifier.fillMaxWidth().semantics { contentDescription = nombre; stateDescription = dicho },
        // Teclado de contraseña: es el que garantiza que no haya correcciones, sugerencias ni aprendizaje de lo escrito
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Characters, false, KeyboardType.Password, ImeAction.Done),
        keyboardActions = KeyboardActions { alAceptar() }, singleLine = true, interactionSource = toque, cursorBrush = SolidColor(Aspecto.paleta.acento),
    ) { campo ->
        Box {
            Box(Modifier.size(1.dp).alpha(0f)) { campo() }
            Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, Arrangement.spacedBy(7.dp)) {
                for (i in 0 until LARGO_CLAVE) Casilla(clave.getOrNull(i), dentro && i == minOf(clave.length, LARGO_CLAVE - 1), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Casilla(letra: Char?, activa: Boolean, modifier: Modifier) {
    val borde by animateColorAsState(when { activa -> Aspecto.paleta.acento; letra != null -> Aspecto.paleta.acento.copy(alpha = .45f); else -> Aspecto.paleta.suave.copy(alpha = .55f) }, label = "borde")
    val forma = RoundedCornerShape(14.dp)
    // La casilla ya es grande de por sí y su ancho manda: la letra se mide en dp para que nunca se corte
    fun tam(dp: Int) = @Composable { with(LocalDensity.current) { dp.dp.toSp() } }
    Box(modifier.height(64.dp).background(if (letra != null) Aspecto.paleta.acentoSuave else MaterialTheme.colorScheme.surfaceVariant, forma).border(if (activa) 2.5.dp else 1.5.dp, borde, forma), Alignment.Center) {
        if (letra != null) Text(letra.toString(), style = TextStyle(fontFamily = Exo, fontSize = tam(32)(), lineHeight = tam(38)(), fontWeight = FontWeight(700)), color = Aspecto.paleta.texto)
    }
}

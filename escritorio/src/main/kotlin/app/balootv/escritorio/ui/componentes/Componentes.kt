package app.balootv.escritorio.ui.componentes

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.balootv.escritorio.ui.tema.Colores
import app.balootv.escritorio.ui.tema.Escala
import app.balootv.escritorio.ui.tema.estilo

/** Un símbolo de Material Symbols Rounded (`resources/iconos/<nombre>.xml`, los mismos trazos que el móvil). */
@Suppress("DEPRECATION")
@Composable
fun Icono(nombre: String, tamano: Dp = 20.dp, color: Color = Color.White, modifier: Modifier = Modifier) {
    Image(painterResource("iconos/$nombre.xml"), contentDescription = null, modifier = modifier.size(tamano), colorFilter = ColorFilter.tint(color))
}

/**
 * Lo que en la tele hace el foco del mando, aquí lo hace el ratón al pasar (o el teclado con Tab): se vuelve blanco y
 * crece un poco. Intro o espacio lo pulsan.
 */
@Composable
fun Modifier.pulsable(interaccion: MutableInteractionSource, onClick: () -> Unit): Modifier = this
    .pointerHoverIcon(PointerIcon.Hand)
    .hoverable(interaccion)
    .onKeyEvent {
        if (it.type == KeyEventType.KeyDown && (it.key == Key.Enter || it.key == Key.NumPadEnter)) { onClick(); true } else false
    }
    .clickable(interactionSource = interaccion, indication = null, onClick = onClick)

@Composable
fun resaltado(interaccion: MutableInteractionSource): Boolean {
    val encima by interaccion.collectIsHoveredAsState()
    val foco by interaccion.collectIsFocusedAsState()
    return encima || foco
}

/** Píldora de cristal que se vuelve blanca al pasar el ratón (BotonCristal de la tele). */
@Composable
fun BotonCristal(
    texto: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icono: String? = null,
    principal: Boolean = false,
    detalle: String? = null,
    relleno: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
) {
    val i = remember { MutableInteractionSource() }
    val luz = resaltado(i)
    val forma = RoundedCornerShape(50)
    val fondo by animateColorAsState(
        when {
            luz -> Color.White
            principal -> Colores.ELEGIDO
            else -> Color.White.copy(alpha = 0.12f)
        },
        tween(120),
    )
    val tinta = if (luz) Color.Black else Color.White
    val escala by animateFloatAsState(if (luz) 1.04f else 1f, tween(120))
    Row(
        modifier.scale(escala).background(fondo, forma)
            .border(BorderStroke(0.75.dp, if (luz || principal) Color.Transparent else Colores.BORDE), forma)
            .pulsable(i, onClick).padding(relleno),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        icono?.let { Icono(it, 20.dp, tinta) }
        if (texto != null) {
            Column {
                Text(texto, style = estilo(Escala.LLAMADA, FontWeight.Bold), color = tinta, maxLines = 1)
                detalle?.let { Text(it, style = estilo(Escala.PIE_2, FontWeight.SemiBold), color = tinta.copy(alpha = 0.6f), maxLines = 1) }
            }
        }
    }
}

/** Botón redondo solo con icono (los del reproductor y de la barra). */
@Composable
fun BotonIcono(icono: String, onClick: () -> Unit, modifier: Modifier = Modifier, tamano: Dp = 44.dp, descripcion: String? = null) {
    val i = remember { MutableInteractionSource() }
    val luz = resaltado(i)
    val fondo by animateColorAsState(if (luz) Color.White else Color.Transparent, tween(120))
    Box(
        modifier.size(tamano).background(fondo, CircleShape).pulsable(i, onClick)
            // Sin texto a la vista: el nombre del botón es para el lector de pantalla.
            .semantics { role = Role.Button; descripcion?.let { contentDescription = it } },
        contentAlignment = Alignment.Center,
    ) {
        Icono(icono, tamano * 0.55f, if (luz) Color.Black else Color.White)
    }
}

/** Fila de un panel de cristal: blanca al pasar el ratón, gris claro si es la elegida, con una marca a la derecha. */
@Composable
fun FilaPanel(
    texto: String,
    elegida: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    secundario: String? = null,
    lineas: Int = 1,
) {
    val i = remember { MutableInteractionSource() }
    val luz = resaltado(i)
    val forma = RoundedCornerShape(10.dp)
    val tinta = if (luz) Color.Black else Color.White
    Row(
        modifier.fillMaxWidth()
            .background(if (luz) Color.White else if (elegida) Color.White.copy(alpha = 0.14f) else Color.Transparent, forma)
            .pulsable(i, onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(texto, style = estilo(Escala.CUERPO, if (elegida) FontWeight.Bold else FontWeight.SemiBold), color = tinta,
                maxLines = lineas, overflow = TextOverflow.Ellipsis)
            secundario?.let {
                Text(it, style = estilo(Escala.PIE_2), color = tinta.copy(alpha = 0.65f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp))
            }
        }
        if (elegida) Icono("check", 18.dp, tinta, Modifier.padding(start = 8.dp))
    }
}

/** Una píldora que se elige (temporadas, plataformas, géneros): la elegida en cristal claro; con el ratón o el foco, blanca. */
@Composable
fun Pildora(texto: String, elegido: Boolean, onClick: () -> Unit) {
    val i = remember { MutableInteractionSource() }
    val luz = resaltado(i)
    Text(
        texto,
        Modifier.background(if (luz) Color.White else if (elegido) Colores.ELEGIDO else Color.White.copy(alpha = 0.08f), RoundedCornerShape(50))
            .pulsable(i, onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        style = estilo(Escala.PIE_1, if (elegido) FontWeight.Bold else FontWeight.SemiBold),
        color = if (luz) Color.Black else Color.White,
    )
}

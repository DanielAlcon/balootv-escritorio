package app.balootv.escritorio.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.balootv.escritorio.ui.componentes.BotonIcono
import app.balootv.escritorio.ui.componentes.pulsable
import app.balootv.escritorio.ui.componentes.resaltado
import app.balootv.escritorio.ui.tema.Colores
import app.balootv.escritorio.ui.tema.Escala
import app.balootv.escritorio.ui.tema.cristal
import app.balootv.escritorio.ui.tema.estilo
import app.balootv.escritorio.ventana.LocalPantallaCompleta

private val PILDORA = RoundedCornerShape(50)

/**
 * La barra de pestañas de cristal de la tele, centrada arriba: Inicio, Películas, Series, Anime y Mi lista; Buscar y
 * Ajustes como iconos. Blanca la que tiene el ratón encima; la abierta, en cristal claro.
 */
@Composable
fun BarraPestanas(actual: Destino, onIr: (Destino) -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(top = 18.dp, bottom = 6.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.cristal(PILDORA, Colores.CRISTAL).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Pestana.entries.forEach { p ->
                Elemento(p.titulo, actual == Destino.EnPestana(p)) { onIr(Destino.EnPestana(p)) }
            }
            Box(Modifier.padding(horizontal = 6.dp).width(1.dp).height(18.dp).background(Color.White.copy(alpha = 0.2f)))
            Elegible(actual == Destino.Buscar) { BotonIcono("search", { onIr(Destino.Buscar) }, tamano = 34.dp, descripcion = "Buscar") }
            Elegible(actual == Destino.Ajustes) { BotonIcono("settings", { onIr(Destino.Ajustes) }, tamano = 34.dp, descripcion = "Ajustes") }
        }
        // Pantalla completa, discreto en la esquina (como hace Nuvio); F11 hace lo mismo.
        LocalPantallaCompleta.current?.let { pc ->
            BotonIcono(
                "fit_screen", pc::alternar, Modifier.align(Alignment.CenterEnd).padding(end = 24.dp), tamano = 34.dp,
                descripcion = if (pc.activa) "Salir de pantalla completa" else "Pantalla completa",
            )
        }
    }
}

@Composable
private fun Elegible(elegido: Boolean, contenido: @Composable () -> Unit) {
    Box(if (elegido) Modifier.background(Colores.ELEGIDO, PILDORA) else Modifier) { contenido() }
}

@Composable
private fun Elemento(texto: String, elegida: Boolean, onClick: () -> Unit) {
    val i = remember { MutableInteractionSource() }
    val luz = resaltado(i)
    val fondo by animateColorAsState(
        when {
            luz -> Color.White
            elegida -> Colores.ELEGIDO
            else -> Color.Transparent
        },
        tween(120),
    )
    Text(
        texto,
        Modifier.background(fondo, PILDORA).pulsable(i, onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        style = estilo(Escala.PIE_1, if (elegida) FontWeight.Bold else FontWeight.SemiBold),
        color = when {
            luz -> Color.Black
            elegida -> Color.White
            else -> Color.White.copy(alpha = 0.82f)
        },
    )
}

package app.balootv.escritorio.ui.tema

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.material3.LocalTextStyle

/** Colores de la escena de la tele: oscura, neutra, un solo acento. */
object Colores {
    val ESCENA = Color(0xFF0E0E10)
    val TEXTO = Color.White
    val TEXTO_2 = Color.White.copy(alpha = 0.72f)
    val TEXTO_3 = Color.White.copy(alpha = 0.5f)
    /** El hocico de Baloo: lo que viene de otra persona y «apuntado». */
    val ACENTO = Color(0xFFC8762E)
    /** Solo la nota. */
    val NOTA = Color(0xFFF5C518)
    val CRISTAL = Color(0xFF242428).copy(alpha = 0.62f)
    val CRISTAL_OPACO = Color(0xFF1E1E22).copy(alpha = 0.94f)
    val BORDE = Color.White.copy(alpha = 0.16f)
    /** Lo elegido (la pestaña en la que estás): cristal más claro, sin llegar al blanco del foco. */
    val ELEGIDO = Color.White.copy(alpha = 0.22f)
    val ERROR = Color(0xFFFF8A80)
    /** El fondo de un cartel o una tarjeta mientras llega su imagen. */
    val TARJETA = Color(0xFF1C1C1E)
}

/**
 * Medidas de las pantallas: las de la tele llevadas a una ventana a medio metro (carteles algo mayores en proporción,
 * márgenes menores).
 */
object Medidas {
    val MARGEN = 48.dp
    val ANCHO_CARTEL = 132.dp
    val HUECO_CARTELES = 16.dp
    val ALTO_CABECERA = 210.dp
    val ALTO_FONDO = 520.dp
    val ANCHO_SEGUIR = 248.dp
}

/** Inter (de la tele), en instancias fijas sacadas de su letra variable; Inter Display para los titulares. */
object Letras {
    val INTER = FontFamily(
        Font("fuentes/Inter-Regular.ttf", FontWeight.Normal),
        Font("fuentes/Inter-Medium.ttf", FontWeight.Medium),
        Font("fuentes/Inter-SemiBold.ttf", FontWeight.SemiBold),
        Font("fuentes/Inter-Bold.ttf", FontWeight.Bold),
    )
    val INTER_DISPLAY = FontFamily(
        Font("fuentes/InterDisplay-SemiBold.ttf", FontWeight.SemiBold),
        Font("fuentes/InterDisplay-Bold.ttf", FontWeight.Bold),
        Font("fuentes/InterDisplay-ExtraBold.ttf", FontWeight.ExtraBold),
    )
}

/**
 * Escala de texto: la de tvOS de la tele, llevada a una pantalla a medio metro (la tele se ve a tres). Nada baja de
 * [PIE_2].
 */
object Escala {
    val TITULO_1 = 40.sp
    val TITULO_2 = 30.sp
    val TITULO_3 = 23.sp
    val TITULAR = 18.sp
    val LLAMADA = 15.sp
    val CUERPO = 14.sp
    val PIE_1 = 13.sp
    val PIE_2 = 12.sp
}

/** Espaciado de letra que tvOS da a cada tamaño (tabla `trak`), como en la tele; en em. */
fun espaciado(sp: Float): Float = when {
    sp >= 36 -> -0.022f
    sp >= 26 -> -0.02f
    sp >= 20 -> -0.017f
    sp >= 16 -> -0.012f
    sp >= 14 -> -0.008f
    else -> 0f
}

fun estilo(tamano: androidx.compose.ui.unit.TextUnit, peso: FontWeight = FontWeight.Medium): TextStyle = TextStyle(
    fontFamily = if (tamano.value >= 22f) Letras.INTER_DISPLAY else Letras.INTER,
    fontWeight = peso,
    fontSize = tamano,
    letterSpacing = espaciado(tamano.value).em,
    color = Colores.TEXTO,
)

fun Modifier.cristal(forma: Shape, color: Color = Colores.CRISTAL): Modifier =
    background(color, forma).border(BorderStroke(0.75.dp, Colores.BORDE), forma)

@Composable
fun TemaBalooTV(contenido: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color.White,
            onPrimary = Color.Black,
            background = Colores.ESCENA,
            surface = Color(0xFF1C1C20),
            onSurface = Color.White,
            secondary = Colores.ACENTO,
            error = Colores.ERROR,
        ),
    ) {
        CompositionLocalProvider(LocalTextStyle provides estilo(Escala.CUERPO), content = contenido)
    }
}

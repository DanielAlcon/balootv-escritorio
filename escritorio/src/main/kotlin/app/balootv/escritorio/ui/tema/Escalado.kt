package app.balootv.escritorio.ui.tema

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/**
 * El tamaño de referencia de la interfaz: las medidas en dp de `Medidas` y `Escala` están pensadas para
 * una ventana de 1440×820 dp, la de referencia. Con otra ventana, todo crece o mengua junto, como en
 * la tele en otra pantalla.
 */
const val ANCHO_REFERENCIA = 1440f
const val ALTO_REFERENCIA = 820f
/** Por debajo, ilegible; por encima, gigante en un monitor enorme. */
const val ESCALA_MIN = 0.8f
const val ESCALA_MAX = 2.2f

/**
 * Cuánto crece la interfaz en una ventana de [ancho]×[alto] dp (los del sistema): lo que pida el lado más justo, para
 * que una ventana muy ancha y baja no se coma la pantalla a lo alto.
 */
fun escala(ancho: Float, alto: Float): Float {
    if (ancho <= 0f || alto <= 0f) return 1f
    return minOf(ancho / ANCHO_REFERENCIA, alto / ALTO_REFERENCIA).coerceIn(ESCALA_MIN, ESCALA_MAX)
}

/** Pinta [contenido] con la densidad cambiada según el tamaño del sitio que tiene (la ventana entera). */
@Composable
fun Escalado(contenido: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val base = LocalDensity.current
        val f = escala(maxWidth.value, maxHeight.value)
        CompositionLocalProvider(LocalDensity provides Density(base.density * f, base.fontScale)) { contenido() }
    }
}

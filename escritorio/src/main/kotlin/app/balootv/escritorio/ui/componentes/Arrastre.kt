package app.balootv.escritorio.ui.componentes

import kotlin.math.abs

/**
 * Arrastrar una fila con el ratón, una pulsación cada vez. Hasta alejarse más de [umbral] píxeles (a lo ancho) de donde
 * se pulsó, la fila no se mueve y, si se suelta, es un clic. Al pasarlo, la fila se desplaza todo lo movido (también lo
 * de antes, para que vaya con el ratón) y lo que siga; al soltar ya no es un clic, aunque se vuelva al sitio de partida.
 */
class Arrastre(private val umbral: Float) {
    private var desdeLaPulsacion = 0f

    var arrastrando = false
        private set

    /** Al mover el ratón [dx] píxeles a lo ancho: lo que hay que desplazar la fila (0 mientras no es un arrastre). */
    fun mover(dx: Float): Float {
        desdeLaPulsacion += dx
        if (arrastrando) return dx
        if (abs(desdeLaPulsacion) <= umbral) return 0f
        arrastrando = true
        return desdeLaPulsacion
    }

    /** Si al soltar cuenta como clic (abre el cartel). */
    val esClic: Boolean get() = !arrastrando
}

package app.balootv.cerebro.reproduccion

/**
 * Cómo llena la imagen la pantalla, igual en el móvil, en Windows y en la tele (mismos nombres): [AJUSTAR] enseña el
 * vídeo entero con bandas negras (lo de siempre), [RELLENAR] llena la pantalla recortando lo que sobra y [ESTIRAR]
 * la llena deformando. Se recuerda para lo siguiente que se vea.
 */
enum class AjusteImagen(val nombre: String, val explicacion: String) {
    AJUSTAR("Ajustar", "La imagen entera, con bandas"),
    RELLENAR("Rellenar", "Sin bandas, recorta los bordes"),
    ESTIRAR("Estirar", "Sin bandas, deforma la imagen"),
    ;

    /** El rectángulo que ocupa la imagen, centrado en la pantalla: puede salirse por los lados al rellenar. */
    data class Caja(val x: Double, val y: Double, val ancho: Double, val alto: Double) {
        /** Lo que de la caja se ve dentro de una pantalla de [anchoPantalla] × [altoPantalla]. */
        fun visible(anchoPantalla: Double, altoPantalla: Double): Caja {
            val x0 = x.coerceIn(0.0, anchoPantalla)
            val y0 = y.coerceIn(0.0, altoPantalla)
            val x1 = (x + ancho).coerceIn(0.0, anchoPantalla)
            val y1 = (y + alto).coerceIn(0.0, altoPantalla)
            return Caja(x0, y0, x1 - x0, y1 - y0)
        }
    }

    /**
     * Las propiedades de mpv (Windows) para este modo: `panscan` 1 recorta hasta llenar y `keepaspect` no estira. Se
     * mandan las dos siempre, para que un modo no arrastre la otra del anterior.
     */
    val propiedadesMpv: List<Pair<String, String>>
        get() = when (this) {
            AJUSTAR -> listOf("keepaspect" to "yes", "panscan" to "0.0")
            RELLENAR -> listOf("keepaspect" to "yes", "panscan" to "1.0")
            ESTIRAR -> listOf("keepaspect" to "no", "panscan" to "0.0")
        }

    /** El siguiente al pulsar una tecla que los recorre: Ajustar, Rellenar, Estirar y vuelta. */
    fun siguiente(): AjusteImagen = entries[(ordinal + 1) % entries.size]

    companion object {
        const val TITULO = "Imagen"

        /** El guardado por su nombre interno; uno que no se entiende vuelve a [AJUSTAR]. */
        fun de(nombreGuardado: String?): AjusteImagen = entries.firstOrNull { it.name == nombreGuardado } ?: AJUSTAR

        /**
         * El pellizco: abrir los dedos más de un 15 % pasa de Ajustar a Rellenar, cerrarlos lo mismo vuelve a Ajustar.
         * Null si el gesto no cambia nada (no llega, o ya está en ese modo). Estirar solo se elige en la hoja: abrir
         * desde Estirar rellena, cerrar vuelve a Ajustar.
         */
        fun pellizco(actual: AjusteImagen, escala: Float): AjusteImagen? = when {
            escala >= 1.15f && actual != RELLENAR -> RELLENAR
            escala <= 1f / 1.15f && actual != AJUSTAR -> AJUSTAR
            else -> null
        }
    }
}

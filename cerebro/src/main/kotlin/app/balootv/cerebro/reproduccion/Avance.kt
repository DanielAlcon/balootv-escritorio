package app.balootv.cerebro.reproduccion

/** El botón que se ofrece sobre el vídeo según por dónde va. */
sealed interface Oferta {
    data object Ninguna : Oferta
    /** «Saltar intro» o «Saltar resumen»: salta a [hastaMs]. */
    data class Saltar(val texto: String, val hastaMs: Long) : Oferta
    /** «Siguiente episodio» con la cuenta atrás: [segundos] que faltan para pasar solo. */
    data class Siguiente(val segundos: Int) : Oferta
}

/**
 * Reglas de avance del reproductor, sin Android: qué botón se ofrece, cuándo se da por visto y dónde se retoma.
 */
object Avance {

    /** Trakt da por visto lo que pasa del 80 %; la app usa el mismo umbral para no contradecirle. */
    const val VISTO = 0.80

    /** Sin créditos de IntroDB, la cuenta atrás del siguiente episodio empieza a 30 s del final. */
    const val CUENTA_SIN_CREDITOS_MS = 30_000L

    /** Lo que dura la cuenta atrás, en segundos. */
    const val CUENTA_S = 10

    /** Por debajo de esto no se guarda punto de retomar: es empezar de cero. */
    const val MINIMO_RETOMAR_MS = 60_000L

    fun visto(posicionMs: Long, duracionMs: Long): Boolean = duracionMs > 0 && posicionMs.toDouble() / duracionMs >= VISTO

    fun progreso(posicionMs: Long, duracionMs: Long): Double =
        if (duracionMs <= 0) 0.0 else (posicionMs.toDouble() / duracionMs * 100).coerceIn(0.0, 100.0)

    /**
     * Dónde empezar con un [progreso] guardado (Trakt, en %). Nada si apenas se empezó o si ya se vio: entonces se
     * empieza de cero.
     */
    fun retomarEn(progreso: Double?, duracionMs: Long): Long {
        if (progreso == null || duracionMs <= 0 || progreso >= VISTO * 100) return 0
        val ms = (progreso / 100 * duracionMs).toLong()
        return if (ms < MINIMO_RETOMAR_MS) 0 else ms
    }

    /**
     * El botón que toca en [posicionMs]. [haySiguiente]: es un episodio con otro detrás. [descartado]: el usuario
     * cerró la cuenta atrás de este episodio.
     */
    fun oferta(posicionMs: Long, duracionMs: Long, saltos: Saltos, haySiguiente: Boolean, descartado: Boolean = false): Oferta {
        saltos.intro?.let { if (posicionMs in it) return Oferta.Saltar("Saltar intro", it.hastaMs) }
        saltos.resumen?.let { if (posicionMs in it) return Oferta.Saltar("Saltar resumen", it.hastaMs) }
        if (!haySiguiente || descartado || duracionMs <= 0) return Oferta.Ninguna
        val inicio = saltos.creditos?.desdeMs?.takeIf { it < duracionMs } ?: (duracionMs - CUENTA_SIN_CREDITOS_MS)
        if (posicionMs < inicio) return Oferta.Ninguna
        val pasados = ((posicionMs - inicio) / 1000).toInt()
        return Oferta.Siguiente((CUENTA_S - pasados).coerceAtLeast(0))
    }
}

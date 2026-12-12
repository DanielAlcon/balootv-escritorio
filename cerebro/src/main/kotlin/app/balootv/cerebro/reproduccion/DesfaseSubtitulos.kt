package app.balootv.cerebro.reproduccion

import java.util.Locale

/**
 * Los subtítulos a mano, igual en el móvil y en Windows: cuadrarlos con el audio en pasos de 0,25 s mientras se ve
 * un vídeo. El desfase va en milisegundos: positivo, los subtítulos salen más tarde («retrasados»); negativo, antes
 * («adelantados»). Dura lo que dura ese vídeo: otra fuente u otro episodio empiezan en 0.
 */
object DesfaseSubtitulos {
    const val PASO_MS = 250L

    /** Hasta un minuto a cada lado: más es otro vídeo, no un desfase. */
    const val MAXIMO_MS = 60_000L

    const val TITULO = "Sincronizar subtítulos"
    const val ADELANTAR = "Adelantar"
    const val RETRASAR = "Retrasar"
    const val RESTABLECER = "Restablecer"
    const val AYUDA = "Si salen tarde, adelántalos; si salen antes de tiempo, retrásalos."

    fun adelantar(ms: Long): Long = (ms - PASO_MS).coerceIn(-MAXIMO_MS, MAXIMO_MS)

    fun retrasar(ms: Long): Long = (ms + PASO_MS).coerceIn(-MAXIMO_MS, MAXIMO_MS)

    /** «Sin ajustar», «Adelantados 0,25 s» o «Retrasados 1,50 s». */
    fun texto(ms: Long): String = when {
        ms == 0L -> "Sin ajustar"
        ms < 0 -> "Adelantados ${segundos(-ms)}"
        else -> "Retrasados ${segundos(ms)}"
    }

    private fun segundos(ms: Long): String = String.format(Locale.forLanguageTag("es-ES"), "%.2f s", ms / 1000.0)
}

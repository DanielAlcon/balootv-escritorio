package app.balootv.cerebro.fuentes

import java.time.LocalDate

/** ¿Ha salido ya una película en casa (digital, físico o tele en algún país)? Misma lógica que la tele. */
object EstrenoEnCasa {
    /**
     * Las fichas de TMDB de muchas películas solo traen la fecha de cines (cine español sobre todo): sin ninguna fecha
     * de salida en casa, pasados [DIAS_CINES] días desde el estreno en cines se da por salida. Sin fechas, null.
     */
    const val DIAS_CINES = 120L
    const val DIAS_REEDICION = 730L

    fun yaSalio(casa: List<String>, cines: String?, hoy: LocalDate): Boolean? {
        val dias = casa.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (dias.any { !it.isAfter(hoy) }) return true
        val estreno = cines?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        // Con fecha de salida en casa y aún por llegar, no ha salido (una película con estreno digital posterior al de cines). Salvo que lleve
        // años en cines: entonces esa fecha es una reedición (un 4K nuevo de una película de 1980).
        if (dias.isNotEmpty()) return estreno != null && !estreno.plusDays(DIAS_REEDICION).isAfter(hoy)
        if (estreno == null) return null
        return !estreno.plusDays(DIAS_CINES).isAfter(hoy)
    }
}

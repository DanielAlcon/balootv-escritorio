package app.balootv.escritorio.inicio

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Un título visto y la última vez que se vio (`last_watched_at` de `sync/watched`). */
data class VistoFechado(val titulo: Titulo, val vistoEn: Instant)

/**
 * Contrato C1: las semillas de «Porque viste» del día, iguales en el móvil y en la tele. Copia de
 * `Semillas.kt` del móvil (commit 3e1d288); lo prueban los casos de `compartido/semillas.json`.
 */
object Semillas {

    const val VENTANA_DIAS = 42
    const val RESERVA = 5

    private val MADRID: ZoneId = ZoneId.of("Europe/Madrid")

    /**
     * Una película y una serie de lo visto en los últimos [VENTANA_DIAS] días de Madrid contando [hoy] (o, si no hay,
     * de los [RESERVA] más recientes), elegidas por la fecha: cambian cada día y no repiten la de ayer si hay otra.
     * Primero la vista más recientemente; sin candidatos de una clase, solo la otra. [orden]: el id que ordena y sin
     * el que un título no es candidato; el de Trakt (el contrato), o el de TMDB con lo visto en la tele sin cuenta (006).
     */
    fun elegir(peliculas: List<VistoFechado>, series: List<VistoFechado>, hoy: LocalDate, orden: (Ids) -> Int? = Ids::trakt): List<Titulo> =
        listOfNotNull(elegirDe(peliculas, Tipo.PELICULA, hoy, orden), elegirDe(series, Tipo.SERIE, hoy, orden))
            .sortedByDescending { it.vistoEn }
            .map { it.titulo }

    private fun elegirDe(vistos: List<VistoFechado>, tipo: Tipo, hoy: LocalDate, orden: (Ids) -> Int?): VistoFechado? {
        val candidatos = vistos.filter { it.titulo.tipo == tipo && orden(it.titulo.ids) != null }
        val desde = hoy.minusDays(VENTANA_DIAS - 1L)
        val ventana = candidatos.filter { it.vistoEn.atZone(MADRID).toLocalDate() in desde..hoy }
            .ifEmpty { candidatos.sortedByDescending { it.vistoEn }.take(RESERVA) }
        if (ventana.isEmpty()) return null
        val ordenados = ventana.sortedBy { orden(it.titulo.ids) }
        val n = ordenados.size
        var i = indice(hoy, tipo, n)
        if (n > 1 && i == indice(hoy.minusDays(1), tipo, n)) i = (i + 1) % n
        return ordenados[i]
    }

    private fun indice(dia: LocalDate, tipo: Tipo, n: Int) = Math.floorMod("$dia|${tipo.name}".hashCode(), n)
}

package app.balootv.escritorio.inicio

import kotlinx.coroutines.withTimeoutOrNull
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate

/**
 * Un título visto en este PC, sin cuenta: su id de TMDB, cuándo se vio por última vez y, en las series, la mayor
 * temporada con algún episodio terminado (0 si ninguna).
 */
data class VistoLocal(val tipo: Tipo, val tmdb: Int, val nombre: String, val vistoEn: Instant, val ultimaTemporada: Int = 0)

/**
 * El Inicio sin cuenta conectada (el de la tele): las mismas filas que con Trakt, hechas con lo visto en
 * este PC y con TMDB. Lo más visto de la semana y del mes sale siempre de Trakt ([masVisto]), con cuenta o sin ella.
 */
object SinCuenta {
    /** Las series vistas más recientes en las que se mira si hay temporada nueva: una petición a TMDB por serie. */
    const val SERIES_A_MIRAR = 15

    /** Los títulos vistos más recientes que cuentan. */
    const val A_RESOLVER = 30

    /** Los títulos vistos (además de las semillas) de cuyas recomendaciones sale «Para ti». */
    const val FUENTES_PARA_TI = 6

    /** Lo visto en este PC ([VistosLocales]), un título por fila, el último primero. */
    fun vistos(registros: List<RegistroVisto>): List<VistoLocal> = registros
        .groupBy { it.serie to it.tmdb }
        .map { (clave, vs) ->
            val ultimo = vs.maxBy { it.vistoEnMs }
            VistoLocal(
                tipo = if (clave.first) Tipo.SERIE else Tipo.PELICULA,
                tmdb = clave.second,
                nombre = ultimo.nombre.ifBlank { vs.firstNotNullOfOrNull { v -> v.nombre.ifBlank { null } }.orEmpty() },
                vistoEn = Instant.ofEpochMilli(ultimo.vistoEnMs),
                ultimaTemporada = if (clave.first) vs.maxOf { it.temporada ?: 0 } else 0,
            )
        }
        .sortedByDescending { it.vistoEn }

    /**
     * Lo que, si cambia, obliga a rehacer el Inicio: qué títulos se han visto y hasta qué temporada (no cada episodio
     * ni cuándo, para no rehacerlo a cada rato).
     */
    fun huella(vistos: List<VistoLocal>): String {
        val texto = vistos.map { "${it.tipo.name}|${it.tmdb}|${it.ultimaTemporada}" }.sorted().joinToString("\n")
        return MessageDigest.getInstance("SHA-256").digest(texto.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
    }

    /** Los títulos vistos de cuyas recomendaciones sale «Para ti»: los más recientes que no son semilla de hoy. */
    fun fuentesParaTi(vistos: List<VistoFechado>, semillas: List<Titulo>): List<Titulo> {
        val deHoy = semillas.mapTo(HashSet()) { it.clave }
        return vistos.sortedByDescending { it.vistoEn }.map { it.titulo }.filter { it.clave !in deHoy }
            .distinctBy { it.clave }.take(FUENTES_PARA_TI)
    }

    /**
     * «Para ti» sin cuenta: las recomendaciones de TMDB de [deFuentes] intercaladas (la primera de cada una, luego la
     * segunda…) y, detrás, las de las semillas a partir de la que ya no cabe en «Porque viste», para no quitarle
     * títulos a esa fila. En el orden del día por id de TMDB, como el de Trakt.
     */
    fun paraTi(deFuentes: List<List<Titulo>>, deSemillas: List<List<Titulo>>, hoy: LocalDate): List<Titulo> {
        val delDia = Ideas.ordenDelDia(intercalar(deFuentes).distinctBy { it.clave }, hoy, Ids::tmdb)
        val resto = intercalar(deSemillas.map { it.drop(Ideas.MAXIMO_POR_FILA) }).distinctBy { it.clave }
        return (delDia + Ideas.ordenDelDia(resto, hoy, Ids::tmdb)).distinctBy { it.clave }
    }

    /**
     * «Lo que se está viendo esta semana» y «Lo más visto del mes»: lo de Trakt, con cuenta o sin ella (son llamadas
     * públicas, también para quien no tiene cuenta); si Trakt falla o no da nada, lo
     * de TMDB, para que la fila no se quede vacía.
     */
    suspend fun masVisto(deTrakt: suspend () -> List<Titulo>, deTmdb: suspend () -> List<Titulo>, esperaMs: Long = ESPERA_TRAKT_MS): List<Titulo> =
        runCatching { withTimeoutOrNull(esperaMs) { deTrakt() } }.getOrNull().orEmpty().ifEmpty { deTmdb() }

    /** Lo que se espera a Trakt antes de tirar de TMDB (8 s, como la tele). */
    const val ESPERA_TRAKT_MS = 8_000L

    /** Películas y luego series, como Trakt da lo más visto. */
    fun juntar(peliculas: List<Titulo>?, series: List<Titulo>?): List<Titulo> = peliculas.orEmpty() + series.orEmpty()

    private fun intercalar(listas: List<List<Titulo>>): List<Titulo> {
        val n = listas.maxOfOrNull { it.size } ?: 0
        return (0 until n).flatMap { i -> listas.mapNotNull { it.getOrNull(i) } }
    }
}

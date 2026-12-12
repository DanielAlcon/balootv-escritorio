package app.balootv.escritorio.inicio

import app.balootv.escritorio.datos.Punto
import app.balootv.escritorio.datos.PuntosLocales
import app.balootv.escritorio.episodios.ClienteCinemeta
import app.balootv.escritorio.episodios.EpisodioCinemeta
import app.balootv.escritorio.trakt.RepositorioTrakt
import app.balootv.escritorio.trakt.TraktPlayback
import app.balootv.escritorio.trakt.TraktVisto
import app.balootv.cerebro.reproduccion.Avance
import app.balootv.cerebro.simkl.MedioSimkl
import app.balootv.cerebro.simkl.PausadoSimkl
import app.balootv.escritorio.simkl.RepositorioSimkl
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.time.Duration
import java.time.Instant

/**
 * Una tarjeta de Seguir viendo: una película o un episodio empezado ([progreso] > 0) o el siguiente episodio de una
 * serie que se está viendo ([progreso] 0). [cuando]: lo que la ordena, lo último primero.
 */
data class EnSeguir(
    val serie: Boolean,
    val tmdb: Int?,
    val imdb: String?,
    val nombre: String,
    val temporada: Int? = null,
    val episodio: Int? = null,
    val tituloEpisodio: String? = null,
    val progreso: Double = 0.0,
    val cuando: Instant,
) {
    val id: String get() = tmdb?.let { "tmdb:$it" } ?: imdb.orEmpty()
    val clave: String get() = "${if (serie) "S" else "P"}:$id"

    /** «T2 · E3» en las series; nada en las películas. */
    val detalle: String? get() = if (temporada != null && episodio != null) "T$temporada · E$episodio" else null
}

/**
 * Seguir viendo, como la tele: lo empezado y sin terminar (entre el 1 % y el 80 %) y el siguiente episodio de las series
 * vistas en los últimos [DIAS] días, ya emitido. Con Trakt, de `sync/playback` y `progress/watched` (más lo de este PC,
 * por si aún no ha subido); con SIMKL, lo empezado de su `sync/playback` y lo de este PC, y el siguiente episodio como sin
 * cuenta; sin cuenta, de los puntos y lo visto en este PC, con la lista de episodios de Cinemeta.
 */
object SeguirViendo {
    const val DIAS = 60L
    const val MAXIMO = 20

    /** Lo empezado de [playback] y de [puntos] (clave → punto), sin repetir: si está en los dos, el más reciente. */
    fun empezados(playback: List<TraktPlayback>, puntos: Map<String, Punto>): List<EnSeguir> = juntarEmpezados(deTrakt(playback), puntos)

    /** Lo empezado en SIMKL y en [puntos], sin repetir: si está en los dos, el más reciente. */
    fun empezadosSimkl(pausados: List<PausadoSimkl>, puntos: Map<String, Punto>): List<EnSeguir> = juntarEmpezados(deSimkl(pausados), puntos)

    private fun deSimkl(pausados: List<PausadoSimkl>): List<EnSeguir> = pausados.mapNotNull { p ->
        val progreso = p.progreso.takeIf { it >= 1.0 && it < Avance.VISTO * 100 } ?: return@mapNotNull null
        val t = p.titulo
        val cuando = p.pausadoEn ?: Instant.EPOCH
        when {
            t.medio == MedioSimkl.PELICULA -> EnSeguir(false, t.tmdb, t.imdb, t.titulo.orEmpty(), progreso = progreso, cuando = cuando)
            p.episodio != null -> EnSeguir(true, t.tmdb, t.imdb, t.titulo.orEmpty(), p.episodio!!.temporada, p.episodio!!.numero, null, progreso, cuando)
            else -> null
        }
    }

    private fun juntarEmpezados(remotos: List<EnSeguir>, puntos: Map<String, Punto>): List<EnSeguir> {
        val dePc = puntos.mapNotNull { (clave, p) -> dePunto(clave, p) }
        return (remotos + dePc).filter { it.id.isNotEmpty() }
            .groupBy { it.clave }.values.map { mismos -> mismos.maxBy { it.cuando } }
    }

    private fun deTrakt(playback: List<TraktPlayback>): List<EnSeguir> =
        playback.mapNotNull { p ->
            val progreso = p.progress?.takeIf { it >= 1.0 && it < Avance.VISTO * 100 } ?: return@mapNotNull null
            val cuando = p.pausedAt?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: Instant.EPOCH
            when {
                p.movie != null -> EnSeguir(false, p.movie.ids?.tmdb, p.movie.ids?.imdb, p.movie.title.orEmpty(), progreso = progreso, cuando = cuando)
                p.show != null && p.episode != null -> EnSeguir(
                    true, p.show.ids?.tmdb, p.show.ids?.imdb, p.show.title.orEmpty(), p.episode.season, p.episode.number, p.episode.title,
                    progreso, cuando,
                )
                else -> null
            }
        }

    /** Un punto de `puntos.json` (`tmdb:peli` o `tmdb:serie:T:E`) como tarjeta; sin nombre (de antes), nada. */
    fun dePunto(clave: String, p: Punto): EnSeguir? {
        if (p.progreso < 1.0 || p.progreso >= Avance.VISTO * 100) return null
        val partes = clave.split(':')
        val tmdb = partes.getOrNull(0)?.toIntOrNull() ?: return null
        val nombre = p.nombre ?: return null
        val cuando = Instant.ofEpochMilli(p.enMs)
        return when (partes.getOrNull(1)) {
            "peli" -> EnSeguir(false, tmdb, p.imdb, nombre, progreso = p.progreso, cuando = cuando)
            "serie" -> EnSeguir(true, tmdb, p.imdb, nombre, partes.getOrNull(2)?.toIntOrNull(), partes.getOrNull(3)?.toIntOrNull(), p.tituloEpisodio, p.progreso, cuando)
            else -> null
        }
    }

    /**
     * Junta lo empezado y los siguientes episodios: de cada serie, solo una tarjeta (la más reciente), y lo empezado
     * manda sobre el siguiente del mismo episodio. Lo último primero, como mucho [MAXIMO].
     */
    fun juntar(empezados: List<EnSeguir>, siguientes: List<EnSeguir>): List<EnSeguir> =
        (empezados + siguientes)
            .sortedWith(compareByDescending<EnSeguir> { it.progreso > 0 }.thenByDescending { it.cuando })
            .distinctBy { if (it.serie) "S:${it.id}" else it.clave }
            .sortedByDescending { it.cuando }
            .take(MAXIMO)

    /** Sin Trakt: el episodio que va después del último visto de cada serie de [vistos], si ya se ha emitido. */
    fun siguienteLocal(serie: RegistroVisto, episodios: List<EpisodioCinemeta>, ahora: Instant): EnSeguir? {
        val t = serie.temporada ?: return null
        val e = serie.episodio ?: return null
        val s = ClienteCinemeta.siguiente(episodios, t, e, ahora) ?: return null
        return EnSeguir(true, serie.tmdb, serie.imdb, serie.nombre, s.temporada, s.numero, s.nombre, 0.0, Instant.ofEpochMilli(serie.vistoEnMs))
    }
}

/** Lee Seguir viendo de Trakt, de SIMKL o de este PC. */
class RepositorioSeguir(
    private val trakt: RepositorioTrakt,
    private val puntos: PuntosLocales,
    private val vistos: VistosLocales,
    private val cinemeta: ClienteCinemeta,
    private val simkl: RepositorioSimkl? = null,
    private val ahora: () -> Instant = Instant::now,
) {
    suspend fun cargar(): List<EnSeguir> = coroutineScope {
        val desde = ahora().minus(Duration.ofDays(SeguirViendo.DIAS))
        if (trakt.conCuenta) {
            val playback = async { trakt.playback().orEmpty() }
            val series = async { trakt.vistos(series = true).orEmpty() }
            val siguientes = series.await()
                .filter { v -> v.lastWatchedAt?.let { runCatching { Instant.parse(it) }.getOrNull() }?.isAfter(desde) == true }
                .sortedByDescending { it.lastWatchedAt }
                .take(SeguirViendo.MAXIMO)
                .map { v -> async { siguienteTrakt(v) } }
                .awaitAll().filterNotNull()
            SeguirViendo.juntar(SeguirViendo.empezados(playback.await(), puntos.todos()), siguientes)
        } else {
            // Con SIMKL, lo empezado de la cuenta; el siguiente episodio, de lo visto en este PC (SIMKL no da el
            // progreso de cada serie sin gastar una petición por serie).
            val pausados = if (simkl?.conCuenta == true) async { simkl.pausados().orEmpty() } else null
            val ultimos = vistos.todos()
                .filter { it.serie && it.imdb != null && Instant.ofEpochMilli(it.vistoEnMs).isAfter(desde) }
                .groupBy { it.tmdb }.values
                .map { eps -> eps.maxWith(compareBy({ it.temporada ?: 0 }, { it.episodio ?: 0 })) }
                .sortedByDescending { it.vistoEnMs }
                .take(SeguirViendo.MAXIMO)
            val siguientes = ultimos.map { r ->
                async { cinemeta.episodios(r.imdb!!)?.let { SeguirViendo.siguienteLocal(r, it, ahora()) } }
            }.awaitAll().filterNotNull()
            val empezados = pausados?.let { SeguirViendo.empezadosSimkl(it.await(), puntos.todos()) } ?: SeguirViendo.empezados(emptyList(), puntos.todos())
            SeguirViendo.juntar(empezados, siguientes)
        }
    }

    private suspend fun siguienteTrakt(v: TraktVisto): EnSeguir? {
        val show = v.show ?: return null
        val traktId = show.ids?.trakt ?: return null
        val siguiente = trakt.progreso(traktId)?.nextEpisode ?: return null
        val cuando = v.lastWatchedAt?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return null
        return EnSeguir(true, show.ids.tmdb, show.ids.imdb, show.title.orEmpty(), siguiente.season, siguiente.number, siguiente.title, 0.0, cuando)
    }
}

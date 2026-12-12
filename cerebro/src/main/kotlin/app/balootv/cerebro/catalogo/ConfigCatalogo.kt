package app.balootv.cerebro.catalogo

import java.time.LocalDate

/** Plataforma de streaming en España, con su id y la ruta de su logo en TMDB. */
data class Plataforma(val id: Int, val nombre: String, val logo: String)

enum class TipoFila { PELICULA, SERIE }

enum class Orden { POPULARIDAD, FECHA, VALORACION }

/** Un género de TMDB: su id en películas y en series (null si no existe ahí) y el nombre de su fila. */
data class Genero(val clave: String, val nombre: String, val pelicula: Int?, val serie: Int?, val nombreSerie: String = nombre) {
    fun id(tipo: TipoFila): Int? = if (tipo == TipoFila.PELICULA) pelicula else serie
}

/**
 * Lo que cambia el modo avanzado de Ajustes; por defecto, la app de siempre. [generosPeliculas] y [generosSeries]:
 * las claves de [ConfigCatalogo.generos] que tienen fila (null: las de siempre).
 */
data class OpcionesCatalogo(
    val soloEstrenoDigital: Boolean = false,
    val generosPeliculas: Set<String>? = null,
    val generosSeries: Set<String>? = null,
)

/** Pantallas que muestran filas del catálogo. */
enum class Portada { PELICULAS, SERIES, ANIME }

/**
 * De dónde sale una fila: `discover` de TMDB; lo más visto del mes de Trakt (con su ficha de TMDB); en Anime, lo más
 * visto del mes de Trakt solo de anime ([MAS_VISTO_ANIME]) o lo que se emite esta temporada ([ANIME_TEMPORADA]: lo
 * más visto de Trakt que está en emisión y, detrás, `discover`).
 */
enum class OrigenFila { TMDB, MAS_VISTO, MAS_VISTO_ANIME, ANIME_TEMPORADA }

/**
 * Una fila de catálogo. `estrenoDias`: solo lo estrenado por primera vez en esos últimos días (la película o el primer
 * episodio). `enTemporada`: solo series con algo emitido en la temporada de anime en curso ([Temporada]).
 * `extra`: parámetros de `discover` propios de la fila (género, país, votos mínimos…).
 * `votosConPlataforma`: el mínimo de votos cuando hay una plataforma elegida, si es otro que el de `extra`.
 * `portadas`: en qué pantallas sale, en el orden de [ConfigCatalogo.filas].
 * `sinPlataformas`: el anime, que nunca se filtra por plataforma.
 * `aniList`: en Anime, la lista de AniList de la que sale la fila ([FuenteAnime]); su `origen` es el respaldo.
 * `paginasTmdb`: páginas de `discover` (de 20) por página de la fila en Películas y Series.
 */
data class Fila(
    val id: String,
    val titulo: String,
    val tipo: TipoFila,
    val orden: Orden,
    val extra: Map<String, String> = emptyMap(),
    val portadas: Set<Portada> = emptySet(),
    val sinPlataformas: Boolean = false,
    val estrenoDias: Int? = null,
    val origen: OrigenFila = OrigenFila.TMDB,
    val votosConPlataforma: Int? = null,
    val enTemporada: Boolean = false,
    val aniList: ListaAniList? = null,
    val paginasTmdb: Int = 2,
)

/**
 * La temporada de anime en curso: el trimestre natural (invierno enero–marzo, primavera abril–junio, verano
 * julio–septiembre, otoño octubre–diciembre), con sus días primero y último.
 */
data class Temporada(val inicio: LocalDate, val fin: LocalDate) {
    operator fun contains(dia: LocalDate): Boolean = !dia.isBefore(inicio) && !dia.isAfter(fin)

    companion object {
        fun de(hoy: LocalDate): Temporada {
            val inicio = LocalDate.of(hoy.year, (hoy.monthValue - 1) / 3 * 3 + 1, 1)
            return Temporada(inicio, inicio.plusMonths(3).minusDays(1))
        }

        /** Las series que nunca paran (más de estos años en emisión) hundían la fila: fuera. */
        const val ANIOS_MAXIMO = 15L
    }
}

/**
 * Catálogo de BalooTV como código (ARQUITECTURA §4): plataformas en orden de preferencia para el logo y
 * filas por intención, todas mezclando plataformas y en castellano.
 */
object ConfigCatalogo {

    val plataformas = listOf(
        Plataforma(8, "Netflix", "/rK1KljqmbvO9HQa1PBFLILWah72.png"),
        Plataforma(119, "Prime Video", "/gMZdpavHmxFNnLpMHwVxfqeux2g.png"),
        Plataforma(337, "Disney+", "/5eZ872CghnHFLB1j8grszbrx0dx.png"),
        Plataforma(1899, "HBO Max", "/skypuy7SXuugIQeYg0IglmzoKaS.png"),
        Plataforma(350, "Apple TV+", "/9icYBfYFcwgCbky5VdGUIKJ4C5i.png"),
        Plataforma(2241, "Movistar Plus+", "/53JKjrhdG4z8DQ4pfdbHoAgPWeO.png"),
        Plataforma(1773, "SkyShowtime", "/ube1pVpP3FklRkeyQjlDkkC3tL2.png"),
        Plataforma(63, "Filmin", "/pQ3G3Ts5SWjy3Ds4Y6QZWoZFAKJ.png"),
    )

    private val conVotos = mapOf("vote_count.gte" to "200")
    private fun votos(n: Int) = mapOf("vote_count.gte" to n.toString())
    private val anime = mapOf("with_genres" to "16", "with_original_language" to "ja")
    private val P = Portada.PELICULAS
    private val S = Portada.SERIES
    private val A = Portada.ANIME

    /**
     * Los géneros que se pueden elegir en el modo avanzado, con su id de TMDB en películas y en series (null: no
     * existe ahí). El orden es el de las filas: alfabético, como en la tele.
     */
    val generos = listOf(
        Genero("accion", "Acción", 28, 10759, "Acción y aventura"),
        Genero("animacion", "Animación", 16, 16),
        Genero("aventura", "Aventura", 12, null),
        Genero("belica", "Bélica", 10752, 10768, "Bélica y política"),
        Genero("ciencia-ficcion", "Ciencia ficción", 878, 10765, "Ciencia ficción y fantasía"),
        Genero("comedia", "Comedia", 35, 35),
        Genero("crimen", "Crimen", 80, 80),
        Genero("documental", "Documentales", 99, 99),
        Genero("drama", "Drama", 18, 18),
        Genero("familia", "Familia", 10751, 10751),
        Genero("fantasia", "Fantasía", 14, null),
        Genero("historia", "Historia", 36, null),
        Genero("infantil", "Infantil", null, 10762),
        Genero("misterio", "Misterio", 9648, 9648),
        Genero("musica", "Música", 10402, null),
        Genero("romance", "Romance", 10749, null),
        Genero("terror", "Terror", 27, null),
        Genero("thriller", "Thriller", 53, null),
        Genero("western", "Western", 37, 37),
    )

    /** Los géneros con fila sin el modo avanzado (la app de siempre). */
    val GENEROS_PELICULAS = listOf("thriller", "comedia", "animacion", "ciencia-ficcion")
    val GENEROS_SERIES = listOf("comedia", "crimen")

    /** Los géneros que se pueden elegir para [tipo]. */
    fun generos(tipo: TipoFila): List<Genero> = generos.filter { it.id(tipo) != null }

    /** Los que tienen fila para [tipo] con [elegidos] (null: los de siempre). */
    fun generosElegidos(tipo: TipoFila, elegidos: Set<String>?): Set<String> =
        elegidos ?: (if (tipo == TipoFila.PELICULA) GENEROS_PELICULAS else GENEROS_SERIES).toSet()

    private fun filaGenero(g: Genero, tipo: TipoFila): Fila = if (tipo == TipoFila.PELICULA)
        Fila(g.clave, g.nombre, tipo, Orden.POPULARIDAD, conVotos + ("with_genres" to g.pelicula.toString()), portadas = setOf(P))
    else
        Fila("series-${g.clave}", g.nombreSerie, tipo, Orden.POPULARIDAD, conVotos + ("with_genres" to g.serie.toString()), portadas = setOf(S))

    private fun filasGenero(tipo: TipoFila, elegidos: Set<String>?): List<Fila> {
        val claves = generosElegidos(tipo, elegidos)
        return generos(tipo).filter { it.clave in claves }.map { filaGenero(it, tipo) }
    }

    // Películas y Series: las mismas ideas en las dos pestañas, a todo el catálogo
    // (no solo a las ocho plataformas) y con los géneros al final. Los mínimos de votos, iguales que en la tele.
    private val estrenosPeliculas = Fila("estrenos-peliculas", "Estrenos", TipoFila.PELICULA, Orden.POPULARIDAD, votos(20), estrenoDias = 90, portadas = setOf(P))
    private val masVistoPeliculas = Fila("mas-visto-peliculas", "Lo más visto del mes", TipoFila.PELICULA, Orden.POPULARIDAD, origen = OrigenFila.MAS_VISTO, portadas = setOf(P))
    private val cineEspanol = Fila("cine-espanol", "Cine español", TipoFila.PELICULA, Orden.POPULARIDAD, mapOf("with_origin_country" to "ES") + votos(50), portadas = setOf(P))
    private val imprescindiblesPeliculas = Fila("imprescindibles-peliculas", "Imprescindibles", TipoFila.PELICULA, Orden.VALORACION, votos(VOTOS_IMPRESCINDIBLES_PELICULAS), portadas = setOf(P))
    // Estrenos de series: los últimos 120 días con 50 votos y sin telenovelas, que con 20 votos y 90 días la fila se
    // llenaba de relleno a partir del puesto 15. Con una plataforma elegida, 20: la plataforma ya filtra y con 50
    // algunas se quedaban sin fila.
    private val estrenosSeries = Fila(
        "estrenos-series", "Estrenos", TipoFila.SERIE, Orden.POPULARIDAD,
        votos(50) + ("without_genres" to SIN_PROGRAMAS_NI_TELENOVELAS), estrenoDias = 120, portadas = setOf(S), votosConPlataforma = 20,
        // Tres páginas de TMDB, como la tele: es la fila de arriba y lo que enseña no se repite en «Lo más visto».
        paginasTmdb = 3,
    )
    private val masVistoSeries = Fila("mas-visto-series", "Lo más visto del mes", TipoFila.SERIE, Orden.POPULARIDAD, origen = OrigenFila.MAS_VISTO, portadas = setOf(S))
    private val seriesEspanolas = Fila("series-espanolas", "Series españolas", TipoFila.SERIE, Orden.POPULARIDAD, mapOf("with_origin_country" to "ES") + votos(50), portadas = setOf(S))
    private val imprescindiblesSeries = Fila("imprescindibles-series", "Imprescindibles", TipoFila.SERIE, Orden.VALORACION, votos(VOTOS_IMPRESCINDIBLES_SERIES), portadas = setOf(S))
    // Anime, en la línea de Películas y Series: lo de esta temporada, lo más visto ahora, los grandes de siempre y las
    // películas aparte. Sale de AniList; lo de TMDB y Trakt de cada fila es su respaldo si AniList no llega. Solo anime
    // japonés, sin lo infantil en las series y sin cortos ni especiales en las películas.
    private val animeSeries = anime + ("without_genres" to SIN_INFANTIL)
    private val filasAnime = listOf(
        Fila(
            "anime-temporada", "De esta temporada", TipoFila.SERIE, Orden.POPULARIDAD, animeSeries,
            portadas = setOf(A), sinPlataformas = true, origen = OrigenFila.ANIME_TEMPORADA, enTemporada = true,
            aniList = ListaAniList.TEMPORADA,
        ),
        Fila(
            "anime-mas-visto", "Lo más visto ahora", TipoFila.SERIE, Orden.POPULARIDAD, portadas = setOf(A), sinPlataformas = true,
            origen = OrigenFila.MAS_VISTO_ANIME, aniList = ListaAniList.TENDENCIAS,
        ),
        Fila(
            "anime-imprescindibles", "Imprescindibles", TipoFila.SERIE, Orden.VALORACION, animeSeries + votos(1000), portadas = setOf(A),
            sinPlataformas = true, aniList = ListaAniList.IMPRESCINDIBLES,
        ),
        Fila(
            "anime-peliculas", "Películas de anime", TipoFila.PELICULA, Orden.VALORACION, anime + votos(500) + ("with_runtime.gte" to "40"),
            portadas = setOf(A), sinPlataformas = true, aniList = ListaAniList.PELICULAS,
        ),
    )

    /** El listón de «Imprescindibles», el mismo en el Inicio y en las pestañas. */
    const val VOTOS_IMPRESCINDIBLES_PELICULAS = 5000
    const val VOTOS_IMPRESCINDIBLES_SERIES = 2000

    /**
     * Las filas de [portada], en su orden, con los géneros que digan [opciones] (siempre al final). Con [conPlataforma]
     * no sale «Lo más visto del mes»: no se puede filtrar por plataforma.
     */
    fun filas(portada: Portada, opciones: OpcionesCatalogo = OpcionesCatalogo(), conPlataforma: Boolean = false): List<Fila> = when (portada) {
        Portada.PELICULAS -> listOf(estrenosPeliculas, masVistoPeliculas, cineEspanol, imprescindiblesPeliculas) +
            filasGenero(TipoFila.PELICULA, opciones.generosPeliculas)
        Portada.SERIES -> listOf(estrenosSeries, masVistoSeries, seriesEspanolas, imprescindiblesSeries) +
            filasGenero(TipoFila.SERIE, opciones.generosSeries)
        Portada.ANIME -> filasAnime
    }.filterNot { conPlataforma && it.origen == OrigenFila.MAS_VISTO }

    /**
     * Sin repetidos hacia abajo en las filas de arriba: lo que enseña cada una de estas no vuelve a salir en la fila
     * [id]. Las de abajo (españolas, Imprescindibles, géneros) no lo necesitan.
     */
    fun sinRepetirDe(id: String): List<String> = when (id) {
        "mas-visto-peliculas" -> listOf("estrenos-peliculas")
        "mas-visto-series" -> listOf("estrenos-series")
        "anime-mas-visto" -> listOf("anime-temporada")
        else -> emptyList()
    }

    /** Las filas sin el modo avanzado, de todas las portadas. */
    val filas: List<Fila> get() = Portada.entries.flatMap { filas(it) }

    /** La fila con [id], también la de cualquier género aunque no esté elegido; null si no existe. */
    fun fila(id: String): Fila? = filas.firstOrNull { it.id == id }
        ?: TipoFila.entries.flatMap { t -> generos(t).map { filaGenero(it, t) } }.firstOrNull { it.id == id }

    /** Animación japonesa: la que va en Anime y no en Series (el criterio de `fuentes/Anime.kt`). */
    fun esAnime(t: Titulo): Boolean = 16 in t.generos && t.idiomaOriginal == "ja"

    // Tertulias, noticias y realities: llenan las series populares de España y no son lo que se busca aquí.
    private const val SIN_PROGRAMAS = "10763,10764,10767"

    /** Lo mismo y además las telenovelas (género 10766 de TMDB): para Estrenos de series. */
    private const val SIN_PROGRAMAS_NI_TELENOVELAS = "10763,10764,10766,10767"

    /** Lo infantil (género Kids de TMDB): fuera de las filas de series de Anime. */
    const val INFANTIL = 10762
    private const val SIN_INFANTIL = "$INFANTIL"

    /** Los géneros de [SIN_PROGRAMAS], para quitarlos de lo que no llega por `discover` (lo más visto de Trakt). */
    val PROGRAMAS: Set<Int> = SIN_PROGRAMAS.split(',').map { it.toInt() }.toSet()

    /** Parámetros de `discover/<movie|tv>` para una fila, una plataforma (null = sin filtrar) y una página. */
    fun parametros(fila: Fila, plataforma: Plataforma?, pagina: Int, hoy: LocalDate, opciones: OpcionesCatalogo = OpcionesCatalogo()): Map<String, String> {
        val pelicula = fila.tipo == TipoFila.PELICULA
        val p = linkedMapOf("language" to "es-ES", "page" to pagina.toString())
        if (plataforma != null) {
            p["watch_region"] = "ES"
            p["with_watch_monetization_types"] = "flatrate"
            p["with_watch_providers"] = plataforma.id.toString()
        }
        p["sort_by"] = when (fila.orden) {
            Orden.POPULARIDAD -> "popularity.desc"
            Orden.VALORACION -> "vote_average.desc"
            Orden.FECHA -> if (pelicula) "primary_release_date.desc" else "first_air_date.desc"
        }
        if (fila.orden == Orden.FECHA) p[if (pelicula) "primary_release_date.lte" else "first_air_date.lte"] = hoy.toString()
        fila.estrenoDias?.let { dias ->
            p[if (pelicula) "primary_release_date.gte" else "first_air_date.gte"] = hoy.minusDays(dias.toLong()).toString()
            p[if (pelicula) "primary_release_date.lte" else "first_air_date.lte"] = hoy.toString()
        }
        if (fila.enTemporada && !pelicula) {
            val temporada = Temporada.de(hoy)
            p["air_date.gte"] = temporada.inicio.toString()
            p["air_date.lte"] = temporada.fin.toString()
            p["first_air_date.gte"] = hoy.minusYears(Temporada.ANIOS_MAXIMO).toString()
        }
        if (!pelicula && !fila.sinPlataformas) p["without_genres"] = SIN_PROGRAMAS
        // Estreno digital, físico o en tele (tipos 4, 5 y 6 de TMDB) en algún país, ya pasado.
        if (pelicula && opciones.soloEstrenoDigital) {
            p["with_release_type"] = "4|5|6"
            p["release_date.lte"] = hoy.toString()
        }
        p.putAll(fila.extra)
        if (plataforma != null) fila.votosConPlataforma?.let { p["vote_count.gte"] = it.toString() }
        return p
    }
}

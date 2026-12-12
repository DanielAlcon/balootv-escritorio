package app.balootv.escritorio.ficha

import app.balootv.escritorio.inicio.IMAGENES
import app.balootv.escritorio.modelo.Tarjeta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

/** Una película de la saga, con si ya está vista (en Trakt o en este PC). */
data class ParteSaga(val tarjeta: Tarjeta, val estreno: LocalDate?, val vista: Boolean = false)

data class Saga(val nombre: String, val partes: List<ParteSaga>)

/** Un episodio de TMDB en castellano. */
data class EpisodioTmdb(val numero: Int, val nombre: String?, val sinopsis: String?, val imagen: String?, val duracionMin: Int?)

/**
 * Un episodio como se enseña en la ficha: numerado como Cinemeta (la numeración de las fuentes y de la tele) y con el
 * nombre, la sinopsis y la imagen de TMDB en castellano cuando casan.
 */
data class EpisodioVista(
    val temporada: Int,
    val numero: Int,
    val nombre: String?,
    val sinopsis: String? = null,
    val imagen: String? = null,
    val duracionMin: Int? = null,
    val emision: Instant? = null,
) {
    val etiqueta: String get() = "T$temporada · E$numero"
}

/**
 * Lo que enseña la ficha de un título, de una sola petición a TMDB (`movie|tv/{id}` con palabras clave, recomendaciones,
 * traducciones, ids externos y logos). [temporadas]: cuántos episodios tiene cada temporada en TMDB, sin especiales.
 */
data class FichaCompleta(
    val tarjeta: Tarjeta,
    val tmdb: Int,
    val serie: Boolean,
    val imdb: String?,
    val tituloOriginal: String?,
    val tituloMx: String?,
    val anio: Int?,
    val duracionMin: Int?,
    val generos: List<String>,
    val anime: Boolean,
    val coleccion: Int?,
    val poscreditos: String?,
    val parecidas: List<Tarjeta>,
    val temporadas: Map<Int, Int> = emptyMap(),
) {
    /** «2022 · 2 h 18 min · Ciencia ficción, Acción» o «2022 · 2 temporadas · Drama» ([cuantas]: las que hay de verdad). */
    val linea: String get() = linea(null)

    fun linea(cuantas: Int?): String =
        listOfNotNull(
            anio?.toString(),
            if (serie) (cuantas ?: temporadas.size).takeIf { it > 0 }?.let { if (it == 1) "1 temporada" else "$it temporadas" } else duracionMin?.let(::duracion),
            generos.take(3).joinToString(", ").ifBlank { null },
        ).joinToString(" · ")

    companion object {
        private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

        /** null si el cuerpo no es una ficha de TMDB. */
        fun de(cuerpo: String, serie: Boolean): FichaCompleta? {
            val d = runCatching { json.decodeFromString(DetalleTmdb.serializer(), cuerpo) }.getOrNull() ?: return null
            val id = d.id ?: return null
            val nombre = (if (serie) d.name else d.title)?.takeIf { it.isNotBlank() } ?: return null
            val original = (if (serie) d.originalName else d.originalTitle)?.takeIf { it.isNotBlank() && it != nombre }
            val fecha = if (serie) d.firstAirDate else d.releaseDate
            val anio = fecha?.take(4)?.toIntOrNull()
            val imdb = (d.externalIds?.imdb ?: d.imdbId)?.takeIf { it.startsWith("tt") }
            val mx = d.translations?.translations.orEmpty()
                .firstOrNull { it.pais == "MX" && it.idioma == "es" }?.data?.let { if (serie) it.name else it.title }
                ?.takeIf { it.isNotBlank() && it != nombre }
            val generos = d.genres.orEmpty().mapNotNull { it.name }
            val palabras = (d.keywords?.keywords ?: d.keywords?.results).orEmpty()
            val logo = d.images?.logos.orEmpty().let { l ->
                (l.firstOrNull { it.idioma == "es" } ?: l.firstOrNull { it.idioma == "en" } ?: l.firstOrNull { it.idioma == null })?.ruta
            }
            val tarjeta = Tarjeta(
                id = "tmdb:$id", serie = serie, nombre = nombre,
                cartel = imagen("w342", d.posterPath), fondo = imagen("w1280", d.backdropPath), logo = imagen("w500", logo),
                sinopsis = d.overview?.takeIf { it.isNotBlank() }, detalle = anio?.toString(), generos = generos,
                idiomaOriginal = d.originalLanguage, imdb = imdb,
            )
            return FichaCompleta(
                tarjeta = tarjeta, tmdb = id, serie = serie, imdb = imdb, tituloOriginal = original, tituloMx = mx, anio = anio,
                duracionMin = if (serie) d.episodeRunTime?.firstOrNull() else d.runtime?.takeIf { it > 0 },
                generos = generos,
                anime = d.originalLanguage == "ja" && d.genres.orEmpty().any { it.id == ANIMACION },
                coleccion = d.belongsToCollection?.id,
                poscreditos = if (serie) null else poscreditos(palabras),
                parecidas = d.recommendations?.results.orEmpty().mapNotNull { tarjetaDe(it, serie) }.take(20),
                temporadas = d.seasons.orEmpty().mapNotNull { t ->
                    val n = t.numero?.takeIf { it > 0 } ?: return@mapNotNull null
                    n to (t.episodios?.takeIf { it > 0 } ?: return@mapNotNull null)
                }.toMap(),
            )
        }

        /**
         * La saga de una colección de TMDB: las partes ya estrenadas ([hoy] incluido; sin fecha, fuera), por estreno; con
         * menos de dos, no hay saga. [vistas]: ids de TMDB vistos.
         */
        fun saga(cuerpo: String, hoy: LocalDate, vistas: Set<Int> = emptySet()): Saga? {
            val c = runCatching { json.decodeFromString(ColeccionTmdb.serializer(), cuerpo) }.getOrNull() ?: return null
            val partes = c.parts.orEmpty().mapNotNull { p ->
                val estreno = p.releaseDate?.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return@mapNotNull null
                if (estreno.isAfter(hoy)) return@mapNotNull null
                val t = tarjetaDe(p, serie = false, conCartel = false) ?: return@mapNotNull null
                ParteSaga(t, estreno, p.id in vistas)
            }.sortedWith(compareBy({ it.estreno }, { it.tarjeta.id }))
            if (partes.size < 2) return null
            return Saga(c.name?.takeIf { it.isNotBlank() } ?: "La saga", partes)
        }

        /** Una temporada de TMDB por número de episodio. */
        fun temporada(cuerpo: String): Map<Int, EpisodioTmdb> =
            runCatching { json.decodeFromString(TemporadaTmdb.serializer(), cuerpo) }.getOrNull()?.episodes.orEmpty()
                .mapNotNull { e ->
                    val n = e.episodeNumber ?: return@mapNotNull null
                    n to EpisodioTmdb(n, e.name?.takeIf { it.isNotBlank() }, e.overview?.takeIf { it.isNotBlank() }, imagen("w300", e.stillPath), e.runtime)
                }.toMap()

        /** Escena durante o después de los créditos, si TMDB lo sabe (C6, como la tele y el móvil). Solo en positivo. */
        fun poscreditos(palabras: List<PalabraClave>): String? {
            val durante = palabras.any { it.id == DURANTE || it.name == "duringcreditsstinger" }
            val despues = palabras.any { it.id == DESPUES || it.name == "aftercreditsstinger" }
            return when {
                durante && despues -> "Escenas durante y después de los créditos"
                despues -> "Escena poscréditos"
                durante -> "Escena durante los créditos"
                else -> null
            }
        }

        fun duracion(min: Int): String = if (min < 60) "$min min" else if (min % 60 == 0) "${min / 60} h" else "${min / 60} h ${min % 60} min"

        private fun tarjetaDe(r: ResultadoTmdb, serie: Boolean, conCartel: Boolean = true): Tarjeta? {
            val id = r.id ?: return null
            val esSerie = when (r.mediaType) { "tv" -> true; "movie" -> false; else -> serie }
            val nombre = (if (esSerie) r.name else r.title)?.takeIf { it.isNotBlank() } ?: return null
            val anio = (if (esSerie) r.firstAirDate else r.releaseDate)?.take(4)?.toIntOrNull()
            return Tarjeta(
                id = "tmdb:$id", serie = esSerie, nombre = nombre, cartel = imagen("w342", r.posterPath),
                fondo = imagen("w1280", r.backdropPath), sinopsis = r.overview?.takeIf { it.isNotBlank() }, detalle = anio?.toString(),
                idiomaOriginal = r.originalLanguage,
            ).takeIf { !conCartel || it.cartel != null }
        }

        private fun imagen(tamano: String, ruta: String?) = ruta?.takeIf { it.isNotBlank() }?.let { "$IMAGENES/$tamano$it" }

        private const val ANIMACION = 16
        private const val DESPUES = 179430
        private const val DURANTE = 179431
    }
}

/**
 * La numeración de Cinemeta (la de las fuentes) contra la de TMDB. Si cada temporada tiene los mismos episodios en las
 * dos, casan por número; si TMDB los reparte de otra forma (DAN DA DAN: una temporada de 24 en TMDB, dos de 12 en
 * Cinemeta), por posición en la serie entera.
 */
object Numeracion {
    /** [cinemeta]: (temporada, número) de cada episodio, en orden. */
    fun enTmdb(cinemeta: List<Pair<Int, Int>>, estructura: Map<Int, Int>): Map<Pair<Int, Int>, Pair<Int, Int>> {
        if (cinemeta.isEmpty() || estructura.isEmpty()) return emptyMap()
        val porTemporada = cinemeta.groupBy { it.first }.mapValues { it.value.size }
        val mismas = porTemporada.filter { (t, n) -> estructura[t] == n }.keys
        if (mismas.size == porTemporada.size) return cinemeta.associateWith { it }
        // Las temporadas que cuadran casan por número; las demás, entre ellas por posición (el n-ésimo episodio de las
        // que no cuadran en Cinemeta es el n-ésimo de las que no cuadran en TMDB; lo que una tenga de más, sin casar).
        // Así un piloto doble en una temporada no descoloca los nombres de las otras.
        val sueltosCinemeta = cinemeta.filter { it.first !in mismas }
        val sueltosTmdb = estructura.toSortedMap().filterKeys { it !in mismas }.flatMap { (t, n) -> (1..n).map { t to it } }
        return cinemeta.filter { it.first in mismas }.associateWith { it } + sueltosCinemeta.zip(sueltosTmdb).toMap()
    }
}

/**
 * El episodio que toca en una serie: el pedido (desde Seguir viendo o Temporada nueva); si no, el que está a medias;
 * si no, el siguiente ya emitido al último visto; si no hay nada visto (o está todo visto), el primero.
 */
object Toca {
    fun episodio(
        lista: List<EpisodioVista>,
        vistos: Set<Pair<Int, Int>>,
        aMedias: Pair<Int, Int>?,
        pedido: Pair<Int, Int>?,
        ahora: Instant,
    ): EpisodioVista? {
        fun buscar(p: Pair<Int, Int>?) = p?.let { (t, n) -> lista.firstOrNull { it.temporada == t && it.numero == n } }
        buscar(pedido)?.let { return it }
        buscar(aMedias)?.let { return it }
        fun emitido(e: EpisodioVista) = e.emision == null || !e.emision.isAfter(ahora)
        val ultimo = lista.indexOfLast { (it.temporada to it.numero) in vistos }
        if (ultimo >= 0) {
            val despues = lista.drop(ultimo + 1)
            despues.firstOrNull(::emitido)?.let { return it }
            // Al día con una serie que sigue: el último visto (no el primero de la serie), hasta que salga el siguiente.
            if (despues.isNotEmpty()) return lista[ultimo]
        }
        return lista.firstOrNull(::emitido) ?: lista.firstOrNull()
    }

    /** El de después de [e], si ya se ha emitido. */
    fun despues(lista: List<EpisodioVista>, e: EpisodioVista, ahora: Instant): EpisodioVista? {
        val i = lista.indexOfFirst { it.temporada == e.temporada && it.numero == e.numero }
        if (i < 0) return null
        return lista.getOrNull(i + 1)?.takeIf { it.emision == null || !it.emision.isAfter(ahora) }
    }
}

/** Las peticiones a TMDB de la ficha, recordadas mientras el programa está abierto. Nunca lanza: si falla, null. */
class ClienteFicha(
    private val http: OkHttpClient,
    private val apiKey: String,
    private val base: String = "https://api.themoviedb.org/3",
) {
    private val fichas = ConcurrentHashMap<String, FichaCompleta>()
    private val temporadas = ConcurrentHashMap<String, Map<Int, EpisodioTmdb>>()
    private val colecciones = ConcurrentHashMap<Int, String>()

    suspend fun ficha(serie: Boolean, tmdb: Int): FichaCompleta? {
        val clave = "$serie:$tmdb"
        fichas[clave]?.let { return it }
        val cuerpo = pedir(
            "${if (serie) "tv" else "movie"}/$tmdb",
            mapOf(
                "language" to "es-ES",
                "append_to_response" to "keywords,recommendations,translations,external_ids,images",
                "include_image_language" to "es,en,null",
            ),
        ) ?: return null
        return FichaCompleta.de(cuerpo, serie)?.also { fichas[clave] = it }
    }

    suspend fun saga(coleccion: Int, hoy: LocalDate, vistas: Set<Int>): Saga? {
        val cuerpo = colecciones[coleccion] ?: pedir("collection/$coleccion", mapOf("language" to "es-ES"))?.also { colecciones[coleccion] = it } ?: return null
        return FichaCompleta.saga(cuerpo, hoy, vistas)
    }

    suspend fun temporada(tmdb: Int, temporada: Int): Map<Int, EpisodioTmdb>? {
        val clave = "$tmdb:$temporada"
        temporadas[clave]?.let { return it }
        val cuerpo = pedir("tv/$tmdb/season/$temporada", mapOf("language" to "es-ES")) ?: return null
        return FichaCompleta.temporada(cuerpo).takeIf { it.isNotEmpty() }?.also { temporadas[clave] = it }
    }

    private suspend fun pedir(ruta: String, parametros: Map<String, String>): String? = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$base/$ruta".toHttpUrl().newBuilder().apply {
                parametros.forEach { (k, v) -> addQueryParameter(k, v) }
                addQueryParameter("api_key", apiKey)
            }.build()
            http.newCall(Request.Builder().url(url).build()).execute().use { r -> r.body?.string()?.takeIf { r.isSuccessful } }
        }.getOrNull()
    }
}

@Serializable
data class PalabraClave(val id: Int? = null, val name: String? = null)

@Serializable
private data class DetalleTmdb(
    val id: Int? = null,
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    @SerialName("original_language") val originalLanguage: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    val overview: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    val runtime: Int? = null,
    @SerialName("episode_run_time") val episodeRunTime: List<Int>? = null,
    @SerialName("imdb_id") val imdbId: String? = null,
    val genres: List<GeneroTmdb>? = null,
    @SerialName("belongs_to_collection") val belongsToCollection: ColeccionRef? = null,
    val keywords: PalabrasTmdb? = null,
    val recommendations: ResultadosTmdb? = null,
    val translations: TraduccionesTmdb? = null,
    @SerialName("external_ids") val externalIds: IdsTmdb? = null,
    val images: ImagenesTmdb? = null,
    val seasons: List<TemporadaRef>? = null,
)

@Serializable private data class GeneroTmdb(val id: Int? = null, val name: String? = null)
@Serializable private data class ColeccionRef(val id: Int? = null)
@Serializable private data class PalabrasTmdb(val keywords: List<PalabraClave>? = null, val results: List<PalabraClave>? = null)
@Serializable private data class ResultadosTmdb(val results: List<ResultadoTmdb>? = null)
@Serializable private data class TraduccionesTmdb(val translations: List<TraduccionTmdb>? = null)
@Serializable private data class TraduccionTmdb(
    @SerialName("iso_3166_1") val pais: String? = null,
    @SerialName("iso_639_1") val idioma: String? = null,
    val data: DatosTraduccion? = null,
)
@Serializable private data class DatosTraduccion(val title: String? = null, val name: String? = null)
@Serializable private data class IdsTmdb(@SerialName("imdb_id") val imdb: String? = null)
@Serializable private data class ImagenesTmdb(val logos: List<LogoTmdb>? = null)
@Serializable private data class LogoTmdb(@SerialName("file_path") val ruta: String? = null, @SerialName("iso_639_1") val idioma: String? = null)
@Serializable private data class TemporadaRef(
    @SerialName("season_number") val numero: Int? = null,
    @SerialName("episode_count") val episodios: Int? = null,
)

@Serializable
private data class ResultadoTmdb(
    val id: Int? = null,
    val title: String? = null,
    val name: String? = null,
    @SerialName("media_type") val mediaType: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    val overview: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("original_language") val originalLanguage: String? = null,
)

@Serializable private data class ColeccionTmdb(val name: String? = null, val parts: List<ResultadoTmdb>? = null)

@Serializable private data class TemporadaTmdb(val episodes: List<EpisodioTmdbJson>? = null)
@Serializable private data class EpisodioTmdbJson(
    @SerialName("episode_number") val episodeNumber: Int? = null,
    val name: String? = null,
    val overview: String? = null,
    @SerialName("still_path") val stillPath: String? = null,
    val runtime: Int? = null,
)

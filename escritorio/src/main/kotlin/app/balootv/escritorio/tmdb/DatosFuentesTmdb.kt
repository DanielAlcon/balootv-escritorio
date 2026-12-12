package app.balootv.escritorio.tmdb

import app.balootv.escritorio.reproductor.DatosFuentes
import app.balootv.escritorio.reproductor.PeticionReproduccion
import app.balootv.cerebro.Busqueda
import app.balootv.cerebro.fuentes.EstrenoEnCasa
import app.balootv.cerebro.fuentes.Homonimos
import app.balootv.cerebro.fuentes.PeliculaBuscada
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

@Serializable
private data class FuentesTmdb(
    val title: String? = null,
    val name: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("release_dates") val releaseDates: FechasEstreno? = null,
    val translations: Traducciones? = null,
) {
    /** El título de México (`es-MX`): el motor lo usa para delatar el latino. */
    val tituloMexico: String?
        get() = translations?.translations.orEmpty().firstOrNull { it.idioma == "es" && it.pais == "MX" }
            ?.datos?.let { it.title ?: it.name }?.takeIf { it.isNotBlank() }
}

@Serializable
private data class Traducciones(val translations: List<Traduccion> = emptyList())

@Serializable
private data class Traduccion(
    @SerialName("iso_639_1") val idioma: String? = null,
    @SerialName("iso_3166_1") val pais: String? = null,
    @SerialName("data") val datos: DatosTraduccion? = null,
)

@Serializable
private data class DatosTraduccion(val title: String? = null, val name: String? = null)

@Serializable
private data class FechasEstreno(val results: List<PaisFechas> = emptyList())

@Serializable
private data class PaisFechas(@SerialName("release_dates") val releaseDates: List<FechaEstreno> = emptyList())

@Serializable
private data class FechaEstreno(val type: Int? = null, @SerialName("release_date") val releaseDate: String? = null)

@Serializable
private data class BusquedaPeliculas(val results: List<PeliculaEncontrada> = emptyList())

@Serializable
private data class PeliculaEncontrada(
    val id: Int,
    val title: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("vote_count") val voteCount: Int? = null,
)

internal data class Extra(
    val en: String?,
    val mx: String?,
    val homonimos: Boolean,
    val fechasCasa: List<String>,
    val cines: String?,
    /** false si la búsqueda de homónimos no contestó: no se recuerda, para repetirla la próxima vez. */
    val completo: Boolean = true,
)

/**
 * Completa lo que el motor de fuentes sabe de lo pedido con lo que solo dice TMDB (el `DatosFuentesTmdb` del móvil,
 * mismas reglas): el título en inglés y el de México, si la película ya ha salido en casa y si hay otra con el mismo
 * título. Ante la duda (TMDB no contesta, plazo) una película cuenta con homónimos: sin año, ningún enlace se confirma.
 */
class DatosFuentesTmdb(
    private val http: OkHttpClient,
    private val apiKey: String,
    private val base: String = "https://api.themoviedb.org/3",
    private val ahora: () -> Instant = Instant::now,
) : DatosFuentes {
    private val json = Json { ignoreUnknownKeys = true }
    private val memoria = ConcurrentHashMap<String, Extra>()

    override suspend fun busqueda(p: PeticionReproduccion): Busqueda {
        val base = p.busqueda()
        val peticion = base.peticion
        val extra = extra(p) ?: return base.copy(peticion = peticion.copy(homonimos = !p.serie))
        return base.copy(
            peticion = peticion.copy(
                titulos = peticion.titulos.copy(en = extra.en, mx = peticion.titulos.mx ?: extra.mx),
                homonimos = extra.homonimos,
                estrenadaEnCasa = if (p.serie) null else EstrenoEnCasa.yaSalio(extra.fechasCasa, extra.cines, ahora().atZone(MADRID).toLocalDate()),
            ),
        )
    }

    /** Corto, como en la tele: no debe retrasar la elección de la fuente. */
    private suspend fun extra(p: PeticionReproduccion): Extra? {
        val clave = "${p.tmdbId}|${p.serie}"
        memoria[clave]?.let { return it }
        return withTimeoutOrNull(PLAZO_MS) { pedirExtra(p) }?.also { if (it.completo) memoria[clave] = it }
    }

    private suspend fun pedirExtra(p: PeticionReproduccion): Extra? {
        val tipo = if (p.serie) "tv" else "movie"
        val ficha = pedir(
            "$tipo/${p.tmdbId}",
            mapOf("language" to "en-US", "append_to_response" to if (p.serie) "translations" else "release_dates,translations"),
            FuentesTmdb.serializer(),
        ) ?: return null
        val en = (if (p.serie) ficha.name else ficha.title)?.takeIf { it.isNotBlank() }
        val mx = ficha.tituloMexico
        if (p.serie) return Extra(en, mx, homonimos = false, fechasCasa = emptyList(), cines = null)
        val fechas = ficha.releaseDates?.results.orEmpty().flatMap { pais ->
            pais.releaseDates.mapNotNull { f -> f.releaseDate?.take(10)?.takeIf { it.isNotBlank() }?.let { dia -> f.type?.let { it to dia } } }
        }
        val homonimos = homonimos(p, en, ficha.releaseDate)
        return Extra(
            en = en,
            mx = mx,
            homonimos = homonimos ?: true,
            fechasCasa = fechas.filter { it.first in TIPOS_CASA }.map { it.second },
            // El tipo 1 es el pase en festival: no es estreno en cines y adelantaría la cuenta de 120 días.
            cines = fechas.filter { it.first in TIPOS_CINES }.minOfOrNull { it.second },
            completo = homonimos != null,
        )
    }

    /** Una búsqueda por título (el de España y el inglés); null si alguna no contesta. */
    private suspend fun homonimos(p: PeticionReproduccion, en: String?, estreno: String?): Boolean? {
        val anio = estreno?.take(4)?.toIntOrNull() ?: return false
        val titulos = p.busqueda().peticion.titulos.copy(en = en)
        val encontradas = Homonimos.consultas(titulos).flatMap { t ->
            (pedir("search/movie", mapOf("query" to t, "language" to "es-ES"), BusquedaPeliculas.serializer()) ?: return null).results.map {
                PeliculaBuscada(it.id, it.title, it.originalTitle, it.releaseDate?.take(4)?.toIntOrNull(), it.voteCount ?: 0)
            }
        }
        return Homonimos.hay(p.tmdbId, anio, titulos, encontradas)
    }

    private suspend fun <T> pedir(ruta: String, parametros: Map<String, String>, s: KSerializer<T>): T? = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$base/$ruta".toHttpUrl().newBuilder().apply {
                parametros.forEach { (k, v) -> addQueryParameter(k, v) }
                addQueryParameter("include_adult", "false")
                addQueryParameter("api_key", apiKey)
            }.build()
            http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                r.body?.string()?.takeIf { r.isSuccessful }?.let { json.decodeFromString(s, it) }
            }
        }.getOrNull()
    }

    private companion object {
        const val PLAZO_MS = 4_000L
        val TIPOS_CASA = setOf(4, 5, 6)
        val TIPOS_CINES = setOf(2, 3)
        val MADRID: ZoneId = ZoneId.of("Europe/Madrid")
    }
}

package app.balootv.escritorio.episodios

import app.balootv.escritorio.reproductor.BuscadorSiguiente
import app.balootv.escritorio.reproductor.EpisodioReproducible
import app.balootv.escritorio.reproductor.PeticionReproduccion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/** Un episodio en la numeración de Cinemeta (la de los addons y la tele). */
data class EpisodioCinemeta(val temporada: Int, val numero: Int, val nombre: String?, val emision: Instant?)

@Serializable
private data class RespuestaCinemeta(val meta: MetaCinemeta? = null)

@Serializable
private data class MetaCinemeta(val videos: List<VideoCinemeta>? = null, val imdbRating: String? = null)

@Serializable
private data class VideoCinemeta(
    val season: Int? = null,
    val episode: Int? = null,
    val number: Int? = null,
    val name: String? = null,
    val title: String? = null,
    val released: String? = null,
)

/**
 * Cinemeta, el catálogo público de Stremio que usa la tele para la lista de episodios de una serie (por IMDb): su
 * numeración es la de los addons de fuentes. Sin clave. Se recuerda mientras el programa esté abierto.
 */
class ClienteCinemeta(private val http: OkHttpClient, private val base: String = "https://v3-cinemeta.strem.io") {
    private val json = Json { ignoreUnknownKeys = true }
    private val memoria = ConcurrentHashMap<String, List<EpisodioCinemeta>>()

    /** Los episodios en orden, sin especiales (temporada 0); null si Cinemeta no contesta. */
    suspend fun episodios(imdb: String): List<EpisodioCinemeta>? {
        memoria[imdb]?.let { return it }
        val r = pedir("meta/series/$imdb.json") ?: return null
        return episodiosDe(r).also { memoria[imdb] = it }
    }

    /** La nota de IMDb (con punto o coma; vacía o 0, sin nota). [serie]: si es una serie. */
    suspend fun nota(serie: Boolean, imdb: String): Float? =
        pedir("meta/${if (serie) "series" else "movie"}/$imdb.json")?.meta?.imdbRating?.replace(',', '.')?.toFloatOrNull()?.takeIf { it > 0f }

    private suspend fun pedir(ruta: String): RespuestaCinemeta? = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(Request.Builder().url("$base/$ruta").build()).execute().use { r ->
                r.body?.string()?.takeIf { r.isSuccessful }?.let { json.decodeFromString(RespuestaCinemeta.serializer(), it) }
            }
        }.getOrNull()
    }

    companion object {
        /** Como la tele (`MetaMapper.kt`): el número en `episode` o `number`, el título en `name` o `title`. */
        fun episodiosDe(cuerpo: String): List<EpisodioCinemeta> =
            episodiosDe(Json { ignoreUnknownKeys = true }.decodeFromString(RespuestaCinemeta.serializer(), cuerpo))

        private fun episodiosDe(r: RespuestaCinemeta): List<EpisodioCinemeta> = r.meta?.videos.orEmpty()
            .mapNotNull { v ->
                val t = v.season?.takeIf { it > 0 } ?: return@mapNotNull null
                val n = v.episode ?: v.number ?: return@mapNotNull null
                EpisodioCinemeta(t, n, (v.name ?: v.title)?.takeIf { it.isNotBlank() }, v.released?.let { runCatching { Instant.parse(it) }.getOrNull() })
            }
            .distinctBy { it.temporada to it.numero }
            .sortedWith(compareBy(EpisodioCinemeta::temporada, EpisodioCinemeta::numero))

        /** El episodio que va después de T[temporada]·E[numero] en [lista], si ya se ha emitido ([ahora]). */
        fun siguiente(lista: List<EpisodioCinemeta>, temporada: Int, numero: Int, ahora: Instant): EpisodioCinemeta? {
            val i = lista.indexOfFirst { it.temporada == temporada && it.numero == numero }
            if (i < 0) return null
            return lista.getOrNull(i + 1)?.takeIf { it.emision == null || !it.emision.isAfter(ahora) }
        }
    }
}

/** El siguiente episodio para la cuenta atrás del reproductor, con la lista de Cinemeta. */
class BuscadorSiguienteCinemeta(private val cinemeta: ClienteCinemeta, private val ahora: () -> Instant = Instant::now) : BuscadorSiguiente {
    override suspend fun despues(p: PeticionReproduccion, e: EpisodioReproducible): EpisodioReproducible? {
        if (!p.imdb.startsWith("tt")) return null
        val lista = cinemeta.episodios(p.imdb) ?: return null
        return ClienteCinemeta.siguiente(lista, e.temporada, e.episodio, ahora())?.let { EpisodioReproducible(it.temporada, it.numero, it.nombre) }
    }
}

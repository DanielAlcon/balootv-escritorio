package app.balootv.escritorio.tmdb

import app.balootv.escritorio.episodios.ClienteCinemeta
import app.balootv.escritorio.modelo.Tarjeta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap

@Serializable
private data class IdsExternos(@SerialName("imdb_id") val imdb: String? = null)

/**
 * La nota de IMDb de un título, como la tele (`NotaImdb.kt`): la de Cinemeta por su id de IMDb, que TMDB da por
 * `external_ids`. La nota de TMDB nunca se hace pasar por la de IMDb. Se recuerda mientras el programa esté abierto.
 */
class Notas(
    private val http: OkHttpClient,
    private val apiKey: String,
    private val cinemeta: ClienteCinemeta,
    private val base: String = "https://api.themoviedb.org/3",
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val imdbs = ConcurrentHashMap<String, String>()
    private val notas = ConcurrentHashMap<String, Float>()

    suspend fun nota(t: Tarjeta): Float? {
        val imdb = t.imdb ?: t.tmdbId?.let { imdb(t.serie, it) } ?: return null
        notas[imdb]?.let { return it }
        return cinemeta.nota(t.serie, imdb)?.also { notas[imdb] = it }
    }

    /** El id de IMDb de un título de TMDB; null si TMDB no lo tiene o no contesta. */
    suspend fun imdb(serie: Boolean, tmdb: Int): String? {
        val clave = "$serie:$tmdb"
        imdbs[clave]?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val url = "$base/${if (serie) "tv" else "movie"}/$tmdb/external_ids".toHttpUrl().newBuilder()
                    .addQueryParameter("api_key", apiKey).build()
                http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    r.body?.string()?.takeIf { r.isSuccessful }?.let { json.decodeFromString(IdsExternos.serializer(), it).imdb }
                }
            }.getOrNull()?.takeIf { it.startsWith("tt") }?.also { imdbs[clave] = it }
        }
    }
}

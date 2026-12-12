package app.balootv.cerebro.catalogo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** Lo que el catálogo necesita de TMDB; en las pruebas se sustituye por uno falso. */
interface FuenteTmdb {
    suspend fun descubrir(tipo: TipoFila, parametros: Map<String, String>): List<Titulo>?
    suspend fun buscar(tipo: TipoFila, texto: String, pagina: Int): List<Titulo>?

    /** La ficha en castellano de un título (para lo que llega de Trakt); null si TMDB falla o no lo tiene. */
    suspend fun ficha(tipo: TipoFila, id: Int): Titulo? = null

    /** El nombre en inglés de un título (para el anime sin traducción española); null si TMDB falla. */
    suspend fun nombreEnIngles(tipo: TipoFila, id: Int): String? = null

    /** Los carteles en castellano y en inglés de un título (para el anime, [CartelAnime]); null si TMDB falla. */
    suspend fun carteles(tipo: TipoFila, id: Int): List<CartelTmdb>? = null
}

/**
 * Pide a TMDB las filas (`discover`), las búsquedas (`search`) y las fichas (`movie/{id}`, `tv/{id}`) del catálogo. Devuelve null si TMDB falla:
 * quien llama decide qué hacer con una fila que no ha llegado. Como mucho 4 consultas a la vez, para no
 * saturar la red mientras el Inicio se dibuja.
 */
class ClienteTmdbCatalogo(
    private val http: OkHttpClient,
    private val apiKey: String,
    private val base: String = "https://api.themoviedb.org/3",
    private val hoy: () -> LocalDate = LocalDate::now,
) : FuenteTmdb {
    private val turnos = Semaphore(4)

    override suspend fun descubrir(tipo: TipoFila, parametros: Map<String, String>): List<Titulo>? =
        pedir("discover/${ruta(tipo)}", parametros, tipo)

    override suspend fun buscar(tipo: TipoFila, texto: String, pagina: Int): List<Titulo>? {
        if (texto.isBlank()) return emptyList()
        return pedir("search/${ruta(tipo)}", mapOf("query" to texto.trim(), "language" to "es-ES", "page" to pagina.toString()), tipo)
    }

    override suspend fun ficha(tipo: TipoFila, id: Int): Titulo? {
        val parametros = mapOf("language" to "es-ES") +
            (if (tipo == TipoFila.PELICULA) mapOf("append_to_response" to "release_dates") else emptyMap())
        return pedirCuerpo("${ruta(tipo)}/$id", parametros)?.let { TmdbCatalogoJson.ficha(it, tipo, hoy()) }
    }

    override suspend fun nombreEnIngles(tipo: TipoFila, id: Int): String? =
        pedirCuerpo("${ruta(tipo)}/$id", mapOf("language" to "en-US"))?.let { TmdbCatalogoJson.ficha(it, tipo, hoy())?.nombre }

    override suspend fun carteles(tipo: TipoFila, id: Int): List<CartelTmdb>? =
        pedirCuerpo("${ruta(tipo)}/$id/images", mapOf("include_image_language" to CartelAnime.IDIOMAS.joinToString(",")))
            ?.let(TmdbCatalogoJson::carteles)

    private fun ruta(tipo: TipoFila) = if (tipo == TipoFila.SERIE) "tv" else "movie"

    private suspend fun pedir(camino: String, parametros: Map<String, String>, tipo: TipoFila): List<Titulo>? =
        pedirCuerpo(camino, parametros)?.let { runCatching { TmdbCatalogoJson.titulos(it, tipo) }.getOrNull() }

    private suspend fun pedirCuerpo(camino: String, parametros: Map<String, String>): String? =
        turnos.withPermit {
            withContext(Dispatchers.IO) {
                runCatching {
                    val url = "$base/$camino".toHttpUrl().newBuilder().apply {
                        parametros.forEach { (k, v) -> addQueryParameter(k, v) }
                        addQueryParameter("api_key", apiKey)
                    }.build()
                    http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                        val cuerpo = r.body?.string()
                        if (!r.isSuccessful) null else cuerpo
                    }
                }.getOrNull()
            }
        }

    companion object {
        private const val HORAS_CACHE = 6

        /**
         * Cliente de la app: caché propia en disco ([carpeta] dentro de [cache], de [megas] MB) y respuestas guardadas
         * 6 h aunque TMDB diga otra cosa, para que volver a abrir la app el mismo día no repita consultas. Cada cliente,
         * su carpeta: dos cachés de OkHttp no pueden compartir una.
         */
        fun deLaApp(
            base: OkHttpClient, cache: File, apiKey: String, carpeta: String = "balootv_tmdb", megas: Long = 20,
        ): ClienteTmdbCatalogo {
            val http = base.newBuilder()
                .cache(Cache(File(cache, carpeta), megas * 1024 * 1024))
                .addNetworkInterceptor { cadena ->
                    cadena.proceed(cadena.request()).newBuilder()
                        .removeHeader("Pragma")
                        .header("Cache-Control", "public, max-age=${HORAS_CACHE * 3600}")
                        .build()
                }
                .callTimeout(8, TimeUnit.SECONDS)
                .build()
            return ClienteTmdbCatalogo(http, apiKey)
        }
    }
}

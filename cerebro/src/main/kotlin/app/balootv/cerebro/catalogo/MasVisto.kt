package app.balootv.cerebro.catalogo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/** Lo más visto del mes, de más a menos, como ids de TMDB; en las pruebas se sustituye por uno falso. */
fun interface FuenteMasVisto {
    /** null si no se ha podido pedir. */
    suspend fun masVisto(tipo: TipoFila): List<Int>?

    /** Lo más visto del mes de series de anime; null si no se ha podido pedir (o la fuente no lo tiene). */
    suspend fun masVistoAnime(): List<Int>? = null
}

/**
 * Lo más visto del mes de Trakt (`movies|shows/watched/monthly`), la llamada pública que usa el Inicio: no hace falta
 * cuenta, basta el id de la app. Solo da los ids; la ficha en castellano la pone TMDB ([FuenteTmdb.ficha]). Si Trakt
 * falla o da una lista vacía, vale la última lista buena guardada (la de ayer), si la hay.
 */
class ClienteTraktMasVisto(
    private val http: OkHttpClient,
    private val clientId: String,
    private val base: String = "https://api.trakt.tv",
) : FuenteMasVisto {

    override suspend fun masVisto(tipo: TipoFila): List<Int>? =
        pedir(if (tipo == TipoFila.SERIE) "shows" else "movies", tipo, emptyMap())

    /** Las series con el género anime de Trakt (filtro de sus listas públicas). */
    override suspend fun masVistoAnime(): List<Int>? = pedir("shows", TipoFila.SERIE, mapOf("genres" to "anime"))

    private suspend fun pedir(ruta: String, tipo: TipoFila, filtros: Map<String, String>): List<Int>? = withContext(Dispatchers.IO) {
        val url = "$base/$ruta/watched/monthly".toHttpUrl().newBuilder().apply {
            filtros.forEach { (k, v) -> addQueryParameter(k, v) }
            addQueryParameter("limit", LIMITE.toString())
        }.build()
        val peticion = Request.Builder().url(url)
            .header("trakt-api-version", "2")
            .header("trakt-api-key", clientId)
            .header("Content-Type", "application/json")
            .build()
        val ahora = leer(peticion, tipo)
        if (!ahora.isNullOrEmpty()) return@withContext ahora
        leer(peticion.newBuilder().cacheControl(CacheControl.FORCE_CACHE).build(), tipo)?.takeIf { it.isNotEmpty() } ?: ahora
    }

    private fun leer(peticion: Request, tipo: TipoFila): List<Int>? = runCatching {
        http.newCall(peticion).execute().use { r ->
            val cuerpo = r.body?.string()
            if (!r.isSuccessful || cuerpo == null) null else ids(cuerpo, tipo)
        }
    }.getOrNull()

    companion object {
        /** De sobra: luego se quitan el anime, los programas, lo que no tiene ficha en castellano y lo de Estrenos. */
        const val LIMITE = 60
        private const val HORAS_CACHE = 24
        private const val ESPERA_SEGUNDOS = 6L

        /** Los ids de TMDB de una respuesta de Trakt, en su orden y sin repetir (los que no traen id de TMDB, fuera). */
        fun ids(cuerpo: String, tipo: TipoFila): List<Int> {
            val clave = if (tipo == TipoFila.SERIE) "show" else "movie"
            val lista = Json.parseToJsonElement(cuerpo) as? JsonArray ?: return emptyList()
            return lista.mapNotNull { e ->
                val ids = ((e as? JsonObject)?.get(clave) as? JsonObject)?.get("ids") as? JsonObject
                (ids?.get("tmdb") as? JsonPrimitive)?.intOrNull
            }.distinct()
        }

        /**
         * Cliente de la app: lo pedido se guarda un día en disco ([horas]), como el Inicio, y se conserva después para
         * cuando Trakt falle.
         */
        fun deLaApp(
            base: OkHttpClient, cache: File, clientId: String, servidor: String = "https://api.trakt.tv", horas: Int = HORAS_CACHE,
        ): ClienteTraktMasVisto {
            val http = base.newBuilder()
                .cache(Cache(File(cache, "balootv_trakt_mas_visto"), 2L * 1024 * 1024))
                .addNetworkInterceptor { cadena ->
                    val r = cadena.proceed(cadena.request())
                    // Una lista vacía (o un fallo) no se guarda: no puede pisar la buena del día ni la de ayer. Un 304
                    // confirma la guardada: sus cabeceras pasan a la copia, así que lleva las de una buena.
                    val mala = r.code != 304 && (!r.isSuccessful || r.peekBody(16).string().trim().let { it == "[]" || it.isEmpty() })
                    if (mala) {
                        r.newBuilder().header("Cache-Control", "no-store").build()
                    } else {
                        r.newBuilder()
                            .removeHeader("Pragma")
                            .removeHeader("Vary")
                            .header("Cache-Control", "public, max-age=${horas * 3600}")
                            .build()
                    }
                }
                // Como en la tele: sin límite, una Trakt lenta hacía esperar a la pestaña entera.
                .callTimeout(ESPERA_SEGUNDOS, TimeUnit.SECONDS)
                .build()
            return ClienteTraktMasVisto(http, clientId, servidor)
        }
    }
}

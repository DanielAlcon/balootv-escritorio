package app.balootv.cerebro.catalogo

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import okhttp3.Cache
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * El logo que lleva un cartel: el de la plataforma de España donde está incluido el título (suscripción), de las ocho
 * de [ConfigCatalogo.plataformas] y en su orden de preferencia. Las que el usuario haya quitado no cuentan. Si no
 * está en ninguna, sin logo. Es el mismo criterio en el Inicio, el Catálogo, Buscar y Mi lista.
 */
object CriterioLogo {

    /**
     * [dondeEsta]: los ids de TMDB de las plataformas donde está el título. [elegida]: la del filtro del Catálogo, si
     * hay una; todo lo de esa fila está en ella, así que es la que se enseña (la que explica por qué sale ahí).
     */
    fun elegir(dondeEsta: Collection<Int>, quitadas: Set<Int> = emptySet(), elegida: Plataforma? = null): Plataforma? {
        if (elegida != null && elegida.id !in quitadas) return elegida
        return ConfigCatalogo.plataformas.firstOrNull { it.id in dondeEsta && it.id !in quitadas }
    }
}

/** Las plataformas de España (suscripción) donde está un título, como ids de TMDB; en las pruebas, una falsa. */
fun interface FuentePlataformas {
    /** null si no se ha podido pedir (se vuelve a intentar la próxima vez). */
    suspend fun plataformas(tipo: TipoFila, id: Int): Set<Int>?
}

/**
 * Los logos de los carteles, pedidos uno a uno cuando el cartel se ve y recordados mientras dura la app (y tres días en
 * la caché del cliente). No frenan las filas: el cartel se pinta enseguida y el logo llega después, con sus propios
 * turnos ([TURNOS]), aparte de los de las filas. Lo que no se sabe se pide tras [esperaMs] en pantalla: si el cartel se
 * pasa de largo (y quien llama cancela), no se pide. [quitadas]: las plataformas que el usuario no quiere ver.
 */
class LogosPlataforma(
    private val fuente: FuentePlataformas,
    private val quitadas: () -> Set<Int> = { emptySet() },
    private val esperaMs: Long = ESPERA_MS,
) {
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val turnos = Semaphore(TURNOS)
    private val sabidas = ConcurrentHashMap<String, Set<Int>>()
    private val enCurso = ConcurrentHashMap<String, Deferred<Set<Int>?>>()

    /** Lo que ya se sabe, sin pedir nada (para pintar el cartel con su logo a la primera); null si aún no se sabe. */
    fun sabida(tipo: TipoFila, id: Int, elegida: Plataforma? = null): Plataforma? =
        sabidas[clave(tipo, id)]?.let { CriterioLogo.elegir(it, quitadas(), elegida) } ?: elegida

    /** La plataforma del logo de un título; null si no está en ninguna o si no se ha podido saber. */
    suspend fun de(tipo: TipoFila, id: Int, elegida: Plataforma? = null): Plataforma? {
        if (elegida != null) return CriterioLogo.elegir(emptySet(), quitadas(), elegida) ?: de(tipo, id)
        val c = clave(tipo, id)
        if (esperaMs > 0 && sabidas[c] == null && enCurso[c] == null) delay(esperaMs)
        val ids = sabidas[c] ?: enCurso.computeIfAbsent(c) { pedir(c, tipo, id) }.await() ?: return null
        return CriterioLogo.elegir(ids, quitadas())
    }

    /**
     * Una sola petición por título aunque lo pidan varios carteles a la vez. Sigue aunque el cartel que la pidió
     * desaparezca (lo recordado sirve al volver). Lo que falla no se recuerda.
     */
    private fun pedir(c: String, tipo: TipoFila, id: Int): Deferred<Set<Int>?> =
        // Perezosa: no empieza hasta que ya está en [enCurso], así que al acabar siempre se quita de ahí.
        ambito.async(start = CoroutineStart.LAZY) {
            try {
                turnos.withPermit { fuente.plataformas(tipo, id) }?.also {
                    if (sabidas.size >= MAXIMO) sabidas.keys.take(sabidas.size - MAXIMO + 1).forEach { k -> sabidas.remove(k) }
                    sabidas[c] = it
                }
            } finally {
                enCurso.remove(c)
            }
        }

    private fun clave(tipo: TipoFila, id: Int) = "${tipo.name}:$id"

    companion object {
        /** Consultas a la vez, como la tele. */
        const val TURNOS = 2
        /** Lo que un cartel tiene que estar en pantalla antes de preguntar por su logo. */
        const val ESPERA_MS = 300L
        private const val MAXIMO = 3000
    }
}

/**
 * Las plataformas de un título en TMDB (`movie|tv/{id}/watch/providers`): solo las de suscripción (`flatrate`) de
 * España, como la ficha.
 */
class ClienteTmdbPlataformas(
    private val http: OkHttpClient,
    private val apiKey: String,
    private val base: String = "https://api.themoviedb.org/3",
) : FuentePlataformas {

    override suspend fun plataformas(tipo: TipoFila, id: Int): Set<Int>? = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$base/${if (tipo == TipoFila.SERIE) "tv" else "movie"}/$id/watch/providers".toHttpUrl().newBuilder()
                .addQueryParameter("api_key", apiKey)
                .build()
            http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                val cuerpo = r.body?.string()
                if (!r.isSuccessful || cuerpo == null) null else ids(cuerpo)
            }
        }.getOrNull()
    }

    companion object {
        /** Lo que se guarda cada respuesta: lo que está en cada plataforma cambia poco de un día a otro. */
        const val HORAS_CACHE = 72

        /** Los ids de las plataformas de suscripción de España de una respuesta de `watch/providers`. */
        fun ids(cuerpo: String): Set<Int> {
            val espana = ((Json.parseToJsonElement(cuerpo) as? JsonObject)?.get("results") as? JsonObject)?.get("ES") as? JsonObject
            val suscripcion = espana?.get("flatrate") as? JsonArray ?: return emptySet()
            return suscripcion.mapNotNull { ((it as? JsonObject)?.get("provider_id") as? JsonPrimitive)?.intOrNull }.toSet()
        }

        /**
         * Cliente de la app: caché propia en disco y cada respuesta buena guardada [HORAS_CACHE] horas. TMDB da los
         * países de todo el mundo (unos KB por título): 30 MB dan para unos miles de carteles.
         */
        fun deLaApp(base: OkHttpClient, cache: File, apiKey: String, servidor: String = "https://api.themoviedb.org/3"): ClienteTmdbPlataformas {
            val http = base.newBuilder()
                .cache(Cache(File(cache, "balootv_tmdb_plataformas"), 30L * 1024 * 1024))
                .addNetworkInterceptor { cadena ->
                    val r = cadena.proceed(cadena.request())
                    if (!r.isSuccessful) r else r.newBuilder()
                        .removeHeader("Pragma")
                        .removeHeader("Vary")
                        .header("Cache-Control", "public, max-age=${HORAS_CACHE * 3600}")
                        .build()
                }
                .callTimeout(8, TimeUnit.SECONDS)
                .build()
            return ClienteTmdbPlataformas(http, apiKey, servidor)
        }
    }
}

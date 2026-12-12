package app.balootv.cerebro.reproduccion

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

private val json = Json { ignoreUnknownKeys = true; isLenient = true }

private fun OkHttpClient.leer(url: String, agente: String): String? = runCatching {
    newCall(Request.Builder().url(url).header("User-Agent", agente).build()).execute().use { r ->
        if (r.isSuccessful) r.body?.string() else null
    }
}.getOrNull()

private fun JsonObject.texto(clave: String): String? = (this[clave] as? JsonPrimitive)?.contentOrNull

/**
 * Subtítulos de OpenSubtitles por el addon v3 de Stremio, como la tele: solo los de idioma español; de ellos,
 * [SubtitulosCastellano] decide cuál ofrecer. Cualquier fallo es «no hay».
 */
class ClienteOpenSubtitles(
    private val http: OkHttpClient,
    private val base: String = "https://opensubtitles-v3.strem.io",
    private val agente: String = "BalooTV",
) {
    suspend fun buscar(imdb: String, temporada: Int? = null, episodio: Int? = null): List<SubtituloExterno> =
        withContext(Dispatchers.IO) {
            val ruta = if (temporada != null && episodio != null) "series/$imdb:$temporada:$episodio" else "movie/$imdb"
            leer(http.leer("$base/subtitles/$ruta.json", agente) ?: return@withContext emptyList())
        }

    companion object {
        fun leer(cuerpo: String): List<SubtituloExterno> {
            val raiz = runCatching { json.parseToJsonElement(cuerpo) }.getOrNull() as? JsonObject ?: return emptyList()
            val lista = raiz["subtitles"] as? JsonArray ?: return emptyList()
            return lista.mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                val url = o.texto("url") ?: return@mapNotNull null
                val idioma = o.texto("lang") ?: return@mapNotNull null
                if (idioma.lowercase() !in setOf("spa", "spn", "es", "esp", "es-es")) return@mapNotNull null
                SubtituloExterno(o.texto("id") ?: url, url, idioma)
            }
        }
    }
}

/** Un tramo del vídeo, en milisegundos. */
data class Tramo(val desdeMs: Long, val hastaMs: Long) {
    operator fun contains(ms: Long) = ms in desdeMs until hastaMs
}

/** Lo que IntroDB sabe de un episodio o película: la intro, el resumen y los créditos. */
data class Saltos(val intro: Tramo? = null, val resumen: Tramo? = null, val creditos: Tramo? = null)

/** IntroDB (`/segments`), como el «Saltar intro» de la tele. Cualquier fallo es «no se sabe». */
class ClienteIntroDb(
    private val http: OkHttpClient,
    private val base: String = "https://api.introdb.app",
    private val agente: String = "BalooTV",
) {
    suspend fun saltos(imdb: String, temporada: Int? = null, episodio: Int? = null): Saltos = withContext(Dispatchers.IO) {
        val url = buildString {
            append("$base/segments?imdb_id=$imdb")
            if (temporada != null && episodio != null) append("&season=$temporada&episode=$episodio") else append("&is_movie=true")
        }
        leer(http.leer(url, agente) ?: return@withContext Saltos())
    }

    companion object {
        fun leer(cuerpo: String): Saltos {
            val raiz = runCatching { json.parseToJsonElement(cuerpo) }.getOrNull() as? JsonObject ?: return Saltos()
            fun tramo(clave: String): Tramo? {
                val o = raiz[clave] as? JsonObject ?: return null
                val desde = (o["start_ms"] as? JsonPrimitive)?.longOrNull
                    ?: (o["start_sec"] as? JsonPrimitive)?.doubleOrNull?.let { (it * 1000).toLong() } ?: return null
                val hasta = (o["end_ms"] as? JsonPrimitive)?.longOrNull
                    ?: (o["end_sec"] as? JsonPrimitive)?.doubleOrNull?.let { (it * 1000).toLong() } ?: return null
                return if (hasta > desde) Tramo(desde, hasta) else null
            }
            return Saltos(intro = tramo("intro"), resumen = tramo("recap"), creditos = tramo("outro"))
        }
    }
}

package app.balootv.escritorio.trakt

import app.balootv.escritorio.trakt.ClienteTrakt.Companion.q
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Una escritura en Trakt: hecha, sin red, rechazada por el límite de la cuenta (420) o por otro error. */
enum class Escritura { HECHA, SIN_RED, LIMITE, ERROR }

/**
 * Las llamadas a Trakt que usa el programa, ya leídas. Las lecturas devuelven null si no hay red o Trakt falla: quien
 * llama decide (el Inicio, por ejemplo, se queda con lo que tenía).
 */
class RepositorioTrakt(val cliente: ClienteTrakt) {
    private val json = Json { ignoreUnknownKeys = true }

    val conCuenta: Boolean get() = cliente.conCuenta

    /** El usuario de la cuenta vinculada; null sin cuenta. */
    val usuario: String? get() = cliente.sesion.sesion.value?.usuario

    /** Todas las páginas de `sync/watched/{movies|shows}`; null si alguna falla (sin lo visto, las filas no valen). */
    suspend fun vistos(series: Boolean): List<TraktVisto>? {
        val todo = mutableListOf<TraktVisto>()
        for (pagina in 1..MAXIMO_PAGINAS) {
            val r = cliente.get(
                "sync/watched/${if (series) "shows" else "movies"}",
                buildMap {
                    put("page", "$pagina"); put("limit", "$POR_PAGINA")
                    if (series) put("extended", "full,noseasons")
                },
            )?.takeIf { it.bien } ?: return null
            val items = leer(r.cuerpo, ListSerializer(TraktVisto.serializer())) ?: return null
            todo += items
            val total = r.paginas
            if (items.isEmpty() || total == null || pagina >= total) return todo
        }
        return todo
    }

    suspend fun peliculasRecomendadas() = lista("recommendations/movies", TraktPelicula.serializer(), RECOMENDADAS)
    suspend fun seriesRecomendadas() = lista("recommendations/shows", TraktSerie.serializer(), RECOMENDADAS)

    suspend fun peliculasRelacionadas(traktId: Int) = lista("movies/$traktId/related", TraktPelicula.serializer(), RELACIONADAS)
    suspend fun seriesRelacionadas(traktId: Int) = lista("shows/$traktId/related", TraktSerie.serializer(), RELACIONADAS)

    /** Lo más visto de [periodo] (`weekly` o `monthly`): público, sin sesión. */
    suspend fun masVisto(series: Boolean, periodo: String): List<TraktMasVisto>? =
        lista("${if (series) "shows" else "movies"}/watched/$periodo", TraktMasVisto.serializer(), mapOf("limit" to "30"), conSesion = false)

    suspend fun progreso(traktId: Int): TraktProgreso? = progreso(traktId.toString())

    /** [id]: el de Trakt o el de IMDb (Trakt acepta los dos en la ruta). */
    suspend fun progreso(id: String): TraktProgreso? =
        cliente.get("shows/$id/progress/watched")?.takeIf { it.bien }?.let { leer(it.cuerpo, TraktProgreso.serializer()) }

    suspend fun playback(): List<TraktPlayback>? = lista("sync/playback", TraktPlayback.serializer())

    /** Mi lista: la watchlist de películas y series, lo último apuntado primero. */
    suspend fun miLista(): List<TraktApuntado>? = lista("sync/watchlist", TraktApuntado.serializer(), mapOf("sort_by" to "added", "sort_how" to "desc"))

    /** Las listas propias del usuario (no la de seguimiento). Solo se leen. */
    suspend fun misListas(): List<TraktListaPropia>? = lista("users/me/lists", TraktListaPropia.serializer())

    /** Las películas y series de la lista propia [id] (el de Trakt), en su orden. */
    suspend fun elementosLista(id: Int): List<TraktApuntado>? = lista("users/me/lists/$id/items/movie,show", TraktApuntado.serializer())

    suspend fun apuntar(serie: Boolean, ids: TraktIds): Escritura = escribir("sync/watchlist", cuerpoIds(serie, ids))
    suspend fun desapuntar(serie: Boolean, ids: TraktIds): Escritura = escribir("sync/watchlist/remove", cuerpoIds(serie, ids))

    /** Marca como vista una película (o un episodio de la serie [ids]) en [vistoEn] (ISO 8601, UTC). */
    suspend fun marcarVisto(ids: TraktIds, temporada: Int?, episodio: Int?, vistoEn: String): Escritura {
        val cuerpo = if (temporada != null && episodio != null) {
            """{"shows":[{"ids":${idsJson(ids)},"seasons":[{"number":$temporada,"episodes":[{"number":$episodio,"watched_at":${q(vistoEn)}}]}]}]}"""
        } else {
            """{"movies":[{"ids":${idsJson(ids)},"watched_at":${q(vistoEn)}}]}"""
        }
        return escribir("sync/history", cuerpo)
    }

    /**
     * `scrobble/{start|pause|stop}`. [progreso] en %. 409 (ya apuntado hace un momento) cuenta como hecho. Con
     * [temporada] y [episodio], el episodio de la serie [ids].
     */
    suspend fun scrobble(accion: String, ids: TraktIds, temporada: Int?, episodio: Int?, progreso: Double): Escritura {
        val p = "%.2f".format(java.util.Locale.ROOT, progreso.coerceIn(0.0, 100.0))
        val cuerpo = if (temporada != null && episodio != null) {
            """{"show":{"ids":${idsJson(ids)}},"episode":{"season":$temporada,"number":$episodio},"progress":$p}"""
        } else {
            """{"movie":{"ids":${idsJson(ids)}},"progress":$p}"""
        }
        val r = cliente.post("scrobble/$accion", cuerpo) ?: return Escritura.SIN_RED
        return when {
            r.bien || r.codigo == 409 -> Escritura.HECHA
            r.limite -> Escritura.LIMITE
            else -> Escritura.ERROR
        }
    }

    private suspend fun escribir(ruta: String, cuerpo: String): Escritura {
        val r = cliente.post(ruta, cuerpo) ?: return Escritura.SIN_RED
        return when {
            r.bien -> Escritura.HECHA
            r.limite -> Escritura.LIMITE
            else -> Escritura.ERROR
        }
    }

    private suspend fun <T> lista(ruta: String, s: KSerializer<T>, parametros: Map<String, String> = emptyMap(), conSesion: Boolean = true): List<T>? =
        cliente.get(ruta, parametros, conSesion)?.takeIf { it.bien }?.let { leer(it.cuerpo, ListSerializer(s)) }

    private fun <T> leer(cuerpo: String?, s: KSerializer<T>): T? = cuerpo?.let { runCatching { json.decodeFromString(s, it) }.getOrNull() }

    private fun cuerpoIds(serie: Boolean, ids: TraktIds) = """{"${if (serie) "shows" else "movies"}":[{"ids":${idsJson(ids)}}]}"""

    private fun idsJson(ids: TraktIds): String = listOfNotNull(
        ids.trakt?.let { "\"trakt\":$it" },
        ids.tmdb?.let { "\"tmdb\":$it" },
        ids.imdb?.takeIf { it.startsWith("tt") }?.let { "\"imdb\":${q(it)}" },
    ).joinToString(",", "{", "}")

    private companion object {
        const val POR_PAGINA = 250
        const val MAXIMO_PAGINAS = 20
        /** Trakt da 10 si no se le pide más: con lo ya visto fuera, la fila no llegaría a 20. */
        val RELACIONADAS = mapOf("extended" to "min", "limit" to "30")
        val RECOMENDADAS = mapOf("limit" to "30", "ignore_collected" to "true", "ignore_watchlisted" to "true")
    }
}

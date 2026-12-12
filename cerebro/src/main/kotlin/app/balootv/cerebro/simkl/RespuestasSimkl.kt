package app.balootv.cerebro.simkl

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import java.time.Instant
import java.time.format.DateTimeParseException

/** `POST /oauth2/device`: el código que se enseña y el que se sondea (este nunca se enseña ni se registra). */
data class CodigoDispositivo(
    val deviceCode: String,
    val userCode: String,
    val url: String,
    val urlCompleta: String?,
    val caducaEnS: Long,
    val intervaloS: Long,
) {
    override fun toString() = "CodigoDispositivo(userCode=$userCode, caducaEnS=$caducaEnS, intervaloS=$intervaloS)"
}

/** Los tokens que da `POST /oauth2/token` (al aprobar o al renovar). [escritura]: el permiso incluye `media:write`. */
data class TokensSimkl(val accessToken: String, val refreshToken: String, val duraS: Long, val escritura: Boolean) {
    override fun toString() = "TokensSimkl(duraS=$duraS, escritura=$escritura)"
}

/** Lo que responde cada sondeo de la vinculación. */
sealed interface Sondeo {
    data object Pendiente : Sondeo
    data object MasDespacio : Sondeo
    data object Caducado : Sondeo
    data object ClienteInvalido : Sondeo
    data class Aprobado(val tokens: TokensSimkl) : Sondeo
    data class Otro(val codigo: Int, val error: String?) : Sondeo
}

/** `GET /users/settings`: el nombre que se enseña en Ajustes, el id de la cuenta y su plan (`free`, `pro`, `vip`). */
data class AjustesSimkl(val nombre: String, val idCuenta: Long?, val plan: String?)

/**
 * Algo en pausa en SIMKL (`GET /sync/playback`): uno por título. [progreso] en % (0-100). El episodio va en la
 * numeración de TMDB/TVDB (`tvdb_season`/`tvdb_number` si vienen, que en el anime difieren de las de AniDB).
 */
data class PausadoSimkl(
    val id: Long,
    val progreso: Double,
    val pausadoEn: Instant?,
    val titulo: TituloSimkl,
    val episodio: EpisodioSimkl?,
) {
    /** Si es lo mismo que se va a ver: el mismo título (por TMDB o IMDb) y, en una serie, el mismo episodio. */
    fun corresponde(medio: MedioSimkl, tmdb: Int?, imdb: String?, episodio: EpisodioSimkl?): Boolean {
        if (titulo.medio != medio) return false
        val mismo = (tmdb != null && titulo.tmdb == tmdb) || (!imdb.isNullOrBlank() && titulo.imdb == imdb)
        return mismo && (medio == MedioSimkl.PELICULA || this.episodio == episodio)
    }
}

/**
 * Algo en «Plan to watch» (`GET /sync/all-items/{tipo}/plantowatch`). [visto]: tiene algo visto (una película vista o
 * episodios vistos de una serie que se pasó a «Plan to watch»); quitarlo de la biblioteca borraría eso.
 */
data class PendienteSimkl(val titulo: TituloSimkl, val anadidoEn: Instant?, val visto: Boolean = false)

/** Una lista personal (solo PRO y VIP). */
data class ListaSimkl(val id: Long, val nombre: String, val elementos: Int, val tipo: String?)

/**
 * `GET /sync/activities`: la marca de tiempo de cada lista, para no bajar nada que no haya cambiado. [json] se guarda
 * tal cual y se compara con la siguiente.
 */
class ActividadesSimkl(val json: JsonObject) {
    val todo: String? get() = texto(json["all"])

    /** La marca de [campo] (`playback`, `plantowatch`, `removed_from_list`…) en [grupo] (`movies`, `tv_shows`, `anime`). */
    fun de(grupo: String, campo: String): String? = texto((json[grupo] as? JsonObject)?.get(campo))

    /** La de las listas personales. */
    val listas: String? get() = texto(((json["custom_lists"] as? JsonObject)?.get("lists") as? JsonObject)?.get("all"))

    /** Si [campo] de algún [grupos] cambió desde [anterior] (sin anterior, siempre). */
    fun cambio(anterior: ActividadesSimkl?, campos: List<String>, grupos: List<String> = GRUPOS): Boolean =
        anterior == null || grupos.any { g -> campos.any { c -> de(g, c) != anterior.de(g, c) } }

    fun aTexto(): String = json.toString()

    companion object {
        val GRUPOS = listOf("movies", "tv_shows", "anime")

        fun desde(texto: String?): ActividadesSimkl? =
            texto?.let { runCatching { ActividadesSimkl(Json.parseToJsonElement(it) as JsonObject) }.getOrNull() }
    }
}

/** Lectura de las respuestas de SIMKL con `JsonElement`, tolerante: lo que falta o no se entiende es null. */
internal object LeerSimkl {

    private val json = Json { ignoreUnknownKeys = true }

    fun objeto(texto: String): JsonObject? = runCatching { json.parseToJsonElement(texto) as? JsonObject }.getOrNull()

    fun lista(texto: String): JsonArray? = runCatching { json.parseToJsonElement(texto) as? JsonArray }.getOrNull()

    /**
     * `POST /sync/watched` con un título: si ya está en «vista», «viendo» o «en pausa», o tiene algo visto. Una
     * respuesta que no se entiende cuenta como que no.
     */
    fun yaVisto(texto: String): Boolean {
        val item = lista(texto)?.firstOrNull() as? JsonObject ?: return false
        if (item["result"]?.let { (it as? JsonPrimitive)?.booleanOrNull } != true) return false
        return texto(item["list"]) in setOf("completed", "watching", "hold") || instante(item["last_watched_at"]) != null
    }

    /** El `error` de una respuesta con error (los dos formatos de SIMKL lo llevan). */
    fun error(texto: String): String? = objeto(texto)?.let { texto(it["error"]) }

    fun codigo(texto: String): CodigoDispositivo? {
        val o = objeto(texto) ?: return null
        return CodigoDispositivo(
            deviceCode = texto(o["device_code"]) ?: return null,
            userCode = texto(o["user_code"]) ?: return null,
            url = texto(o["verification_uri"]) ?: "https://simkl.com/pin",
            urlCompleta = texto(o["verification_uri_complete"]),
            caducaEnS = entero(o["expires_in"]) ?: 900,
            intervaloS = entero(o["interval"]) ?: 5,
        )
    }

    fun tokens(texto: String): TokensSimkl? {
        val o = objeto(texto) ?: return null
        val acceso = texto(o["access_token"]) ?: return null
        return TokensSimkl(
            accessToken = acceso,
            refreshToken = texto(o["refresh_token"]).orEmpty(),
            duraS = entero(o["expires_in"]) ?: 604_800,
            escritura = texto(o["scope"])?.split(' ')?.contains("media:write") == true,
        )
    }

    fun ajustes(texto: String): AjustesSimkl? {
        val o = objeto(texto) ?: return null
        val usuario = o["user"] as? JsonObject
        val cuenta = o["account"] as? JsonObject
        return AjustesSimkl(
            nombre = texto(usuario?.get("name")).orEmpty(),
            idCuenta = entero(cuenta?.get("id")),
            plan = texto(cuenta?.get("type")),
        )
    }

    fun pausados(texto: String): List<PausadoSimkl> = lista(texto).orEmpty().mapNotNull { e ->
        val o = e as? JsonObject ?: return@mapNotNull null
        val id = entero(o["id"]) ?: return@mapNotNull null
        val pelicula = o["movie"] as? JsonObject
        val serie = (o["show"] ?: o["anime"]) as? JsonObject
        val titulo = titulo(pelicula, serie) ?: return@mapNotNull null
        val episodio = (o["episode"] as? JsonObject)?.let { ep ->
            val temporada = entero(ep["tvdb_season"]) ?: entero(ep["season"])
            val numero = entero(ep["tvdb_number"]) ?: entero(ep["number"])
            if (temporada != null && numero != null) EpisodioSimkl(temporada.toInt(), numero.toInt()) else null
        }
        if (titulo.medio == MedioSimkl.SERIE && episodio == null) return@mapNotNull null
        PausadoSimkl(id, decimal(o["progress"]) ?: 0.0, instante(o["paused_at"]), titulo, episodio)
    }

    fun pendientes(texto: String): List<PendienteSimkl> {
        val o = objeto(texto) ?: return emptyList()
        return listOf("movies", "shows", "anime").flatMap { clave ->
            (o[clave] as? JsonArray).orEmpty().mapNotNull { e ->
                val item = e as? JsonObject ?: return@mapNotNull null
                val pelicula = item["movie"] as? JsonObject
                val serie = (item["show"] ?: item["anime"]) as? JsonObject
                val titulo = titulo(pelicula, serie) ?: return@mapNotNull null
                val vistos = entero(item["watched_episodes_count"]) ?: 0
                PendienteSimkl(titulo, instante(item["added_to_watchlist_at"]), vistos > 0 || instante(item["last_watched_at"]) != null)
            }
        }
    }

    /** Las listas propias; null si la cuenta no las tiene (`premium_only`, que llega con un 200). */
    fun listas(texto: String): List<ListaSimkl>? {
        val o = objeto(texto) ?: return null
        if (o["error"] != null) return null
        return (o["lists"] as? JsonArray).orEmpty().mapNotNull { e ->
            val l = e as? JsonObject ?: return@mapNotNull null
            ListaSimkl(
                id = entero(l["id"]) ?: return@mapNotNull null,
                nombre = texto(l["name"]) ?: return@mapNotNull null,
                elementos = entero((l["counts"] as? JsonObject)?.get("items"))?.toInt() ?: 0,
                tipo = texto(l["type"]),
            )
        }
    }

    /** Los títulos de una lista y cuántas páginas tiene; null si no se puede leer (o `premium_only`). */
    fun elementosLista(texto: String): Pair<List<TituloSimkl>, Int>? {
        val o = objeto(texto) ?: return null
        if (o["error"] != null) return null
        val paginas = entero((o["pagination"] as? JsonObject)?.get("total_pages"))?.toInt() ?: 1
        val titulos = (o["items"] as? JsonArray).orEmpty().mapNotNull { e ->
            val i = e as? JsonObject ?: return@mapNotNull null
            val ids = i["ids"] as? JsonObject
            val medio = if (texto(i["type"]) == "movie") MedioSimkl.PELICULA else MedioSimkl.SERIE
            TituloSimkl(medio, entero(ids?.get("tmdb"))?.toInt(), imdb(ids), texto(i["title"]), entero(i["year"])?.toInt())
                .takeIf { it.tmdb != null || it.imdb != null }
        }
        return titulos to paginas
    }

    /** Si en una escritura no se encontró nada de lo mandado (`not_found` con algo y nada añadido o borrado). */
    fun noEncontrado(texto: String): Boolean {
        val o = objeto(texto) ?: return false
        val faltan = (o["not_found"] as? JsonObject)?.values?.sumOf { (it as? JsonArray)?.size ?: 0 } ?: 0
        if (faltan == 0) return false
        val hechos = listOf("added", "deleted").sumOf { clave ->
            when (val bloque = o[clave]) {
                is JsonObject -> bloque.entries.filter { it.key != "statuses" }.sumOf { (_, v) ->
                    when (v) {
                        is JsonArray -> v.size
                        is JsonPrimitive -> v.longOrNull?.toInt() ?: 0
                        else -> 0
                    }
                }
                else -> 0
            }
        }
        return hechos == 0
    }

    private fun titulo(pelicula: JsonObject?, serie: JsonObject?): TituloSimkl? {
        val o = pelicula ?: serie ?: return null
        val ids = o["ids"] as? JsonObject
        val tmdb = entero(ids?.get("tmdb"))?.toInt()
        val imdb = imdb(ids)
        if (tmdb == null && imdb == null) return null
        return TituloSimkl(
            if (pelicula != null) MedioSimkl.PELICULA else MedioSimkl.SERIE,
            tmdb,
            imdb,
            texto(o["title"]),
            entero(o["year"])?.toInt(),
        )
    }

    private fun imdb(ids: JsonObject?): String? = texto(ids?.get("imdb"))?.takeIf { it.startsWith("tt") }

    fun texto(e: JsonElement?): String? = (e as? JsonPrimitive)?.takeIf { e !is JsonNull }?.contentOrNull

    /** Los ids de SIMKL llegan como número o como texto («'238'»). */
    fun entero(e: JsonElement?): Long? = texto(e)?.toLongOrNull() ?: (e as? JsonPrimitive)?.doubleOrNull?.toLong()

    private fun decimal(e: JsonElement?): Double? = (e as? JsonPrimitive)?.doubleOrNull ?: texto(e)?.toDoubleOrNull()

    private fun instante(e: JsonElement?): Instant? = texto(e)?.let {
        try {
            Instant.parse(it)
        } catch (_: DateTimeParseException) {
            null
        }
    }
}

private fun texto(e: JsonElement?): String? = LeerSimkl.texto(e)

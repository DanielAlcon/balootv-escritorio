package app.balootv.cerebro.catalogo

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.time.LocalDate

/**
 * Un título tal como lo da TMDB en `discover`, `search` o su ficha (rutas de imagen sin tamaño). [estrenoDigital]: solo
 * en la ficha de una película, si ya ha salido en digital, en disco o en la tele en algún país (null: no se sabe).
 * [ultimaEmision] y [proximaEmision]: solo en la ficha de una serie, el día del último episodio emitido y del próximo.
 * [nombreOriginal]: el de su idioma original (para cruzarlo con otras listas).
 */
data class Titulo(
    val tmdbId: Int,
    val tipo: TipoFila,
    val nombre: String,
    val poster: String?,
    val fondo: String?,
    val sinopsis: String?,
    val fecha: String?,
    val nota: Double?,
    val votos: Int?,
    val popularidad: Double?,
    val generos: List<Int> = emptyList(),
    val idiomaOriginal: String? = null,
    val estrenoDigital: Boolean? = null,
    val ultimaEmision: String? = null,
    val proximaEmision: String? = null,
    val nombreOriginal: String? = null,
)

/** Un cartel de `movie/{id}/images` o `tv/{id}/images`: su ruta, su idioma (null: sin texto), su nota y sus votos. */
data class CartelTmdb(val ruta: String, val idioma: String?, val nota: Double, val votos: Int)

/** Traduce las respuestas JSON de TMDB (`discover`, `search` y la ficha) a [Titulo], y lo guardado en disco. */
object TmdbCatalogoJson {

    /** Los carteles (`posters`) de una respuesta de `images`; null si no se entiende. */
    fun carteles(cuerpo: String): List<CartelTmdb>? {
        val o = runCatching { Json.parseToJsonElement(cuerpo) as? JsonObject }.getOrNull() ?: return null
        val posters = o["posters"] as? JsonArray ?: return null
        return posters.mapNotNull { e ->
            val p = e as? JsonObject ?: return@mapNotNull null
            val ruta = p.texto("file_path") ?: return@mapNotNull null
            CartelTmdb(ruta, p.texto("iso_639_1"), p.numero("vote_average") ?: 0.0, p.numero("vote_count")?.toInt() ?: 0)
        }
    }

    fun titulos(cuerpo: String, tipo: TipoFila): List<Titulo> {
        val resultados = (Json.parseToJsonElement(cuerpo) as? JsonObject)?.get("results") as? JsonArray ?: return emptyList()
        return resultados.mapNotNull { e -> (e as? JsonObject)?.let { titulo(it, tipo) } }
    }

    /**
     * La ficha de `movie/{id}` o `tv/{id}` (con `append_to_response=release_dates` en películas, para saber si ya hay
     * estreno digital a [hoy]); null si no se entiende.
     */
    fun ficha(cuerpo: String, tipo: TipoFila, hoy: LocalDate): Titulo? {
        val o = runCatching { Json.parseToJsonElement(cuerpo) as? JsonObject }.getOrNull() ?: return null
        val t = titulo(o, tipo) ?: return null
        if (tipo == TipoFila.SERIE) return t
        val paises = ((o["release_dates"] as? JsonObject)?.get("results") as? JsonArray) ?: return t
        val digital = paises.any { p ->
            ((p as? JsonObject)?.get("release_dates") as? JsonArray).orEmpty().any { r ->
                val f = r as? JsonObject
                val tipoEstreno = f?.numero("type")?.toInt()
                val fecha = f?.texto("release_date")?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                tipoEstreno in 4..6 && fecha != null && !fecha.isAfter(hoy)
            }
        }
        return t.copy(estrenoDigital = digital)
    }

    private fun titulo(o: JsonObject, tipo: TipoFila): Titulo? {
        val serie = tipo == TipoFila.SERIE
        val id = o.numero("id")?.toInt() ?: return null
        val nombre = o.texto(if (serie) "name" else "title") ?: return null
        // `discover` y `search` dan los ids de los géneros; la ficha, los géneros enteros.
        val generos = (o["genre_ids"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.intOrNull }
            ?: (o["genres"] as? JsonArray)?.mapNotNull { ((it as? JsonObject)?.get("id") as? JsonPrimitive)?.intOrNull }
        return Titulo(
            tmdbId = id,
            tipo = tipo,
            nombre = nombre,
            poster = o.texto("poster_path"),
            fondo = o.texto("backdrop_path"),
            sinopsis = o.texto("overview")?.takeIf { it.isNotBlank() },
            fecha = o.texto(if (serie) "first_air_date" else "release_date")?.takeIf { it.isNotBlank() },
            nota = o.numero("vote_average"),
            votos = o.numero("vote_count")?.toInt(),
            popularidad = o.numero("popularity"),
            generos = generos.orEmpty(),
            idiomaOriginal = o.texto("original_language"),
            ultimaEmision = o.texto("last_air_date")?.takeIf { it.isNotBlank() },
            proximaEmision = (o["next_episode_to_air"] as? JsonObject)?.texto("air_date")?.takeIf { it.isNotBlank() },
            nombreOriginal = o.texto(if (serie) "original_name" else "original_title"),
        )
    }

    /** Un título para guardarlo en disco (lo lee [deGuardado]). */
    fun aGuardado(t: Titulo): JsonObject = buildJsonObject {
        put("id", t.tmdbId)
        put("tipo", t.tipo.name)
        put("nombre", t.nombre)
        put("poster", t.poster)
        put("fondo", t.fondo)
        put("sinopsis", t.sinopsis)
        put("fecha", t.fecha)
        put("nota", t.nota)
        put("votos", t.votos)
        put("popularidad", t.popularidad)
        put("generos", JsonArray(t.generos.map(::JsonPrimitive)))
        put("idioma", t.idiomaOriginal)
        put("digital", t.estrenoDigital)
        put("ultima", t.ultimaEmision)
        put("proxima", t.proximaEmision)
        put("original", t.nombreOriginal)
    }

    /** Lo que escribió [aGuardado]; null si no se entiende. */
    fun deGuardado(o: JsonObject): Titulo? = runCatching {
        Titulo(
            tmdbId = o.numero("id")!!.toInt(),
            tipo = TipoFila.valueOf(o.texto("tipo")!!),
            nombre = o.texto("nombre")!!,
            poster = o.texto("poster"),
            fondo = o.texto("fondo"),
            sinopsis = o.texto("sinopsis"),
            fecha = o.texto("fecha"),
            nota = o.numero("nota"),
            votos = o.numero("votos")?.toInt(),
            popularidad = o.numero("popularidad"),
            generos = (o["generos"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.intOrNull }.orEmpty(),
            idiomaOriginal = o.texto("idioma"),
            estrenoDigital = (o["digital"] as? JsonPrimitive)?.booleanOrNull,
            ultimaEmision = o.texto("ultima"),
            proximaEmision = o.texto("proxima"),
            nombreOriginal = o.texto("original"),
        )
    }.getOrNull()

    private fun JsonObject.texto(campo: String): String? = (get(campo) as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.numero(campo: String): Double? = (get(campo) as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull
}

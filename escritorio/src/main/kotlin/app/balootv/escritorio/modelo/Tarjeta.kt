package app.balootv.escritorio.modelo

/** El logo de la plataforma donde está un título (Netflix, Prime Video…), como en las tarjetas de la tele. */
data class InsigniaPlataforma(val nombre: String, val logo: String)

/**
 * Un cartel de una fila (Inicio, catálogo, Mi lista, búsqueda), listo para dibujar. [id]: el de la ficha, `tmdb:N` o,
 * si TMDB no lo tiene, el de IMDb. [detalle]: el año o, en la temporada nueva, «Temporada N». Las imágenes son URLs
 * completas (cartel w342, fondo w1280, logo w500).
 */
data class Tarjeta(
    val id: String,
    val serie: Boolean,
    val nombre: String,
    val cartel: String? = null,
    val fondo: String? = null,
    val logo: String? = null,
    val sinopsis: String? = null,
    val detalle: String? = null,
    val generos: List<String> = emptyList(),
    val idiomaOriginal: String? = null,
    val imdb: String? = null,
    val plataforma: InsigniaPlataforma? = null,
) {
    val tmdbId: Int? get() = id.removePrefix("tmdb:").takeIf { id.startsWith("tmdb:") }?.toIntOrNull()
}

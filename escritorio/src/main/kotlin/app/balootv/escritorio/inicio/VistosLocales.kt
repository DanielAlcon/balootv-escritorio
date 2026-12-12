package app.balootv.escritorio.inicio

import app.balootv.escritorio.datos.FicheroJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

/** Una película o un episodio visto entero en este PC. */
@Serializable
data class RegistroVisto(
    val serie: Boolean,
    val tmdb: Int,
    val nombre: String,
    val vistoEnMs: Long,
    val temporada: Int? = null,
    val episodio: Int? = null,
    val imdb: String? = null,
)

/**
 * Lo visto en este PC (`vistos.json`), para el Inicio sin cuenta y para Seguir viendo sin Trakt. Con Trakt se apunta
 * igual (allí manda Trakt). Se guardan los [MAXIMO] últimos.
 */
class VistosLocales(carpeta: File) {
    private val f = FicheroJson(File(carpeta, "vistos.json"), ListSerializer(RegistroVisto.serializer())) { emptyList() }

    fun todos(): List<RegistroVisto> = f.leer()

    fun apuntar(r: RegistroVisto) {
        f.cambiar { lista ->
            (lista.filterNot { it.serie == r.serie && it.tmdb == r.tmdb && it.temporada == r.temporada && it.episodio == r.episodio } + r)
                .sortedBy { it.vistoEnMs }.takeLast(MAXIMO)
        }
    }

    companion object {
        const val MAXIMO = 2_000
    }
}

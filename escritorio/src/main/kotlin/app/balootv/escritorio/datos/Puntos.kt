package app.balootv.escritorio.datos

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant

/**
 * Un fichero JSON del usuario con un valor de tipo [T], leído una vez y guardado entero en un temporal que se cambia
 * de nombre. Si al leer no se puede entender, se deja apartado como `.danado` y se empieza de cero (nunca se pisa en
 * silencio lo que no se pudo leer).
 */
class FicheroJson<T>(
    private val fichero: File,
    private val serializador: kotlinx.serialization.KSerializer<T>,
    private val vacio: () -> T,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    @Volatile private var cache: T? = null

    @Synchronized
    fun leer(): T = cache ?: run {
        val valor = if (!fichero.exists()) vacio() else runCatching { json.decodeFromString(serializador, fichero.readText()) }.getOrElse {
            runCatching { fichero.copyTo(File(fichero.path + ".danado"), overwrite = true) }
            vacio()
        }
        cache = valor
        valor
    }

    @Synchronized
    fun cambiar(f: (T) -> T): T {
        val nuevo = f(leer())
        fichero.parentFile?.mkdirs()
        val tmp = File(fichero.path + ".tmp")
        tmp.writeText(json.encodeToString(serializador, nuevo))
        AlmacenCifrado.mover(tmp, fichero)
        cache = nuevo
        return nuevo
    }
}

/** El punto de retomar: [progreso] en %, cuándo y, para Seguir viendo sin Trakt, qué es. */
@Serializable
data class Punto(
    val progreso: Double,
    val enMs: Long,
    val nombre: String? = null,
    val imdb: String? = null,
    val tituloEpisodio: String? = null,
)

/** El punto de cada título o episodio en este PC (`puntos.json`), para retomar sin Trakt o sin red. */
class PuntosLocales(carpeta: File) {
    private val f = FicheroJson<Map<String, Punto>>(
        File(carpeta, "puntos.json"), MapSerializer(String.serializer(), Punto.serializer()),
    ) { emptyMap() }

    fun leer(clave: String): Punto? = f.leer()[clave]
    fun todos(): Map<String, Punto> = f.leer()
    fun guardar(clave: String, progreso: Double, en: Instant, nombre: String? = null, imdb: String? = null, tituloEpisodio: String? = null) {
        f.cambiar { it + (clave to Punto(progreso, en.toEpochMilli(), nombre, imdb, tituloEpisodio)) }
    }
    fun borrar(clave: String) { f.cambiar { it - clave } }
}

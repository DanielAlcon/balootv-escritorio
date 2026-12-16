package app.balootv.escritorio.actualizador

import app.balootv.escritorio.Plataforma
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/** Una publicación de GitHub Releases, con lo que hace falta (la del móvil, `actualizador/Publicacion.kt`). */
@Serializable
data class Publicacion(
    @SerialName("tag_name") val etiqueta: String? = null,
    @SerialName("name") val nombre: String? = null,
    @SerialName("body") val notas: String? = null,
    @SerialName("draft") val borrador: Boolean = false,
    @SerialName("prerelease") val previa: Boolean = false,
    @SerialName("assets") val ficheros: List<Fichero> = emptyList(),
)

@Serializable
data class Fichero(
    @SerialName("name") val nombre: String,
    @SerialName("browser_download_url") val url: String,
    @SerialName("size") val tamano: Long = 0,
)

/** Una versión nueva lista para bajar: [instalador] es el `.msi` de Windows o el `.dmg` del Mac. */
data class Actualizacion(val version: String, val notas: String, val instalador: Fichero)

/**
 * Qué versión ofrecer: la regla del móvil (solo estables, solo más nuevas) con el instalador del ordenador en lugar de
 * la APK. El fichero tiene nombre fijo, [NOMBRE_INSTALADOR]: en Windows el `.msi`; en macOS, el `.dmg` de su
 * arquitectura (Intel o Apple Silicon).
 */
object EleccionPublicacion {
    const val NOMBRE_MSI = "BalooTV-escritorio.msi"

    /** El `.dmg` de macOS para [arquitectura] (`x64` o `arm64`, como `Plataforma.arquitectura`). */
    fun nombreDmg(arquitectura: String) = "BalooTV-escritorio-macos-$arquitectura.dmg"

    val NOMBRE_INSTALADOR: String = if (Plataforma.esMac) nombreDmg(Plataforma.arquitectura) else NOMBRE_MSI

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    fun leer(texto: String): Publicacion? = runCatching { json.decodeFromString(Publicacion.serializer(), texto) }.getOrNull()

    /** [soloHttps] falso solo en las compilaciones de desarrollo, para probar con una publicación servida en local. */
    fun elegir(p: Publicacion, versionActual: String, soloHttps: Boolean = true, nombre: String = NOMBRE_INSTALADOR): Actualizacion? {
        if (p.borrador || p.previa) return null
        val etiqueta = p.etiqueta?.takeIf { it.isNotBlank() } ?: p.nombre ?: return null
        if (VersionUtils.isPrerelease(etiqueta)) return null
        if (!VersionUtils.isRemoteNewer(etiqueta, versionActual)) return null
        val instalador = p.ficheros.firstOrNull {
            it.nombre.equals(nombre, ignoreCase = true) && (it.url.startsWith("https://") || (!soloHttps && it.url.startsWith("http://")))
        } ?: return null
        return Actualizacion(VersionUtils.normalize(etiqueta), p.notas.orEmpty(), instalador)
    }
}

/** «Más tarde» vale para esa versión durante [DIAS] días; una versión más nueva se avisa enseguida (la del móvil). */
object Aplazamiento {
    const val DIAS = 3

    fun vigente(version: String?, desde: Long?, ofrecida: String, ahora: Long): Boolean =
        version == ofrecida && desde != null && ahora - desde < DIAS * 24L * 3600_000L
}

/**
 * Las notas de GitHub vienen en Markdown: basta la primera línea con texto que no sea un título, sin las marcas de
 * código ni de negrita (la del móvil).
 */
fun lineaDeNotas(notas: String): String? =
    notas.lines().map { it.trim() }.filterNot { it.startsWith("#") }
        .map { it.trimStart('-', '*', ' ').replace("`", "").replace("**", "").replace("__", "").trim() }
        .firstOrNull { it.isNotBlank() }

/** Lo que pasa al comprobar: hay una nueva, ya está al día o no se ha podido mirar. */
sealed interface Comprobacion {
    data class Nueva(val actualizacion: Actualizacion) : Comprobacion
    data object AlDia : Comprobacion
    data class Fallo(val causa: String) : Comprobacion
}

/**
 * El actualizador: mira `releases/latest` de [url], baja el instalador a [carpeta] y lo abre ([lanzar]): en Windows el
 * `.msi` con `msiexec`; en macOS el `.dmg` con `open` (se arrastra BalooTV a Aplicaciones, encima del de antes). Quien
 * llama cierra el programa para que el instalador pueda sustituirlo. Nunca lanza excepciones.
 */
class Actualizador(
    private val http: OkHttpClient,
    private val url: String,
    private val versionActual: String,
    private val carpeta: File,
    private val soloHttps: Boolean = true,
    private val lanzar: (File) -> Unit = { f ->
        if (Plataforma.esMac) ProcessBuilder("open", f.absolutePath).start()
        else ProcessBuilder("msiexec", "/i", f.absolutePath).start()
    },
) {
    suspend fun comprobar(): Comprobacion = withContext(Dispatchers.IO) {
        runCatching {
            val r = http.newCall(
                Request.Builder().url(url).header("Accept", "application/vnd.github+json").build(),
            ).execute()
            r.use {
                when {
                    it.code == 404 -> Comprobacion.AlDia // sin ninguna publicación todavía
                    !it.isSuccessful -> Comprobacion.Fallo("GitHub contestó ${it.code}.")
                    else -> {
                        val p = it.body?.string()?.let(EleccionPublicacion::leer) ?: return@use Comprobacion.Fallo("La respuesta de GitHub no se entiende.")
                        EleccionPublicacion.elegir(p, versionActual, soloHttps)?.let(Comprobacion::Nueva) ?: Comprobacion.AlDia
                    }
                }
            }
        }.getOrElse { Comprobacion.Fallo("Sin conexión.") }
    }

    /**
     * Baja el instalador (a un fichero temporal que solo se renombra entero, y con el tamaño que dice GitHub) y lo
     * lanza. [progreso] va de 0 a 1. Devuelve null si ha ido bien o la causa del fallo.
     */
    suspend fun instalar(a: Actualizacion, progreso: (Float) -> Unit = {}): String? = withContext(Dispatchers.IO) {
        runCatching {
            carpeta.mkdirs()
            val destino = File(carpeta, EleccionPublicacion.NOMBRE_INSTALADOR)
            val parcial = File(carpeta, EleccionPublicacion.NOMBRE_INSTALADOR + ".parcial")
            http.newCall(Request.Builder().url(a.instalador.url).build()).execute().use { r ->
                if (!r.isSuccessful) return@withContext "No se pudo bajar la versión nueva (error ${r.code})."
                val cuerpo = r.body ?: return@withContext "No se pudo bajar la versión nueva."
                val total = a.instalador.tamano.takeIf { it > 0 } ?: cuerpo.contentLength()
                var llevados = 0L
                cuerpo.byteStream().use { entrada ->
                    parcial.outputStream().use { salida ->
                        val trozo = ByteArray(64 * 1024)
                        while (true) {
                            val n = entrada.read(trozo)
                            if (n < 0) break
                            salida.write(trozo, 0, n)
                            llevados += n
                            if (total > 0) progreso((llevados.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
                if (a.instalador.tamano > 0 && llevados != a.instalador.tamano) {
                    parcial.delete()
                    return@withContext "La descarga se cortó. Vuelve a intentarlo."
                }
            }
            destino.delete()
            if (!parcial.renameTo(destino)) return@withContext "No se pudo guardar el instalador."
            runCatching { lanzar(destino) }.exceptionOrNull()?.let { return@withContext "No se pudo abrir el instalador. Ábrelo a mano: ${destino.absolutePath}" }
            null
        }.getOrElse { "Sin conexión: no se pudo bajar la versión nueva." }
    }
}

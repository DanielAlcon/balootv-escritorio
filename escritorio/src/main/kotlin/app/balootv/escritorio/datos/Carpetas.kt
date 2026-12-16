package app.balootv.escritorio.datos

import java.io.File

/**
 * Dónde guarda el programa sus cosas: en Windows, `%APPDATA%\BalooTV` el instalado y `%APPDATA%\BalooTV-dev` la
 * compilación de desarrollo (`-Dbalootv.dev=true`), para que probar nunca toque los datos de uso diario; en macOS,
 * `~/Library/Application Support/BalooTV` y `~/Library/Application Support/BalooTV-dev`.
 */
object Carpetas {
    fun esDesarrollo(): Boolean = System.getProperty("balootv.dev") == "true"

    /**
     * La carpeta de datos para [desarrollo]; [appData] es `%APPDATA%` (o, sin él, la carpeta del usuario). Con [mac],
     * la de macOS dentro de [usuario].
     */
    fun datos(
        desarrollo: Boolean = esDesarrollo(),
        appData: String? = System.getenv("APPDATA"),
        usuario: String = System.getProperty("user.home"),
        mac: Boolean = app.balootv.escritorio.Plataforma.esMac,
    ): File {
        val base = if (mac) File(usuario, "Library/Application Support")
        else appData?.takeIf { it.isNotBlank() }?.let(::File) ?: File(usuario, "AppData/Roaming")
        return File(base, if (desarrollo) "BalooTV-dev" else "BalooTV").also { it.mkdirs() }
    }

    /** Lo que se puede volver a bajar (imágenes, respuestas de TMDB): se puede borrar sin perder nada. */
    fun cache(datos: File = datos()): File = File(datos, "cache").also { it.mkdirs() }
}

package app.balootv.escritorio.datos

import java.io.File

/**
 * Dónde guarda el programa sus cosas: `%APPDATA%\BalooTV` el instalado y `%APPDATA%\BalooTV-dev` la compilación de
 * desarrollo (`-Dbalootv.dev=true`), para que probar nunca toque los datos de uso diario.
 */
object Carpetas {
    fun esDesarrollo(): Boolean = System.getProperty("balootv.dev") == "true"

    /** La carpeta de datos para [desarrollo]; [appData] es `%APPDATA%` (o, sin él, la carpeta del usuario). */
    fun datos(
        desarrollo: Boolean = esDesarrollo(),
        appData: String? = System.getenv("APPDATA"),
        usuario: String = System.getProperty("user.home"),
    ): File {
        val base = appData?.takeIf { it.isNotBlank() }?.let(::File) ?: File(usuario, "AppData/Roaming")
        return File(base, if (desarrollo) "BalooTV-dev" else "BalooTV").also { it.mkdirs() }
    }

    /** Lo que se puede volver a bajar (imágenes, respuestas de TMDB): se puede borrar sin perder nada. */
    fun cache(datos: File = datos()): File = File(datos, "cache").also { it.mkdirs() }
}

package app.balootv.escritorio

/**
 * En qué sistema corre el programa: Windows o macOS. Lo que cambia de uno a otro (carpetas, claves cifradas,
 * reproductor, instalador y textos) lo pregunta aquí.
 */
object Plataforma {
    val esMac: Boolean = System.getProperty("os.name").orEmpty().startsWith("Mac")

    /** La arquitectura como la nombra Compose (`x64` o `arm64`): la de las carpetas de `recursos-app`. */
    val arquitectura: String = when (System.getProperty("os.arch")) {
        "aarch64", "arm64" -> "arm64"
        else -> "x64"
    }

    /** Para los textos: «Windows» o «macOS». */
    val sistema: String = if (esMac) "macOS" else "Windows"

    /** Para los textos: «este PC» o «este Mac». */
    val equipo: String = if (esMac) "este Mac" else "este PC"
}

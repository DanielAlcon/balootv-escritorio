package app.balootv.cerebro.catalogo

/** El modo avanzado de Ajustes, igual en el móvil y en Windows: sus textos y cómo se marcan los géneros. */
object OpcionesAvanzadas {
    const val TITULO = "Modo avanzado"
    const val AYUDA = "Más opciones para Películas y Series. Apagado, todo queda como siempre."
    const val ESTRENO = "Ocultar películas sin estreno digital"
    const val AYUDA_ESTRENO = "Solo salen las que ya se pueden ver en casa."
    const val GENEROS_PELICULAS = "Géneros en Películas"
    const val GENEROS_SERIES = "Géneros en Series"
    const val AYUDA_GENEROS = "Cada género marcado tiene su fila."

    /** [elegidos] (null: los de siempre) con [clave] marcada o desmarcada. */
    fun alternar(tipo: TipoFila, elegidos: Set<String>?, clave: String): Set<String> {
        val actuales = ConfigCatalogo.generosElegidos(tipo, elegidos)
        return if (clave in actuales) actuales - clave else actuales + clave
    }

    /** El nombre del género [g] en las filas de [tipo] («Ciencia ficción y fantasía» en series). */
    fun nombre(g: Genero, tipo: TipoFila): String = if (tipo == TipoFila.SERIE) g.nombreSerie else g.nombre
}

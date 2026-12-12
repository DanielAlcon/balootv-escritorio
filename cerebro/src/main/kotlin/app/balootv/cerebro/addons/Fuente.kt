package app.balootv.cerebro.addons

import app.balootv.cerebro.servicio.Servicio

/**
 * Una fuente: un addon de Stremio, con la clave del servicio ya dentro de su dirección si la necesita. [base] es la
 * dirección sin `/manifest.json`; [nivel] dice cuándo se pregunta (las de nivel 1 a la vez; las siguientes, solo si
 * con las anteriores el selector no elige nada). Con varios servicios se preguntan todas a la vez y el nivel es el
 * puesto de su [servicio] (null: la fuente no pide ninguno), que es lo que ordena la elección.
 */
data class Fuente(val nombre: String, val base: String, val nivel: Int, val servicio: Servicio? = null) {

    /** La URL de enlaces de [imdb] (`tt…`); con [temporada] y [episodio], la del episodio. */
    fun urlEnlaces(imdb: String, temporada: Int? = null, episodio: Int? = null): String =
        if (temporada != null && episodio != null) "$base/stream/series/$imdb:$temporada:$episodio.json"
        else "$base/stream/movie/$imdb.json"
}

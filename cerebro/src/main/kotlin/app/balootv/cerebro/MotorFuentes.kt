package app.balootv.cerebro

import app.balootv.cerebro.addons.ClienteAddons
import app.balootv.cerebro.addons.Fuente
import app.balootv.cerebro.addons.RespuestaFuente
import app.balootv.cerebro.fuentes.Candidato
import app.balootv.cerebro.fuentes.Eleccion
import app.balootv.cerebro.fuentes.Peticion
import app.balootv.cerebro.fuentes.Preferencias
import app.balootv.cerebro.fuentes.PrioridadServicios
import app.balootv.cerebro.servicio.Resolucion
import app.balootv.cerebro.servicio.Resolutor
import app.balootv.cerebro.servicio.Servicio
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** Qué se quiere ver: el título (para el selector) y su id de IMDb (para los addons). */
data class Busqueda(val imdb: String, val peticion: Peticion) {
    val temporada get() = peticion.temporada
    val episodio get() = peticion.episodio
}

/** Lo que encontró el motor: la elección del selector y las fuentes que fallaron, con su causa. */
data class Hallazgo(val eleccion: Eleccion, val fallos: List<RespuestaFuente.Fallo>)

/**
 * De «título» a «enlace reproducible»: pregunta a la vez a todas las fuentes y elige con [PrioridadServicios]: dentro
 * del primer servicio (nivel más bajo) que tenga algo que el selector elegiría solo (antes se paraba en
 * el primer nivel con elección, pero así se perdía tiempo cuando el primero no lo tenía). Después, [resolver]
 * convierte el enlace elegido en la URL del servidor del servicio. Sin Android: lo que depende del aparato (qué
 * decodifica) llega en [Preferencias].
 */
class MotorFuentes(
    private val addons: ClienteAddons,
    private val resolutor: Resolutor,
    /**
     * El orden de Ajustes › Servicios. Hace falta con fuentes que guardan las claves en su servidor: sus enlaces traen
     * el servicio en la marca, pero la fuente no sabe en qué orden van. Vacío: el que se deduce de las fuentes.
     */
    private val servicios: () -> List<Servicio> = { emptyList() },
    private val fuentes: () -> List<Fuente>,
) {
    suspend fun buscar(b: Busqueda, pref: Preferencias, grupoPreferido: String? = null): Hallazgo {
        val todas = fuentes()
        val respuestas = preguntar(todas, b)
        val puestos = servicios()
        val orden = puestos.ifEmpty { orden(todas) }
        val eleccion = PrioridadServicios.elegir(deServiciosPuestos(candidatos(respuestas), puestos), orden, b.peticion, pref, grupoPreferido)
        return Hallazgo(eleccion, respuestas.filterIsInstance<RespuestaFuente.Fallo>())
    }

    /** La URL que abre el reproductor para [c]; si el enlace caducó, se vuelve a pedir al addon. */
    suspend fun resolver(c: Candidato): Resolucion {
        val url = c.enlace?.url ?: return Resolucion.Fallo("Esta fuente no trae enlace")
        return resolutor.resolver(url, c.servicio?.nombre)
    }

    /** Lo mismo con la URL del addon ya sabida (al renovar un enlace caducado); [servicio], el que la sirve. */
    suspend fun resolverUrl(urlAddon: String, servicio: Servicio? = null): Resolucion =
        resolutor.resolver(urlAddon, servicio?.nombre)

    /** Los servicios en orden de prioridad: el de cada fuente, por su nivel. */
    fun orden(): List<Servicio> = servicios().ifEmpty { orden(fuentes()) }

    private suspend fun preguntar(lista: List<Fuente>, b: Busqueda): List<RespuestaFuente> = coroutineScope {
        lista.map { f -> async { addons.enlaces(f, b.imdb, b.temporada, b.episodio) } }.awaitAll()
    }

    companion object {
        /**
         * Una fuente que guarda las claves en su servidor da enlaces de varios servicios. Los de un servicio que el
         * usuario no tiene en Ajustes › Servicios se quitan: no compiten con los suyos. Si no queda ninguno (la fuente
         * solo trae servicios que no ha puesto), se dejan: esos enlaces se abren sin su clave y son la única vía. Los
         * enlaces sin servicio (fuentes sin clave) se quedan siempre. Sin servicios puestos, no se quita nada.
         */
        fun deServiciosPuestos(candidatos: List<Candidato>, puestos: List<Servicio>): List<Candidato> {
            if (puestos.isEmpty()) return candidatos
            val suyos = candidatos.filter { it.servicio == null || it.servicio in puestos }
            return suyos.ifEmpty { candidatos }
        }

        fun orden(fuentes: List<Fuente>): List<Servicio> = fuentes.sortedBy { it.nivel }.mapNotNull { it.servicio }.distinct()

        /**
         * Los candidatos de todas las respuestas, sin repetir el mismo archivo que dan dos fuentes del mismo servicio.
         * El mismo archivo en dos servicios son dos candidatos: si uno falla, el otro puede ir.
         */
        fun candidatos(respuestas: List<RespuestaFuente>): List<Candidato> =
            respuestas.filterIsInstance<RespuestaFuente.Enlaces>()
                .flatMap { r -> r.enlaces.map(Candidato::desde) }
                .distinctBy { c -> c.servicio to (c.infoHash?.lowercase()?.let { "$it#${c.enlace?.fileIdx}" } ?: c.enlace?.url ?: c.texto) }
    }
}

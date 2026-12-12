package app.balootv.cerebro.fuentes

import app.balootv.cerebro.servicio.Servicio

/**
 * Elegir con varios servicios: el orden manda. Se elige dentro del primer servicio de [orden]
 * que tenga algún candidato que el selector elegiría solo, aunque otro lo tenga mejor; dentro de un servicio, los
 * puntos de siempre. Los candidatos sin servicio (fuentes que no piden clave) cuentan con el primero. Con un servicio
 * o ninguno, es [SelectorBalooTV.elegir] tal cual.
 *
 * La lista para «Cambiar fuente» va por servicios, en el orden de prioridad, y dentro de cada uno como la ordena el
 * selector. Sin elección, el motivo es el de todos los candidatos juntos.
 */
object PrioridadServicios {

    fun elegir(
        candidatos: List<Candidato>,
        orden: List<Servicio>,
        p: Peticion,
        pref: Preferencias,
        grupoPreferido: String? = null,
    ): Eleccion {
        if (orden.size <= 1) return SelectorBalooTV.elegir(candidatos, p, pref, grupoPreferido)
        val grupos = candidatos.groupBy { c -> c.servicio?.takeIf { it in orden } ?: orden.first() }
        val elecciones = orden.map { s -> SelectorBalooTV.elegir(grupos[s].orEmpty(), p, pref, grupoPreferido) }
        val lista = elecciones.flatMap { it.lista }
        elecciones.firstOrNull { it is Eleccion.Elegido }?.let { return Eleccion.Elegido((it as Eleccion.Elegido).mejor, lista) }
        return when (val todos = SelectorBalooTV.elegir(candidatos, p, pref, grupoPreferido)) {
            is Eleccion.Elegido -> Eleccion.Elegido(todos.mejor, lista)
            is Eleccion.SinEleccion -> todos.copy(lista = lista)
        }
    }
}

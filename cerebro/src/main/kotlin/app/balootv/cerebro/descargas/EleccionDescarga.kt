package app.balootv.cerebro.descargas

import app.balootv.cerebro.fuentes.Eleccion
import app.balootv.cerebro.fuentes.Peticion
import app.balootv.cerebro.fuentes.Preferencias
import app.balootv.cerebro.fuentes.PrioridadServicios
import app.balootv.cerebro.fuentes.Puntuado
import app.balootv.cerebro.servicio.Resolucion
import app.balootv.cerebro.servicio.Servicio
import java.util.Locale

/**
 * Lo que se baja, sobre lo que elegiría Reproducir: nunca por encima del límite de calidad de la descarga
 * (al reproducir, si no hay otra, se intenta igual) y solo lo que cabe en el espacio libre con el
 * margen del [Descargador]. Lo que no cumple tampoco queda para el salto a otra fuente.
 */
object EleccionDescarga {
    sealed interface Resultado {
        data class Elegido(val eleccion: Eleccion.Elegido) : Resultado

        /** Ninguna de las que respetan el límite cabe: la más pequeña ocupa [menor] y quedan [libre]. */
        data class NoCabe(val menor: Long, val libre: Long) : Resultado

        /** Todas pasan del límite de calidad. */
        data object SobreLimite : Resultado
    }

    /** El mismo que deja libre el [Descargador]. */
    const val MARGEN = 200L * 1024 * 1024

    /**
     * En «1080p», el techo de bitrate de lo que se elige solo: un remux de 1080p (30 GB) no es lo que se espera de
     * «ocupa mucho menos». Si no hay otra, se baja igual (si cabe).
     */
    const val MBPS_1080 = 15.0

    fun elegir(
        e: Eleccion.Elegido,
        orden: List<Servicio>,
        p: Peticion,
        pref: Preferencias,
        libre: Long,
        /** El límite de «1080p»; null con «La mejor» (lo que el aparato no decodifica se intenta igual, como al ver). */
        limiteAlto: Int? = pref.altoMaximo,
        margen: Long = MARGEN,
    ): Resultado {
        val enLimite = e.lista.filter { (it.calidad.alto ?: 0) <= (limiteAlto ?: Int.MAX_VALUE) }
        if (enLimite.isEmpty()) return Resultado.SobreLimite
        // El tamaño suele salir del texto, redondeado («1,9 GB» puede ser 1,95): se deja un 5 % de holgura.
        val caben = enLimite.filter { x -> bytes(x)?.let { it + it / 20 + margen <= libre } ?: true }
        val noCabe = { Resultado.NoCabe(enLimite.mapNotNull(::bytes).minOrNull() ?: 0, libre) }
        if (caben.isEmpty()) return noCabe()
        if (caben.size == e.lista.size) return Resultado.Elegido(e)
        return when (val otra = PrioridadServicios.elegir(caben.map { it.candidato }, orden, p, pref)) {
            is Eleccion.Elegido -> Resultado.Elegido(otra)
            is Eleccion.SinEleccion -> noCabe()
        }
    }

    /**
     * Ya abierta, el servidor dice el tamaño de verdad: si no cabe, es un fallo de ese archivo (el salto prueba el
     * siguiente). Así no se empieza a bajar una fuente sin tamaño en el texto que luego no cabe.
     */
    fun alAbrir(r: Resolucion, libre: Long, margen: Long = MARGEN): Resolucion {
        val bytes = (r as? Resolucion.Lista)?.bytes ?: return r
        if (bytes + margen <= libre) return r
        return Resolucion.Fallo("No cabe: ocupa ${gb(bytes)} y quedan ${gb(libre)}. Borra algo de Descargas")
    }

    fun texto(r: Resultado, alto: Int): String = when (r) {
        is Resultado.NoCabe ->
            "No cabe: la menor en ${alto}p ocupa ${gb(r.menor)} y quedan ${gb(r.libre)}. Borra algo de Descargas"
        Resultado.SobreLimite ->
            "Solo hay más de ${alto}p. Elige «La mejor» en Ajustes para bajarla"
        is Resultado.Elegido -> ""
    }

    private fun bytes(x: Puntuado): Long? = x.calidad.bytes ?: x.candidato.bytes

    private fun gb(b: Long) = String.format(Locale.forLanguageTag("es-ES"), "%.1f GB", b / 1_073_741_824.0)
}

package app.balootv.cerebro.addons

import app.balootv.cerebro.servicio.ClaveEnUso
import app.balootv.cerebro.servicio.Servicio
import app.balootv.cerebro.servicio.ServiciosEnUso
import java.net.URI

/**
 * Las fuentes que ha pegado el usuario, listas para preguntar: cada plantilla con la clave de su servicio en su sitio
 * y sin el `/manifest.json` del final. Con varios servicios, cada plantilla se pregunta una vez por cada
 * servicio activo al que se sepa adaptar ([PlantillaFuente.variante]); su nivel es el puesto del servicio (1 = el
 * primero). Las que no piden servicio van una vez, en el nivel 1 y sin servicio. Si dos plantillas dan la misma
 * dirección (la misma fuente pegada para dos servicios), se pregunta una sola vez. Se quedan fuera las que piden un
 * servicio sin clave y no se adaptan a ninguno activo (se guardan, por si vuelve a él) y las que no son http(s).
 */
object FuentesUsuario {

    fun para(plantillas: List<String>, servicios: ServiciosEnUso): List<Fuente> =
        plantillas.asSequence()
            .map { it.trim() }
            .filter { PlantillaFuente.pareceDireccion(it) }
            .flatMap { p ->
                if (PlantillaFuente.pide(p) == null) sequenceOf(Fuente(nombre(p), base(p), 1))
                else servicios.activos.asSequence().mapIndexedNotNull { i, enUso ->
                    PlantillaFuente.variante(p, enUso.servicio)?.let { v ->
                        val lista = PlantillaFuente.rellenar(v, enUso.servicio, enUso.clave)
                        Fuente(nombre(lista), base(lista), i + 1, enUso.servicio)
                    }
                }
            }
            .sortedBy { it.nivel }
            .distinctBy { it.base }
            .toList()

    /** Un solo servicio (lo de antes de admitir varios). */
    fun para(plantillas: List<String>, enUso: ClaveEnUso): List<Fuente> = para(plantillas, ServiciosEnUso.de(enUso))

    /** Con la clave de TorBox (lo de antes de admitir otros servicios). */
    fun para(plantillas: List<String>, clave: String): List<Fuente> = para(plantillas, ClaveEnUso(Servicio.TORBOX, clave))

    /** Lo que se pregunta: la dirección sin `/manifest.json` ni la barra final. */
    fun base(direccion: String): String =
        direccion.trim().substringBefore('?').removeSuffix("/").removeSuffix("/manifest.json").removeSuffix("/")

    /** El nombre que se enseña: el sitio de la dirección («ejemplo.com»), nunca la ruta (puede llevar la clave). */
    fun nombre(direccion: String): String =
        runCatching { URI(direccion.trim()).host }.getOrNull()?.removePrefix("www.")?.takeIf { it.isNotBlank() }
            ?: "Fuente"
}

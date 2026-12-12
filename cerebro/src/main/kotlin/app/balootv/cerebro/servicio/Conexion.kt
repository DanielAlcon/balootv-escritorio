package app.balootv.cerebro.servicio

import app.balootv.cerebro.addons.PlantillaFuente

/** Lo que falta para poder reproducir o descargar algo que no está bajado (móvil y Windows). */
enum class Falta(val titulo: String, val texto: String) {
    CLAVE(
        "Falta la clave de tu servicio",
        "Tus fuentes la necesitan para buscar y reproducir. Escríbela en Ajustes, en Servicios.",
    ),
    FUENTES(
        "Faltan tus fuentes",
        "BalooTV no trae contenido: reproduce lo que tú conectas. Pega las direcciones de tus fuentes en Ajustes.",
    ),
    LAS_DOS(
        "Falta conectar tu servicio y tus fuentes",
        "Para reproducir hacen falta la clave de tu servicio y tus fuentes. Se ponen en Ajustes en un momento.",
    ),
    OTRO_SERVICIO(
        "Tus fuentes son de otro servicio",
        "Las fuentes que tienes llevan la clave de un servicio que no tienes puesto. Añádelo o cambia de fuentes en Ajustes.",
    ),
}

object Conexion {
    /**
     * Null si se puede buscar: hay al menos una fuente que vale (de un servicio activo o adaptable a uno;
     * o que no necesita ninguno). Si no, qué falta. Una dirección que no es http(s) no cuenta como fuente.
     */
    fun falta(servicios: ServiciosEnUso, plantillas: List<String>): Falta? {
        val validas = plantillas.filter { PlantillaFuente.pareceDireccion(it) }
        return when {
            validas.any { p -> PlantillaFuente.pide(p) == null || servicios.orden.any { PlantillaFuente.valePara(p, it) } } -> null
            validas.isNotEmpty() -> if (servicios.vinculado) Falta.OTRO_SERVICIO else Falta.CLAVE
            servicios.vinculado -> Falta.FUENTES
            else -> Falta.LAS_DOS
        }
    }

    /** Un solo servicio (lo de antes de admitir varios). */
    fun falta(enUso: ClaveEnUso, plantillas: List<String>): Falta? = falta(ServiciosEnUso.de(enUso), plantillas)
}

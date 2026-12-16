package app.balootv.escritorio.ui.ajustes

import app.balootv.cerebro.servicio.AutorizacionAllDebrid
import app.balootv.cerebro.addons.PlantillaFuente
import app.balootv.cerebro.servicio.EstadoServicio
import app.balootv.cerebro.servicio.Servicio
import app.balootv.cerebro.servicio.ServiciosEnUso
import app.balootv.escritorio.Plataforma

/** Los textos del servicio, su clave y las fuentes (Ajustes y bienvenida), los del móvil. */
object TextosFuentes {

    /** Lo más corto que se deja guardar: las claves de todos los servicios son más largas. */
    const val LARGO_MINIMO = 12

    fun ayudaClave(servicio: Servicio): String =
        "${servicio.dondeClave} " +
            (if (Plataforma.esMac) "Se guarda cifrada en este Mac (la llave va en el llavero de macOS)."
            else "Se guarda cifrada en este PC (solo tu usuario de Windows puede leerla).") +
            (if (servicio == Servicio.ALLDEBRID) " " + AutorizacionAllDebrid.AL_GUARDAR else "")

    const val AYUDA_FUENTES = "Pega aquí las direcciones de tus fuentes, una por línea. " +
        "Escribe {torbox}, {realdebrid}, {premiumize} o {alldebrid} donde va la clave de tu servicio y seguirán valiendo aunque la cambies."

    const val SUGERENCIA_FUENTES = "https://…/manifest.json"

    /** Cómo está la clave del servicio, sin enseñarla nunca. */
    fun clave(hay: Boolean, servicio: Servicio, estado: EstadoServicio?): String = when {
        !hay -> "Sin clave: no se puede reproducir ni descargar."
        estado == null -> "Comprobando la clave…"
        estado == EstadoServicio.Funciona -> "${servicio.nombre} · La clave funciona."
        estado == EstadoServicio.Caducada -> "La suscripción de ${servicio.nombre} ha caducado: renuévala en ${servicio.web}."
        estado == EstadoServicio.ClaveMala -> "Clave no válida: ${servicio.nombre} no la acepta. Revisa que esté entera."
        else -> "No se ha podido comprobar la clave (sin conexión)."
    }

    /** Por qué no se ha guardado una clave nueva tras comprobarla; null si vale. */
    fun rechazo(servicio: Servicio, estado: EstadoServicio): String? = when (estado) {
        EstadoServicio.Funciona -> null
        EstadoServicio.ClaveMala -> "Clave no válida: ${servicio.nombre} no la acepta. Cópiala entera."
        EstadoServicio.Caducada -> "Esa cuenta de ${servicio.nombre} no tiene la suscripción activa."
        EstadoServicio.SinConexion -> "No se ha podido comprobar la clave. Mira la conexión y vuelve a intentarlo."
    }

    /** «Sin fuentes…», «1 fuente», «3 fuentes». */
    fun resumen(cuantas: Int): String = when (cuantas) {
        0 -> "Sin fuentes: pega las direcciones de tus addons para poder reproducir."
        1 -> "1 fuente"
        else -> "$cuantas fuentes"
    }

    /** El estado de un servicio en Ajustes › Servicios, en una palabra o dos (nunca la clave). */
    fun estado(activo: Boolean, estado: EstadoServicio?): String = when {
        !activo -> "Sin clave"
        estado == null -> "Comprobando…"
        estado == EstadoServicio.Funciona -> "Funcionando"
        estado == EstadoServicio.Caducada -> "Caducada"
        estado == EstadoServicio.ClaveMala -> "Clave no válida"
        else -> "Sin conexión: no se ha podido comprobar"
    }

    /** Qué hacer con un servicio que no va; null si va (o si aún no se sabe). */
    fun ayudaEstado(servicio: Servicio, estado: EstadoServicio?): String? = when (estado) {
        EstadoServicio.Caducada -> "La suscripción ha caducado: renuévala en ${servicio.web}."
        EstadoServicio.ClaveMala -> "${servicio.nombre} no la acepta. Revisa que esté entera."
        EstadoServicio.Funciona -> AutorizacionAllDebrid.RECORDATORIO.takeIf { servicio == Servicio.ALLDEBRID }
        else -> null
    }

    /** «Sin servicio…», «TorBox», «TorBox, luego Premiumize», «TorBox, luego Premiumize y luego Real-Debrid» (y así con cuatro). */
    fun resumenServicios(servicios: ServiciosEnUso): String {
        val nombres = servicios.orden.map { it.nombre }
        return when (nombres.size) {
            0 -> "Sin servicio: no se puede reproducir ni descargar."
            1 -> nombres.single()
            else -> nombres.first() + ", luego " + nombres.drop(1).joinToString(" y luego ")
        }
    }

    const val AYUDA_ORDEN = "Si el primero no tiene un título en caché o falla, BalooTV prueba con el siguiente."

    /** Las de [plantillas] que valen con [servicios]: las que no llevan clave o valen para alguno activo. */
    fun enUso(plantillas: List<String>, servicios: ServiciosEnUso): Int = plantillas.count { vale(it, servicios) }

    private fun vale(p: String, servicios: ServiciosEnUso) =
        PlantillaFuente.pide(p) == null || servicios.orden.any { PlantillaFuente.valePara(p, it) }

    /**
     * Cuántas fuentes se usan con [servicios]; las que piden un servicio que no está y no se saben adaptar a ninguno
     * de los puestos se cuentan aparte. Sin ningún servicio, se cuentan todas.
     */
    fun resumen(plantillas: List<String>, servicios: ServiciosEnUso): String {
        if (!servicios.vinculado) return resumen(plantillas.size)
        val usadas = enUso(plantillas, servicios)
        val otras = plantillas.size - usadas
        return when {
            otras == 0 -> resumen(usadas)
            usadas == 0 -> "Ninguna vale para tus servicios: ${if (otras == 1) "la que tienes es" else "las $otras que tienes son"} de otro servicio."
            else -> "${resumen(usadas)} · ${if (otras == 1) "1 de otro servicio, sin usar" else "$otras de otro servicio, sin usar"}"
        }
    }

    /**
     * Lo que conviene saber de un texto pegado antes de guardarlo: las líneas que no parecen una dirección (por su
     * número) y las que piden un servicio que no está puesto y no se saben adaptar a los que sí.
     */
    fun avisos(texto: String, servicios: ServiciosEnUso): List<String> = buildList {
        val lineas = texto.lines()
        val malas = lineas.withIndex()
            .filter { (_, l) -> l.isNotBlank() && !l.trim().startsWith("#") && !PlantillaFuente.pareceDireccion(l) }
            .map { it.index + 1 }
        when (malas.size) {
            0 -> Unit
            1 -> add("La línea ${malas.single()} no parece una dirección: no se usará.")
            else -> add("Las líneas ${malas.dropLast(1).joinToString(", ")} y ${malas.last()} no parecen direcciones: no se usarán.")
        }
        val sinUsar = PlantillaFuente.leerLista(texto).filter { !vale(it, servicios) }.mapNotNull { PlantillaFuente.pide(it) }.toSet()
        sinUsar.sortedBy { it.ordinal }.forEach { s ->
            add(
                if (servicios.vinculado) "Las que llevan ${s.marcador} son para ${s.nombre}: no se usarán mientras no lo añadas en Servicios."
                else "Las que llevan ${s.marcador} no funcionarán hasta que pongas la clave de ${s.nombre}.",
            )
        }
    }
}

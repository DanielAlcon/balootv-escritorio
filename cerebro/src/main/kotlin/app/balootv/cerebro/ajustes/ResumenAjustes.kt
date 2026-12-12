package app.balootv.cerebro.ajustes

import app.balootv.cerebro.addons.PlantillaFuente
import app.balootv.cerebro.catalogo.ConfigCatalogo
import app.balootv.cerebro.catalogo.TipoFila
import app.balootv.cerebro.servicio.EstadoServicio
import app.balootv.cerebro.servicio.Servicio
import app.balootv.cerebro.servicio.ServiciosEnUso

/**
 * La lista principal de Ajustes, con los mismos nombres y el mismo orden en el móvil, la tablet, Windows y la tele
 * (los mismos en el móvil y en la tele: no se cambian sin cambiarlos en los dos). Descargas y Apariencia solo
 * existen en el móvil y la tablet.
 */
enum class SeccionAjustes(val titulo: String) {
    CUENTA("Cuenta"),
    SERVICIOS("Servicios"),
    FUENTES("Fuentes"),
    DESCARGAS("Descargas"),
    CATALOGO("Catálogo"),
    APARIENCIA("Apariencia"),
    ACERCA_DE("Acerca de"),
    ;

    companion object {
        val MOVIL: List<SeccionAjustes> = entries
        val DE_SOBREMESA: List<SeccionAjustes> = entries - DESCARGAS - APARIENCIA
    }
}

/** La cuenta vinculada para el resumen: [servicio] es «Trakt» o «SIMKL». */
data class CuentaVinculada(val servicio: String, val usuario: String, val caducada: Boolean = false)

/** Los resúmenes de cada fila de la lista principal, puros para probarlos en JVM. Nunca enseñan una clave ni una fuente. */
object ResumenAjustes {

    /** «Trakt · usuario», «SIMKL · usuario», «Sin cuenta» o «Vuelve a vincular Trakt» si caducó. */
    fun cuenta(cuenta: CuentaVinculada?): String = when {
        cuenta == null -> "Sin cuenta"
        cuenta.caducada -> "Vuelve a vincular ${cuenta.servicio}"
        cuenta.usuario.isBlank() -> cuenta.servicio
        else -> "${cuenta.servicio} · ${cuenta.usuario}"
    }

    /**
     * «TorBox, luego Premiumize · Funcionando» si todos van; si uno falla, ese con su estado; mientras se comprueban,
     * solo el orden. Con tres o más, «TorBox, luego Premiumize y 1 más».
     */
    fun servicios(activos: ServiciosEnUso, estados: Map<Servicio, EstadoServicio>): String {
        val orden = activos.orden
        if (orden.isEmpty()) return "Sin servicio"
        orden.firstOrNull { estados[it] != null && estados[it] != EstadoServicio.Funciona }?.let { s ->
            return "${s.nombre} · ${estadoCorto(estados.getValue(s))}"
        }
        val nombres = when (orden.size) {
            1 -> orden.single().nombre
            2 -> "${orden[0].nombre}, luego ${orden[1].nombre}"
            else -> "${orden[0].nombre}, luego ${orden[1].nombre} y ${orden.size - 2} más"
        }
        return if (orden.all { estados[it] == EstadoServicio.Funciona }) "$nombres · Funcionando" else nombres
    }

    private fun estadoCorto(e: EstadoServicio): String = when (e) {
        EstadoServicio.Funciona -> "Funcionando"
        EstadoServicio.Caducada -> "Suscripción caducada"
        EstadoServicio.ClaveMala -> "Clave no válida"
        EstadoServicio.SinConexion -> "Sin conexión"
    }

    /**
     * «3 fuentes», «1 fuente», «Sin fuentes»; las que piden un servicio que no está se cuentan aparte («3 fuentes · 1
     * sin usar»). Sin ningún servicio se cuentan todas.
     */
    fun fuentes(plantillas: List<String>, servicios: ServiciosEnUso): String {
        if (plantillas.isEmpty()) return "Sin fuentes"
        val usadas = if (!servicios.vinculado) plantillas.size else plantillas.count { p ->
            PlantillaFuente.pide(p) == null || servicios.orden.any { PlantillaFuente.valePara(p, it) }
        }
        val otras = plantillas.size - usadas
        return when {
            otras == 0 -> cuantas(usadas)
            usadas == 0 -> "Ninguna vale para tus servicios"
            else -> "${cuantas(usadas)} · $otras sin usar"
        }
    }

    private fun cuantas(n: Int) = if (n == 1) "1 fuente" else "$n fuentes"

    /** «1080p · solo con wifi», «La mejor · también con datos». */
    fun descargas(mejor: Boolean, soloWifi: Boolean): String =
        (if (mejor) "La mejor" else "1080p") + " · " + (if (soloWifi) "solo con wifi" else "también con datos")

    /** «4 géneros en Películas · 2 en Series» (null: los de siempre); sin ninguno, «ninguno». */
    fun catalogo(generosPeliculas: Set<String>?, generosSeries: Set<String>?): String {
        val p = cuenta(TipoFila.PELICULA, generosPeliculas)
        val s = cuenta(TipoFila.SERIE, generosSeries)
        val peliculas = when (p) {
            0 -> "Ningún género en Películas"
            1 -> "1 género en Películas"
            else -> "$p géneros en Películas"
        }
        return "$peliculas · ${if (s == 0) "ninguno" else s.toString()} en Series"
    }

    /** Solo los que existen en ese tipo: una clave vieja o de otro tipo no cuenta. */
    private fun cuenta(tipo: TipoFila, elegidos: Set<String>?): Int {
        val claves = ConfigCatalogo.generosElegidos(tipo, elegidos)
        return ConfigCatalogo.generos(tipo).count { it.clave in claves }
    }

    fun acercaDe(version: String): String = "BalooTV $version"

    /**
     * La fila «Quitadas de Seguir viendo» de Cuenta: solo con Trakt vinculada (SIMKL no las tiene) y alguna serie
     * quitada, o si no se han podido leer (para poder reintentar). [cuantas] null mientras se leen.
     */
    fun verQuitadas(traktVinculada: Boolean, cuantas: Int?, error: Boolean): Boolean =
        traktVinculada && (error || (cuantas ?: 0) > 0)

    /** La fila «Sin subir» de Cuenta: solo si hay algo que el servicio no ha admitido (Trakt o SIMKL). */
    fun verSinSubir(aparcadas: Int): Boolean = aparcadas > 0

    /** La explicación de «Sin subir», sin términos de la cola. */
    fun explicaSinSubir(servicio: String): String = "Cambios que $servicio no ha admitido"
}

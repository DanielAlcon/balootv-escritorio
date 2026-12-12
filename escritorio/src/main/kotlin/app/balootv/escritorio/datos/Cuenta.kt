package app.balootv.escritorio.datos

import app.balootv.cerebro.addons.PlantillaFuente
import app.balootv.cerebro.servicio.ClaveEnUso
import app.balootv.cerebro.servicio.Servicio
import app.balootv.cerebro.servicio.ServiciosEnUso
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lo que pone cada usuario: sus servicios (TorBox, Real-Debrid, Premiumize, AllDebrid) con su clave, en el orden de prioridad que
 * elige, y sus fuentes (las direcciones que pegó, con `{torbox}`, `{realdebrid}`, `{premiumize}` o `{alldebrid}` si lo
 * llevaban). El programa no trae ninguna. Van cifradas con DPAPI en [AlmacenCifrado], una clave por servicio
 * ([Secretos.clave]) y el orden en [Secretos.ORDEN].
 *
 * Quien viene del formato antiguo (un servicio en [Secretos.SERVICIO] y su clave en [Secretos.TORBOX]; sin servicio, TorBox)
 * queda con ese único servicio, primero. Se escribe lo nuevo antes de borrar lo viejo; si lo viejo no se puede leer,
 * no se toca nada (se intenta otra vez al abrir).
 */
class Cuenta(private val almacen: AlmacenCifrado) {

    private val _servicios = MutableStateFlow(cargar())
    val servicios: StateFlow<ServiciosEnUso> = _servicios.asStateFlow()

    private val _fuentes = MutableStateFlow(PlantillaFuente.leerLista(almacen.texto(Secretos.FUENTES).orEmpty()))
    val fuentes: StateFlow<List<String>> = _fuentes.asStateFlow()

    /** El primero de la lista (o ninguno), para los textos que nombran un solo servicio. */
    val enUso: ClaveEnUso get() = _servicios.value.primero ?: ClaveEnUso()

    /** Si algo no se pudo descifrar (otro usuario de Windows, fichero dañado): se avisa en Ajustes. */
    val danada: Boolean = (Servicio.entries.map { Secretos.clave(it) } + Secretos.TORBOX + Secretos.FUENTES)
        .any { almacen.leer(it) == Lectura.Danado }

    private fun cargar(): ServiciosEnUso {
        if (almacen.leer(Secretos.ORDEN) == Lectura.NoHay) runCatching { migrar() }.onFailure {
            // No se pudo escribir (el antivirus, el disco…): se usa lo de antes tal cual y se migra la próxima vez.
            val clave = almacen.texto(Secretos.TORBOX)?.trim().orEmpty()
            if (clave.isNotEmpty()) return ServiciosEnUso.de(ClaveEnUso(Servicio.deId(almacen.texto(Secretos.SERVICIO)), clave))
        }
        val claves = Servicio.entries.mapNotNull { s -> almacen.texto(Secretos.clave(s))?.let { s to it } }.toMap()
        return ServiciosEnUso.leer(almacen.texto(Secretos.ORDEN), claves)
    }

    /** Del formato antiguo (un servicio) al de varios. */
    private fun migrar() {
        when (val vieja = almacen.leer(Secretos.TORBOX)) {
            Lectura.Danado -> return
            Lectura.NoHay -> almacen.guardar(Secretos.ORDEN, "")
            is Lectura.Valor -> {
                val servicio = when (val s = almacen.leer(Secretos.SERVICIO)) {
                    Lectura.Danado -> return
                    else -> Servicio.deId((s as? Lectura.Valor)?.texto)
                }
                val clave = vieja.texto.trim()
                if (clave.isNotEmpty()) almacen.guardar(Secretos.clave(servicio), clave)
                almacen.guardar(Secretos.ORDEN, if (clave.isNotEmpty()) servicio.id else "")
                almacen.borrar(Secretos.TORBOX)
                almacen.borrar(Secretos.SERVICIO)
            }
        }
    }

    /** Pone [servicio] con su [clave] (si es nuevo, al final; si ya estaba, en su puesto); vacía, lo quita. */
    fun guardarClave(servicio: Servicio, clave: String) = poner(_servicios.value.con(servicio, clave))

    fun quitar(servicio: Servicio) = poner(_servicios.value.sin(servicio))

    /** [servicio] un puesto arriba ([paso] = -1) o abajo (+1). */
    fun mover(servicio: Servicio, paso: Int) = poner(_servicios.value.mover(servicio, paso))

    private fun poner(nuevos: ServiciosEnUso) {
        for (s in Servicio.entries) {
            val clave = nuevos.clave(s)
            // Solo se borra lo que se quita: una clave que no se pudo leer se queda como está.
            if (clave == null) { if (_servicios.value.activo(s)) almacen.borrar(Secretos.clave(s)) }
            else if (clave != _servicios.value.clave(s)) almacen.guardar(Secretos.clave(s), clave)
        }
        almacen.guardar(Secretos.ORDEN, ServiciosEnUso.escribir(nuevos))
        _servicios.value = nuevos
    }


    /** Guarda lo pegado (una dirección por línea); vacío, las quita. Devuelve las que han quedado. */
    fun guardarFuentes(texto: String): List<String> {
        val lista = PlantillaFuente.leerLista(texto)
        if (lista.isEmpty()) almacen.borrar(Secretos.FUENTES) else almacen.guardar(Secretos.FUENTES, lista.joinToString("\n"))
        _fuentes.value = lista
        return lista
    }

    val lista: Boolean get() = _servicios.value.vinculado && _fuentes.value.isNotEmpty()
}

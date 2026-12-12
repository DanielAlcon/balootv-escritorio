package app.balootv.escritorio.simkl

import app.balootv.cerebro.simkl.AlmacenSesionSimkl
import app.balootv.cerebro.simkl.SesionSimkl
import app.balootv.escritorio.datos.AlmacenCifrado
import app.balootv.escritorio.datos.Secretos
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant

/**
 * La sesión de SIMKL de este PC, cifrada con DPAPI en `simkl.dat`, como la de Trakt. La lee y la renueva
 * `ClienteSimkl` (de `:cerebro`). Los tokens nunca se escriben en el registro ni en un error.
 */
class AlmacenSimkl(private val almacen: AlmacenCifrado) : AlmacenSesionSimkl {
    @Serializable
    private data class Guardada(
        val accessToken: String,
        val refreshToken: String,
        val caducaEnS: Long,
        val usuario: String,
        val idCuenta: Long? = null,
        val plan: String? = null,
        /** SIMKL rechazó renovarla: hay que volver a vincular. */
        val caducada: Boolean = false,
    ) {
        override fun toString() = "Guardada(usuario=$usuario, caducada=$caducada)"
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val _guardada = MutableStateFlow(
        almacen.texto(Secretos.SIMKL)?.let { runCatching { json.decodeFromString(Guardada.serializer(), it) }.getOrNull() },
    )
    private val _sesion = MutableStateFlow(_guardada.value?.let(::sesion))

    /** La sesión guardada, aunque esté caducada; null sin vincular. */
    val sesion: StateFlow<SesionSimkl?> = _sesion.asStateFlow()

    val caducada: Boolean get() = _guardada.value?.caducada == true

    /** Vinculada y en uso: con la sesión caducada, el programa sigue como sin cuenta. */
    val conCuenta: Boolean get() = _guardada.value?.let { !it.caducada } == true

    override suspend fun leer(): SesionSimkl? = _sesion.value

    override suspend fun guardar(sesion: SesionSimkl) = guardarYa(sesion)

    /** Guarda una sesión nueva o renovada; deja de estar caducada. */
    fun guardarYa(sesion: SesionSimkl) {
        escribir(Guardada(sesion.accessToken, sesion.refreshToken, sesion.caducaEn.epochSecond, sesion.usuario, sesion.idCuenta, sesion.plan))
    }

    override suspend fun marcarCaducada() {
        _guardada.value?.let { escribir(it.copy(caducada = true)) }
    }

    fun borrar() {
        almacen.borrar(Secretos.SIMKL)
        _guardada.value = null
        _sesion.value = null
    }

    private fun escribir(g: Guardada) {
        almacen.guardar(Secretos.SIMKL, json.encodeToString(Guardada.serializer(), g))
        _guardada.value = g
        _sesion.value = sesion(g)
    }

    private fun sesion(g: Guardada) = SesionSimkl(g.accessToken, g.refreshToken, Instant.ofEpochSecond(g.caducaEnS), g.usuario, g.idCuenta, g.plan)
}

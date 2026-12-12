package app.balootv.escritorio.datos

import app.balootv.cerebro.catalogo.OpcionesCatalogo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import java.io.File

/** Lo que el programa recuerda de sí mismo (`ajustes.json`): si ya se vio la bienvenida y qué versión se aplazó. */
@Serializable
data class AjustesGuardados(
    val bienvenidaHecha: Boolean = false,
    val aplazadaVersion: String? = null,
    val aplazadaDesde: Long? = null,
    /** Cómo quedó la ventana al cerrar; sin nada, se abre maximizada. */
    val ventana: app.balootv.escritorio.ventana.VentanaGuardada? = null,
    /**
     * El «Modo avanzado» que se quitó. Solo se lee para migrar un `ajustes.json` viejo (ver
     * [Ajustes.sinModoAvanzado]); después queda en null.
     */
    val modoAvanzado: Boolean? = null,
    val soloEstrenoDigital: Boolean = false,
    /** Las claves de los géneros con fila (`ConfigCatalogo.generos`); null: los de siempre. */
    val generosPeliculas: Set<String>? = null,
    val generosSeries: Set<String>? = null,
    /** Cómo llena la imagen la ventana del vídeo (`AjusteImagen`, por su nombre); null, Ajustar. */
    val ajusteImagen: String? = null,
) {
    /** Lo que el catálogo tiene que saber: las opciones de Ajustes › Catálogo, siempre en uso. */
    fun opcionesCatalogo(): OpcionesCatalogo = OpcionesCatalogo(soloEstrenoDigital, generosPeliculas, generosSeries)
}

class Ajustes(carpeta: File) {
    private val f = FicheroJson(File(carpeta, "ajustes.json"), AjustesGuardados.serializer()) { AjustesGuardados() }
    // La marca vieja del modo avanzado se quita una vez. Si no se puede guardar (fichero bloqueado, disco lleno), el
    // programa abre igual con lo migrado en memoria y lo vuelve a intentar al cambiar un ajuste o en el próximo arranque.
    private val _valor = MutableStateFlow(f.leer().let { g ->
        if (g.modoAvanzado == null) g else runCatching { f.cambiar(::sinModoAvanzado) }.getOrElse { sinModoAvanzado(g) }
    })
    val valor: StateFlow<AjustesGuardados> = _valor.asStateFlow()

    fun cambiar(cambio: (AjustesGuardados) -> AjustesGuardados) {
        _valor.value = f.cambiar { cambio(sinModoAvanzado(it)) }
    }

    companion object {
        /**
         * Migración de una sola vez: sin el «Modo avanzado», sus opciones están siempre en uso. Si estaba
         * apagado, vuelven a su valor por defecto para que nada cambie; si estaba encendido, se conservan. En los dos
         * casos la marca queda en null, así que no vuelve a correr.
         */
        fun sinModoAvanzado(g: AjustesGuardados): AjustesGuardados = when (g.modoAvanzado) {
            null -> g
            true -> g.copy(modoAvanzado = null)
            false -> g.copy(modoAvanzado = null, soloEstrenoDigital = false, generosPeliculas = null, generosSeries = null)
        }
    }
}

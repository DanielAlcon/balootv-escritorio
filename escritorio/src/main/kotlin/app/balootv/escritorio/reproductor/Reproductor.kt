package app.balootv.escritorio.reproductor

import app.balootv.cerebro.reproduccion.AjusteImagen
import app.balootv.cerebro.servicio.Conexion
import app.balootv.escritorio.Aplicacion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.awt.Frame
import java.awt.Window

/**
 * Abre el reproductor en lugar de la ventana del programa: la esconde, abre la del vídeo en el mismo sitio y con el
 * mismo tamaño, y al salir la vuelve a enseñar donde haya quedado la del vídeo. Uno cada vez.
 */
class Reproductor(private val app: Aplicacion) {
    @Volatile private var abierto: Abierto? = null

    /** El mpv abierto, para diagnosticar desde las pruebas. */
    val mpvAbierto: MotorMpv? get() = abierto?.mpv
    val controladorAbierto: Controlador? get() = abierto?.controlador

    private class Abierto(val ventana: VentanaVideo, val mpv: MotorMpv, val controlador: Controlador, val ambito: CoroutineScope)

    /** [alCerrar] llega al volver a la ventana principal (para refrescar Seguir viendo). */
    fun abrir(peticion: PeticionReproduccion, principal: Window?, alCerrar: () -> Unit = {}) {
        if (abierto != null) return
        val maximizada = (principal as? Frame)?.let { it.extendedState and Frame.MAXIMIZED_BOTH != 0 } ?: false
        // Si el programa estaba en pantalla completa, el vídeo también; y al volver no se le toca el tamaño.
        val completa = (principal as? androidx.compose.ui.awt.ComposeWindow)?.placement == androidx.compose.ui.window.WindowPlacement.Fullscreen
        val limites = principal?.bounds
        val icono = (principal as? Frame)?.iconImage
        lateinit var cerrar: () -> Unit
        val ventana = VentanaVideo(peticion.titulo, limites, maximizada, icono) { cerrar() }
        val mpv = runCatching { MotorMpv(ventana.abrir()).also(ventana::adjuntarVideo) }.getOrElse {
            ventana.cerrar()
            throw IllegalStateException("No se pudo abrir el reproductor (mpv): ${it.message}", it)
        }
        principal?.isVisible = false
        val ambito = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val c = Controlador(
            peticion, mpv, app.motor, app.datosFuentes, app.openSubtitles, app.introDb, app.seguimiento,
            app.buscadorSiguiente, app.preferencias, ambito, { app.cuenta.servicios.value.orden },
            primerServicio = { app.cuenta.enUso.servicio.nombre },
            ajusteInicial = AjusteImagen.de(app.ajustes.valor.value.ajusteImagen),
            guardarAjuste = { a -> app.ajustes.cambiar { it.copy(ajusteImagen = a.name) } },
        )
        c.faltaSi { Conexion.falta(app.cuenta.servicios.value, app.cuenta.fuentes.value)?.let { "${it.titulo}. ${it.texto}" } }
        val a = Abierto(ventana, mpv, c, ambito)
        abierto = a
        var cerrando = false
        cerrar = {
            if (!cerrando) {
                cerrando = true
                val fin = ventana.limites()
                val max = ventana.maximizada()
                ambito.launch {
                    c.salir()
                    ambito.cancel()
                    // macOS: el vídeo se suelta antes de cerrar mpv (lo pide libmpv: si no, puede fallar al cerrar).
                    ventana.soltarVideo()
                    mpv.close()
                    ventana.cerrar()
                    abierto = null
                    principal?.let { p ->
                        if (completa) {
                            p.isVisible = true
                            // El vídeo a pantalla completa saca de ella a la ventana del programa: se le vuelve a poner.
                            (p as? androidx.compose.ui.awt.ComposeWindow)?.placement = androidx.compose.ui.window.WindowPlacement.Fullscreen
                            p.toFront()
                            alCerrar()
                            return@launch
                        }
                        if (p is Frame) {
                            p.extendedState = if (max) Frame.MAXIMIZED_BOTH else Frame.NORMAL
                        }
                        if (!max) p.bounds = fin
                        p.isVisible = true
                        p.toFront()
                    }
                    alCerrar()
                }
            }
        }
        ventana.mostrarCapa { PantallaReproductor(c, ventana, onSalir = cerrar) }
        ventana.marco.toFront()
        if (completa) ventana.ponerPantallaCompleta(true)
    }
}

package app.balootv.escritorio.reproductor.mac

import java.io.File

/**
 * El puente nativo del vídeo en macOS (`libbaloovideomac.dylib`, de escritorio/nativo-mac/BalooVideoMac.m). En macOS mpv
 * no acepta el `wid` de una ventana como en Windows: pinta con su API de render en una capa OpenGL que el puente pone
 * dentro de la ventana del vídeo. Las vistas son las de [VistaNativaMac]; [adjuntar] devuelve el estado que piden
 * [soltar] y los diagnósticos.
 */
object VideoMac {
    const val BIBLIOTECA = "libbaloovideomac.dylib"

    @Volatile private var cargada = false

    /** Carga el puente de [carpeta], la misma de libmpv (el puente la busca a su lado). Una sola vez. */
    @Synchronized
    fun cargar(carpeta: File) {
        if (cargada) return
        System.load(File(carpeta, BIBLIOTECA).absolutePath)
        cargada = true
    }

    /** mpv no se crea si los números del sistema no van como en C (en castellano llevan coma): antes de `mpv_create`. */
    @JvmStatic external fun ponerNumerosC(): Boolean

    /** Pone el vídeo del mpv [mpv] (su `mpv_handle`) en la ventana de [vistaAwt]. Lanza si no puede. */
    @JvmStatic external fun adjuntar(vistaAwt: Long, mpv: Long): Long

    /** Quita el vídeo de [adjuntar]. Siempre antes de cerrar mpv. */
    @JvmStatic external fun soltar(estado: Long)

    /** La ventana de [vistaHija] pasa a ser hija de la de [vistaPadre]: se mueve con ella y va con ella a pantalla completa. */
    @JvmStatic external fun unirVentanas(vistaPadre: Long, vistaHija: Long)
    @JvmStatic external fun separarVentanas(vistaPadre: Long, vistaHija: Long)

    /** La pantalla completa de macOS (su propio escritorio). */
    @JvmStatic external fun ponerPantallaCompleta(vistaAwt: Long, si: Boolean)
    @JvmStatic external fun estaEnPantallaCompleta(vistaAwt: Long): Boolean

    // Para diagnosticar (la prueba del vídeo): delante y a la vista, fotogramas pintados y el color del centro.
    @JvmStatic external fun traerDelante(vistaAwt: Long): Boolean
    @JvmStatic external fun estaVisible(vistaAwt: Long): Boolean
    @JvmStatic external fun fotogramas(estado: Long): Long
    @JvmStatic external fun colorCentral(estado: Long): Int
}

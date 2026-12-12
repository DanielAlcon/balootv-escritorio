package app.balootv.escritorio.ventana

import com.sun.jna.Native
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.platform.win32.WinUser
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary
import java.awt.Window
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent

/**
 * La barra de título nativa de Windows, en negro: modo oscuro de DWM y, en
 * Windows 11, el color de la escena. Se queda la barra de Windows (ajuste a media pantalla, doble clic, botones de
 * siempre); solo cambia de color. En Windows 10 queda el gris oscuro del modo oscuro; si DWM no responde, la barra
 * de siempre, sin fallar.
 */
object BarraOscura {
    private interface Dwm : StdCallLibrary {
        fun DwmSetWindowAttribute(hwnd: WinDef.HWND, atributo: Int, valor: IntByReference, tamano: Int): Int
    }

    private const val MODO_OSCURO = 20
    /** El mismo, en Windows 10 anteriores a 20H1. */
    private const val MODO_OSCURO_VIEJO = 19
    private const val COLOR_BARRA = 35
    private const val COLOR_TITULO = 36
    private const val COLOR_BORDE = 34

    private val dwm: Dwm? by lazy {
        if (!System.getProperty("os.name").orEmpty().startsWith("Windows")) null
        else runCatching { Native.load("dwmapi", Dwm::class.java) }.getOrNull()
    }

    /** [rgb] es el color de la barra (0xRRGGBB): el de la escena. Se aplica en cuanto la ventana tiene manejador. */
    fun aplicar(ventana: Window, rgb: Int) {
        if (dwm == null) return
        if (ventana.isDisplayable) poner(ventana, rgb)
        ventana.addWindowListener(object : WindowAdapter() {
            override fun windowOpened(e: WindowEvent) = poner(ventana, rgb)
        })
    }

    private fun poner(ventana: Window, rgb: Int) {
        val d = dwm ?: return
        runCatching {
            val puntero = Native.getWindowPointer(ventana) ?: return
            val hwnd = WinDef.HWND(puntero)
            fun atributo(a: Int, v: Int) = d.DwmSetWindowAttribute(hwnd, a, IntByReference(v), 4)
            if (atributo(MODO_OSCURO, 1) != 0) atributo(MODO_OSCURO_VIEJO, 1)
            // COLORREF es 0x00BBGGRR. Antes de Windows 11 (build 22000) estos tres no existen y DWM dice que no.
            atributo(COLOR_BARRA, colorref(rgb))
            atributo(COLOR_BORDE, colorref(rgb))
            atributo(COLOR_TITULO, colorref(0xFFFFFF))
            // Que Windows vuelva a pintar el marco ya, sin esperar a que se mueva la ventana.
            User32.INSTANCE.SetWindowPos(
                hwnd, null, 0, 0, 0, 0,
                WinUser.SWP_NOMOVE or WinUser.SWP_NOSIZE or WinUser.SWP_NOZORDER or WinUser.SWP_FRAMECHANGED or SWP_NOACTIVATE,
            )
        }
    }

    private const val SWP_NOACTIVATE = 0x0010

    internal fun colorref(rgb: Int): Int = ((rgb and 0xFF) shl 16) or (rgb and 0xFF00) or ((rgb shr 16) and 0xFF)
}

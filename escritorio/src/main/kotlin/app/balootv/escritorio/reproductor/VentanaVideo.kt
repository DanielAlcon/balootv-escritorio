package app.balootv.escritorio.reproductor

import androidx.compose.runtime.Composable
import androidx.compose.ui.awt.ComposeDialog
import com.sun.jna.Native
import java.awt.Canvas
import java.awt.Color
import java.awt.Dialog
import java.awt.Frame
import java.awt.Image
import java.awt.Rectangle
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import javax.swing.JFrame
import javax.swing.SwingUtilities
import javax.swing.WindowConstants

/**
 * La ventana del vídeo: un `Canvas` nativo donde pinta mpv y, encima, los controles de BalooTV en una ventana
 * transparente sin bordes, propiedad de la del vídeo (así siempre va delante de ella y se mueve con ella).
 *
 * Por qué dos ventanas: un componente nativo dentro de Compose tapa lo
 * que se dibuja encima, y pintar mpv en software para meterlo en Compose no aguanta un 4K. Con dos ventanas mpv pinta
 * con la GPU a toda velocidad y los controles son Compose de verdad.
 */
class VentanaVideo(
    titulo: String,
    limites: Rectangle?,
    maximizada: Boolean,
    icono: Image?,
    private val alCerrar: () -> Unit,
) {
    val marco = JFrame(titulo)
    private val lienzo = Canvas()
    val capa = ComposeDialog(marco, Dialog.ModalityType.MODELESS)
    var pantallaCompleta = false
        private set
    private var limitesAntes: Rectangle? = null

    init {
        marco.defaultCloseOperation = WindowConstants.DO_NOTHING_ON_CLOSE
        marco.background = Color.BLACK
        marco.contentPane.background = Color.BLACK
        icono?.let { marco.iconImage = it }
        lienzo.background = Color.BLACK
        // mpv no lee el teclado: lo leen los controles, así que el lienzo no se queda el foco.
        lienzo.isFocusable = false
        marco.add(lienzo)
        marco.minimumSize = java.awt.Dimension(640, 360)
        if (limites != null) marco.bounds = limites else marco.setSize(1280, 720)
        if (limites == null) marco.setLocationRelativeTo(null)
        if (maximizada) marco.extendedState = Frame.MAXIMIZED_BOTH

        capa.isUndecorated = true
        capa.isTransparent = true
        capa.background = Color(0, 0, 0, 0)
        capa.focusableWindowState = true

        marco.addWindowListener(object : WindowAdapter() {
            override fun windowClosing(e: WindowEvent) = alCerrar()
            override fun windowIconified(e: WindowEvent) { capa.isVisible = false }
            override fun windowDeiconified(e: WindowEvent) { colocarCapa(); capa.isVisible = true }
            override fun windowActivated(e: WindowEvent) = darFocoACapa()
        })
        // Windows activa la ventana del vídeo al abrirla o al volver a ella; las teclas (Esc, espacio) las leen los
        // controles de la capa. Pedirlo dentro de la activación se pierde: se pide justo después.
        marco.addWindowFocusListener(object : WindowAdapter() {
            override fun windowGainedFocus(e: WindowEvent) = darFocoACapa()
        })
        val seguir = object : ComponentAdapter() {
            override fun componentMoved(e: ComponentEvent) = colocarCapa()
            override fun componentResized(e: ComponentEvent) = colocarCapa()
        }
        marco.addComponentListener(seguir)
        lienzo.addComponentListener(seguir)
        marco.addWindowStateListener { colocarCapa() }
    }

    /** Abre la ventana del vídeo y devuelve el HWND del lienzo, donde pintará mpv. */
    fun abrir(): Long {
        // Con manejador antes de enseñarla, para que la barra salga ya negra.
        marco.addNotify()
        app.balootv.escritorio.ventana.BarraOscura.aplicar(marco, 0x000000)
        marco.isVisible = true
        return Native.getComponentID(lienzo)
    }

    /** Pone encima los controles. */
    fun mostrarCapa(contenido: @Composable () -> Unit) {
        capa.setContent { contenido() }
        colocarCapa()
        capa.isVisible = true
        darFocoACapa()
    }

    private fun darFocoACapa() = SwingUtilities.invokeLater {
        if (!capa.isVisible) return@invokeLater
        capa.toFront()
        capa.requestFocus()
    }

    fun alternarPantallaCompleta() = ponerPantallaCompleta(!pantallaCompleta)

    fun ponerPantallaCompleta(si: Boolean) {
        if (si == pantallaCompleta) return
        val aparato = marco.graphicsConfiguration.device
        if (si) {
            limitesAntes = marco.bounds
            aparato.fullScreenWindow = marco
        } else {
            aparato.fullScreenWindow = null
            limitesAntes?.let { if (marco.extendedState and Frame.MAXIMIZED_BOTH == 0) marco.bounds = it }
        }
        pantallaCompleta = si
        SwingUtilities.invokeLater {
            colocarCapa()
            capa.toFront()
            capa.requestFocus()
        }
    }

    /** La capa encima justo del lienzo (sin la barra de título de la ventana). */
    private fun colocarCapa() {
        if (!marco.isShowing || !lienzo.isShowing) return
        val p = lienzo.locationOnScreen
        capa.setBounds(p.x, p.y, lienzo.width, lienzo.height)
    }

    fun limites(): Rectangle = limitesAntes?.takeIf { pantallaCompleta } ?: marco.bounds
    fun maximizada(): Boolean = marco.extendedState and Frame.MAXIMIZED_BOTH != 0

    fun cerrar() {
        if (pantallaCompleta) marco.graphicsConfiguration.device.fullScreenWindow = null
        capa.dispose()
        marco.dispose()
    }
}

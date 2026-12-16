package app.balootv.escritorio.ventana

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState

/**
 * La pantalla completa del programa (sin barra de título ni barra de tareas): F11 o el botón de arriba a la derecha
 * la ponen; F11 o Esc la quitan, y vuelve a como estaba (maximizada o con su tamaño).
 */
class PantallaCompleta(private val estado: WindowState, private val ventana: () -> ComposeWindow? = { null }) {
    private var antes = WindowPlacement.Maximized

    val activa: Boolean get() = estado.placement == WindowPlacement.Fullscreen

    fun alternar() = poner(!activa)

    fun poner(si: Boolean) {
        if (si == activa) return
        if (si) {
            antes = estado.placement
            estado.placement = WindowPlacement.Fullscreen
        } else {
            // En Windows, cambiar solo el estado deja la ventana en pantalla completa (Compose no la saca al pasar a
            // maximizada): se saca a mano a su tamaño y, en la vuelta siguiente, se pone como estaba.
            ventana()?.placement = WindowPlacement.Floating
            estado.placement = WindowPlacement.Floating
            val volver = antes
            if (volver != WindowPlacement.Floating) javax.swing.SwingUtilities.invokeLater { estado.placement = volver }
        }
    }

    /**
     * Para `onPreviewKeyEvent` de la ventana: F11 alterna (en el Mac, ⌃⌘F: macOS se queda F11 para enseñar el
     * escritorio); Esc solo la quita (si no, Esc es «atrás»).
     */
    fun teclas(e: KeyEvent): Boolean {
        if (e.type != KeyEventType.KeyDown) return false
        return when {
            e.key == Key.F11 -> { alternar(); true }
            e.key == Key.F && e.isCtrlPressed && e.isMetaPressed -> { alternar(); true }
            e.key == Key.Escape && activa -> { poner(false); true }
            else -> false
        }
    }
}

val LocalPantallaCompleta = staticCompositionLocalOf<PantallaCompleta?> { null }

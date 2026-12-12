package app.balootv.escritorio.ventana

import kotlinx.serialization.Serializable
import java.awt.GraphicsEnvironment
import java.awt.Rectangle

/** Cómo dejó el usuario la ventana del programa al cerrarlo (va en `ajustes.json`). */
@Serializable
data class VentanaGuardada(
    val maximizada: Boolean = true,
    val x: Int = 0,
    val y: Int = 0,
    val ancho: Int = 0,
    val alto: Int = 0,
)

/** Dónde se abre la ventana: maximizada o con unos límites que caben en una pantalla. */
sealed interface Colocacion {
    data object Maximizada : Colocacion
    data class Normal(val limites: Rectangle) : Colocacion
}

/**
 * Windows deja unos píxeles de borde invisible fuera de la pantalla en una ventana pegada a un lado; con este margen
 * esa ventana sigue contando como «dentro».
 */
private const val HOLGURA = 16

/**
 * La primera vez (nada guardado), maximizada; después, como la dejó el usuario, salvo que con las pantallas de ahora
 * (se desconectó un monitor, cambió la resolución) no quepa entera en ninguna o sea menor que [minAncho]×[minAlto]:
 * entonces, maximizada.
 */
fun colocacion(guardada: VentanaGuardada?, pantallas: List<Rectangle>, minAncho: Int, minAlto: Int): Colocacion {
    if (guardada == null || guardada.maximizada) return Colocacion.Maximizada
    val r = Rectangle(guardada.x, guardada.y, guardada.ancho, guardada.alto)
    if (r.width < minAncho || r.height < minAlto) return Colocacion.Maximizada
    val cabe = pantallas.any { p ->
        Rectangle(p.x - HOLGURA, p.y - HOLGURA, p.width + 2 * HOLGURA, p.height + 2 * HOLGURA).contains(r)
    }
    return if (cabe) Colocacion.Normal(r) else Colocacion.Maximizada
}

/** Lo que se guarda al cerrar: si no está maximizada, sus límites; si lo está, se conservan los de antes. */
fun guardar(anterior: VentanaGuardada?, maximizada: Boolean, limites: Rectangle): VentanaGuardada =
    if (maximizada) (anterior ?: VentanaGuardada()).copy(maximizada = true)
    else VentanaGuardada(false, limites.x, limites.y, limites.width, limites.height)

/** Las pantallas conectadas ahora, en las coordenadas de las ventanas. */
fun pantallasActuales(): List<Rectangle> = runCatching {
    GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.map { it.defaultConfiguration.bounds }
}.getOrDefault(emptyList())

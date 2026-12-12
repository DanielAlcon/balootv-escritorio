package app.balootv.escritorio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.LocalWindowExceptionHandlerFactory
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowExceptionHandler
import androidx.compose.ui.window.WindowExceptionHandlerFactory
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.balootv.escritorio.datos.Carpetas
import app.balootv.escritorio.ui.Estados
import app.balootv.escritorio.ui.LocalVentana
import app.balootv.escritorio.ui.Programa
import app.balootv.escritorio.ui.tema.Escalado
import app.balootv.escritorio.ui.tema.TemaBalooTV
import app.balootv.escritorio.ventana.BarraOscura
import app.balootv.escritorio.ventana.Colocacion
import app.balootv.escritorio.ventana.LocalPantallaCompleta
import app.balootv.escritorio.ventana.PantallaCompleta
import app.balootv.escritorio.ventana.colocacion
import app.balootv.escritorio.ventana.guardar
import app.balootv.escritorio.ventana.pantallasActuales
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import coil3.disk.DiskCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import okio.Path.Companion.toOkioPath

fun main() {
    Arranque.prepararJna()
    try {
        programa()
    } catch (t: Throwable) {
        Arranque.fallo(t)
    }
}

private fun programa() = application {
    val app = remember { Aplicacion() }
    val estados = remember { Estados(app, app.ambito) }
    setSingletonImageLoaderFactory { contexto ->
        ImageLoader.Builder(contexto)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { app.http })) }
            .diskCache { DiskCache.Builder().directory(app.cache.resolve("imagenes").toOkioPath()).maxSizeBytes(300L * 1024 * 1024).build() }
            .build()
    }
    val guardada = remember { app.ajustes.valor.value.ventana }
    val inicial = remember { colocacion(guardada, pantallasActuales(), MIN_ANCHO, MIN_ALTO) }
    // Maximizada, al quitar el maximizado vuelve al tamaño que tenía (si aún cabe).
    val alRestaurar = remember {
        guardada?.takeIf { it.ancho > 0 }?.let { colocacion(it.copy(maximizada = false), pantallasActuales(), MIN_ANCHO, MIN_ALTO) as? Colocacion.Normal }
    }
    // Un fallo dentro de la ventana no llega al try de main (Compose lo recoge en la ventana): también avisa y se apunta.
    @OptIn(ExperimentalComposeUiApi::class)
    CompositionLocalProvider(
        LocalWindowExceptionHandlerFactory provides WindowExceptionHandlerFactory { WindowExceptionHandler { Arranque.fallo(it) } },
    ) {
        VentanaBalooTV(app, estados, if (Carpetas.esDesarrollo()) "BalooTV (desarrollo)" else "BalooTV", inicial, guardarAlCerrar = true, alRestaurar = alRestaurar)
    }
}

private const val MIN_ANCHO = 960
private const val MIN_ALTO = 600

/** El escena de la app: también el color de la barra de título. */
private const val NEGRO_ESCENA = 0x0E0E10

/**
 * La ventana del programa: se abre como diga [inicial] (maximizada la primera vez), con la barra de título negra y
 * pantalla completa con F11. Con [guardarAlCerrar], recuerda cómo la dejó el usuario.
 */
@Composable
fun ApplicationScope.VentanaBalooTV(
    app: Aplicacion,
    estados: Estados,
    titulo: String,
    inicial: Colocacion,
    guardarAlCerrar: Boolean = false,
    /** Con [inicial] maximizada, el tamaño y la posición a los que vuelve al quitar el maximizado. */
    alRestaurar: Colocacion.Normal? = null,
    /** Para el recorrido de pruebas: la pantalla completa de esta ventana. */
    alCrear: (PantallaCompleta) -> Unit = {},
) {
    val estado = when (inicial) {
        Colocacion.Maximizada -> rememberWindowState(
            placement = WindowPlacement.Maximized,
            size = alRestaurar?.let { DpSize(it.limites.width.dp, it.limites.height.dp) } ?: DpSize(1280.dp, 800.dp),
            position = alRestaurar?.let { WindowPosition(it.limites.x.dp, it.limites.y.dp) } ?: WindowPosition(Alignment.Center),
        )
        is Colocacion.Normal -> rememberWindowState(
            size = DpSize(inicial.limites.width.dp, inicial.limites.height.dp),
            position = WindowPosition(inicial.limites.x.dp, inicial.limites.y.dp),
        )
    }
    val ventana = remember { arrayOfNulls<java.awt.Window>(1) }
    val completa = remember(estado) { PantallaCompleta(estado) { ventana[0] as? androidx.compose.ui.awt.ComposeWindow }.also(alCrear) }
    Window(
        onCloseRequest = {
            if (guardarAlCerrar) runCatching {
                // En pantalla completa cuenta como maximizada; con su tamaño, los límites de verdad de la ventana.
                val max = estado.placement != WindowPlacement.Floating
                app.ajustes.cambiar { it.copy(ventana = guardar(it.ventana, max, ventana[0]!!.bounds)) }
            }
            exitApplication()
        },
        state = estado,
        title = titulo,
        icon = icono(),
        onPreviewKeyEvent = completa::teclas,
    ) {
        ventana[0] = window
        LaunchedEffect(Unit) {
            window.minimumSize = java.awt.Dimension(MIN_ANCHO, MIN_ALTO)
            window.background = java.awt.Color(NEGRO_ESCENA)
            BarraOscura.aplicar(window, NEGRO_ESCENA)
            Arranque.ventanaAbierta = true
        }
        TemaBalooTV {
            CompositionLocalProvider(LocalVentana provides window, LocalPantallaCompleta provides completa) {
                Escalado { Programa(estados) }
            }
        }
    }
}

private fun icono() = Thread.currentThread().contextClassLoader.getResourceAsStream("icono.png")
    ?.use { BitmapPainter(loadImageBitmap(it)) }

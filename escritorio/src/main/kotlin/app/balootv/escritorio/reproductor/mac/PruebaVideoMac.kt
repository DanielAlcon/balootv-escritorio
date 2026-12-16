package app.balootv.escritorio.reproductor.mac

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.balootv.escritorio.Plataforma
import app.balootv.escritorio.reproductor.Fin
import app.balootv.escritorio.reproductor.MotorMpv
import app.balootv.escritorio.reproductor.VentanaVideo
import java.awt.Rectangle
import javax.swing.SwingUtilities
import kotlin.system.exitProcess

/** La imagen de prueba de mpv: no necesita red y no se acaba. */
private const val IMAGEN_DE_PRUEBA = "av://lavfi:testsrc2=size=1280x720:rate=30"

/** Lo que pone la prueba: la imagen de prueba y dos vídeos cortos de muestra (H.264 y HEVC). */
private val VIDEOS = listOf(
    "Imagen de prueba (sin red)" to IMAGEN_DE_PRUEBA,
    "H.264 1080p" to "https://test-videos.co.uk/vids/bigbuckbunny/mp4/h264/1080/Big_Buck_Bunny_1080_10s_5MB.mp4",
    "HEVC 1080p" to "https://test-videos.co.uk/vids/bigbuckbunny/mp4/h265/1080/Big_Buck_Bunny_1080_10s_10MB.mp4",
)

/**
 * La prueba del vídeo en macOS, sin el resto del programa: abre la ventana del reproductor con mpv y la capa de
 * controles (Compose), pone [VIDEOS], pasa a pantalla completa y vuelve, mueve la ventana y cierra en el mismo orden que
 * el programa. Escribe lo que mide y termina con «PRUEBA OK» o «PRUEBA CON FALLOS». La ventana tiene que quedar a la
 * vista mientras dura: macOS no pinta una ventana tapada. Uso: ./gradlew :escritorio:probarVideoMac
 */
fun main() {
    if (!Plataforma.esMac) {
        println("Esta prueba es solo para macOS.")
        exitProcess(1)
    }
    val fallos = mutableListOf<String>()
    var tapada = false
    fun comprobar(bien: Boolean, que: String) {
        println((if (bien) "  bien: " else "  MAL:  ") + que)
        if (!bien) fallos += que
    }

    val ventana = enUi { VentanaVideo("BalooTV · prueba del vídeo", Rectangle(160, 120, 960, 540), false, null) {} }
    val mpv = enUi { MotorMpv(ventana.abrir()).also(ventana::adjuntarVideo) }
    enUi {
        ventana.mostrarCapa {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.004f))) {
                Text(
                    "Capa de controles (Compose)", color = Color.Yellow, fontSize = 22.sp,
                    modifier = Modifier.align(Alignment.TopStart).padding(16.dp),
                )
            }
        }
        ventana.marco.toFront()
    }
    val estado = ventana.estadoVideoMac
    val vista = ventana.vistaMarcoMac
    comprobar(estado != 0L, "el puente del vídeo está puesto en la ventana")

    for ((nombre, url) in VIDEOS) {
        println("$nombre…")
        VideoMac.traerDelante(vista)
        val antes = VideoMac.fotogramas(estado)
        mpv.abrir(url)
        Thread.sleep(7_000)
        val pintados = VideoMac.fotogramas(estado) - antes
        VideoMac.colorCentral(estado)
        Thread.sleep(500)
        val color = VideoMac.colorCentral(estado)
        val brillo = (color shr 16 and 0xFF) + (color shr 8 and 0xFF) + (color and 0xFF)
        val decodificacion = mpv.leer("hwdec-current")
        println(
            "  fotogramas pintados: $pintados · color del centro: " +
                (if (color < 0) "sin muestra" else "#%06x".format(color)) +
                " · decodificación: $decodificacion · caídos: ${mpv.leer("frame-drop-count")}",
        )
        val fin = mpv.estado.value.fin
        if (fin is Fin.Error) {
            comprobar(false, "$nombre: mpv no lo abre (${fin.causa}). ¿Hay conexión a internet?")
            continue
        }
        if (nombre.startsWith("HEVC")) comprobar(decodificacion == "videotoolbox", "$nombre: decodificación por hardware (VideoToolbox)")
        // macOS no pinta una ventana tapada (otra app a pantalla completa, otro escritorio): eso no se puede medir.
        if (!VideoMac.estaVisible(vista)) {
            println("  sin medir: la ventana de prueba estaba tapada")
            tapada = true
            continue
        }
        comprobar(pintados >= 100, "$nombre: mpv pinta (al menos 100 fotogramas en 7 s)")
        comprobar(color >= 0 && brillo > 60, "$nombre: la imagen no es negra")
    }

    println("Pantalla completa…")
    mpv.abrir(IMAGEN_DE_PRUEBA)
    enUi { ventana.ponerPantallaCompleta(true) }
    Thread.sleep(4_000)
    comprobar(ventana.pantallaCompleta, "entra en la pantalla completa de macOS")
    val (marcoCompleta, capaCompleta) = enUi { ventana.marco.bounds to ventana.capa.bounds }
    comprobar(
        capaCompleta.width == marcoCompleta.width && capaCompleta.height == marcoCompleta.height,
        "la capa de controles cubre la pantalla completa (capa ${capaCompleta.width}×${capaCompleta.height}, " +
            "ventana ${marcoCompleta.width}×${marcoCompleta.height})",
    )
    comprobar(VideoMac.estaVisible(ventana.vistaMarcoMac), "el vídeo se ve a pantalla completa")
    val antesCompleta = VideoMac.fotogramas(estado)
    Thread.sleep(2_000)
    comprobar(VideoMac.fotogramas(estado) - antesCompleta >= 30, "mpv sigue pintando a pantalla completa")
    enUi { ventana.ponerPantallaCompleta(false) }
    Thread.sleep(3_000)
    comprobar(!ventana.pantallaCompleta, "sale de la pantalla completa")

    println("Mover la ventana…")
    val (marcoAntes, capaAntes) = enUi { ventana.marco.location to ventana.capa.location }
    enUi { ventana.marco.setLocation(marcoAntes.x + 120, marcoAntes.y + 60) }
    Thread.sleep(1_000)
    val capaDespues = enUi { ventana.capa.location }
    comprobar(
        capaDespues.x - capaAntes.x == 120 && capaDespues.y - capaAntes.y == 60,
        "la capa de controles se mueve con la ventana",
    )

    println("Cerrar…")
    enUi {
        ventana.soltarVideo()
        mpv.close()
        ventana.cerrar()
    }
    comprobar(true, "se cierra sin quedarse colgado")
    when {
        fallos.isNotEmpty() -> println("PRUEBA CON FALLOS (${fallos.size})")
        tapada -> println("PRUEBA SIN MEDIR: la ventana estaba tapada. Sal de cualquier app a pantalla completa, deja la ventana de prueba a la vista y repítela.")
        else -> println("PRUEBA OK")
    }
    exitProcess(if (fallos.isEmpty() && !tapada) 0 else 1)
}

private fun <T> enUi(bloque: () -> T): T {
    var resultado: Result<T>? = null
    SwingUtilities.invokeAndWait { resultado = runCatching(bloque) }
    return resultado!!.getOrThrow()
}
